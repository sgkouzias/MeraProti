package com.dayone.app

import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.dayone.app.data.backup.AutoBackupExecutor
import com.dayone.app.data.backup.DataStoreBackupSettingsStore
import com.dayone.app.data.backup.SafAtomicZipWriter
import com.dayone.app.data.backup.SafDirectoryOps
import com.dayone.app.data.backup.SafDocEntry
import com.dayone.app.data.local.ExportedArchiveFile
import com.dayone.app.data.local.NonDestructiveFileWriter
import com.dayone.app.domain.backup.AutoBackupRunResult
import com.dayone.app.domain.backup.BackupAppSettingsSnapshot
import com.dayone.app.domain.backup.BackupMetadataPayload
import com.dayone.app.domain.backup.BackupProfileSnapshot
import com.dayone.app.domain.backup.BackupScheduler
import com.dayone.app.domain.backup.BackupSettings
import com.dayone.app.domain.backup.BackupSettingsStore
import com.dayone.app.domain.backup.BackupZipCodec
import com.dayone.app.domain.backup.BackupZipParseResult
import com.dayone.app.domain.backup.BackupZipTooLargeException
import com.dayone.app.domain.backup.ENTRY_HISTORY_XLSX
import com.dayone.app.domain.backup.ENTRY_PROFILE_SETTINGS_JSON
import com.dayone.app.domain.backup.ParsedBackupZip
import com.dayone.app.domain.backup.SafBackupGateway
import com.dayone.app.domain.backup.SafBackupWriteException
import com.dayone.app.domain.backup.SafBackupWriteResult
import com.dayone.app.domain.backup.ArchiveBackupGateway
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
import com.dayone.app.ui.datamanagement.DataManagementViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@OptIn(ExperimentalCoroutinesApi::class)
class BackupP1HardeningTest {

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

    private val validJpegHeader = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)

    // -------------------------------------------------------------------------
    // 1. Exact DataStore rollback after DataStore commit
    // -------------------------------------------------------------------------

    @Test
    fun `restore rolls back real DataStore settings, DB, and staged photo when post-DataStore hook fails`() = runTest {
        val dsDir = tempFolder.newFolder("ds_rollback")
        val scope = TestScope(testDispatcher)
        val dataStore = PreferenceDataStoreFactory.create(
            corruptionHandler = DataStoreBackupSettingsStore.createCorruptionHandler(),
            scope = scope,
            produceFile = { File(dsDir, "backup_settings.preferences_pb") },
        )
        val settingsStore = DataStoreBackupSettingsStore(dataStore)
        val originalSettings = BackupSettings(
            lastBackupEpochMs = 1_111L,
            lastDataChangeEpochMs = 2_222L,
            reminderEnabled = false,
            reminderIntervalDays = 14,
            reminderSnoozedUntilEpochMs = 3_333L,
            autoBackupEnabled = true,
            autoBackupTreeUri = "content://tree/original",
            autoBackupFolderDisplayName = "OriginalBackups",
            autoBackupIntervalDays = 30,
            lastAutoBackupError = "prev warning",
            settingsCorrupted = false,
        )
        settingsStore.restoreExactSettings(originalSettings)

        val originalDay = sampleDay(LocalDate.of(2026, 12, 1), note = "original")
        val existingPhotoPath = "/data/files/baby_photos/existing.jpg"
        val repo = FakeDayOneRepository()
        repo.importDayRecords(listOf(originalDay), ImportStrategy.REPLACE_ALL)
        repo.saveBabyProfile(
            BabyProfile(
                name = "Αρχικό",
                gender = BabyGender.BOY,
                isOnboardingCompleted = true,
                photoPath = existingPhotoPath,
            ),
        )
        val photoStore = P1PhotoStore().apply { files[existingPhotoPath] = byteArrayOf(7, 7, 7) }
        val useCase = BackupZipUseCase(
            repository = repo,
            sheetsCodec = sheetsCodec,
            photoStore = photoStore,
            settingsStore = settingsStore,
            zipCodec = zipCodec,
            clockEpochMs = { 9_999L },
            referenceYearProvider = { 2026 },
        )

        val incoming = ParsedBackupZip(
            sheetsImport = (sheetsCodec.parse(sheetsCodec.exportToXlsx(listOf(sampleDay(LocalDate.of(2026, 12, 20))))) as SpreadsheetParseResult.Success).data,
            metadata = BackupMetadataPayload(
                exportedAtEpochMs = 500L,
                profile = BackupProfileSnapshot(
                    name = "Νέο",
                    gender = BabyGender.GIRL,
                    isOnboardingCompleted = false,
                    hasPhoto = true,
                ),
                settings = BackupAppSettingsSnapshot(
                    reminderEnabled = true,
                    reminderIntervalDays = 7,
                    autoBackupEnabled = false,
                    autoBackupIntervalDays = 7,
                ),
            ),
            babyPhotoBytes = validJpegHeader,
        )

        var sawCommittedSettingsInHook = false
        val err = runCatching {
            useCase.restoreFromBackupZip(
                parsed = incoming,
                strategy = ImportStrategy.REPLACE_ALL,
                restoreProfileAndSettings = true,
                onAfterSettingsCommitted = { updated ->
                    sawCommittedSettingsInHook = updated.reminderEnabled &&
                        updated.reminderIntervalDays == 7 &&
                        !updated.autoBackupEnabled
                    throw IOException("Scheduler sync failed after DataStore edit")
                },
            )
        }.exceptionOrNull()

        assertTrue(sawCommittedSettingsInHook)
        assertTrue(err is IOException)
        assertEquals(originalSettings, settingsStore.getSettings())
        assertEquals(listOf(originalDay.date), repo.getAllDayRecords().map { it.date })
        assertEquals("Αρχικό", repo.getBabyProfile()?.name)
        assertEquals(existingPhotoPath, repo.getBabyProfile()?.photoPath)
        assertEquals(setOf(existingPhotoPath), photoStore.files.keys)
    }

    @Test
    fun `confirmImport rolls back DB and DataStore when backupScheduler throws`() = runTest(testDispatcher) {
        val originalDay = sampleDay(LocalDate.of(2026, 12, 1))
        val originalSettings = BackupSettings(
            lastBackupEpochMs = 1_000L,
            lastDataChangeEpochMs = 2_000L,
            reminderEnabled = false,
            reminderIntervalDays = 30,
            autoBackupEnabled = true,
            autoBackupTreeUri = "content://tree/backups",
            autoBackupFolderDisplayName = "Backups",
            autoBackupIntervalDays = 14,
        )
        val repo = FakeDayOneRepository().apply {
            importDayRecords(listOf(originalDay), ImportStrategy.REPLACE_ALL)
            saveBabyProfile(BabyProfile(name = "Αρχικό", isOnboardingCompleted = true))
        }
        val settings = P1SettingsStore(originalSettings)
        val zipUseCase = BackupZipUseCase(repo, sheetsCodec, P1PhotoStore(), settings, zipCodec, clockEpochMs = { 5_000L })
        val failingScheduler = object : BackupScheduler {
            override fun syncSchedule(settings: BackupSettings) {
                throw IllegalStateException("WorkManager unavailable")
            }
            override fun cancelScheduledAutoBackup() {}
        }
        val vm = DataManagementViewModel(
            spreadsheetHistoryUseCase = SpreadsheetHistoryUseCase(repo, sheetsCodec),
            archiveBackupManager = P1ExportGateway(),
            resetAllDataUseCase = ResetAllDataUseCase(repo, P1PhotoStore(), P1ExportCleaner()),
            backupSettingsStore = settings,
            backupZipUseCase = zipUseCase,
            safBackupStorage = P1SafGateway(),
            autoBackupExecutor = AutoBackupExecutor(settings, zipUseCase, P1SafGateway()),
            backupScheduler = failingScheduler,
        )

        val backupBytes = zipCodec.encode(
            historyXlsxBytes = sheetsCodec.exportToXlsx(listOf(sampleDay(LocalDate.of(2026, 12, 22)))),
            metadata = BackupMetadataPayload(
                exportedAtEpochMs = 400L,
                profile = BackupProfileSnapshot(name = "Νέο", isOnboardingCompleted = false),
                settings = BackupAppSettingsSnapshot(reminderEnabled = true, reminderIntervalDays = 7, autoBackupEnabled = false),
            ),
        )
        vm.importFromSource { Result.success("backup.zip" to backupBytes) }
        advanceUntilIdle()
        vm.onSelectStrategy(ImportStrategy.REPLACE_ALL)
        vm.onConfirmImport()
        advanceUntilIdle()

        assertNotNull(vm.uiState.value.errorMessage)
        assertEquals(originalSettings, settings.getSettings())
        assertEquals(listOf(originalDay.date), repo.getAllDayRecords().map { it.date })
        assertEquals("Αρχικό", repo.getBabyProfile()?.name)
        assertEquals(1, vm.uiState.value.currentDaysCount)
    }

    // -------------------------------------------------------------------------
    // 2. metadata.profile == null policy & isOnboardingCompleted preservation
    // -------------------------------------------------------------------------

    @Test
    fun `restore preserves isOnboardingCompleted false and enforces metadata profile null policy`() = runTest {
        // A. isOnboardingCompleted = false in backup must NOT be forced to true
        val repoA = FakeDayOneRepository()
        val settingsA = P1SettingsStore()
        val useCaseA = BackupZipUseCase(repoA, sheetsCodec, P1PhotoStore(), settingsA, zipCodec)
        val incompleteProfileZip = ParsedBackupZip(
            sheetsImport = (sheetsCodec.parse(sheetsCodec.exportToXlsx(listOf(sampleDay()))) as SpreadsheetParseResult.Success).data,
            metadata = BackupMetadataPayload(
                exportedAtEpochMs = 100L,
                profile = BackupProfileSnapshot(name = "Νέο", isOnboardingCompleted = false, hasPhoto = false),
                settings = BackupAppSettingsSnapshot(),
            ),
        )
        useCaseA.restoreFromBackupZip(incompleteProfileZip, ImportStrategy.REPLACE_ALL, restoreProfileAndSettings = true)
        assertEquals(false, repoA.getBabyProfile()?.isOnboardingCompleted)

        // B. metadata.profile == null + MERGE_UPSERT -> keeps existing profile & photo
        val existingPhoto = "/data/files/baby_photos/keep.jpg"
        val repoB = FakeDayOneRepository().apply {
            saveBabyProfile(BabyProfile(name = "Τοπικό", isOnboardingCompleted = true, photoPath = existingPhoto))
        }
        val photoB = P1PhotoStore().apply { files[existingPhoto] = byteArrayOf(1, 2, 3) }
        val useCaseB = BackupZipUseCase(repoB, sheetsCodec, photoB, P1SettingsStore(), zipCodec)
        val nullProfileZip = ParsedBackupZip(
            sheetsImport = (sheetsCodec.parse(sheetsCodec.exportToXlsx(listOf(sampleDay()))) as SpreadsheetParseResult.Success).data,
            metadata = BackupMetadataPayload(
                exportedAtEpochMs = 100L,
                profile = null,
                settings = BackupAppSettingsSnapshot(reminderEnabled = true, reminderIntervalDays = 14),
            ),
        )
        val mergePhotoChanged = useCaseB.restoreFromBackupZip(nullProfileZip, ImportStrategy.MERGE_UPSERT, restoreProfileAndSettings = true)
        assertFalse(mergePhotoChanged)
        assertEquals("Τοπικό", repoB.getBabyProfile()?.name)
        assertTrue(photoB.files.containsKey(existingPhoto))

        // C. metadata.profile == null + REPLACE_ALL -> clears local profile & old photo only after commit succeeds
        val replacePhotoChanged = useCaseB.restoreFromBackupZip(nullProfileZip, ImportStrategy.REPLACE_ALL, restoreProfileAndSettings = true)
        assertTrue(replacePhotoChanged)
        assertNull(repoB.getBabyProfile())
        assertTrue(photoB.files.isEmpty())
    }

    // -------------------------------------------------------------------------
    // 3. CancellationException propagation (never swallowed)
    // -------------------------------------------------------------------------

    @Test
    fun `CancellationException propagates in restore with rollback, AutoBackupExecutor, and ViewModel`() = runTest(testDispatcher) {
        // A. BackupZipUseCase.restoreFromBackupZip rolls back DataStore + DB + staged photo and rethrows CancellationException
        val originalDay = sampleDay(LocalDate.of(2026, 12, 1))
        val originalSettings = BackupSettings(reminderEnabled = false, reminderIntervalDays = 14, lastDataChangeEpochMs = 100L)
        val existingPhoto = "/data/files/baby_photos/orig.jpg"
        val repo = FakeDayOneRepository().apply {
            importDayRecords(listOf(originalDay), ImportStrategy.REPLACE_ALL)
            saveBabyProfile(BabyProfile(name = "Αρχικό", photoPath = existingPhoto, isOnboardingCompleted = true))
        }
        val photoStore = P1PhotoStore().apply { files[existingPhoto] = byteArrayOf(5, 5) }
        val settings = P1SettingsStore(originalSettings)
        val useCase = BackupZipUseCase(repo, sheetsCodec, photoStore, settings, zipCodec, clockEpochMs = { 500L })
        val incoming = ParsedBackupZip(
            sheetsImport = (sheetsCodec.parse(sheetsCodec.exportToXlsx(listOf(sampleDay(LocalDate.of(2026, 12, 20))))) as SpreadsheetParseResult.Success).data,
            metadata = BackupMetadataPayload(
                exportedAtEpochMs = 200L,
                profile = BackupProfileSnapshot(name = "Νέο", hasPhoto = true),
                settings = BackupAppSettingsSnapshot(reminderEnabled = true, reminderIntervalDays = 7),
            ),
            babyPhotoBytes = validJpegHeader,
        )
        val restoreErr = runCatching {
            useCase.restoreFromBackupZip(
                parsed = incoming,
                strategy = ImportStrategy.REPLACE_ALL,
                restoreProfileAndSettings = true,
                onAfterSettingsCommitted = { throw CancellationException("cancelled mid-restore") },
            )
        }.exceptionOrNull()
        assertTrue("Expected CancellationException, got $restoreErr", restoreErr is CancellationException)
        assertEquals(originalSettings, settings.getSettings())
        assertEquals(listOf(originalDay.date), repo.getAllDayRecords().map { it.date })
        assertEquals(setOf(existingPhoto), photoStore.files.keys)

        // B. AutoBackupExecutor rethrows CancellationException from SAF write
        val execSettings = P1SettingsStore(
            BackupSettings(autoBackupEnabled = true, autoBackupTreeUri = "content://tree/backups", lastDataChangeEpochMs = 10L),
        )
        val cancelExecutor = AutoBackupExecutor(
            settingsStore = execSettings,
            backupZipUseCase = BackupZipUseCase(repo, sheetsCodec, photoStore, execSettings, zipCodec),
            safBackupStorage = P1SafGateway(writeFailure = CancellationException("cancelled write")),
        )
        val execErr = runCatching { cancelExecutor.runBackup(force = true) }.exceptionOrNull()
        assertTrue("Expected CancellationException from AutoBackupExecutor, got $execErr", execErr is CancellationException)

        // C. AutoBackupExecutor rethrows CancellationException from settings read
        val cancelSettings = P1SettingsStore(
            BackupSettings(autoBackupEnabled = true, autoBackupTreeUri = "content://tree/backups"),
            getSettingsFailure = CancellationException("cancelled read"),
        )
        val cancelReadExecutor = AutoBackupExecutor(
            settingsStore = cancelSettings,
            backupZipUseCase = useCase,
            safBackupStorage = P1SafGateway(),
        )
        val readErr = runCatching { cancelReadExecutor.runBackup(force = true) }.exceptionOrNull()
        assertTrue("Expected CancellationException from getSettings, got $readErr", readErr is CancellationException)
    }

    // -------------------------------------------------------------------------
    // 4. AutoBackupExecutor DataStore contract alignment
    // -------------------------------------------------------------------------

    @Test
    fun `AutoBackupExecutor handles non-cancellation DataStore get, record, and setError failures gracefully`() = runTest {
        val repo = FakeDayOneRepository().apply { importDayRecords(listOf(sampleDay()), ImportStrategy.REPLACE_ALL) }
        val saf = P1SafGateway()

        // A. getSettings throws IOException -> returns retryable Error instead of crashing
        val failGetSettings = P1SettingsStore(
            initial = BackupSettings(autoBackupEnabled = true, autoBackupTreeUri = "content://tree/backups"),
            getSettingsFailure = IOException("DataStore read IO error"),
            setErrorFailure = IOException("DataStore write IO error"),
        )
        val resA = AutoBackupExecutor(
            settingsStore = failGetSettings,
            backupZipUseCase = BackupZipUseCase(repo, sheetsCodec, P1PhotoStore(), failGetSettings, zipCodec),
            safBackupStorage = saf,
        ).runBackup(force = true)
        assertTrue(resA is AutoBackupRunResult.Error)
        assertTrue((resA as AutoBackupRunResult.Error).isRetryable)

        // B. recordBackupSuccess fails after SAF write -> returns Error instead of throwing
        val failRecordSettings = P1SettingsStore(
            initial = BackupSettings(autoBackupEnabled = true, autoBackupTreeUri = "content://tree/backups", lastDataChangeEpochMs = 100L),
            recordSuccessFailure = IOException("DataStore commit IO error"),
            setErrorFailure = IOException("DataStore setError IO error"),
        )
        val resB = AutoBackupExecutor(
            settingsStore = failRecordSettings,
            backupZipUseCase = BackupZipUseCase(repo, sheetsCodec, P1PhotoStore(), failRecordSettings, zipCodec),
            safBackupStorage = saf,
        ).runBackup(force = true)
        assertTrue(resB is AutoBackupRunResult.Error)
        assertTrue((resB as AutoBackupRunResult.Error).isRetryable)
        assertTrue(resB.message.contains("απέτυχε η ενημέρωση των τοπικών ρυθμίσεων"))

        // C. SAF write fails and setLastAutoBackupError also fails -> still returns original SAF Error
        val failSetErrorSettings = P1SettingsStore(
            initial = BackupSettings(autoBackupEnabled = true, autoBackupTreeUri = "content://tree/backups", lastDataChangeEpochMs = 100L),
            setErrorFailure = IOException("DataStore setError IO error"),
        )
        val resC = AutoBackupExecutor(
            settingsStore = failSetErrorSettings,
            backupZipUseCase = BackupZipUseCase(repo, sheetsCodec, P1PhotoStore(), failSetErrorSettings, zipCodec),
            safBackupStorage = P1SafGateway(writeFailure = SafBackupWriteException("SAF boom", isRetryable = true)),
        ).runBackup(force = true)
        assertTrue(resC is AutoBackupRunResult.Error)
        assertEquals("SAF boom", (resC as AutoBackupRunResult.Error).message)
    }

    // -------------------------------------------------------------------------
    // 5. Snapshot consistency, upfront size checks & non-destructive writes
    // -------------------------------------------------------------------------

    @Test
    fun `createBackupZipSnapshot retries when data changes mid-read and checks photo size before reading bytes`() = runTest {
        val repo = FakeDayOneRepository().apply {
            importDayRecords(listOf(sampleDay()), ImportStrategy.REPLACE_ALL)
            saveBabyProfile(BabyProfile(name = "Μωρό", photoPath = "/data/files/baby_photos/big.jpg", isOnboardingCompleted = true))
        }
        val bigPhotoStore = P1PhotoStore().apply {
            reportedSize = 30L * 1024L * 1024L
        }
        val settings = P1SettingsStore(BackupSettings(lastDataChangeEpochMs = 100L))
        val oversizedUseCase = BackupZipUseCase(repo, sheetsCodec, bigPhotoStore, settings, zipCodec, maxBackupZipBytes = 25L * 1024L * 1024L)
        val sizeErr = runCatching { oversizedUseCase.createBackupZipSnapshot() }.exceptionOrNull()
        assertTrue(sizeErr is BackupZipTooLargeException)
        assertEquals("Must NOT load oversized photo into memory before size check", 0, bigPhotoStore.readCalls)

        // Concurrent mutation during first snapshot read triggers a retry and produces a consistent snapshot.
        var readCount = 0
        val retrySettings = object : P1SettingsStore(BackupSettings(lastDataChangeEpochMs = 100L)) {
            override suspend fun getSettings(): BackupSettings {
                readCount++
                if (readCount == 2) {
                    recordDataChanged(200L)
                }
                return super.getSettings()
            }
        }
        val retryRepo = FakeDayOneRepository().apply {
            importDayRecords(listOf(sampleDay()), ImportStrategy.REPLACE_ALL)
        }
        val snap = BackupZipUseCase(retryRepo, sheetsCodec, P1PhotoStore(), retrySettings, zipCodec).createBackupZipSnapshot(snapshotEpochMs = 500L)
        assertEquals(200L, snap.capturedDataChangeEpochMs)
        assertTrue("Expected retry reads when data changed mid-snapshot", readCount >= 5)
    }

    @Test
    fun `NonDestructiveFileWriter avoids overwriting existing local files and refuses non-empty SAF destinations`() {
        val dir = tempFolder.newFolder("exports")
        val firstBytes = "first".toByteArray(StandardCharsets.UTF_8)
        val secondBytes = "second".toByteArray(StandardCharsets.UTF_8)

        val f1 = NonDestructiveFileWriter.writeLocalFileNonDestructively(dir, "meraproti_backup.zip", firstBytes)
        val f2 = NonDestructiveFileWriter.writeLocalFileNonDestructively(dir, "meraproti_backup.zip", secondBytes)
        assertEquals("meraproti_backup.zip", f1.name)
        assertEquals("meraproti_backup_2.zip", f2.name)
        assertArrayEquals(firstBytes, f1.readBytes())
        assertArrayEquals(secondBytes, f2.readBytes())

        var outputOpened = false
        val refuseErr = runCatching {
            NonDestructiveFileWriter.writeZipToStreamNonDestructively(
                bytes = secondBytes,
                hasExistingContent = { true },
                openOutput = {
                    outputOpened = true
                    ByteArrayOutputStream()
                },
                openInput = { ByteArrayInputStream(byteArrayOf()) },
            )
        }.exceptionOrNull()
        assertTrue(refuseErr is IOException)
        assertFalse("Must NOT open output stream when destination already has data", outputOpened)

        // Strict UTF-8 check in BackupZipCodec.decode rejects malformed UTF-8 in profile_settings.json
        val xlsx = sheetsCodec.exportToXlsx(listOf(sampleDay()))
        val out = ByteArrayOutputStream()
        ZipOutputStream(out, StandardCharsets.UTF_8).use { zip ->
            zip.putNextEntry(ZipEntry(ENTRY_HISTORY_XLSX))
            zip.write(xlsx)
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(ENTRY_PROFILE_SETTINGS_JSON))
            zip.write(byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0xFD.toByte()))
            zip.closeEntry()
        }
        assertTrue(zipCodec.decode(out.toByteArray(), sheetsCodec) is BackupZipParseResult.Error)
    }

    // -------------------------------------------------------------------------
    // 6. SAF final-name verification, temp cleanup warning & reset retry
    // -------------------------------------------------------------------------

    @Test
    fun `SafAtomicZipWriter rejects mismatched final name, reports temp cleanup failures, and detects leftover tmp on delete`() {
        val payload = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 1, 2, 3)

        // A. Provider returns a valid-format auto-backup name that does NOT match expectedFinalName -> fallback rejects too
        val mismatchedDir = P1SafDirOps(
            renameTransform = { id, _ -> SafDocEntry(id, "meraproti_autobackup_2020-01-01_000000_999.zip", 1_000L) },
            createZipOverrideName = { "meraproti_autobackup_2020-01-01_000000_888.zip" },
        )
        val mismatchErr = runCatching {
            SafAtomicZipWriter.writeAndRotate(
                dir = mismatchedDir,
                requestedFileName = "meraproti_autobackup_2026-12-20_120000_001.zip",
                zipBytes = payload,
            )
        }.exceptionOrNull()
        assertTrue(mismatchErr is SafBackupWriteException)
        assertFalse((mismatchErr as SafBackupWriteException).isRetryable)

        // B. Fallback temp delete failure and stale temp delete failure are reported in rotationWarning
        val nowMs = LocalDateTime.of(2026, 12, 20, 12, 0, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val tempFailDir = P1SafDirOps(
            renameSupported = false,
            failDeleteIds = setOf("doc_1", "stale_tmp"),
        ).apply {
            addExisting("stale_tmp", "meraproti_autobackup_2026-12-19_080000_001.tmp", byteArrayOf(1), nowMs - 2 * 3600_000L)
        }
        val writeRes = SafAtomicZipWriter.writeAndRotate(
            dir = tempFailDir,
            requestedFileName = "meraproti_autobackup_2026-12-20_120000_001.zip",
            zipBytes = payload,
            nowEpochMs = nowMs,
            zoneId = ZoneOffset.UTC,
        )
        assertNotNull(writeRes.rotationWarning)
        assertTrue(writeRes.rotationWarning!!.contains("2 προσωρινών αρχείων (.tmp)"))

        // C. deleteAutoBackupFiles fails when only a .tmp file cannot be deleted
        val tmpOnlyDir = P1SafDirOps(failDeleteIds = setOf("orphan")).apply {
            addExisting("orphan", "meraproti_autobackup_2026-12-19_080000_001.tmp", byteArrayOf(1), 100L)
        }
        val delRes = SafAtomicZipWriter.deleteAutoBackupFiles(tmpOnlyDir)
        assertTrue(delRes.isFailure)
        assertTrue((delRes.exceptionOrNull() as SafBackupWriteException).isRetryable)
        assertTrue(delRes.exceptionOrNull()!!.message!!.contains(".tmp"))
    }

    @Test
    fun `reset external backup delete retains treeUri permission until retry succeeds`() = runTest(testDispatcher) {
        val repo = FakeDayOneRepository().apply { importDayRecords(listOf(sampleDay()), ImportStrategy.REPLACE_ALL) }
        val settings = P1SettingsStore(
            BackupSettings(
                lastBackupEpochMs = 1_000L,
                reminderEnabled = true,
                autoBackupEnabled = true,
                autoBackupTreeUri = "content://tree/backups",
            ),
        )
        var deleteAttempts = 0
        val safGateway = object : P1SafGateway() {
            override suspend fun deleteAutoBackupFiles(treeUriString: String): Result<Int> {
                deleteAttempts++
                deletedTreeUris += treeUriString
                return if (deleteAttempts == 1) {
                    Result.failure(SafBackupWriteException("Temporary SAF error", isRetryable = true))
                } else {
                    Result.success(2)
                }
            }
        }
        val zipUseCase = BackupZipUseCase(repo, sheetsCodec, P1PhotoStore(), settings, zipCodec)
        val vm = DataManagementViewModel(
            spreadsheetHistoryUseCase = SpreadsheetHistoryUseCase(repo, sheetsCodec),
            archiveBackupManager = P1ExportGateway(),
            resetAllDataUseCase = ResetAllDataUseCase(repo, P1PhotoStore(), P1ExportCleaner()),
            backupSettingsStore = settings,
            backupZipUseCase = zipUseCase,
            safBackupStorage = safGateway,
            autoBackupExecutor = AutoBackupExecutor(settings, zipUseCase, safGateway),
            backupScheduler = P1Scheduler(),
        )

        var completed = false
        vm.onResetAllData(deleteExternalAutoBackups = true) { completed = true }
        advanceUntilIdle()

        assertFalse(completed)
        assertEquals(1, deleteAttempts)
        assertTrue("treeUri permission must stay held for retry", safGateway.releasedUris.isEmpty())
        assertEquals("content://tree/backups", vm.uiState.value.pendingExternalBackupCleanupTreeUri)
        assertNotNull(vm.uiState.value.externalBackupCleanupWarning)

        vm.onRetryExternalBackupCleanup { completed = true }
        advanceUntilIdle()

        assertTrue(completed)
        assertEquals(2, deleteAttempts)
        assertEquals(listOf("content://tree/backups"), safGateway.releasedUris)
        assertNull(vm.uiState.value.pendingExternalBackupCleanupTreeUri)
        assertNull(vm.uiState.value.externalBackupCleanupWarning)
        assertNull(vm.uiState.value.errorMessage)
    }
}

private class P1PhotoStore : BabyPhotoStore {
    val files = linkedMapOf<String, ByteArray>()
    var reportedSize: Long? = null
    var readCalls = 0
    private var nextId = 1

    override suspend fun importPhoto(sourceUriString: String): Result<String> =
        Result.failure(UnsupportedOperationException())

    override suspend fun importPhotoBytes(bytes: ByteArray): Result<String> {
        val path = "/data/files/baby_photos/staged_${nextId++}.jpg"
        files[path] = bytes.copyOf()
        return Result.success(path)
    }

    override suspend fun getPhotoSizeBytes(photoPath: String): Long? =
        reportedSize ?: files[photoPath]?.size?.toLong()

    override suspend fun readPhotoBytes(photoPath: String): ByteArray? {
        readCalls++
        return files[photoPath]
    }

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

private open class P1SettingsStore(
    initial: BackupSettings = BackupSettings(),
    private val getSettingsFailure: Throwable? = null,
    private val recordSuccessFailure: Throwable? = null,
    private val setErrorFailure: Throwable? = null,
) : BackupSettingsStore {
    private val state = MutableStateFlow(initial)

    override fun observeSettings(): Flow<BackupSettings> = state

    override suspend fun getSettings(): BackupSettings {
        getSettingsFailure?.let { throw it }
        return state.value
    }

    override suspend fun recordDataChanged(epochMs: Long) {
        state.value = state.value.copy(lastDataChangeEpochMs = maxOf(state.value.lastDataChangeEpochMs, epochMs))
    }

    override suspend fun recordBackupSuccess(epochMs: Long, clearAutoBackupError: Boolean) {
        recordSuccessFailure?.let { throw it }
        state.value = state.value.copy(
            lastBackupEpochMs = epochMs,
            reminderSnoozedUntilEpochMs = 0L,
            lastAutoBackupError = if (clearAutoBackupError) null else state.value.lastAutoBackupError,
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
        state.value = state.value.copy(autoBackupTreeUri = treeUri, autoBackupFolderDisplayName = displayName)
    }

    override suspend fun setLastAutoBackupError(errorMessage: String?) {
        setErrorFailure?.let { throw it }
        state.value = state.value.copy(lastAutoBackupError = errorMessage)
    }

    override suspend fun applyRestoredSettings(snapshot: BackupAppSettingsSnapshot, nowEpochMs: Long) {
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

private class P1ExportGateway : ArchiveBackupGateway {
    override suspend fun writeExportFile(bytes: ByteArray, format: SpreadsheetFileFormat, date: LocalDate): Result<ExportedArchiveFile> =
        Result.success(ExportedArchiveFile(File("/tmp/e"), Uri.EMPTY, "application/octet-stream", "e"))

    override suspend fun writeBackupZipFile(bytes: ByteArray, fileName: String): Result<ExportedArchiveFile> =
        Result.success(ExportedArchiveFile(File("/tmp/$fileName"), Uri.EMPTY, "application/zip", fileName))

    override suspend fun writeZipToUri(uri: Uri, bytes: ByteArray): Result<String> = Result.success("backup.zip")

    override suspend fun readImportBytes(uri: Uri): Result<Pair<String, ByteArray>> =
        Result.failure(UnsupportedOperationException())
}

private open class P1SafGateway(
    private val writeFailure: Throwable? = null,
) : SafBackupGateway {
    val releasedUris = mutableListOf<String>()
    val deletedTreeUris = mutableListOf<String>()

    override fun takePersistableTreePermission(treeUri: Uri): Result<String> = Result.success("Backups")

    override fun releasePersistableTreePermission(treeUriString: String?) {
        if (!treeUriString.isNullOrBlank()) releasedUris += treeUriString
    }

    override fun hasPersistedReadWritePermission(treeUri: Uri): Boolean = true

    override suspend fun writeZipWithRotation(
        treeUriString: String,
        fileName: String,
        zipBytes: ByteArray,
        maxKeep: Int,
    ): Result<SafBackupWriteResult> {
        writeFailure?.let { return Result.failure(it) }
        return Result.success(SafBackupWriteResult(fileName = fileName))
    }

    override suspend fun deleteAutoBackupFiles(treeUriString: String): Result<Int> {
        deletedTreeUris += treeUriString
        return Result.success(1)
    }
}

private class P1Scheduler : BackupScheduler {
    override fun syncSchedule(settings: BackupSettings) {}
    override fun cancelScheduledAutoBackup() {}
}

private class P1ExportCleaner : ExportFileCleaner {
    override suspend fun clearExportFiles() {}
}

private class P1SafDirOps(
    private val renameSupported: Boolean = true,
    private val renameTransform: ((id: String, requestedName: String) -> SafDocEntry)? = null,
    private val createZipOverrideName: ((String) -> String)? = null,
    private val failDeleteIds: Set<String> = emptySet(),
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
        val actualName = if (name.endsWith(".zip") && createZipOverrideName != null) {
            createZipOverrideName.invoke(name)
        } else {
            name
        }
        val modified = ++clock
        entries[id] = Stored(actualName, byteArrayOf(), modified)
        return SafDocEntry(id, actualName, modified)
    }

    override fun writeBytes(id: String, bytes: ByteArray) {
        entries.getValue(id).apply {
            this.bytes = bytes.copyOf()
            this.modified = ++clock
        }
    }

    override fun readBytes(id: String): ByteArray? = entries[id]?.bytes?.copyOf()

    override fun renameTo(id: String, newName: String): SafDocEntry? {
        if (!renameSupported) return null
        val stored = entries[id] ?: return null
        val transformed = renameTransform?.invoke(id, newName)
        if (transformed != null) {
            entries.remove(id)
            stored.name = transformed.name
            stored.modified = transformed.lastModifiedEpochMs
            entries[transformed.id] = stored
            return SafDocEntry(transformed.id, stored.name, stored.modified)
        }
        stored.name = newName
        stored.modified = ++clock
        return SafDocEntry(id, stored.name, stored.modified)
    }

    override fun delete(id: String): Boolean {
        if (id in failDeleteIds) return false
        return entries.remove(id) != null
    }
}
