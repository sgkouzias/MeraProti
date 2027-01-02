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
import com.dayone.app.domain.spreadsheet.SpreadsheetExportFormatter
import com.dayone.app.domain.spreadsheet.ImportStrategy
import com.dayone.app.domain.spreadsheet.SpreadsheetParseResult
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

    private val sheetsCodec = SpreadsheetExportFormatter()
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

        // Verify history.xlsx entry inside zip parses identically via SpreadsheetExportFormatter
        val innerXlsx = readZipEntry(zipBytes, ENTRY_HISTORY_XLSX)
        assertNotNull(innerXlsx)
        assertTrue(sheetsCodec.parse(innerXlsx!!) is SpreadsheetParseResult.Success)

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
            listOf(
                "../evil.txt" to "oops".toByteArray(StandardCharsets.UTF_8),
                ENTRY_HISTORY_XLSX to xlsx,
            ),
        )
        val traversalResult = zipCodec.decode(traversalZip, sheetsCodec)
        assertTrue(traversalResult is BackupZipParseResult.Error)
    }

    @Test
    fun `decode rejects unknown entries, duplicate entries, directory entries, and non-JPEG photos`() {
        val xlsx = sheetsCodec.exportToXlsx(sampleRecords())
        val validJson = com.dayone.app.domain.backup.BackupJsonCodec.encode(
            BackupMetadataPayload(
                exportedAtEpochMs = 1_000L,
                profile = BackupProfileSnapshot(name = "Μαρία", hasPhoto = false),
                settings = BackupAppSettingsSnapshot(),
            ),
        ).toByteArray(StandardCharsets.UTF_8)

        // 1. Unknown entry
        val unknownZip = buildZip(
            listOf(
                ENTRY_HISTORY_XLSX to xlsx,
                ENTRY_PROFILE_SETTINGS_JSON to validJson,
                "extra.txt" to "nope".toByteArray(StandardCharsets.UTF_8),
            ),
        )
        assertTrue(zipCodec.decode(unknownZip, sheetsCodec) is BackupZipParseResult.Error)

        // 2. Exact duplicate entry (rename placeholder to same name inside raw ZIP bytes)
        val duplicateZip = replaceBytes(
            buildZip(
                listOf(
                    ENTRY_HISTORY_XLSX to xlsx,
                    ENTRY_PROFILE_SETTINGS_JSON to validJson,
                    "profile_settings.jsox" to validJson,
                ),
            ),
            "profile_settings.jsox".toByteArray(StandardCharsets.UTF_8),
            ENTRY_PROFILE_SETTINGS_JSON.toByteArray(StandardCharsets.UTF_8),
        )
        assertTrue(zipCodec.decode(duplicateZip, sheetsCodec) is BackupZipParseResult.Error)

        // 3. Case-variant duplicate entry
        val caseDuplicateZip = buildZip(
            listOf(
                ENTRY_HISTORY_XLSX to xlsx,
                ENTRY_PROFILE_SETTINGS_JSON to validJson,
                "PROFILE_SETTINGS.JSON" to validJson,
            ),
        )
        assertTrue(zipCodec.decode(caseDuplicateZip, sheetsCodec) is BackupZipParseResult.Error)

        // 4. Directory entry
        val dirOut = ByteArrayOutputStream()
        ZipOutputStream(dirOut, StandardCharsets.UTF_8).use { zip ->
            zip.putNextEntry(ZipEntry("subdir/"))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(ENTRY_HISTORY_XLSX))
            zip.write(xlsx)
            zip.closeEntry()
        }
        assertTrue(zipCodec.decode(dirOut.toByteArray(), sheetsCodec) is BackupZipParseResult.Error)

        // 5. PNG bytes disguised as baby_photo.jpg
        val pngMagic = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val fakePhotoJson = com.dayone.app.domain.backup.BackupJsonCodec.encode(
            BackupMetadataPayload(
                exportedAtEpochMs = 1_000L,
                profile = BackupProfileSnapshot(name = "Μαρία", hasPhoto = true),
                settings = BackupAppSettingsSnapshot(),
            ),
        ).toByteArray(StandardCharsets.UTF_8)
        val fakeJpegZip = buildZip(
            listOf(
                ENTRY_HISTORY_XLSX to xlsx,
                ENTRY_PROFILE_SETTINGS_JSON to fakePhotoJson,
                ENTRY_BABY_PHOTO_JPG to pngMagic,
            ),
        )
        assertTrue(zipCodec.decode(fakeJpegZip, sheetsCodec) is BackupZipParseResult.Error)
    }

    @Test
    fun `BackupJsonCodec rejects deep JSON, duplicate keys, schema 1_9, and invalid profile or settings fields`() {
        fun decode(json: String, referenceYear: Int = 2026) =
            com.dayone.app.domain.backup.BackupJsonCodec.decode(json, referenceYear)
        val ErrorClass = com.dayone.app.domain.backup.BackupMetadataDecodeResult.Error::class.java

        // 1. Deeply nested JSON object (> 32)
        val deepObj = "{".repeat(40) + "\"a\":1" + "}".repeat(40)
        assertTrue(ErrorClass.isInstance(decode(deepObj)))

        // 2. Deeply nested JSON array inside object (> 32)
        val deepArr = "{\"backupSchemaVersion\":1,\"profile\":null,\"settings\":{}}"
        assertTrue(decode(deepArr) is com.dayone.app.domain.backup.BackupMetadataDecodeResult.Success)
        val deepNestedArr = "{\"backupSchemaVersion\":1,\"extra\":" + "[".repeat(40) + "]".repeat(40) + "}"
        assertTrue(ErrorClass.isInstance(decode(deepNestedArr)))

        // 3. Duplicate key
        val dupKey = """{"backupSchemaVersion":1,"backupSchemaVersion":1}"""
        assertTrue(ErrorClass.isInstance(decode(dupKey)))

        // 4. Fractional schema versions 1.9 and 1.0 and string "1"
        assertTrue(ErrorClass.isInstance(decode("""{"backupSchemaVersion":1.9,"profile":null,"settings":{}}""")))
        assertTrue(ErrorClass.isInstance(decode("""{"backupSchemaVersion":1.0,"profile":null,"settings":{}}""")))
        assertTrue(ErrorClass.isInstance(decode("""{"backupSchemaVersion":"1","profile":null,"settings":{}}""")))

        // 5. Negative exportedAtEpochMs
        assertTrue(ErrorClass.isInstance(decode("""{"backupSchemaVersion":1,"exportedAtEpochMs":-1,"profile":null,"settings":{}}""")))

        // 6. Baby name > 80 chars & control char & non-string
        val longName = "α".repeat(81)
        assertTrue(ErrorClass.isInstance(decode("""{"backupSchemaVersion":1,"profile":{"name":"$longName"},"settings":{}}""")))
        assertTrue(ErrorClass.isInstance(decode("""{"backupSchemaVersion":1,"profile":{"name":"bad\nname"},"settings":{}}""")))
        assertTrue(ErrorClass.isInstance(decode("""{"backupSchemaVersion":1,"profile":{"name":123},"settings":{}}""")))

        // 7. Invalid gender & birthDate & extreme year & non-boolean flag
        assertTrue(ErrorClass.isInstance(decode("""{"backupSchemaVersion":1,"profile":{"name":"ok","gender":"UNKNOWN"},"settings":{}}""")))
        assertTrue(ErrorClass.isInstance(decode("""{"backupSchemaVersion":1,"profile":{"name":"ok","birthDate":"2026-13-40"},"settings":{}}""")))
        assertTrue(ErrorClass.isInstance(decode("""{"backupSchemaVersion":1,"profile":{"name":"ok","birthDate":"1999-12-31"},"settings":{}}""", referenceYear = 2026)))
        assertTrue(ErrorClass.isInstance(decode("""{"backupSchemaVersion":1,"profile":{"name":"ok","birthDate":"2028-01-01"},"settings":{}}""", referenceYear = 2026)))
        assertTrue(ErrorClass.isInstance(decode("""{"backupSchemaVersion":1,"profile":{"name":"ok","hasPhoto":"yes"},"settings":{}}""")))

        // 8. Unknown fields rejected at root, profile, and settings
        assertTrue(ErrorClass.isInstance(decode("""{"backupSchemaVersion":1,"extra":1,"profile":null,"settings":{}}""")))
        assertTrue(ErrorClass.isInstance(decode("""{"backupSchemaVersion":1,"profile":{"name":"ok","photoPath":"/evil"},"settings":{}}""")))
        assertTrue(ErrorClass.isInstance(decode("""{"backupSchemaVersion":1,"profile":null,"settings":{"unknownFlag":true}}""")))

        // 9. Raw unescaped control characters and unpaired UTF-16 surrogates rejected; valid pair accepted
        assertTrue(ErrorClass.isInstance(decode("{\"backupSchemaVersion\":1,\"profile\":{\"name\":\"bad\nname\"},\"settings\":{}}")))
        assertTrue(ErrorClass.isInstance(decode("{\"backupSchemaVersion\":1,\"profile\":{\"name\":\"bad\u0000name\"},\"settings\":{}}")))
        assertTrue(ErrorClass.isInstance(decode("{\"backupSchemaVersion\":1,\"profile\":{\"name\":\"bad\tname\"},\"settings\":{}}")))
        assertTrue(ErrorClass.isInstance(decode("""{"backupSchemaVersion":1,"profile":{"name":"\uD83D"},"settings":{}}""")))
        assertTrue(ErrorClass.isInstance(decode("""{"backupSchemaVersion":1,"profile":{"name":"\uDC76"},"settings":{}}""")))
        assertTrue(ErrorClass.isInstance(decode("""{"backupSchemaVersion":1,"profile":{"name":"\uD83D\u0041"},"settings":{}}""")))
        assertTrue(ErrorClass.isInstance(decode("{\"backupSchemaVersion\":1,\"profile\":{\"name\":\"\uD83D\"},\"settings\":{}}")))
        assertTrue(ErrorClass.isInstance(decode("{\"backupSchemaVersion\":1,\"profile\":{\"name\":\"\uDC76\"},\"settings\":{}}")))
        val validEmoji = decode("""{"backupSchemaVersion":1,"profile":{"name":"Μωρό \uD83D\uDC76"},"settings":{}}""")
        assertTrue(validEmoji is com.dayone.app.domain.backup.BackupMetadataDecodeResult.Success)
        assertEquals(
            "Μωρό \uD83D\uDC76",
            (validEmoji as com.dayone.app.domain.backup.BackupMetadataDecodeResult.Success).payload.profile?.name,
        )

        // 10. Invalid settings type / interval
        assertTrue(ErrorClass.isInstance(decode("""{"backupSchemaVersion":1,"profile":null,"settings":"invalid"}""")))
        assertTrue(ErrorClass.isInstance(decode("""{"backupSchemaVersion":1,"profile":null,"settings":{"reminderIntervalDays":0}}""")))
        assertTrue(ErrorClass.isInstance(decode("""{"backupSchemaVersion":1,"profile":null,"settings":{"reminderIntervalDays":7.5}}""")))
        assertTrue(ErrorClass.isInstance(decode("""{"backupSchemaVersion":1,"profile":null,"settings":{"autoBackupEnabled":"true"}}""")))

        // Boundary valid: 80-char name and birth year 2000 & ref+1 pass
        val okName = "α".repeat(80)
        assertTrue(
            decode("""{"backupSchemaVersion":1,"exportedAtEpochMs":0,"profile":{"name":"$okName","gender":"GIRL","birthDate":"2000-01-01","hasPhoto":false},"settings":{"reminderEnabled":true,"reminderIntervalDays":7}}""", referenceYear = 2026)
                is com.dayone.app.domain.backup.BackupMetadataDecodeResult.Success,
        )
        assertTrue(
            decode("""{"backupSchemaVersion":1,"exportedAtEpochMs":0,"profile":{"name":"ok","gender":"GIRL","birthDate":"2027-12-31","hasPhoto":false},"settings":{}}""", referenceYear = 2026)
                is com.dayone.app.domain.backup.BackupMetadataDecodeResult.Success,
        )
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

    private fun buildZip(entries: List<Pair<String, ByteArray>>): ByteArray {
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

    private fun replaceBytes(source: ByteArray, target: ByteArray, replacement: ByteArray): ByteArray {
        require(target.size == replacement.size)
        val copy = source.copyOf()
        var i = 0
        while (i <= copy.size - target.size) {
            var matched = true
            for (j in target.indices) {
                if (copy[i + j] != target[j]) {
                    matched = false
                    break
                }
            }
            if (matched) {
                System.arraycopy(replacement, 0, copy, i, replacement.size)
                i += target.size
            } else {
                i++
            }
        }
        return copy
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

    override suspend fun restoreExactSettings(snapshot: BackupSettings) {
        state.value = snapshot
    }

    override suspend fun onAllDataReset() {
        state.value = BackupSettings()
    }
}
