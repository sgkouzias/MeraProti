package com.dayone.app

import com.dayone.app.domain.backup.BACKUP_SCHEMA_VERSION
import com.dayone.app.domain.backup.BackupAppSettingsSnapshot
import com.dayone.app.domain.backup.BackupMetadataPayload
import com.dayone.app.domain.backup.BackupProfileSnapshot
import com.dayone.app.domain.backup.BackupSettings
import com.dayone.app.domain.backup.BackupSettingsStore
import com.dayone.app.domain.backup.BackupZipCodec
import com.dayone.app.domain.backup.BackupZipParseResult
import com.dayone.app.domain.backup.ENTRY_BABY_PHOTO_JPG
import com.dayone.app.domain.backup.ENTRY_HISTORY_XLSX
import com.dayone.app.domain.backup.ENTRY_PROFILE_SETTINGS_JSON
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.sheets.GoogleSheetsCodec
import com.dayone.app.domain.sheets.ImportStrategy
import com.dayone.app.domain.sheets.SheetsParseResult
import com.dayone.app.domain.storage.BabyPhotoStore
import com.dayone.app.domain.usecase.BackupZipUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class BackupZipCodecTest {

    private val sheetsCodec = GoogleSheetsCodec()
    private val zipCodec = BackupZipCodec()

    private fun sampleRecords(): List<DayRecord> {
        val d1 = LocalDate.of(2026, 12, 10)
        return listOf(
            DayRecord(
                date = d1,
                urineCount = 6,
                stoolCount = 2,
                weightGrams = 3400f,
                isActualWeightMeasurement = true,
                feedingSlots = listOf(
                    FeedingSlot(
                        id = 1L,
                        dayDate = d1,
                        timeMinutesOfDay = 9 * 60 + 15,
                        feedingType = FeedingType.MIXED,
                        amountMl = 45,
                        note = "ήρεμο πρωινό τάισμα",
                    ),
                ),
            ),
        )
    }

    @Test
    fun `create and extract zip with baby_photo keeps history xlsx valid and restores metadata`() = runTest {
        val sourceRepo = FakeDayOneRepository()
        sourceRepo.importDayRecords(sampleRecords(), ImportStrategy.REPLACE_ALL)
        val photoBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)
        val sourcePhotos = ZipTestBabyPhotoStore().apply {
            files["/data/files/baby_photos/baby.jpg"] = photoBytes
        }
        sourceRepo.saveBabyProfile(
            BabyProfile(
                name = "Σοφία",
                gender = BabyGender.GIRL,
                birthDate = LocalDate.of(2026, 12, 1),
                isOnboardingCompleted = true,
                photoPath = "/data/files/baby_photos/baby.jpg",
                recordAlertsEnabled = false,
            ),
        )
        val sourceSettings = InMemoryBackupSettingsStore(
            BackupSettings(
                reminderEnabled = true,
                reminderIntervalDays = 14,
                autoBackupEnabled = true,
                autoBackupIntervalDays = 30,
            ),
        )

        val sourceUseCase = BackupZipUseCase(
            repository = sourceRepo,
            sheetsCodec = sheetsCodec,
            photoStore = sourcePhotos,
            settingsStore = sourceSettings,
            zipCodec = zipCodec,
            clockEpochMs = { 1_766_100_000_000L },
        )

        val zipBytes = sourceUseCase.createBackupZip()
        val entryNames = listZipEntryNames(zipBytes)
        assertEquals(
            setOf(ENTRY_HISTORY_XLSX, ENTRY_PROFILE_SETTINGS_JSON, ENTRY_BABY_PHOTO_JPG),
            entryNames,
        )
        assertTrue(sourceUseCase.isBackupZip(zipBytes))

        // Raw XLSX must NOT be misclassified as a backup .zip
        val rawXlsx = sheetsCodec.exportToXlsx(sampleRecords())
        assertFalse(sourceUseCase.isBackupZip(rawXlsx))

        // Verify history.xlsx entry inside zip parses identically via GoogleSheetsCodec
        val innerXlsx = readZipEntry(zipBytes, ENTRY_HISTORY_XLSX)
        assertNotNull(innerXlsx)
        assertTrue(sheetsCodec.parse(innerXlsx!!) is SheetsParseResult.Success)

        val parsedResult = sourceUseCase.parseBackupZip(zipBytes)
        assertTrue(parsedResult is BackupZipParseResult.Success)
        val parsed = (parsedResult as BackupZipParseResult.Success).data
        assertEquals(1, parsed.sheetsImport.records.size)
        assertEquals(BACKUP_SCHEMA_VERSION, parsed.metadata?.backupSchemaVersion)
        assertEquals("Σοφία", parsed.metadata?.profile?.name)
        assertEquals(BabyGender.GIRL, parsed.metadata?.profile?.gender)
        assertEquals(LocalDate.of(2026, 12, 1), parsed.metadata?.profile?.birthDate)
        assertEquals(false, parsed.metadata?.profile?.recordAlertsEnabled)
        assertEquals(true, parsed.metadata?.settings?.reminderEnabled)
        assertEquals(14, parsed.metadata?.settings?.reminderIntervalDays)
        assertEquals(30, parsed.metadata?.settings?.autoBackupIntervalDays)
        assertArrayEquals(photoBytes, parsed.babyPhotoBytes)

        // Restore into a fresh repository including profile & photo
        val targetRepo = FakeDayOneRepository()
        val targetPhotos = ZipTestBabyPhotoStore()
        val targetSettings = InMemoryBackupSettingsStore(
            BackupSettings(autoBackupTreeUri = "content://tree/backups"),
        )
        val targetUseCase = BackupZipUseCase(
            repository = targetRepo,
            sheetsCodec = sheetsCodec,
            photoStore = targetPhotos,
            settingsStore = targetSettings,
            zipCodec = zipCodec,
        )
        val photoChanged = targetUseCase.restoreFromBackupZip(
            parsed = parsed,
            strategy = ImportStrategy.REPLACE_ALL,
            restoreProfileAndSettings = true,
        )
        assertTrue(photoChanged)
        assertEquals(1, targetRepo.getAllDayRecords().size)
        val restoredProfile = targetRepo.getBabyProfile()
        assertNotNull(restoredProfile)
        assertEquals("Σοφία", restoredProfile?.name)
        assertNotNull(restoredProfile?.photoPath)
        assertArrayEquals(photoBytes, targetPhotos.files[restoredProfile?.photoPath])
        assertTrue(targetSettings.getSettings().reminderEnabled)
        assertEquals(14, targetSettings.getSettings().reminderIntervalDays)
        assertEquals(30, targetSettings.getSettings().autoBackupIntervalDays)
        assertTrue(targetSettings.getSettings().autoBackupEnabled)
    }

    @Test
    fun `create and extract zip without baby_photo omits baby_photo entry`() = runTest {
        val repo = FakeDayOneRepository()
        repo.importDayRecords(sampleRecords(), ImportStrategy.REPLACE_ALL)
        repo.saveBabyProfile(
            BabyProfile(
                name = "Γιώργος",
                gender = BabyGender.BOY,
                isOnboardingCompleted = true,
                photoPath = null,
            ),
        )
        val useCase = BackupZipUseCase(
            repository = repo,
            sheetsCodec = sheetsCodec,
            photoStore = ZipTestBabyPhotoStore(),
            settingsStore = InMemoryBackupSettingsStore(),
            zipCodec = zipCodec,
            clockEpochMs = { 1_766_100_000_000L },
        )

        val zipBytes = useCase.createBackupZip()
        val entryNames = listZipEntryNames(zipBytes)
        assertEquals(setOf(ENTRY_HISTORY_XLSX, ENTRY_PROFILE_SETTINGS_JSON), entryNames)
        assertFalse(entryNames.contains(ENTRY_BABY_PHOTO_JPG))

        val parsed = (useCase.parseBackupZip(zipBytes) as BackupZipParseResult.Success).data
        assertNull(parsed.babyPhotoBytes)
        assertEquals("Γιώργος", parsed.metadata?.profile?.name)
        assertFalse(parsed.metadata?.profile?.hasPhoto == true)
    }

    @Test
    fun `decode rejects unsupported schema version and path traversal`() {
        val xlsx = sheetsCodec.exportToXlsx(sampleRecords())
        val badSchemaBytes = zipCodec.encode(
            historyXlsxBytes = xlsx,
            metadata = BackupMetadataPayload(
                backupSchemaVersion = 99,
                exportedAtEpochMs = 0L,
                profile = BackupProfileSnapshot(name = "Test"),
                settings = BackupAppSettingsSnapshot(),
            ),
        )
        val badSchemaResult = zipCodec.decode(badSchemaBytes, sheetsCodec)
        assertTrue(badSchemaResult is BackupZipParseResult.Error)

        val traversalZip = buildZip(
            mapOf(
                "../evil.txt" to "oops".toByteArray(StandardCharsets.UTF_8),
                ENTRY_HISTORY_XLSX to xlsx,
            ),
        )
        val traversalResult = zipCodec.decode(traversalZip, sheetsCodec)
        assertTrue(traversalResult is BackupZipParseResult.Error)
    }

    @Test
    fun `restore with restoreProfileAndSettings false keeps existing profile untouched`() = runTest {
        val targetRepo = FakeDayOneRepository()
        targetRepo.saveBabyProfile(
            BabyProfile(name = "Υπάρχον", gender = BabyGender.BOY, isOnboardingCompleted = true),
        )
        val targetSettings = InMemoryBackupSettingsStore(
            BackupSettings(reminderEnabled = false, reminderIntervalDays = 7),
        )
        val xlsx = sheetsCodec.exportToXlsx(sampleRecords())
        val zipBytes = zipCodec.encode(
            historyXlsxBytes = xlsx,
            metadata = BackupMetadataPayload(
                exportedAtEpochMs = 100L,
                profile = BackupProfileSnapshot(name = "Νέο", gender = BabyGender.GIRL),
                settings = BackupAppSettingsSnapshot(reminderEnabled = true, reminderIntervalDays = 30),
            ),
        )
        val useCase = BackupZipUseCase(
            repository = targetRepo,
            sheetsCodec = sheetsCodec,
            photoStore = ZipTestBabyPhotoStore(),
            settingsStore = targetSettings,
            zipCodec = zipCodec,
        )
        val parsed = (useCase.parseBackupZip(zipBytes) as BackupZipParseResult.Success).data
        val photoChanged = useCase.restoreFromBackupZip(
            parsed = parsed,
            strategy = ImportStrategy.REPLACE_ALL,
            restoreProfileAndSettings = false,
        )
        assertFalse(photoChanged)
        assertEquals(1, targetRepo.getAllDayRecords().size)
        assertEquals("Υπάρχον", targetRepo.getBabyProfile()?.name)
        assertFalse(targetSettings.getSettings().reminderEnabled)
        assertEquals(7, targetSettings.getSettings().reminderIntervalDays)
    }

    private fun listZipEntryNames(zipBytes: ByteArray): Set<String> {
        val names = linkedSetOf<String>()
        ZipInputStream(ByteArrayInputStream(zipBytes), StandardCharsets.UTF_8).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                names.add(entry.name)
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return names
    }

    private fun readZipEntry(zipBytes: ByteArray, targetName: String): ByteArray? {
        ZipInputStream(ByteArrayInputStream(zipBytes), StandardCharsets.UTF_8).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (entry.name == targetName) {
                    val out = ByteArrayOutputStream()
                    zip.copyTo(out)
                    return out.toByteArray()
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return null
    }

    private fun buildZip(entries: Map<String, ByteArray>): ByteArray {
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
}

private class ZipTestBabyPhotoStore : BabyPhotoStore {
    val files = linkedMapOf<String, ByteArray>()
    private var nextId = 1

    override suspend fun importPhoto(sourceUriString: String): Result<String> =
        Result.failure(UnsupportedOperationException())

    override suspend fun readPhotoBytes(photoPath: String): ByteArray? = files[photoPath]

    override suspend fun importPhotoBytes(bytes: ByteArray): Result<String> {
        val path = "/data/files/baby_photos/restored_${nextId++}.jpg"
        files[path] = bytes.copyOf()
        return Result.success(path)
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

private class InMemoryBackupSettingsStore(
    initial: BackupSettings = BackupSettings(),
) : BackupSettingsStore {
    private val state = MutableStateFlow(initial)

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
        )
    }

    override suspend fun setLastAutoBackupError(errorMessage: String?) {
        state.value = state.value.copy(lastAutoBackupError = errorMessage)
    }

    override suspend fun applyRestoredSettings(
        snapshot: BackupAppSettingsSnapshot,
        nowEpochMs: Long,
    ) {
        val hasLocalTree = !state.value.autoBackupTreeUri.isNullOrBlank()
        state.value = state.value.copy(
            reminderEnabled = snapshot.reminderEnabled,
            reminderIntervalDays = snapshot.reminderIntervalDays,
            autoBackupIntervalDays = snapshot.autoBackupIntervalDays,
            autoBackupEnabled = hasLocalTree && snapshot.autoBackupEnabled,
            lastDataChangeEpochMs = maxOf(state.value.lastDataChangeEpochMs, nowEpochMs),
        )
    }

    override suspend fun onAllDataReset() {
        state.value = BackupSettings()
    }
}
