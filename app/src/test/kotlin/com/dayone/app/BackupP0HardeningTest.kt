package com.dayone.app

import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.work.ListenableWorker
import com.dayone.app.data.backup.AutoBackupExecutor
import com.dayone.app.data.backup.DataStoreBackupSettingsStore
import com.dayone.app.data.backup.SafAtomicZipWriter
import com.dayone.app.data.backup.SafDirectoryOps
import com.dayone.app.data.backup.SafDocEntry
import com.dayone.app.data.backup.resolveAutoBackupWorkResult
import com.dayone.app.data.local.ExportedArchiveFile
import com.dayone.app.domain.backup.AutoBackupRunResult
import com.dayone.app.domain.backup.BackupAppSettingsSnapshot
import com.dayone.app.domain.backup.BackupMetadataPayload
import com.dayone.app.domain.backup.BackupProfileSnapshot
import com.dayone.app.domain.backup.BackupReminderPolicy
import com.dayone.app.domain.backup.BackupScheduler
import com.dayone.app.domain.backup.BackupSettings
import com.dayone.app.domain.backup.BackupSettingsStore
import com.dayone.app.domain.backup.BackupZipCodec
import com.dayone.app.domain.backup.BackupZipParseResult
import com.dayone.app.domain.backup.BackupZipTooLargeException
import com.dayone.app.domain.backup.ENTRY_BABY_PHOTO_JPG
import com.dayone.app.domain.backup.ENTRY_HISTORY_XLSX
import com.dayone.app.domain.backup.ENTRY_PROFILE_SETTINGS_JSON
import com.dayone.app.domain.backup.ParsedBackupZip
import com.dayone.app.domain.backup.SafBackupGateway
import com.dayone.app.domain.backup.SafBackupWriteException
import com.dayone.app.domain.backup.SafBackupWriteResult
import com.dayone.app.domain.backup.ArchiveBackupGateway
import com.dayone.app.domain.backup.resolveRecordedBackupEpochMs
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.spreadsheet.SpreadsheetExportFormatter
import com.dayone.app.domain.spreadsheet.ImportStrategy
import com.dayone.app.domain.spreadsheet.SpreadsheetFileFormat
import com.dayone.app.domain.spreadsheet.SpreadsheetParseResult
import com.dayone.app.domain.storage.BabyPhotoStore
import com.dayone.app.domain.storage.ExportFileCleaner
import com.dayone.app.domain.usecase.BackupZipUseCase
import com.dayone.app.domain.usecase.ResetAllDataUseCase
import com.dayone.app.domain.usecase.SpreadsheetHistoryUseCase
import com.dayone.app.ui.share.ClipboardOps
import com.dayone.app.ui.share.DelayedTaskScheduler
import com.dayone.app.ui.share.SummaryClipboardController
import com.dayone.app.ui.datamanagement.DataManagementViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@OptIn(ExperimentalCoroutinesApi::class)
class BackupP0HardeningTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private val sheetsCodec = SpreadsheetExportFormatter()
    private val zipCodec = BackupZipCodec()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun sampleDay(date: LocalDate = LocalDate.of(2026, 12, 16), note: String = "α"): DayRecord =
        DayRecord(
            date = date,
            urineCount = 5,
            stoolCount = 2,
            weightGrams = 3400f,
            isActualWeightMeasurement = true,
            feedingSlots = listOf(
                FeedingSlot(
                    id = 1L,
                    dayDate = date,
                    timeMinutesOfDay = 8 * 60,
                    feedingType = FeedingType.MIXED,
                    amountMl = 40,
                    note = note,
                ),
            ),
        )

    private fun buildRawZip(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out, StandardCharsets.UTF_8).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    // -------------------------------------------------------------------------
    // 1. Staged, non-destructive restore & rollback
    // -------------------------------------------------------------------------

    @Test
    fun `restore preserves existing local photo when backup has hasPhoto false`() = runTest {
        val repo = FakeDayOneRepository()
        val existingPhotoPath = "/data/files/baby_photos/existing.jpg"
        repo.saveBabyProfile(
            BabyProfile(
                name = "Παλιό",
                gender = BabyGender.GIRL,
                isOnboardingCompleted = true,
                photoPath = existingPhotoPath,
            ),
        )
        val photoStore = TestPhotoStore().apply {
            files[existingPhotoPath] = byteArrayOf(1, 2, 3, 4)
        }
        val settingsStore = TestBackupSettingsStore()
        val useCase = BackupZipUseCase(repo, sheetsCodec, photoStore, settingsStore, zipCodec)

        val backupBytes = zipCodec.encode(
            historyXlsxBytes = sheetsCodec.exportToXlsx(listOf(sampleDay())),
            metadata = BackupMetadataPayload(
                exportedAtEpochMs = 100L,
                profile = BackupProfileSnapshot(name = "Μαρία", gender = BabyGender.GIRL, hasPhoto = false),
                settings = BackupAppSettingsSnapshot(reminderEnabled = true, reminderIntervalDays = 14),
            ),
            babyPhotoBytes = null,
        )
        val parsed = (useCase.parseBackupZip(backupBytes) as BackupZipParseResult.Success).data
        val photoChanged = useCase.restoreFromBackupZip(parsed, ImportStrategy.REPLACE_ALL, restoreProfileAndSettings = true)

        assertFalse(photoChanged)
        assertEquals("Μαρία", repo.getBabyProfile()?.name)
        assertEquals(existingPhotoPath, repo.getBabyProfile()?.photoPath)
        assertTrue(photoStore.files.containsKey(existingPhotoPath))
    }

    @Test
    fun `decode rejects empty baby_photo, missing photo when hasPhoto true, and inconsistent metadata`() {
        val xlsx = sheetsCodec.exportToXlsx(listOf(sampleDay()))
        val metaWithPhoto = com.dayone.app.domain.backup.BackupJsonCodec.encode(
            BackupMetadataPayload(
                exportedAtEpochMs = 100L,
                profile = BackupProfileSnapshot(name = "Μαρία", hasPhoto = true),
                settings = BackupAppSettingsSnapshot(),
            ),
        ).toByteArray(StandardCharsets.UTF_8)
        val metaWithoutPhoto = com.dayone.app.domain.backup.BackupJsonCodec.encode(
            BackupMetadataPayload(
                exportedAtEpochMs = 100L,
                profile = BackupProfileSnapshot(name = "Μαρία", hasPhoto = false),
                settings = BackupAppSettingsSnapshot(),
            ),
        ).toByteArray(StandardCharsets.UTF_8)

        val emptyPhotoZip = buildRawZip(
            mapOf(
                ENTRY_HISTORY_XLSX to xlsx,
                ENTRY_PROFILE_SETTINGS_JSON to metaWithPhoto,
                ENTRY_BABY_PHOTO_JPG to byteArrayOf(),
            ),
        )
        assertTrue(zipCodec.decode(emptyPhotoZip, sheetsCodec) is BackupZipParseResult.Error)

        val missingPhotoZip = buildRawZip(
            mapOf(
                ENTRY_HISTORY_XLSX to xlsx,
                ENTRY_PROFILE_SETTINGS_JSON to metaWithPhoto,
            ),
        )
        assertTrue(zipCodec.decode(missingPhotoZip, sheetsCodec) is BackupZipParseResult.Error)

        val inconsistentZip = buildRawZip(
            mapOf(
                ENTRY_HISTORY_XLSX to xlsx,
                ENTRY_PROFILE_SETTINGS_JSON to metaWithoutPhoto,
                ENTRY_BABY_PHOTO_JPG to byteArrayOf(1, 2, 3),
            ),
        )
        assertTrue(zipCodec.decode(inconsistentZip, sheetsCodec) is BackupZipParseResult.Error)
    }

    @Test
    fun `restore fails explicitly when photo decode fails without touching DB, photo, or settings`() = runTest {
        val originalDay = sampleDay(LocalDate.of(2026, 12, 1), note = "original")
        val repo = FakeDayOneRepository()
        repo.importDayRecords(listOf(originalDay), ImportStrategy.REPLACE_ALL)
        val existingPhotoPath = "/data/files/baby_photos/existing.jpg"
        repo.saveBabyProfile(BabyProfile(name = "Αρχικό", photoPath = existingPhotoPath, isOnboardingCompleted = true))

        val photoStore = TestPhotoStore().apply {
            files[existingPhotoPath] = byteArrayOf(9, 9, 9)
            importFailure = IllegalArgumentException("corrupt image")
        }
        val settingsStore = TestBackupSettingsStore(BackupSettings(reminderEnabled = false, reminderIntervalDays = 7))
        val useCase = BackupZipUseCase(repo, sheetsCodec, photoStore, settingsStore, zipCodec)

        val parsed = ParsedBackupZip(
            sheetsImport = (sheetsCodec.parse(sheetsCodec.exportToXlsx(listOf(sampleDay()))) as SpreadsheetParseResult.Success).data,
            metadata = BackupMetadataPayload(
                exportedAtEpochMs = 100L,
                profile = BackupProfileSnapshot(name = "Νέο", hasPhoto = true),
                settings = BackupAppSettingsSnapshot(reminderEnabled = true, reminderIntervalDays = 30),
            ),
            babyPhotoBytes = byteArrayOf(0x00, 0x01, 0x02),
        )

        val failed = runCatching {
            useCase.restoreFromBackupZip(parsed, ImportStrategy.REPLACE_ALL, restoreProfileAndSettings = true)
        }
        assertTrue(failed.isFailure)
        assertEquals(listOf(originalDay.date), repo.getAllDayRecords().map { it.date })
        assertEquals("Αρχικό", repo.getBabyProfile()?.name)
        assertEquals(existingPhotoPath, repo.getBabyProfile()?.photoPath)
        assertTrue(photoStore.files.containsKey(existingPhotoPath))
        assertFalse(settingsStore.getSettings().reminderEnabled)
    }

    @Test
    fun `restore deletes staged photo when DB commit fails and rolls back DB when DataStore fails`() = runTest {
        val originalDay = sampleDay(LocalDate.of(2026, 12, 1), note = "original")
        val existingPhotoPath = "/data/files/baby_photos/existing.jpg"
        val incomingParsed = ParsedBackupZip(
            sheetsImport = (sheetsCodec.parse(sheetsCodec.exportToXlsx(listOf(sampleDay(LocalDate.of(2026, 12, 20))))) as SpreadsheetParseResult.Success).data,
            metadata = BackupMetadataPayload(
                exportedAtEpochMs = 200L,
                profile = BackupProfileSnapshot(name = "Νέο", hasPhoto = true),
                settings = BackupAppSettingsSnapshot(reminderEnabled = true, reminderIntervalDays = 14),
            ),
            babyPhotoBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 10, 20, 30, 40),
        )

        // Case A: DB commit fails -> staged photo deleted, previous photo preserved
        val failingDbRepo = object : FakeDayOneRepository() {
            override suspend fun restoreBackupSnapshot(
                records: List<DayRecord>,
                strategy: ImportStrategy,
                profile: BabyProfile?,
                clearProfile: Boolean,
            ) {
                error("DB write failure")
            }
        }
        failingDbRepo.importDayRecords(listOf(originalDay), ImportStrategy.REPLACE_ALL)
        failingDbRepo.saveBabyProfile(BabyProfile(name = "Αρχικό", photoPath = existingPhotoPath, isOnboardingCompleted = true))
        val photoStoreA = TestPhotoStore().apply { files[existingPhotoPath] = byteArrayOf(7, 7) }
        val settingsA = TestBackupSettingsStore()
        val useCaseA = BackupZipUseCase(failingDbRepo, sheetsCodec, photoStoreA, settingsA, zipCodec)

        val resultA = runCatching {
            useCaseA.restoreFromBackupZip(incomingParsed, ImportStrategy.REPLACE_ALL, restoreProfileAndSettings = true)
        }
        assertTrue(resultA.isFailure)
        assertEquals(setOf(existingPhotoPath), photoStoreA.files.keys)
        assertEquals("Αρχικό", failingDbRepo.getBabyProfile()?.name)

        // Case B: DataStore fails -> DB rolled back to exact snapshot, staged photo deleted, previous photo preserved
        val repoB = FakeDayOneRepository()
        repoB.importDayRecords(listOf(originalDay), ImportStrategy.REPLACE_ALL)
        repoB.saveBabyProfile(BabyProfile(name = "Αρχικό", photoPath = existingPhotoPath, isOnboardingCompleted = true))
        val photoStoreB = TestPhotoStore().apply { files[existingPhotoPath] = byteArrayOf(8, 8) }
        val settingsB = TestBackupSettingsStore().apply {
            applySettingsFailure = IOException("DataStore disk full")
        }
        val useCaseB = BackupZipUseCase(repoB, sheetsCodec, photoStoreB, settingsB, zipCodec)

        val resultB = runCatching {
            useCaseB.restoreFromBackupZip(incomingParsed, ImportStrategy.REPLACE_ALL, restoreProfileAndSettings = true)
        }
        assertTrue(resultB.isFailure)
        assertEquals(listOf(originalDay.date), repoB.getAllDayRecords().map { it.date })
        assertEquals("Αρχικό", repoB.getBabyProfile()?.name)
        assertEquals(existingPhotoPath, repoB.getBabyProfile()?.photoPath)
        assertEquals(setOf(existingPhotoPath), photoStoreB.files.keys)
    }

    // -------------------------------------------------------------------------
    // 2. Confirmed-only backup timestamp, cancel & Mutex serialization
    // -------------------------------------------------------------------------

    @Test
    fun `lastBackupEpochMs updates only after confirmed full ZIP save, not XLSX CSV share or cancel`() = runTest(testDispatcher) {
        val repo = FakeDayOneRepository()
        repo.importDayRecords(listOf(sampleDay()), ImportStrategy.REPLACE_ALL)
        val settings = TestBackupSettingsStore(BackupSettings(lastBackupEpochMs = 0L, reminderEnabled = true))
        val exportGateway = FakeArchiveBackupGateway()
        val safGateway = FakeSafBackupGateway()
        val scheduler = FakeBackupScheduler()
        val zipUseCase = BackupZipUseCase(repo, sheetsCodec, TestPhotoStore(), settings, zipCodec)
        val executor = AutoBackupExecutor(settings, zipUseCase, safGateway)

        var now = 1_000_000L
        val vm = DataManagementViewModel(
            spreadsheetHistoryUseCase = SpreadsheetHistoryUseCase(repo, sheetsCodec),
            archiveBackupManager = exportGateway,
            resetAllDataUseCase = ResetAllDataUseCase(repo, TestPhotoStore(), FakeExportCleaner()),
            backupSettingsStore = settings,
            backupZipUseCase = zipUseCase,
            safBackupStorage = safGateway,
            autoBackupExecutor = executor,
            backupScheduler = scheduler,
            nowEpochMsProvider = { now },
        )

        // XLSX & CSV export must NOT advance lastBackupEpochMs
        var xlsxReady = false
        vm.exportSheets(SpreadsheetFileFormat.XLSX) {
            Result.success("export.xlsx" to { xlsxReady = true })
        }
        advanceUntilIdle()
        assertTrue(xlsxReady)
        var csvReady = false
        vm.exportSheets(SpreadsheetFileFormat.CSV) {
            Result.success("export.csv" to { csvReady = true })
        }
        advanceUntilIdle()
        assertTrue(csvReady)
        assertEquals(0L, settings.getSettings().lastBackupEpochMs)

        // Share-sheet ZIP must NOT advance lastBackupEpochMs
        var shareZipReady = false
        vm.exportFullBackupZipForShare { _, fileName ->
            Result.success(fileName to { shareZipReady = true })
        }
        advanceUntilIdle()
        assertTrue(shareZipReady)
        assertEquals(0L, settings.getSettings().lastBackupEpochMs)

        // Cancelled save dialog must NOT advance lastBackupEpochMs
        vm.onFullBackupZipSaveCancelled()
        advanceUntilIdle()
        assertEquals(0L, settings.getSettings().lastBackupEpochMs)

        // Failed direct ZIP write must NOT advance lastBackupEpochMs
        vm.saveFullBackupZip { Result.failure(IOException("disk full")) }
        advanceUntilIdle()
        assertEquals(0L, settings.getSettings().lastBackupEpochMs)
        assertNotNull(vm.uiState.value.errorMessage)

        // Confirmed verified direct ZIP save MUST advance lastBackupEpochMs
        now = 2_000_000L
        vm.saveFullBackupZip { Result.success("meraproti_backup.zip") }
        advanceUntilIdle()
        assertEquals(2_000_000L, settings.getSettings().lastBackupEpochMs)
    }

    @Test
    fun `manual full backup and AutoBackupExecutor serialize cleanly via shared Mutex`() = runTest(testDispatcher) {
        val repo = FakeDayOneRepository()
        repo.importDayRecords(listOf(sampleDay()), ImportStrategy.REPLACE_ALL)
        val settings = TestBackupSettingsStore(
            BackupSettings(
                lastBackupEpochMs = 0L,
                lastDataChangeEpochMs = 1_000L,
                autoBackupEnabled = true,
                autoBackupTreeUri = "content://tree/backups",
            ),
        )
        val sharedMutex = Mutex()
        val writeEntered = CompletableDeferred<Unit>()
        val releaseWrite = CompletableDeferred<Unit>()
        val exportGateway = FakeArchiveBackupGateway(
            onWriteZip = {
                writeEntered.complete(Unit)
                releaseWrite.await()
            },
        )
        val safGateway = FakeSafBackupGateway()
        val zipUseCase = BackupZipUseCase(repo, sheetsCodec, TestPhotoStore(), settings, zipCodec)
        val executor = AutoBackupExecutor(settings, zipUseCase, safGateway, sharedMutex) { 5_000L }

        val vm = DataManagementViewModel(
            spreadsheetHistoryUseCase = SpreadsheetHistoryUseCase(repo, sheetsCodec),
            archiveBackupManager = exportGateway,
            resetAllDataUseCase = ResetAllDataUseCase(repo, TestPhotoStore(), FakeExportCleaner()),
            backupSettingsStore = settings,
            backupZipUseCase = zipUseCase,
            safBackupStorage = safGateway,
            autoBackupExecutor = executor,
            backupScheduler = FakeBackupScheduler(),
            backupMutex = sharedMutex,
            nowEpochMsProvider = { 5_000L },
        )

        vm.saveFullBackupZip {
            writeEntered.complete(Unit)
            releaseWrite.await()
            Result.success("meraproti_backup.zip")
        }
        testScheduler.runCurrent()
        writeEntered.await()

        val workerDeferred = async { executor.runBackup(force = false) }
        testScheduler.runCurrent()
        // Worker must still be blocked waiting on the shared Mutex while manual backup is writing.
        assertFalse(workerDeferred.isCompleted)
        assertEquals(0, safGateway.writeCalls)

        releaseWrite.complete(Unit)
        advanceUntilIdle()
        val workerResult = workerDeferred.await()

        // After manual backup committed lastBackupEpochMs = 5_000L, worker sees no pending changes and skips.
        assertTrue(workerResult is AutoBackupRunResult.Skipped)
        assertEquals(0, safGateway.writeCalls)
        assertEquals(5_000L, settings.getSettings().lastBackupEpochMs)
    }

    // -------------------------------------------------------------------------
    // 3. Atomic SAF writer, rotation & WorkManager retry
    // -------------------------------------------------------------------------

    @Test
    fun `SafAtomicZipWriter writes temp, verifies read-back, renames, avoids collisions, and rotates safely`() {
        val dir = InMemorySafDirectoryOps().apply {
            addExisting("manual", "meraproti_backup_2026-12-01_090000.zip", byteArrayOf(1), 10L)
            addExisting("foreign", "other.zip", byteArrayOf(2), 5L)
            addExisting("a1", "meraproti_autobackup_2026-12-01_090000_001.zip", byteArrayOf(3), 100L)
            addExisting("a2", "meraproti_autobackup_2026-12-02_090000_002.zip", byteArrayOf(4), 200L)
            addExisting("a3", "meraproti_autobackup_2026-12-03_090000_003.zip", byteArrayOf(5), 300L)
            addExisting("a4", "meraproti_autobackup_2026-12-04_090000_004.zip", byteArrayOf(6), 400L)
            addExisting("a5", "meraproti_autobackup_2026-12-05_090000_005.zip", byteArrayOf(7), 500L)
        }

        val payload = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 42, 43)
        // Same name as a5 -> must resolve collision to _2.zip and rotate out a1 only.
        val writeResult = SafAtomicZipWriter.writeAndRotate(
            dir = dir,
            requestedFileName = "meraproti_autobackup_2026-12-05_090000_005.zip",
            zipBytes = payload,
            maxKeep = 5,
            nowEpochMs = 1_000L,
        )
        assertEquals("meraproti_autobackup_2026-12-05_090000_005_2.zip", writeResult.fileName)
        assertNull(writeResult.rotationWarning)
        val remainingNames = dir.listFiles().map { it.name }.toSet()
        assertTrue("meraproti_backup_2026-12-01_090000.zip" in remainingNames)
        assertTrue("other.zip" in remainingNames)
        assertFalse("meraproti_autobackup_2026-12-01_090000_001.zip" in remainingNames)
        assertTrue(writeResult.fileName in remainingNames)
        assertTrue(remainingNames.none { it.endsWith(".tmp") })
    }

    @Test
    fun `SafAtomicZipWriter deletes temp and raises retryable error on read-back mismatch`() {
        val dir = InMemorySafDirectoryOps(corruptReadBack = true)
        val err = runCatching {
            SafAtomicZipWriter.writeAndRotate(
                dir = dir,
                requestedFileName = "meraproti_autobackup_2026-12-19_120000_001.zip",
                zipBytes = byteArrayOf(1, 2, 3, 4),
            )
        }.exceptionOrNull()

        assertTrue(err is SafBackupWriteException)
        assertTrue((err as SafBackupWriteException).isRetryable)
        assertTrue(dir.listFiles().isEmpty())
    }

    @Test
    fun `AutoBackupWorker retries transient errors up to limit and fails immediately on revoked permission`() {
        val transient = AutoBackupRunResult.Error("I/O error", isRetryable = true, isPermissionRevoked = false)
        assertEquals(ListenableWorker.Result.retry(), resolveAutoBackupWorkResult(transient, runAttemptCount = 0))
        assertEquals(ListenableWorker.Result.retry(), resolveAutoBackupWorkResult(transient, runAttemptCount = 2))
        assertEquals(ListenableWorker.Result.failure(), resolveAutoBackupWorkResult(transient, runAttemptCount = 3))

        val revoked = AutoBackupRunResult.Error("revoked", isRetryable = false, isPermissionRevoked = true)
        assertEquals(ListenableWorker.Result.failure(), resolveAutoBackupWorkResult(revoked, runAttemptCount = 0))

        assertEquals(ListenableWorker.Result.success(), resolveAutoBackupWorkResult(AutoBackupRunResult.Success("ok.zip"), 0))
        assertEquals(ListenableWorker.Result.success(), resolveAutoBackupWorkResult(AutoBackupRunResult.Skipped("none"), 0))
    }

    // -------------------------------------------------------------------------
    // 4. Honest reset & DataStore corruption recovery
    // -------------------------------------------------------------------------

    @Test
    fun `resetAllData keeps external backups by default, deletes when opted in, and prevents immediate reminder`() = runTest(testDispatcher) {
        suspend fun runResetScenario(deleteExternal: Boolean): Pair<FakeSafBackupGateway, TestBackupSettingsStore> {
            val repo = FakeDayOneRepository()
            repo.importDayRecords(listOf(sampleDay()), ImportStrategy.REPLACE_ALL)
            val settings = TestBackupSettingsStore(
                BackupSettings(
                    lastBackupEpochMs = 1_000L,
                    reminderEnabled = true,
                    autoBackupEnabled = true,
                    autoBackupTreeUri = "content://tree/backups",
                    autoBackupFolderDisplayName = "Backups",
                ),
            )
            val safGateway = FakeSafBackupGateway()
            val scheduler = FakeBackupScheduler()
            val zipUseCase = BackupZipUseCase(repo, sheetsCodec, TestPhotoStore(), settings, zipCodec)
            val vm = DataManagementViewModel(
                spreadsheetHistoryUseCase = SpreadsheetHistoryUseCase(repo, sheetsCodec),
                archiveBackupManager = FakeArchiveBackupGateway(),
                resetAllDataUseCase = ResetAllDataUseCase(repo, TestPhotoStore(), FakeExportCleaner()),
                backupSettingsStore = settings,
                backupZipUseCase = zipUseCase,
                safBackupStorage = safGateway,
                autoBackupExecutor = AutoBackupExecutor(settings, zipUseCase, safGateway),
                backupScheduler = scheduler,
            )

            var completed = false
            vm.onResetAllData(deleteExternalAutoBackups = deleteExternal) { completed = true }
            advanceUntilIdle()
            assertTrue(completed)
            assertTrue(scheduler.cancelCalls >= 1)
            assertEquals(listOf("content://tree/backups"), safGateway.releasedUris)
            assertNull(settings.getSettings().autoBackupTreeUri)
            assertFalse(settings.getSettings().reminderEnabled)
            assertFalse(settings.getSettings().autoBackupEnabled)
            assertFalse(BackupReminderPolicy.isReminderDue(settings.getSettings(), nowEpochMs = 999_999_999L))
            return safGateway to settings
        }

        val (defaultSaf, _) = runResetScenario(deleteExternal = false)
        assertTrue(defaultSaf.deletedTreeUris.isEmpty())

        val (deleteSaf, _) = runResetScenario(deleteExternal = true)
        assertEquals(listOf("content://tree/backups"), deleteSaf.deletedTreeUris)
    }

    @Test
    fun `DataStoreBackupSettingsStore flags corrupted preferences visibly instead of silently disabling`() = runTest {
        val backingFile = File(tempFolder.newFolder("ds"), "backup_settings.preferences_pb")
        backingFile.writeBytes(byteArrayOf(0xFF.toByte(), 0x00, 0xFE.toByte(), 0x11, 0x22))

        val scope = TestScope(testDispatcher)
        val dataStore = PreferenceDataStoreFactory.create(
            corruptionHandler = DataStoreBackupSettingsStore.createCorruptionHandler(),
            scope = scope,
            produceFile = { backingFile },
        )
        val store = DataStoreBackupSettingsStore(dataStore)
        val recovered = store.getSettings()
        assertTrue(recovered.settingsCorrupted)
        assertEquals(DataStoreBackupSettingsStore.CORRUPTION_WARNING_MESSAGE, recovered.lastAutoBackupError)

        store.setLastAutoBackupError(null)
        val cleared = store.getSettings()
        assertFalse(cleared.settingsCorrupted)
        assertNull(cleared.lastAutoBackupError)
    }

    // -------------------------------------------------------------------------
    // 5. Batch A P0 hardening tests
    // -------------------------------------------------------------------------

    @Test
    fun `restore preserves staged photo when both DataStore settings and DB rollback fail`() = runTest {
        val originalDay = sampleDay(LocalDate.of(2026, 12, 1), note = "original")
        val existingPhotoPath = "/data/files/baby_photos/existing.jpg"
        val incomingParsed = ParsedBackupZip(
            sheetsImport = (sheetsCodec.parse(sheetsCodec.exportToXlsx(listOf(sampleDay(LocalDate.of(2026, 12, 20))))) as SpreadsheetParseResult.Success).data,
            metadata = BackupMetadataPayload(
                exportedAtEpochMs = 200L,
                profile = BackupProfileSnapshot(name = "Νέο", hasPhoto = true),
                settings = BackupAppSettingsSnapshot(reminderEnabled = true, reminderIntervalDays = 14),
            ),
            babyPhotoBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 10, 20, 30, 40),
        )

        val repo = object : FakeDayOneRepository() {
            override suspend fun restoreExactSnapshot(records: List<DayRecord>, profile: BabyProfile?) {
                throw IOException("Rollback DB failure")
            }
        }
        repo.importDayRecords(listOf(originalDay), ImportStrategy.REPLACE_ALL)
        repo.saveBabyProfile(BabyProfile(name = "Αρχικό", photoPath = existingPhotoPath, isOnboardingCompleted = true))
        val photoStore = TestPhotoStore().apply { files[existingPhotoPath] = byteArrayOf(7, 7) }
        val settings = TestBackupSettingsStore().apply {
            applySettingsFailure = IOException("DataStore write failed")
        }
        val useCase = BackupZipUseCase(repo, sheetsCodec, photoStore, settings, zipCodec)

        val err = runCatching {
            useCase.restoreFromBackupZip(incomingParsed, ImportStrategy.REPLACE_ALL, restoreProfileAndSettings = true)
        }.exceptionOrNull()

        assertNotNull(err)
        assertTrue(err is IllegalStateException)
        assertTrue(err!!.suppressed.any { it is IOException && it.message == "Rollback DB failure" })

        val activePhotoAfterFailedRollback = repo.getBabyProfile()?.photoPath
        assertNotNull(activePhotoAfterFailedRollback)
        assertTrue(activePhotoAfterFailedRollback != existingPhotoPath)
        assertTrue(
            "Staged photo referenced by Room profile MUST NOT be deleted when rollback fails",
            photoStore.files.containsKey(activePhotoAfterFailedRollback),
        )
        assertTrue(photoStore.files.containsKey(existingPhotoPath))
    }

    @Test
    fun `confirmImport rolls back cleanly on settings failure and refreshes UI counts`() = runTest(testDispatcher) {
        val originalDay = sampleDay(LocalDate.of(2026, 12, 1), note = "original")
        val existingPhotoPath = "/data/files/baby_photos/existing.jpg"
        val repo = FakeDayOneRepository()
        repo.importDayRecords(listOf(originalDay), ImportStrategy.REPLACE_ALL)
        repo.saveBabyProfile(BabyProfile(name = "Αρχικό", photoPath = existingPhotoPath, isOnboardingCompleted = true))
        val photoStore = TestPhotoStore().apply { files[existingPhotoPath] = byteArrayOf(1, 2, 3) }
        val settings = TestBackupSettingsStore().apply {
            applySettingsFailure = IOException("Settings store down")
        }
        val zipUseCase = BackupZipUseCase(repo, sheetsCodec, photoStore, settings, zipCodec)
        val vm = DataManagementViewModel(
            spreadsheetHistoryUseCase = SpreadsheetHistoryUseCase(repo, sheetsCodec),
            archiveBackupManager = FakeArchiveBackupGateway(),
            resetAllDataUseCase = ResetAllDataUseCase(repo, photoStore, FakeExportCleaner()),
            backupSettingsStore = settings,
            backupZipUseCase = zipUseCase,
            safBackupStorage = FakeSafBackupGateway(),
            autoBackupExecutor = AutoBackupExecutor(settings, zipUseCase, FakeSafBackupGateway()),
            backupScheduler = FakeBackupScheduler(),
        )

        val backupBytes = zipCodec.encode(
            historyXlsxBytes = sheetsCodec.exportToXlsx(
                listOf(sampleDay(LocalDate.of(2026, 12, 10)), sampleDay(LocalDate.of(2026, 12, 11))),
            ),
            metadata = BackupMetadataPayload(
                exportedAtEpochMs = 500L,
                profile = BackupProfileSnapshot(name = "Νέο", hasPhoto = true),
                settings = BackupAppSettingsSnapshot(reminderEnabled = true, reminderIntervalDays = 30),
            ),
            babyPhotoBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 9, 8, 7, 6),
        )

        vm.importFromSource { Result.success("backup.zip" to backupBytes) }
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.pendingBackupZip)

        vm.onConfirmImport()
        advanceUntilIdle()

        assertNotNull(vm.uiState.value.errorMessage)
        assertEquals(1, vm.uiState.value.currentDaysCount)
        assertEquals(listOf(originalDay.date), repo.getAllDayRecords().map { it.date })
        assertEquals("Αρχικό", repo.getBabyProfile()?.name)
        assertEquals(setOf(existingPhotoPath), photoStore.files.keys)
    }

    @Test
    fun `confirmImport and AutoBackupExecutor serialize cleanly via shared Mutex in both directions`() = runTest(testDispatcher) {
        val originalDay = sampleDay(LocalDate.of(2026, 12, 1))
        val restoreEntered = CompletableDeferred<Unit>()
        val releaseRestore = CompletableDeferred<Unit>()
        val repo = object : FakeDayOneRepository() {
            override suspend fun restoreBackupSnapshot(
                records: List<DayRecord>,
                strategy: ImportStrategy,
                profile: BabyProfile?,
                clearProfile: Boolean,
            ) {
                restoreEntered.complete(Unit)
                releaseRestore.await()
                super.restoreBackupSnapshot(records, strategy, profile, clearProfile)
            }
        }
        repo.importDayRecords(listOf(originalDay), ImportStrategy.REPLACE_ALL)
        val settings = TestBackupSettingsStore(
            BackupSettings(
                lastBackupEpochMs = 0L,
                lastDataChangeEpochMs = 1_000L,
                autoBackupEnabled = true,
                autoBackupTreeUri = "content://tree/backups",
            ),
        )
        val sharedMutex = Mutex()
        val safGateway = FakeSafBackupGateway()
        val zipUseCase = BackupZipUseCase(repo, sheetsCodec, TestPhotoStore(), settings, zipCodec, clockEpochMs = { 2_000L })
        val executor = AutoBackupExecutor(settings, zipUseCase, safGateway, sharedMutex) { 2_000L }
        val vm = DataManagementViewModel(
            spreadsheetHistoryUseCase = SpreadsheetHistoryUseCase(repo, sheetsCodec),
            archiveBackupManager = FakeArchiveBackupGateway(),
            resetAllDataUseCase = ResetAllDataUseCase(repo, TestPhotoStore(), FakeExportCleaner()),
            backupSettingsStore = settings,
            backupZipUseCase = zipUseCase,
            safBackupStorage = safGateway,
            autoBackupExecutor = executor,
            backupScheduler = FakeBackupScheduler(),
            backupMutex = sharedMutex,
            nowEpochMsProvider = { 2_000L },
        )

        val backupBytes = zipCodec.encode(
            historyXlsxBytes = sheetsCodec.exportToXlsx(listOf(sampleDay(LocalDate.of(2026, 12, 12)))),
            metadata = BackupMetadataPayload(
                exportedAtEpochMs = 100L,
                profile = BackupProfileSnapshot(name = "Μαρία", hasPhoto = false),
                settings = BackupAppSettingsSnapshot(reminderEnabled = true, reminderIntervalDays = 7),
            ),
        )
        vm.importFromSource { Result.success("backup.zip" to backupBytes) }
        advanceUntilIdle()

        // Direction 1: confirmImport holds mutex -> auto-backup must wait until restore finishes.
        vm.onSelectStrategy(ImportStrategy.REPLACE_ALL)
        vm.onConfirmImport()
        testScheduler.runCurrent()
        restoreEntered.await()

        val autoBackupJob = async { executor.runBackup(force = true) }
        testScheduler.runCurrent()
        assertFalse(autoBackupJob.isCompleted)
        assertEquals(0, safGateway.writeCalls)

        releaseRestore.complete(Unit)
        advanceUntilIdle()
        assertTrue(autoBackupJob.await() is AutoBackupRunResult.Success)
        assertEquals(1, safGateway.writeCalls)
        assertEquals(listOf(LocalDate.of(2026, 12, 12)), repo.getAllDayRecords().map { it.date })
    }

    @Test
    fun `AutoBackupExecutor holding mutex delays confirmImport until SAF write completes`() = runTest(testDispatcher) {
        val repo = FakeDayOneRepository()
        repo.importDayRecords(listOf(sampleDay(LocalDate.of(2026, 12, 1))), ImportStrategy.REPLACE_ALL)
        val settings = TestBackupSettingsStore(
            BackupSettings(
                lastBackupEpochMs = 0L,
                lastDataChangeEpochMs = 1_000L,
                autoBackupEnabled = true,
                autoBackupTreeUri = "content://tree/backups",
            ),
        )
        val sharedMutex = Mutex()
        val safEntered = CompletableDeferred<Unit>()
        val releaseSaf = CompletableDeferred<Unit>()
        val safGateway = FakeSafBackupGateway(
            onWrite = {
                safEntered.complete(Unit)
                releaseSaf.await()
            },
        )
        val zipUseCase = BackupZipUseCase(repo, sheetsCodec, TestPhotoStore(), settings, zipCodec, clockEpochMs = { 2_000L })
        val executor = AutoBackupExecutor(settings, zipUseCase, safGateway, sharedMutex) { 2_000L }
        val vm = DataManagementViewModel(
            spreadsheetHistoryUseCase = SpreadsheetHistoryUseCase(repo, sheetsCodec),
            archiveBackupManager = FakeArchiveBackupGateway(),
            resetAllDataUseCase = ResetAllDataUseCase(repo, TestPhotoStore(), FakeExportCleaner()),
            backupSettingsStore = settings,
            backupZipUseCase = zipUseCase,
            safBackupStorage = safGateway,
            autoBackupExecutor = executor,
            backupScheduler = FakeBackupScheduler(),
            backupMutex = sharedMutex,
            nowEpochMsProvider = { 3_000L },
        )

        val backupBytes = zipCodec.encode(
            historyXlsxBytes = sheetsCodec.exportToXlsx(listOf(sampleDay(LocalDate.of(2026, 12, 22)))),
            metadata = BackupMetadataPayload(
                exportedAtEpochMs = 100L,
                profile = BackupProfileSnapshot(name = "Νέο", hasPhoto = false),
                settings = BackupAppSettingsSnapshot(),
            ),
        )
        vm.importFromSource { Result.success("backup.zip" to backupBytes) }
        advanceUntilIdle()

        val workerDeferred = async { executor.runBackup(force = true) }
        testScheduler.runCurrent()
        safEntered.await()

        vm.onSelectStrategy(ImportStrategy.REPLACE_ALL)
        vm.onConfirmImport()
        testScheduler.runCurrent()
        // DB must NOT have been mutated yet while AutoBackupExecutor holds the shared mutex.
        assertEquals(listOf(LocalDate.of(2026, 12, 1)), repo.getAllDayRecords().map { it.date })

        releaseSaf.complete(Unit)
        advanceUntilIdle()
        assertTrue(workerDeferred.await() is AutoBackupRunResult.Success)
        assertEquals(listOf(LocalDate.of(2026, 12, 22)), repo.getAllDayRecords().map { it.date })
    }

    @Test
    fun `manual save binds timestamp to snapshot so concurrent and same-ms mutations stay pending`() = runTest(testDispatcher) {
        val repo = FakeDayOneRepository()
        repo.importDayRecords(listOf(sampleDay()), ImportStrategy.REPLACE_ALL)
        val settings = TestBackupSettingsStore(
            BackupSettings(lastBackupEpochMs = 0L, lastDataChangeEpochMs = 1_000L),
        )
        val zipUseCase = BackupZipUseCase(repo, sheetsCodec, TestPhotoStore(), settings, zipCodec, clockEpochMs = { 2_000L })
        val vm = DataManagementViewModel(
            spreadsheetHistoryUseCase = SpreadsheetHistoryUseCase(repo, sheetsCodec),
            archiveBackupManager = FakeArchiveBackupGateway(),
            resetAllDataUseCase = ResetAllDataUseCase(repo, TestPhotoStore(), FakeExportCleaner()),
            backupSettingsStore = settings,
            backupZipUseCase = zipUseCase,
            safBackupStorage = FakeSafBackupGateway(),
            autoBackupExecutor = AutoBackupExecutor(settings, zipUseCase, FakeSafBackupGateway()),
            backupScheduler = FakeBackupScheduler(),
            nowEpochMsProvider = { 2_000L },
        )

        // Simulate data mutation happening DURING the manual ZIP write at the exact same timestamp (2_000L).
        vm.saveFullBackupZip {
            settings.recordDataChanged(2_000L)
            Result.success("meraproti_backup.zip")
        }
        advanceUntilIdle()

        assertTrue(BackupReminderPolicy.hasPendingChangesForAutoBackup(settings.getSettings()))
        assertEquals(1_999L, settings.getSettings().lastBackupEpochMs)

        // Also check helper directly for a mutation strictly newer than snapshot start.
        assertEquals(
            2_000L,
            resolveRecordedBackupEpochMs(
                snapshotEpochMs = 2_000L,
                capturedDataChangeEpochMs = 1_000L,
                latestDataChangeEpochMs = 2_500L,
            ),
        )
    }

    @Test
    fun `oversized backup fails explicitly as non-retryable without writing or retrying`() = runTest(testDispatcher) {
        val repo = FakeDayOneRepository()
        repo.importDayRecords(listOf(sampleDay()), ImportStrategy.REPLACE_ALL)
        val settings = TestBackupSettingsStore(
            BackupSettings(
                lastBackupEpochMs = 0L,
                lastDataChangeEpochMs = 1_000L,
                autoBackupEnabled = true,
                autoBackupTreeUri = "content://tree/backups",
            ),
        )
        val safGateway = FakeSafBackupGateway()
        val tinyLimitUseCase = BackupZipUseCase(
            repository = repo,
            sheetsCodec = sheetsCodec,
            photoStore = TestPhotoStore(),
            settingsStore = settings,
            zipCodec = zipCodec,
            maxBackupZipBytes = 10L,
        )
        val executor = AutoBackupExecutor(settings, tinyLimitUseCase, safGateway) { 5_000L }

        val execResult = executor.runBackup(force = true)
        assertTrue(execResult is AutoBackupRunResult.Error)
        val errorResult = execResult as AutoBackupRunResult.Error
        assertFalse(errorResult.isRetryable)
        assertFalse(errorResult.isPermissionRevoked)
        assertTrue(errorResult.message.contains("υπερβαίνει το μέγιστο επιτρεπτό όριο"))
        assertEquals(0, safGateway.writeCalls)
        assertEquals(0L, settings.getSettings().lastBackupEpochMs)
        assertEquals(ListenableWorker.Result.failure(), resolveAutoBackupWorkResult(errorResult, runAttemptCount = 0))

        // Manual save must also report the clear size-limit error without advancing timestamp.
        val vm = DataManagementViewModel(
            spreadsheetHistoryUseCase = SpreadsheetHistoryUseCase(repo, sheetsCodec),
            archiveBackupManager = FakeArchiveBackupGateway(),
            resetAllDataUseCase = ResetAllDataUseCase(repo, TestPhotoStore(), FakeExportCleaner()),
            backupSettingsStore = settings,
            backupZipUseCase = tinyLimitUseCase,
            safBackupStorage = safGateway,
            autoBackupExecutor = executor,
            backupScheduler = FakeBackupScheduler(),
            nowEpochMsProvider = { 5_000L },
        )
        var writeInvoked = false
        vm.saveFullBackupZip {
            writeInvoked = true
            Result.success("should_not_happen.zip")
        }
        advanceUntilIdle()
        assertFalse(writeInvoked)
        assertEquals(0L, settings.getSettings().lastBackupEpochMs)
        assertTrue(vm.uiState.value.errorMessage?.contains("υπερβαίνει το μέγιστο επιτρεπτό όριο") == true)

        // SafAtomicZipWriter itself enforces maxBackupZipBytes before creating any file.
        val dir = InMemorySafDirectoryOps()
        val safErr = runCatching {
            SafAtomicZipWriter.writeAndRotate(
                dir = dir,
                requestedFileName = "meraproti_autobackup_2026-12-19_120000_001.zip",
                zipBytes = ByteArray(64),
                maxBackupZipBytes = 32L,
            )
        }.exceptionOrNull()
        assertTrue(safErr is SafBackupWriteException)
        assertFalse((safErr as SafBackupWriteException).isRetryable)
        assertTrue(dir.listFiles().isEmpty())
        assertTrue(runCatching { tinyLimitUseCase.createBackupZipSnapshot() }.exceptionOrNull() is BackupZipTooLargeException)
    }

    @Test
    fun `SafAtomicZipWriter handles rename paren suffix, silent tmp rename, revoked SecurityException, and rotation errors`() {
        val payload = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 1, 2, 3)

        // A. Provider renames to " (1).zip" and changes doc ID -> returned name verified, foreign/manual untouched, rotated cleanly.
        val parenDir = InMemorySafDirectoryOps(
            renameTransform = { oldId, requested ->
                val renamedName = requested.removeSuffix(".zip") + " (1).zip"
                SafDocEntry("rekeyed_$oldId", renamedName, 5_000L)
            },
        ).apply {
            addExisting("manual", "meraproti_backup_2026-12-01_090000 (1).zip", byteArrayOf(1), 10L)
            addExisting("foreign", "meraproti_autobackup_2026-12-01_090000_001 (keep).zip", byteArrayOf(2), 5L)
            addExisting("old1", "meraproti_autobackup_2026-12-01_090000_001 (1).zip", byteArrayOf(3), 100L)
            addExisting("old2", "meraproti_autobackup_2026-12-02_090000_002.zip", byteArrayOf(4), 200L)
        }
        val parenRes = SafAtomicZipWriter.writeAndRotate(
            dir = parenDir,
            requestedFileName = "meraproti_autobackup_2026-12-03_090000_003.zip",
            zipBytes = payload,
            maxKeep = 2,
            nowEpochMs = 10_000L,
        )
        assertEquals("meraproti_autobackup_2026-12-03_090000_003 (1).zip", parenRes.fileName)
        assertNull(parenRes.rotationWarning)
        val parenNames = parenDir.listFiles().map { it.name }.toSet()
        assertTrue("meraproti_backup_2026-12-01_090000 (1).zip" in parenNames)
        assertTrue("meraproti_autobackup_2026-12-01_090000_001 (keep).zip" in parenNames)
        assertFalse("meraproti_autobackup_2026-12-01_090000_001 (1).zip" in parenNames)
        assertTrue("meraproti_autobackup_2026-12-03_090000_003 (1).zip" in parenNames)

        // B. Provider silently ignores rename (returns .tmp name) -> falls back to createFile + verified copy.
        val silentTmpDir = InMemorySafDirectoryOps(
            renameTransform = { id, _ -> SafDocEntry(id, "meraproti_autobackup_2026-12-04_090000_004.tmp", 1_000L) },
        )
        val silentRes = SafAtomicZipWriter.writeAndRotate(
            dir = silentTmpDir,
            requestedFileName = "meraproti_autobackup_2026-12-04_090000_004.zip",
            zipBytes = payload,
            maxKeep = 5,
            nowEpochMs = 10_000L,
        )
        assertEquals("meraproti_autobackup_2026-12-04_090000_004.zip", silentRes.fileName)
        assertTrue(silentTmpDir.listFiles().none { it.name.endsWith(".tmp") })
        assertEquals(listOf(silentRes.fileName), silentTmpDir.listFiles().map { it.name })

        // C. Cloud SAF: rename unsupported (null), createFile appends " (1)", lastModified = 0L, delete fails -> warning surfaced!
        val cloudDir = InMemorySafDirectoryOps(
            renameSupported = false,
            createZipAppendParenOne = true,
            forceZeroLastModified = true,
            failDeleteIds = setOf("old_cloud"),
        ).apply {
            addExisting("old_cloud", "meraproti_autobackup_2026-12-01_090000_001.zip", byteArrayOf(1), 0L)
            addExisting("fresh_tmp", "meraproti_autobackup_2026-12-19_120000_001.tmp", byteArrayOf(1), 0L)
        }
        val nowMs = java.time.LocalDateTime.of(2026, 12, 19, 12, 5, 0)
            .atZone(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        val cloudRes = SafAtomicZipWriter.writeAndRotate(
            dir = cloudDir,
            requestedFileName = "meraproti_autobackup_2026-12-19_120500_001.zip",
            zipBytes = payload,
            maxKeep = 1,
            nowEpochMs = nowMs,
            zoneId = java.time.ZoneOffset.UTC,
        )
        assertEquals("meraproti_autobackup_2026-12-19_120500_001 (1).zip", cloudRes.fileName)
        assertNotNull(cloudRes.rotationWarning)
        assertTrue(cloudRes.rotationWarning!!.contains("1"))
        // Fresh .tmp with lastModified = 0L must NOT be deleted when embedded timestamp is only 5 min old.
        assertTrue(cloudDir.listFiles().any { it.id == "fresh_tmp" })

        // D. Mid-write SecurityException cleans temp and propagates.
        val revokedDir = InMemorySafDirectoryOps(throwOnWrite = SecurityException("permission revoked"))
        val secErr = runCatching {
            SafAtomicZipWriter.writeAndRotate(
                dir = revokedDir,
                requestedFileName = "meraproti_autobackup_2026-12-19_120500_002.zip",
                zipBytes = payload,
            )
        }.exceptionOrNull()
        assertTrue(secErr is SecurityException)
        assertTrue(revokedDir.listFiles().isEmpty())
    }

    @Test
    fun `AutoBackupExecutor and ViewModel surface rotation warnings and revoked permissions`() = runTest(testDispatcher) {
        val repo = FakeDayOneRepository()
        repo.importDayRecords(listOf(sampleDay()), ImportStrategy.REPLACE_ALL)
        val settings = TestBackupSettingsStore(
            BackupSettings(
                lastBackupEpochMs = 0L,
                lastDataChangeEpochMs = 1_000L,
                autoBackupEnabled = true,
                autoBackupTreeUri = "content://tree/backups",
            ),
        )
        val zipUseCase = BackupZipUseCase(repo, sheetsCodec, TestPhotoStore(), settings, zipCodec, clockEpochMs = { 2_000L })

        val warningSaf = FakeSafBackupGateway(rotationWarning = "Δεν ήταν δυνατή η διαγραφή 1 παλαιού backup.")
        val warningExecutor = AutoBackupExecutor(settings, zipUseCase, warningSaf) { 2_000L }
        val vm = DataManagementViewModel(
            spreadsheetHistoryUseCase = SpreadsheetHistoryUseCase(repo, sheetsCodec),
            archiveBackupManager = FakeArchiveBackupGateway(),
            resetAllDataUseCase = ResetAllDataUseCase(repo, TestPhotoStore(), FakeExportCleaner()),
            backupSettingsStore = settings,
            backupZipUseCase = zipUseCase,
            safBackupStorage = warningSaf,
            autoBackupExecutor = warningExecutor,
            backupScheduler = FakeBackupScheduler(),
            nowEpochMsProvider = { 2_000L },
        )
        vm.onRunAutoBackupNow()
        advanceUntilIdle()
        assertEquals("Δεν ήταν δυνατή η διαγραφή 1 παλαιού backup.", settings.getSettings().lastAutoBackupError)
        assertEquals("Δεν ήταν δυνατή η διαγραφή 1 παλαιού backup.", vm.uiState.value.errorMessage)
        assertEquals(2_000L, settings.getSettings().lastBackupEpochMs)

        val revokedSaf = FakeSafBackupGateway(
            writeFailure = SafBackupWriteException("revoked", isRetryable = false, isPermissionRevoked = true),
        )
        val revokedExecutor = AutoBackupExecutor(settings, zipUseCase, revokedSaf) { 3_000L }
        val revokedResult = revokedExecutor.runBackup(force = true) as AutoBackupRunResult.Error
        assertTrue(revokedResult.isPermissionRevoked)
        assertFalse(revokedResult.isRetryable)
        assertEquals(ListenableWorker.Result.failure(), resolveAutoBackupWorkResult(revokedResult, 0))
    }

    @Test
    fun `core reset failure never cancels schedule, deletes external backups, or releases SAF permission`() = runTest(testDispatcher) {
        val failingRepo = object : FakeDayOneRepository() {
            override suspend fun clearAllData() {
                throw IOException("DB locked")
            }
        }
        val settings = TestBackupSettingsStore(
            BackupSettings(
                lastBackupEpochMs = 1_000L,
                reminderEnabled = true,
                autoBackupEnabled = true,
                autoBackupTreeUri = "content://tree/backups",
            ),
        )
        val safGateway = FakeSafBackupGateway()
        val scheduler = FakeBackupScheduler()
        val zipUseCase = BackupZipUseCase(failingRepo, sheetsCodec, TestPhotoStore(), settings, zipCodec)
        val vm = DataManagementViewModel(
            spreadsheetHistoryUseCase = SpreadsheetHistoryUseCase(failingRepo, sheetsCodec),
            archiveBackupManager = FakeArchiveBackupGateway(),
            resetAllDataUseCase = ResetAllDataUseCase(failingRepo, TestPhotoStore(), FakeExportCleaner()),
            backupSettingsStore = settings,
            backupZipUseCase = zipUseCase,
            safBackupStorage = safGateway,
            autoBackupExecutor = AutoBackupExecutor(settings, zipUseCase, safGateway),
            backupScheduler = scheduler,
        )

        var completed = false
        vm.onResetAllData(deleteExternalAutoBackups = true) { completed = true }
        advanceUntilIdle()

        assertFalse(completed)
        assertEquals(0, scheduler.cancelCalls)
        assertTrue(safGateway.deletedTreeUris.isEmpty())
        assertTrue(safGateway.releasedUris.isEmpty())
        assertEquals("content://tree/backups", settings.getSettings().autoBackupTreeUri)
        assertNotNull(vm.uiState.value.errorMessage)
    }

    @Test
    fun `external auto-backup deletion failure surfaces explicit warning before completing reset`() = runTest(testDispatcher) {
        // Also verify SafAtomicZipWriter.deleteAutoBackupFiles fails when a file cannot be deleted.
        val dir = InMemorySafDirectoryOps(failDeleteIds = setOf("a1")).apply {
            addExisting("a1", "meraproti_autobackup_2026-12-01_090000_001.zip", byteArrayOf(1), 100L)
            addExisting("manual", "meraproti_backup_2026-12-01_090000.zip", byteArrayOf(2), 100L)
        }
        val deleteCheck = SafAtomicZipWriter.deleteAutoBackupFiles(dir)
        assertTrue(deleteCheck.isFailure)
        assertTrue(dir.listFiles().any { it.id == "manual" })

        val repo = FakeDayOneRepository()
        repo.importDayRecords(listOf(sampleDay()), ImportStrategy.REPLACE_ALL)
        val settings = TestBackupSettingsStore(
            BackupSettings(
                lastBackupEpochMs = 1_000L,
                reminderEnabled = true,
                autoBackupEnabled = true,
                autoBackupTreeUri = "content://tree/backups",
            ),
        )
        val safGateway = FakeSafBackupGateway(
            deleteFailure = deleteCheck.exceptionOrNull(),
        )
        val scheduler = FakeBackupScheduler()
        val zipUseCase = BackupZipUseCase(repo, sheetsCodec, TestPhotoStore(), settings, zipCodec)
        val vm = DataManagementViewModel(
            spreadsheetHistoryUseCase = SpreadsheetHistoryUseCase(repo, sheetsCodec),
            archiveBackupManager = FakeArchiveBackupGateway(),
            resetAllDataUseCase = ResetAllDataUseCase(repo, TestPhotoStore(), FakeExportCleaner()),
            backupSettingsStore = settings,
            backupZipUseCase = zipUseCase,
            safBackupStorage = safGateway,
            autoBackupExecutor = AutoBackupExecutor(settings, zipUseCase, safGateway),
            backupScheduler = scheduler,
        )

        var completed = false
        vm.onResetAllData(deleteExternalAutoBackups = true) { completed = true }
        advanceUntilIdle()

        assertTrue(repo.getAllDayRecords().isEmpty())
        assertEquals(1, scheduler.cancelCalls)
        assertEquals(listOf("content://tree/backups"), safGateway.deletedTreeUris)
        // Permission MUST remain retained until the user retries or acknowledges the warning.
        assertTrue(safGateway.releasedUris.isEmpty())
        assertEquals("content://tree/backups", vm.uiState.value.pendingExternalBackupCleanupTreeUri)
        assertFalse(completed)
        assertNotNull(vm.uiState.value.externalBackupCleanupWarning)
        assertNotNull(vm.uiState.value.errorMessage)

        vm.onAcknowledgeExternalBackupCleanupWarning { completed = true }
        assertTrue(completed)
        assertEquals(listOf("content://tree/backups"), safGateway.releasedUris)
        assertNull(vm.uiState.value.pendingExternalBackupCleanupTreeUri)
        assertNull(vm.uiState.value.externalBackupCleanupWarning)
    }

    @Test
    fun `SummaryClipboardController marks sensitive, auto-clears matching text, and preserves foreign text`() {
        var primaryText: String? = null
        var sensitiveCopies = 0
        var clearCalls = 0
        var scheduledAction: (() -> Unit)? = null
        var cancelledCount = 0

        val ops = object : ClipboardOps {
            override fun setSensitivePlainText(label: String, text: String) {
                sensitiveCopies++
                primaryText = text
            }
            override fun readPrimaryText(): String? = primaryText
            override fun clearPrimaryClip() {
                clearCalls++
                primaryText = null
            }
        }
        val scheduler = object : DelayedTaskScheduler {
            override fun schedule(delayMs: Long, action: () -> Unit): () -> Unit {
                assertEquals(60_000L, delayMs)
                scheduledAction = action
                return {
                    cancelledCount++
                    if (scheduledAction === action) scheduledAction = null
                }
            }
        }

        val controller = SummaryClipboardController(ops, scheduler)

        // Copy -> auto-clear clears when content still matches.
        controller.copySummary("Μέρα Πρώτη", "Σύνοψη 1")
        assertEquals(1, sensitiveCopies)
        assertEquals("Σύνοψη 1", primaryText)
        scheduledAction!!.invoke()
        assertEquals(1, clearCalls)
        assertNull(primaryText)

        // Second copy cancels previous task and does NOT clobber user's newer clipboard text.
        controller.copySummary("Μέρα Πρώτη", "Σύνοψη 2")
        controller.copySummary("Μέρα Πρώτη", "Σύνοψη 3")
        assertEquals(1, cancelledCount)
        primaryText = "Κάτι άλλο που αντέγραψε ο χρήστης"
        scheduledAction!!.invoke()
        assertEquals(1, clearCalls)
        assertEquals("Κάτι άλλο που αντέγραψε ο χρήστης", primaryText)

        // Explicit clear (e.g. on reset) clears immediately if our summary is still present.
        controller.copySummary("Μέρα Πρώτη", "Σύνοψη 4")
        controller.clearNowIfAppSummary()
        assertEquals(2, clearCalls)
        assertNull(primaryText)
    }
}

private class TestPhotoStore : BabyPhotoStore {
    val files = linkedMapOf<String, ByteArray>()
    var importFailure: Throwable? = null
    private var nextId = 1

    override suspend fun importPhoto(sourceUriString: String): Result<String> =
        Result.failure(UnsupportedOperationException())

    override suspend fun importPhotoBytes(bytes: ByteArray): Result<String> {
        importFailure?.let { return Result.failure(it) }
        val path = "/data/files/baby_photos/staged_${nextId++}.jpg"
        files[path] = bytes.copyOf()
        return Result.success(path)
    }

    override suspend fun readPhotoBytes(photoPath: String): ByteArray? = files[photoPath]

    override suspend fun deletePhoto(photoPath: String) {
        files.remove(photoPath)
    }

    override suspend fun cleanupUnusedPhotos(activePhotoPath: String?) {
        files.keys.retainAll { it == activePhotoPath }
    }

    override suspend fun deleteAllPhotos() {
        files.clear()
    }
}

private class TestBackupSettingsStore(
    initial: BackupSettings = BackupSettings(),
) : BackupSettingsStore {
    private val state = MutableStateFlow(initial)
    var applySettingsFailure: Throwable? = null

    override fun observeSettings(): Flow<BackupSettings> = state
    override suspend fun getSettings(): BackupSettings = state.value

    override suspend fun recordDataChanged(epochMs: Long) {
        state.value = state.value.copy(lastDataChangeEpochMs = maxOf(state.value.lastDataChangeEpochMs, epochMs))
    }

    override suspend fun recordBackupSuccess(epochMs: Long, clearAutoBackupError: Boolean) {
        state.value = state.value.copy(
            lastBackupEpochMs = epochMs,
            reminderSnoozedUntilEpochMs = 0L,
            lastAutoBackupError = if (clearAutoBackupError) null else state.value.lastAutoBackupError,
            settingsCorrupted = if (clearAutoBackupError) false else state.value.settingsCorrupted,
        )
    }

    override suspend fun setReminderEnabled(enabled: Boolean, nowEpochMs: Long) {
        state.value = state.value.copy(reminderEnabled = enabled, lastDataChangeEpochMs = nowEpochMs)
    }

    override suspend fun setReminderIntervalDays(days: Int, nowEpochMs: Long) {
        state.value = state.value.copy(reminderIntervalDays = days, lastDataChangeEpochMs = nowEpochMs)
    }

    override suspend fun snoozeReminderUntil(untilEpochMs: Long) {
        state.value = state.value.copy(reminderSnoozedUntilEpochMs = untilEpochMs)
    }

    override suspend fun setAutoBackupEnabled(enabled: Boolean, nowEpochMs: Long) {
        state.value = state.value.copy(autoBackupEnabled = enabled, lastDataChangeEpochMs = nowEpochMs)
    }

    override suspend fun setAutoBackupIntervalDays(days: Int, nowEpochMs: Long) {
        state.value = state.value.copy(autoBackupIntervalDays = days, lastDataChangeEpochMs = nowEpochMs)
    }

    override suspend fun setAutoBackupFolder(treeUri: String?, displayName: String?) {
        state.value = state.value.copy(
            autoBackupTreeUri = treeUri,
            autoBackupFolderDisplayName = displayName,
            lastAutoBackupError = null,
            settingsCorrupted = false,
        )
    }

    override suspend fun setLastAutoBackupError(errorMessage: String?) {
        state.value = state.value.copy(
            lastAutoBackupError = errorMessage,
            settingsCorrupted = if (errorMessage.isNullOrBlank()) false else state.value.settingsCorrupted,
        )
    }

    override suspend fun applyRestoredSettings(
        snapshot: BackupAppSettingsSnapshot,
        nowEpochMs: Long,
    ) {
        applySettingsFailure?.let { throw it }
        val hasLocalTree = !state.value.autoBackupTreeUri.isNullOrBlank()
        state.value = state.value.copy(
            reminderEnabled = snapshot.reminderEnabled,
            reminderIntervalDays = snapshot.reminderIntervalDays,
            autoBackupIntervalDays = snapshot.autoBackupIntervalDays,
            autoBackupEnabled = hasLocalTree && snapshot.autoBackupEnabled,
            lastDataChangeEpochMs = maxOf(state.value.lastDataChangeEpochMs, nowEpochMs),
        )
    }

    override suspend fun restoreExactSettings(snapshot: BackupSettings) {
        state.value = snapshot
    }

    override suspend fun onAllDataReset() {
        state.value = BackupSettings()
    }
}

private class FakeArchiveBackupGateway(
    private val onWriteZip: suspend () -> Unit = {},
) : ArchiveBackupGateway {
    var writeZipFailure: Throwable? = null

    override suspend fun writeExportFile(
        bytes: ByteArray,
        format: SpreadsheetFileFormat,
        date: LocalDate,
    ): Result<ExportedArchiveFile> = Result.success(
        ExportedArchiveFile(
            file = File("/tmp/export.${format.name.lowercase()}"),
            contentUri = Uri.EMPTY,
            mimeType = "application/octet-stream",
            displayName = "export.${format.name.lowercase()}",
        ),
    )

    override suspend fun writeBackupZipFile(bytes: ByteArray, fileName: String): Result<ExportedArchiveFile> =
        Result.success(
            ExportedArchiveFile(
                file = File("/tmp/$fileName"),
                contentUri = Uri.EMPTY,
                mimeType = "application/zip",
                displayName = fileName,
            ),
        )

    override suspend fun writeZipToUri(uri: Uri, bytes: ByteArray): Result<String> {
        onWriteZip()
        writeZipFailure?.let { return Result.failure(it) }
        return Result.success("meraproti_backup.zip")
    }

    override suspend fun readImportBytes(uri: Uri): Result<Pair<String, ByteArray>> =
        Result.failure(UnsupportedOperationException())
}

private class FakeSafBackupGateway(
    private val rotationWarning: String? = null,
    private val writeFailure: Throwable? = null,
    private val deleteFailure: Throwable? = null,
    private val onWrite: suspend () -> Unit = {},
) : SafBackupGateway {
    var writeCalls = 0
    val releasedUris = mutableListOf<String>()
    val deletedTreeUris = mutableListOf<String>()

    override fun takePersistableTreePermission(treeUri: Uri): Result<String> = Result.success("Backups")

    override fun releasePersistableTreePermission(treeUriString: String?) {
        if (!treeUriString.isNullOrBlank()) {
            releasedUris += treeUriString
        }
    }

    override fun hasPersistedReadWritePermission(treeUri: Uri): Boolean = true

    override suspend fun writeZipWithRotation(
        treeUriString: String,
        fileName: String,
        zipBytes: ByteArray,
        maxKeep: Int,
    ): Result<SafBackupWriteResult> {
        writeCalls++
        onWrite()
        writeFailure?.let { return Result.failure(it) }
        return Result.success(SafBackupWriteResult(fileName = fileName, rotationWarning = rotationWarning))
    }

    override suspend fun deleteAutoBackupFiles(treeUriString: String): Result<Int> {
        deletedTreeUris += treeUriString
        deleteFailure?.let { return Result.failure(it) }
        return Result.success(2)
    }
}

private class FakeBackupScheduler : BackupScheduler {
    var cancelCalls = 0
    override fun syncSchedule(settings: BackupSettings) {}
    override fun cancelScheduledAutoBackup() {
        cancelCalls++
    }
}

private class FakeExportCleaner : ExportFileCleaner {
    override suspend fun clearExportFiles() {}
}

private class InMemorySafDirectoryOps(
    private val corruptReadBack: Boolean = false,
    private val renameSupported: Boolean = true,
    private val renameTransform: ((id: String, requestedName: String) -> SafDocEntry)? = null,
    private val createZipAppendParenOne: Boolean = false,
    private val forceZeroLastModified: Boolean = false,
    private val failDeleteIds: Set<String> = emptySet(),
    private val throwOnWrite: Throwable? = null,
) : SafDirectoryOps {
    private data class Stored(var name: String, var bytes: ByteArray, var modified: Long)

    private val entries = linkedMapOf<String, Stored>()
    private var nextId = 1
    private var clock = 1_000L

    fun addExisting(id: String, name: String, bytes: ByteArray, modified: Long) {
        entries[id] = Stored(name, bytes.copyOf(), modified)
    }

    override fun listFiles(): List<SafDocEntry> =
        entries.map { (id, s) -> SafDocEntry(id, s.name, s.modified) }

    override fun createFile(mimeType: String, name: String): SafDocEntry {
        val id = "doc_${nextId++}"
        val actualName = if (createZipAppendParenOne && name.endsWith(".zip")) {
            name.removeSuffix(".zip") + " (1).zip"
        } else {
            name
        }
        val modified = if (forceZeroLastModified) 0L else ++clock
        entries[id] = Stored(actualName, byteArrayOf(), modified)
        return SafDocEntry(id, actualName, modified)
    }

    override fun writeBytes(id: String, bytes: ByteArray) {
        throwOnWrite?.let { throw it }
        entries.getValue(id).apply {
            this.bytes = bytes.copyOf()
            this.modified = if (forceZeroLastModified) 0L else ++clock
        }
    }

    override fun readBytes(id: String): ByteArray? {
        val stored = entries[id] ?: return null
        return if (corruptReadBack) stored.bytes.dropLast(1).toByteArray() else stored.bytes.copyOf()
    }

    override fun renameTo(id: String, newName: String): SafDocEntry? {
        if (!renameSupported) return null
        val stored = entries[id] ?: return null
        val transformed = renameTransform?.invoke(id, newName)
        if (transformed != null) {
            entries.remove(id)
            stored.name = transformed.name
            stored.modified = if (forceZeroLastModified) 0L else transformed.lastModifiedEpochMs
            entries[transformed.id] = stored
            return SafDocEntry(transformed.id, stored.name, stored.modified)
        }
        stored.name = newName
        stored.modified = if (forceZeroLastModified) 0L else ++clock
        return SafDocEntry(id, stored.name, stored.modified)
    }

    override fun delete(id: String): Boolean {
        if (id in failDeleteIds) return false
        return entries.remove(id) != null
    }
}
