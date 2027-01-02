package com.dayone.app

import android.net.Uri
import androidx.work.ListenableWorker
import com.dayone.app.data.backup.AutoBackupExecutor
import com.dayone.app.data.backup.SafAtomicZipWriter
import com.dayone.app.data.backup.SafDirectoryOps
import com.dayone.app.data.backup.SafDocEntry
import com.dayone.app.data.backup.WorkManagerBackupScheduler
import com.dayone.app.data.backup.computePeriodicAutoBackupSpec
import com.dayone.app.data.backup.resolveAutoBackupWorkResult
import com.dayone.app.data.local.ExportedArchiveFile
import com.dayone.app.domain.backup.AutoBackupRunResult
import com.dayone.app.domain.backup.BackupAppSettingsSnapshot
import com.dayone.app.domain.backup.BackupReminderPolicy
import com.dayone.app.domain.backup.BackupScheduler
import com.dayone.app.domain.backup.BackupSettings
import com.dayone.app.domain.backup.BackupSettingsStore
import com.dayone.app.domain.backup.BackupZipCodec
import com.dayone.app.domain.backup.MILLIS_PER_DAY
import com.dayone.app.domain.backup.SafBackupGateway
import com.dayone.app.domain.backup.SafBackupWriteResult
import com.dayone.app.domain.backup.ArchiveBackupGateway
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.spreadsheet.SpreadsheetExportFormatter
import com.dayone.app.domain.spreadsheet.ImportStrategy
import com.dayone.app.domain.spreadsheet.SpreadsheetFileFormat
import com.dayone.app.domain.storage.BabyPhotoStore
import com.dayone.app.domain.storage.ExportFileCleaner
import com.dayone.app.domain.usecase.BackupZipUseCase
import com.dayone.app.domain.usecase.ResetAllDataUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.usecase.SpreadsheetHistoryUseCase
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.ui.datamanagement.DataManagementViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class AutoBackupDeduplicationTest {

    private val testDispatcher = StandardTestDispatcher()
    private val sheetsCodec = SpreadsheetExportFormatter(ResolveWeightCarryForwardUseCase(), DayOneValidator())
    private val zipCodec = BackupZipCodec()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // -------------------------------------------------------------------------
    // 1. Periodic WorkManager initial delay policy
    // -------------------------------------------------------------------------

    @Test
    fun `computePeriodicAutoBackupSpec enforces non-zero initialDelay for first enable, recent, and overdue backups`() {
        val now = 100L * MILLIS_PER_DAY

        // Disabled or missing treeUri -> null (cancel schedule)
        assertNull(computePeriodicAutoBackupSpec(BackupSettings(autoBackupEnabled = false, autoBackupTreeUri = "content://tree/1"), now))
        assertNull(computePeriodicAutoBackupSpec(BackupSettings(autoBackupEnabled = true, autoBackupTreeUri = null), now))
        assertNull(computePeriodicAutoBackupSpec(BackupSettings(autoBackupEnabled = true, autoBackupTreeUri = "  "), now))

        // First-time enable (no previous backup) -> full interval delay (never 0)
        val firstSpec = computePeriodicAutoBackupSpec(
            BackupSettings(
                autoBackupEnabled = true,
                autoBackupTreeUri = "content://tree/backups",
                autoBackupIntervalDays = 7,
                lastBackupEpochMs = 0L,
            ),
            now,
        )
        assertNotNull(firstSpec)
        assertEquals(7, firstSpec!!.intervalDays)
        assertEquals(7L * MILLIS_PER_DAY, firstSpec.initialDelayMs)

        // Recent backup (2 days ago on 14-day interval) -> 12 days remaining
        val recentSpec = computePeriodicAutoBackupSpec(
            BackupSettings(
                autoBackupEnabled = true,
                autoBackupTreeUri = "content://tree/backups",
                autoBackupIntervalDays = 14,
                lastBackupEpochMs = now - 2L * MILLIS_PER_DAY,
            ),
            now,
        )
        assertNotNull(recentSpec)
        assertEquals(14, recentSpec!!.intervalDays)
        assertEquals(12L * MILLIS_PER_DAY, recentSpec.initialDelayMs)

        // Backup almost due (10 min left) -> clamped to OVERDUE_INITIAL_DELAY_MS (15 min)
        val nearDueSpec = computePeriodicAutoBackupSpec(
            BackupSettings(
                autoBackupEnabled = true,
                autoBackupTreeUri = "content://tree/backups",
                autoBackupIntervalDays = 7,
                lastBackupEpochMs = now - (7L * MILLIS_PER_DAY - 10L * 60L * 1000L),
            ),
            now,
        )
        assertEquals(WorkManagerBackupScheduler.OVERDUE_INITIAL_DELAY_MS, nearDueSpec!!.initialDelayMs)

        // Overdue backup -> OVERDUE_INITIAL_DELAY_MS (15 min, non-zero)
        val overdueSpec = computePeriodicAutoBackupSpec(
            BackupSettings(
                autoBackupEnabled = true,
                autoBackupTreeUri = "content://tree/backups",
                autoBackupIntervalDays = 30,
                lastBackupEpochMs = now - 40L * MILLIS_PER_DAY,
            ),
            now,
        )
        assertEquals(30, overdueSpec!!.intervalDays)
        assertEquals(WorkManagerBackupScheduler.OVERDUE_INITIAL_DELAY_MS, overdueSpec.initialDelayMs)
    }

    // -------------------------------------------------------------------------
    // 2. Single-flight deduplication in AutoBackupExecutor
    // -------------------------------------------------------------------------

    @Test
    fun `two concurrent forced runBackup calls coalesce into exactly one ZIP write`() = runTest(testDispatcher) {
        val repo = FakeDayOneRepository().apply { importDayRecords(listOf(sampleDay()), ImportStrategy.REPLACE_ALL) }
        val settings = DedupSettingsStore(
            BackupSettings(
                autoBackupEnabled = true,
                autoBackupTreeUri = "content://tree/backups",
                lastBackupEpochMs = 0L,
                lastDataChangeEpochMs = 1_000L,
            ),
        )
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val saf = DedupSafGateway(
            onWrite = {
                entered.complete(Unit)
                release.await()
            },
        )
        val logs = mutableListOf<String>()
        val executor = AutoBackupExecutor(
            settingsStore = settings,
            backupZipUseCase = BackupZipUseCase(repo, sheetsCodec, DedupPhotoStore(), settings, zipCodec),
            safBackupStorage = saf,
            clockEpochMs = { 5_000L },
            onLog = { logs.add(it) },
        )

        val first = async { executor.runBackup(force = true) }
        testScheduler.runCurrent()
        entered.await()

        val second = async { executor.runBackup(force = true) }
        testScheduler.runCurrent()

        release.complete(Unit)
        val r1 = first.await()
        val r2 = second.await()

        assertTrue(r1 is AutoBackupRunResult.Success)
        assertEquals(r1, r2)
        assertEquals(1, saf.writeCalls)
        assertEquals(1, saf.writtenFileNames.size)
        assertTrue(logs.any { it.contains("Coalescing overlapping auto-backup request") })
    }

    @Test
    fun `overlapping worker and UI forced runs produce exactly one ZIP write in both orders`() = runTest(testDispatcher) {
        suspend fun verifyOrder(workerFirst: Boolean) {
            val repo = FakeDayOneRepository().apply { importDayRecords(listOf(sampleDay()), ImportStrategy.REPLACE_ALL) }
            val settings = DedupSettingsStore(
                BackupSettings(
                    autoBackupEnabled = true,
                    autoBackupTreeUri = "content://tree/backups",
                    lastBackupEpochMs = 0L,
                    lastDataChangeEpochMs = 1_000L,
                ),
            )
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val saf = DedupSafGateway(
                onWrite = {
                    entered.complete(Unit)
                    release.await()
                },
            )
            val executor = AutoBackupExecutor(
                settingsStore = settings,
                backupZipUseCase = BackupZipUseCase(repo, sheetsCodec, DedupPhotoStore(), settings, zipCodec),
                safBackupStorage = saf,
                clockEpochMs = { 6_000L },
            )

            val leader = async { executor.runBackup(force = !workerFirst) }
            testScheduler.runCurrent()
            entered.await()

            val follower = async { executor.runBackup(force = workerFirst) }
            testScheduler.runCurrent()

            release.complete(Unit)
            val rLeader = leader.await()
            val rFollower = follower.await()

            assertTrue(rLeader is AutoBackupRunResult.Success)
            assertEquals(rLeader, rFollower)
            assertEquals(ListenableWorker.Result.success(), resolveAutoBackupWorkResult(if (workerFirst) rLeader else rFollower, 0))
            assertEquals(1, saf.writeCalls)
        }

        verifyOrder(workerFirst = true)
        verifyOrder(workerFirst = false)
    }

    @Test
    fun `overlapping forced UI request still executes once when non-forced worker returns Skipped`() = runTest(testDispatcher) {
        val repo = FakeDayOneRepository().apply { importDayRecords(listOf(sampleDay()), ImportStrategy.REPLACE_ALL) }
        val readEntered = CompletableDeferred<Unit>()
        val releaseRead = CompletableDeferred<Unit>()
        val settings = DedupSettingsStore(
            initial = BackupSettings(
                autoBackupEnabled = false,
                autoBackupTreeUri = "content://tree/backups",
                lastBackupEpochMs = 1_000L,
                lastDataChangeEpochMs = 1_000L,
            ),
            onGetSettings = {
                if (!readEntered.isCompleted) {
                    readEntered.complete(Unit)
                    releaseRead.await()
                }
            },
        )
        val saf = DedupSafGateway()
        val executor = AutoBackupExecutor(
            settingsStore = settings,
            backupZipUseCase = BackupZipUseCase(repo, sheetsCodec, DedupPhotoStore(), settings, zipCodec),
            safBackupStorage = saf,
            clockEpochMs = { 7_000L },
        )

        val workerDeferred = async { executor.runBackup(force = false) }
        testScheduler.runCurrent()
        readEntered.await()

        val uiDeferred = async { executor.runBackup(force = true) }
        testScheduler.runCurrent()

        releaseRead.complete(Unit)
        val workerResult = workerDeferred.await()
        val uiResult = uiDeferred.await()

        assertTrue(workerResult is AutoBackupRunResult.Skipped)
        assertTrue(uiResult is AutoBackupRunResult.Success)
        assertEquals(1, saf.writeCalls)
    }

    @Test
    fun `leader cancellation propagates to leader and lets awaiting follower complete one ZIP write`() = runTest(testDispatcher) {
        val repo = FakeDayOneRepository().apply { importDayRecords(listOf(sampleDay()), ImportStrategy.REPLACE_ALL) }
        val settings = DedupSettingsStore(
            BackupSettings(
                autoBackupEnabled = true,
                autoBackupTreeUri = "content://tree/backups",
                lastBackupEpochMs = 0L,
                lastDataChangeEpochMs = 1_000L,
            ),
        )
        var callIndex = 0
        val firstEntered = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val saf = DedupSafGateway(
            onWrite = {
                callIndex++
                if (callIndex == 1) {
                    firstEntered.complete(Unit)
                    releaseFirst.await()
                }
            },
        )
        val executor = AutoBackupExecutor(
            settingsStore = settings,
            backupZipUseCase = BackupZipUseCase(repo, sheetsCodec, DedupPhotoStore(), settings, zipCodec),
            safBackupStorage = saf,
            clockEpochMs = { 8_000L },
        )

        val leader = async { executor.runBackup(force = true) }
        testScheduler.runCurrent()
        firstEntered.await()

        val follower = async { executor.runBackup(force = true) }
        testScheduler.runCurrent()

        leader.cancel(CancellationException("leader cancelled"))
        releaseFirst.complete(Unit)
        val leaderErr = runCatching { leader.await() }.exceptionOrNull()
        val followerResult = follower.await()

        assertTrue("Expected CancellationException for leader, got $leaderErr", leaderErr is CancellationException)
        assertTrue(followerResult is AutoBackupRunResult.Success)
        assertEquals(1, saf.writtenFileNames.size)
    }

    @Test
    fun `sequential UI runBackup followed by worker skips and keeps total writes at one`() = runTest(testDispatcher) {
        val repo = FakeDayOneRepository().apply { importDayRecords(listOf(sampleDay()), ImportStrategy.REPLACE_ALL) }
        val settings = DedupSettingsStore(
            BackupSettings(
                autoBackupEnabled = true,
                autoBackupTreeUri = "content://tree/backups",
                lastBackupEpochMs = 0L,
                lastDataChangeEpochMs = 1_000L,
            ),
        )
        val saf = DedupSafGateway()
        val executor = AutoBackupExecutor(
            settingsStore = settings,
            backupZipUseCase = BackupZipUseCase(repo, sheetsCodec, DedupPhotoStore(), settings, zipCodec),
            safBackupStorage = saf,
            clockEpochMs = { 9_000L },
        )

        val uiResult = executor.runBackup(force = true)
        val workerResult = executor.runBackup(force = false)

        assertTrue(uiResult is AutoBackupRunResult.Success)
        assertTrue(workerResult is AutoBackupRunResult.Skipped)
        assertEquals(1, saf.writeCalls)
        assertEquals(9_000L, settings.getSettings().lastBackupEpochMs)
    }

    // -------------------------------------------------------------------------
    // 3. ViewModel atomic guard & post-backup rescheduling
    // -------------------------------------------------------------------------

    @Test
    fun `rapid duplicate onRunAutoBackupNow calls write exactly one ZIP and reschedule with updated lastBackupEpochMs`() = runTest(testDispatcher) {
        val repo = FakeDayOneRepository().apply { importDayRecords(listOf(sampleDay()), ImportStrategy.REPLACE_ALL) }
        val now = 20L * MILLIS_PER_DAY
        val settings = DedupSettingsStore(
            BackupSettings(
                autoBackupEnabled = false,
                autoBackupTreeUri = "content://tree/backups",
                autoBackupFolderDisplayName = "Backups",
                autoBackupIntervalDays = 7,
                lastBackupEpochMs = 0L,
                lastDataChangeEpochMs = now - 1_000L,
            ),
        )
        val saf = DedupSafGateway()
        val scheduler = RecordingBackupScheduler()
        val zipUseCase = BackupZipUseCase(repo, sheetsCodec, DedupPhotoStore(), settings, zipCodec)
        val executor = AutoBackupExecutor(settings, zipUseCase, saf, clockEpochMs = { now })

        val vm = DataManagementViewModel(
            spreadsheetHistoryUseCase = SpreadsheetHistoryUseCase(repo, sheetsCodec),
            archiveBackupManager = DedupExportGateway(),
            resetAllDataUseCase = ResetAllDataUseCase(repo, DedupPhotoStore(), DedupExportCleaner()),
            backupSettingsStore = settings,
            backupZipUseCase = zipUseCase,
            safBackupStorage = saf,
            autoBackupExecutor = executor,
            backupScheduler = scheduler,
            nowEpochMsProvider = { now },
        )

        // Enable auto-backup (simulating folder picked + switch enabled) and immediately tap "Backup τώρα" twice.
        vm.onToggleAutoBackup(true)
        vm.onRunAutoBackupNow()
        vm.onRunAutoBackupNow()
        advanceUntilIdle()

        assertEquals(1, saf.writeCalls)
        assertEquals(now, settings.getSettings().lastBackupEpochMs)
        assertTrue(scheduler.syncedSettings.isNotEmpty())

        val lastSynced = scheduler.syncedSettings.last()
        assertEquals(now, lastSynced.lastBackupEpochMs)
        val spec = computePeriodicAutoBackupSpec(lastSynced, now)
        assertNotNull(spec)
        assertEquals(7L * MILLIS_PER_DAY, spec!!.initialDelayMs)
    }

    // -------------------------------------------------------------------------
    // 4. SAF renameTo fallback cleanup when provider mutates id and loses name
    // -------------------------------------------------------------------------

    @Test
    fun `SafAtomicZipWriter deletes renamed doc with mutated id and blank name leaving exactly one ZIP`() {
        val dir = MutatingRenameSafDirectoryOps()
        val payload = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 1, 2, 3, 4)

        val result = SafAtomicZipWriter.writeAndRotate(
            dir = dir,
            requestedFileName = "meraproti_autobackup_2026-12-20_120000_001.zip",
            zipBytes = payload,
            maxKeep = 5,
            nowEpochMs = 1_000L,
        )

        assertEquals("meraproti_autobackup_2026-12-20_120000_001.zip", result.fileName)
        assertNull(result.rotationWarning)
        val files = dir.listFiles()
        assertEquals(1, files.size)
        assertEquals("meraproti_autobackup_2026-12-20_120000_001.zip", files.single().name)
        assertTrue(files.none { it.name.endsWith(".tmp") })
    }

    // -------------------------------------------------------------------------
    // Fakes
    // -------------------------------------------------------------------------

    private fun sampleDay(): DayRecord = DayRecord(
        date = LocalDate.of(2026, 12, 20),
        urineCount = 4,
        stoolCount = 2,
        weightGrams = 3675f,
        isActualWeightMeasurement = true,
        feedingSlots = listOf(
            FeedingSlot(
                id = 1L,
                dayDate = LocalDate.of(2026, 12, 20),
                timeMinutesOfDay = 8 * 60,
                feedingType = FeedingType.BREAST,
                amountMl = null,
                note = "",
            ),
        ),
    )

    private class DedupSettingsStore(
        initial: BackupSettings,
        private val onGetSettings: suspend () -> Unit = {},
    ) : BackupSettingsStore {
        private val state = MutableStateFlow(initial)
        override fun observeSettings(): Flow<BackupSettings> = state.asStateFlow()
        override suspend fun getSettings(): BackupSettings {
            onGetSettings()
            return state.value
        }

        override suspend fun recordDataChanged(epochMs: Long) {
            state.update { it.copy(lastDataChangeEpochMs = maxOf(it.lastDataChangeEpochMs, epochMs)) }
        }

        override suspend fun recordBackupSuccess(epochMs: Long, clearAutoBackupError: Boolean) {
            state.update {
                it.copy(
                    lastBackupEpochMs = maxOf(it.lastBackupEpochMs, epochMs),
                    reminderSnoozedUntilEpochMs = 0L,
                    lastAutoBackupError = if (clearAutoBackupError) null else it.lastAutoBackupError,
                )
            }
        }

        override suspend fun setReminderEnabled(enabled: Boolean, nowEpochMs: Long) {
            state.update { it.copy(reminderEnabled = enabled, lastDataChangeEpochMs = maxOf(it.lastDataChangeEpochMs, nowEpochMs)) }
        }

        override suspend fun setReminderIntervalDays(days: Int, nowEpochMs: Long) {
            state.update { it.copy(reminderIntervalDays = BackupReminderPolicy.normalizeIntervalDays(days), lastDataChangeEpochMs = maxOf(it.lastDataChangeEpochMs, nowEpochMs)) }
        }

        override suspend fun snoozeReminderUntil(untilEpochMs: Long) {
            state.update { it.copy(reminderSnoozedUntilEpochMs = untilEpochMs) }
        }

        override suspend fun setAutoBackupEnabled(enabled: Boolean, nowEpochMs: Long) {
            state.update { it.copy(autoBackupEnabled = enabled, lastDataChangeEpochMs = maxOf(it.lastDataChangeEpochMs, nowEpochMs)) }
        }

        override suspend fun setAutoBackupIntervalDays(days: Int, nowEpochMs: Long) {
            state.update { it.copy(autoBackupIntervalDays = BackupReminderPolicy.normalizeIntervalDays(days), lastDataChangeEpochMs = maxOf(it.lastDataChangeEpochMs, nowEpochMs)) }
        }

        override suspend fun setAutoBackupFolder(treeUri: String?, displayName: String?) {
            state.update { it.copy(autoBackupTreeUri = treeUri, autoBackupFolderDisplayName = displayName) }
        }

        override suspend fun setLastAutoBackupError(errorMessage: String?) {
            state.update { it.copy(lastAutoBackupError = errorMessage) }
        }

        override suspend fun applyRestoredSettings(snapshot: BackupAppSettingsSnapshot, nowEpochMs: Long) {
            state.update {
                it.copy(
                    reminderEnabled = snapshot.reminderEnabled,
                    reminderIntervalDays = BackupReminderPolicy.normalizeIntervalDays(snapshot.reminderIntervalDays),
                    autoBackupIntervalDays = BackupReminderPolicy.normalizeIntervalDays(snapshot.autoBackupIntervalDays),
                    autoBackupEnabled = !it.autoBackupTreeUri.isNullOrBlank() && snapshot.autoBackupEnabled,
                    lastDataChangeEpochMs = maxOf(it.lastDataChangeEpochMs, nowEpochMs),
                )
            }
        }

        override suspend fun restoreExactSettings(snapshot: BackupSettings) {
            state.value = snapshot
        }

        override suspend fun onAllDataReset() {
            state.value = BackupSettings()
        }
    }

    private class DedupSafGateway(
        private val onWrite: suspend () -> Unit = {},
    ) : SafBackupGateway {
        var writeCalls = 0
        val writtenFileNames = mutableListOf<String>()

        override fun takePersistableTreePermission(treeUri: Uri): Result<String> = Result.success("Backups")
        override fun releasePersistableTreePermission(treeUriString: String?) {}
        override fun hasPersistedReadWritePermission(treeUri: Uri): Boolean = true

        override suspend fun writeZipWithRotation(
            treeUriString: String,
            fileName: String,
            zipBytes: ByteArray,
            maxKeep: Int,
        ): Result<SafBackupWriteResult> {
            writeCalls++
            onWrite()
            writtenFileNames.add(fileName)
            return Result.success(SafBackupWriteResult(fileName = fileName))
        }

        override suspend fun deleteAutoBackupFiles(treeUriString: String): Result<Int> = Result.success(0)
    }

    private class RecordingBackupScheduler : BackupScheduler {
        val syncedSettings = mutableListOf<BackupSettings>()
        val ensuredSettings = mutableListOf<BackupSettings>()
        var cancelCalls = 0

        override fun syncSchedule(settings: BackupSettings) {
            syncedSettings.add(settings)
        }

        override fun ensureScheduled(settings: BackupSettings) {
            ensuredSettings.add(settings)
        }

        override fun cancelScheduledAutoBackup() {
            cancelCalls++
        }
    }

    private class DedupPhotoStore : BabyPhotoStore {
        override suspend fun importPhoto(sourceUriString: String): Result<String> = Result.success("/tmp/photo.jpg")
        override suspend fun deletePhoto(photoPath: String) {}
        override suspend fun cleanupUnusedPhotos(activePhotoPath: String?) {}
        override suspend fun deleteAllPhotos() {}
    }

    private class DedupExportGateway : ArchiveBackupGateway {
        override suspend fun writeExportFile(
            bytes: ByteArray,
            format: SpreadsheetFileFormat,
            date: LocalDate,
        ): Result<ExportedArchiveFile> = Result.failure(UnsupportedOperationException())
        override suspend fun writeBackupZipFile(bytes: ByteArray, fileName: String): Result<ExportedArchiveFile> =
            Result.failure(UnsupportedOperationException())
        override suspend fun writeZipToUri(uri: Uri, bytes: ByteArray): Result<String> =
            Result.failure(UnsupportedOperationException())
        override suspend fun readImportBytes(uri: Uri): Result<Pair<String, ByteArray>> =
            Result.failure(UnsupportedOperationException())
    }

    private class DedupExportCleaner : ExportFileCleaner {
        override suspend fun clearExportFiles() {}
    }

    private class MutatingRenameSafDirectoryOps : SafDirectoryOps {
        private data class Doc(val id: String, var name: String, var bytes: ByteArray, var modified: Long)
        private val docs = linkedMapOf<String, Doc>()
        private var seq = 1

        override fun listFiles(): List<SafDocEntry> =
            docs.values.map { SafDocEntry(it.id, it.name, it.modified) }

        override fun createFile(mimeType: String, name: String): SafDocEntry {
            val id = "doc-${seq++}"
            docs[id] = Doc(id, name, ByteArray(0), seq * 100L)
            return SafDocEntry(id, name, seq * 100L)
        }

        override fun writeBytes(id: String, bytes: ByteArray) {
            docs.getValue(id).bytes = bytes.copyOf()
        }

        override fun readBytes(id: String): ByteArray? =
            docs[id]?.bytes?.copyOf()

        override fun renameTo(id: String, newName: String): SafDocEntry? {
            val old = docs.remove(id) ?: return null
            val mutatedId = "$id-renamed"
            docs[mutatedId] = Doc(mutatedId, newName, old.bytes, old.modified)
            // Simulate a SAF provider that returns a mutated URI/id but fails to report the new name.
            return SafDocEntry(mutatedId, "", old.modified)
        }

        override fun delete(id: String): Boolean = docs.remove(id) != null
    }
}
