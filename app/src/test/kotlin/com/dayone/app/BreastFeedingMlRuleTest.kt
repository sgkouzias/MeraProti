package com.dayone.app

import com.dayone.app.data.local.entity.FeedingSlotEntity
import com.dayone.app.data.mapper.toDomain
import com.dayone.app.data.mapper.toEntity
import com.dayone.app.domain.backup.BackupAppSettingsSnapshot
import com.dayone.app.domain.backup.BackupSettings
import com.dayone.app.domain.backup.BackupSettingsStore
import com.dayone.app.domain.backup.ParsedBackupZip
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.effectiveSupplementMl
import com.dayone.app.domain.model.sanitizeForPersistence
import com.dayone.app.domain.spreadsheet.SpreadsheetExportFormatter
import com.dayone.app.domain.spreadsheet.SpreadsheetSchema
import com.dayone.app.domain.spreadsheet.ImportStrategy
import com.dayone.app.domain.spreadsheet.ParsedSpreadsheetImport
import com.dayone.app.domain.spreadsheet.SpreadsheetFileFormat
import com.dayone.app.domain.spreadsheet.SpreadsheetParseResult
import com.dayone.app.domain.storage.BabyPhotoStore
import com.dayone.app.domain.usecase.BackupZipUseCase
import com.dayone.app.domain.usecase.ManageFeedingSlotUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.usecase.SaveDayRecordUseCase
import com.dayone.app.domain.usecase.SaveRecordResult
import com.dayone.app.domain.usecase.SlotResult
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.domain.validation.ValidationError
import com.dayone.app.domain.validation.ValidationResult
import com.dayone.app.ui.dayentry.DayEntryViewModel
import com.dayone.app.ui.dayentry.hasFeedingSlotUnsavedChanges
import com.dayone.app.ui.util.GreekFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class BreastFeedingMlRuleTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val day = LocalDate.of(2026, 12, 20)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `validator and use cases reject positive ml on breast feeding and sanitize zero to null`() = runTest {
        val validator = DayOneValidator()
        val repo = FakeDayOneRepository()
        val manageSlot = ManageFeedingSlotUseCase(repo, validator)
        val saveDayRecord = SaveDayRecordUseCase(repo, validator)

        val invalidSlot = FeedingSlot(
            dayDate = day,
            timeMinutesOfDay = 8 * 60,
            feedingType = FeedingType.BREAST,
            amountMl = 30,
        )
        assertEquals(
            ValidationResult.Invalid(ValidationError.BREAST_FEEDING_ML_NOT_ALLOWED),
            validator.validateSlotFields(invalidSlot),
        )
        assertEquals(
            SlotResult.Error(ValidationError.BREAST_FEEDING_ML_NOT_ALLOWED),
            manageSlot.addSlot(invalidSlot),
        )
        assertEquals(
            SaveRecordResult.Error(ValidationError.BREAST_FEEDING_ML_NOT_ALLOWED),
            saveDayRecord(DayRecord(date = day, feedingSlots = listOf(invalidSlot))),
        )
        assertEquals(0, repo.getSlotCountForDay(day))

        // Zero amountMl on BREAST stays accepted for legacy compatibility and sanitizes to null
        val zeroBreast = FeedingSlot(
            dayDate = day,
            timeMinutesOfDay = 9 * 60,
            feedingType = FeedingType.BREAST,
            amountMl = 0,
            note = "  αριστερό  ",
        )
        assertEquals(ValidationResult.Valid, validator.validateSlotFields(zeroBreast))
        assertEquals(SlotResult.Success, manageSlot.addSlot(zeroBreast))
        val saved = repo.observeDayRecord(day).first()!!.feedingSlots.single()
        assertNull(saved.amountMl)
        assertEquals("αριστερό", saved.note)

        // Null amountMl on BREAST is valid
        assertEquals(
            SlotResult.Success,
            manageSlot.addSlot(
                FeedingSlot(
                    dayDate = day,
                    timeMinutesOfDay = 10 * 60,
                    feedingType = FeedingType.BREAST,
                    amountMl = null,
                ),
            ),
        )

        // Reject updating an existing slot to BREAST with positive ml
        assertEquals(
            SlotResult.Error(ValidationError.BREAST_FEEDING_ML_NOT_ALLOWED),
            manageSlot.updateSlot(saved.copy(feedingType = FeedingType.BREAST, amountMl = 40)),
        )

        // Greek error message is defined cleanly
        assertEquals(
            "Η ποσότητα σε ml δεν επιτρέπεται στον μητρικό θηλασμό.",
            GreekFormatters.validationErrorMessage(ValidationError.BREAST_FEEDING_ML_NOT_ALLOWED),
        )
    }

    @Test
    fun `DayEntryViewModel sanitizes ml when creating editing and switching types to breast`() = runTest {
        val repo = FakeDayOneRepository()
        val vm = DayEntryViewModel(
            initialDate = day,
            repository = repo,
            manageFeedingSlot = ManageFeedingSlotUseCase(repo),
            saveDayRecord = SaveDayRecordUseCase(repo),
            resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
        )

        // Create BREAST with stale raw "50" -> sanitized to null and total stays 0
        vm.onOpenAddSlotDialog()
        vm.onSaveSlot(
            timeMinutesOfDay = 8 * 60,
            feedingType = FeedingType.BREAST,
            amountMlRaw = "50",
            note = "πρωινό",
        )
        assertNull(vm.uiState.value.validationMessage)
        assertEquals(1, vm.uiState.value.feedingSlots.size)
        assertNull(vm.uiState.value.feedingSlots.single().amountMl)
        assertEquals(0, vm.uiState.value.totalSupplementMl)

        // Create SUPPLEMENT with 60 ml
        vm.onOpenAddSlotDialog()
        vm.onSaveSlot(
            timeMinutesOfDay = 11 * 60,
            feedingType = FeedingType.SUPPLEMENT,
            amountMlRaw = "60",
            note = "",
        )
        assertEquals(60, vm.uiState.value.totalSupplementMl)

        // Edit SUPPLEMENT (60 ml) and switch to BREAST even with stale "60" raw string -> clears ml
        val suppSlot = vm.uiState.value.feedingSlots.first { it.feedingType == FeedingType.SUPPLEMENT }
        vm.onOpenEditSlotDialog(suppSlot)
        vm.onSaveSlot(
            timeMinutesOfDay = suppSlot.timeMinutesOfDay,
            feedingType = FeedingType.BREAST,
            amountMlRaw = "60",
            note = "άλλαξε",
        )
        val switchedToBreast = vm.uiState.value.feedingSlots.first { it.id == suppSlot.id }
        assertEquals(FeedingType.BREAST, switchedToBreast.feedingType)
        assertNull(switchedToBreast.amountMl)
        assertEquals(0, vm.uiState.value.totalSupplementMl)

        // Switch back to MIXED with 30 ml -> stores 30 ml
        vm.onOpenEditSlotDialog(switchedToBreast)
        vm.onSaveSlot(
            timeMinutesOfDay = switchedToBreast.timeMinutesOfDay,
            feedingType = FeedingType.MIXED,
            amountMlRaw = "30",
            note = "",
        )
        val switchedToMixed = vm.uiState.value.feedingSlots.first { it.id == suppSlot.id }
        assertEquals(FeedingType.MIXED, switchedToMixed.feedingType)
        assertEquals(30, switchedToMixed.amountMl)
        assertEquals(30, vm.uiState.value.totalSupplementMl)
    }

    @Test
    fun `hasFeedingSlotUnsavedChanges handles breast ml clearing rules`() {
        val cleanBreast = FeedingSlot(
            id = 1L,
            dayDate = day,
            timeMinutesOfDay = 9 * 60,
            feedingType = FeedingType.BREAST,
            amountMl = null,
            note = "",
        )
        assertFalse(
            hasFeedingSlotUnsavedChanges(
                initialSlot = cleanBreast,
                hourText = "09",
                minuteText = "00",
                selectedType = FeedingType.BREAST,
                amountMlRaw = "50",
                note = "",
            ),
        )

        val legacyBreastWithMl = cleanBreast.copy(amountMl = 40)
        assertTrue(
            hasFeedingSlotUnsavedChanges(
                initialSlot = legacyBreastWithMl,
                hourText = "09",
                minuteText = "00",
                selectedType = FeedingType.BREAST,
                amountMlRaw = "",
                note = "",
            ),
        )

        val mixedWithMl = cleanBreast.copy(feedingType = FeedingType.MIXED, amountMl = 60)
        assertTrue(
            hasFeedingSlotUnsavedChanges(
                initialSlot = mixedWithMl,
                hourText = "09",
                minuteText = "00",
                selectedType = FeedingType.BREAST,
                amountMlRaw = "60",
                note = "",
            ),
        )
    }

    @Test
    fun `legacy breast records map safely ignore ml in totals and export zero ml`() {
        val legacyEntity = FeedingSlotEntity(
            id = 7L,
            dayDate = day.toString(),
            timeMinutesOfDay = 10 * 60,
            feedingType = FeedingType.BREAST.name,
            amountMl = 45,
            note = "παλιά εγγραφή",
        )
        val mapped = legacyEntity.toDomain()
        assertEquals(FeedingType.BREAST, mapped.feedingType)
        assertNull(mapped.amountMl)
        assertEquals(0, mapped.effectiveSupplementMl)
        assertNull(mapped.copy(amountMl = 45).toEntity().amountMl)
        assertNull(mapped.copy(amountMl = 45).sanitizeForPersistence().amountMl)

        val legacyInMemorySlot = FeedingSlot(
            id = 8L,
            dayDate = day,
            timeMinutesOfDay = 12 * 60,
            feedingType = FeedingType.BREAST,
            amountMl = 45,
        )
        val record = DayRecord(date = day, feedingSlots = listOf(legacyInMemorySlot))
        assertEquals(0, record.supplementMl)
        assertEquals(0, legacyInMemorySlot.effectiveSupplementMl)

        val codec = SpreadsheetExportFormatter(ResolveWeightCarryForwardUseCase())
        val csvBytes = codec.exportToCsv(listOf(record))
        val csvText = csvBytes.toString(StandardCharsets.UTF_8)
        assertTrue(csvText.contains("$day,1,12:00,0,Μητρικός"))
        val csvParsed = codec.parse(csvBytes)
        assertTrue(csvParsed is SpreadsheetParseResult.Success)
        assertNull((csvParsed as SpreadsheetParseResult.Success).data.records.single().feedingSlots.single().amountMl)

        val xlsxBytes = codec.exportToXlsx(listOf(record))
        val xlsxParsed = codec.parse(xlsxBytes)
        assertTrue(xlsxParsed is SpreadsheetParseResult.Success)
        assertNull((xlsxParsed as SpreadsheetParseResult.Success).data.records.single().feedingSlots.single().amountMl)
    }

    @Test
    fun `csv xlsx and snapshot backup import reject breast rows with positive ml without mutating state`() = runTest {
        val codec = SpreadsheetExportFormatter(ResolveWeightCarryForwardUseCase())
        val invalidCsv = buildString {
            appendLine("[${SpreadsheetSchema.SHEET_DAILY_SUMMARY}]")
            appendLine(SpreadsheetSchema.DAILY_SUMMARY_HEADERS.joinToString(","))
            appendLine("$day,Ναι,1,40,3,1,3400,Ναι")
            appendLine()
            appendLine("[${SpreadsheetSchema.SHEET_FEEDING_SLOTS}]")
            appendLine(SpreadsheetSchema.FEEDING_SLOTS_HEADERS.joinToString(","))
            appendLine("$day,1,08:00,40,Μητρικός")
        }.toByteArray(StandardCharsets.UTF_8)

        val csvResult = codec.parse(invalidCsv)
        assertTrue(csvResult is SpreadsheetParseResult.Error)
        assertTrue((csvResult as SpreadsheetParseResult.Error).message.contains("μητρικό"))

        // XLSX with explicit BREAST + 40 ml rejected as well
        val invalidXlsx = buildInvalidBreastMlXlsx(day.toString())
        val xlsxResult = codec.parse(invalidXlsx)
        assertTrue(xlsxResult is SpreadsheetParseResult.Error)

        // BackupZipUseCase pre-flight validation rejects legacy/crafted snapshot without modifying repo
        val repo = FakeDayOneRepository()
        val existingRecord = DayRecord(date = day.minusDays(1), urineCount = 4)
        repo.saveDayRecord(existingRecord)
        val settingsStore = NoOpBackupSettingsStore()
        val backupUseCase = BackupZipUseCase(
            repository = repo,
            sheetsCodec = codec,
            photoStore = BreastRuleNoOpPhotoStore(),
            settingsStore = settingsStore,
        )
        val invalidParsed = ParsedBackupZip(
            sheetsImport = ParsedSpreadsheetImport(
                format = SpreadsheetFileFormat.XLSX,
                records = listOf(
                    DayRecord(
                        date = day,
                        feedingSlots = listOf(
                            FeedingSlot(
                                dayDate = day,
                                timeMinutesOfDay = 8 * 60,
                                feedingType = FeedingType.BREAST,
                                amountMl = 40,
                            ),
                        ),
                    ),
                ),
                totalSlotsCount = 1,
                actualWeightsCount = 0,
                minDate = day,
                maxDate = day,
            ),
            metadata = null,
            babyPhotoBytes = null,
        )

        var threw = false
        try {
            backupUseCase.restoreFromBackupZip(
                parsed = invalidParsed,
                strategy = ImportStrategy.REPLACE_ALL,
                restoreProfileAndSettings = false,
            )
        } catch (e: IllegalStateException) {
            threw = true
            assertTrue(e.message.orEmpty().contains("μητρικού θηλασμού"))
        }
        assertTrue("Expected BackupZipUseCase to reject BREAST with positive ml", threw)
        assertEquals(listOf(existingRecord.date), repo.getAllDayRecords().map { it.date })
    }

    private fun buildInvalidBreastMlXlsx(dateIso: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out, StandardCharsets.UTF_8).use { zip ->
            fun add(name: String, content: String) {
                zip.putNextEntry(java.util.zip.ZipEntry(name))
                zip.write(content.toByteArray(StandardCharsets.UTF_8))
                zip.closeEntry()
            }
            add(
                "xl/workbook.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <sheets>
                    <sheet name="${SpreadsheetSchema.SHEET_DAILY_SUMMARY}" sheetId="1" r:id="rId1"/>
                    <sheet name="${SpreadsheetSchema.SHEET_FEEDING_SLOTS}" sheetId="2" r:id="rId2"/>
                  </sheets>
                </workbook>
                """.trimIndent(),
            )
            add(
                "xl/_rels/workbook.xml.rels",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
                  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
                </Relationships>
                """.trimIndent(),
            )
            add(
                "xl/sharedStrings.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="15" uniqueCount="15">
                  <si><t>Ημερομηνία</t></si>
                  <si><t>Μητρικός_Θηλασμός</t></si>
                  <si><t>Πλήθος_Θηλασμών</t></si>
                  <si><t>Σύνολο_Συμπληρώματος_ml</t></si>
                  <si><t>Ούρηση</t></si>
                  <si><t>Κένωση</t></si>
                  <si><t>Βάρος_g</t></si>
                  <si><t>Πραγματική_Ζύγιση</t></si>
                  <si><t>Αύξων_Αριθμός</t></si>
                  <si><t>Ώρα_Έναρξης</t></si>
                  <si><t>Συμπλήρωμα_ml</t></si>
                  <si><t>Σημείωση</t></si>
                  <si><t>Ναι</t></si>
                  <si><t>Μητρικός</t></si>
                  <si><t>$dateIso</t></si>
                </sst>
                """.trimIndent(),
            )
            add(
                "xl/worksheets/sheet1.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheetData>
                    <row r="1">
                      <c r="A1" t="s"><v>0</v></c>
                      <c r="B1" t="s"><v>1</v></c>
                      <c r="C1" t="s"><v>2</v></c>
                      <c r="D1" t="s"><v>3</v></c>
                      <c r="E1" t="s"><v>4</v></c>
                      <c r="F1" t="s"><v>5</v></c>
                      <c r="G1" t="s"><v>6</v></c>
                      <c r="H1" t="s"><v>7</v></c>
                    </row>
                    <row r="2">
                      <c r="A2" t="s"><v>14</v></c>
                      <c r="B2" t="s"><v>12</v></c>
                      <c r="C2"><v>1</v></c>
                      <c r="D2"><v>40</v></c>
                      <c r="E2"><v>3</v></c>
                      <c r="F2"><v>1</v></c>
                      <c r="G2"><v>3400</v></c>
                      <c r="H2" t="s"><v>12</v></c>
                    </row>
                  </sheetData>
                </worksheet>
                """.trimIndent(),
            )
            add(
                "xl/worksheets/sheet2.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheetData>
                    <row r="1">
                      <c r="A1" t="s"><v>0</v></c>
                      <c r="B1" t="s"><v>8</v></c>
                      <c r="C1" t="s"><v>9</v></c>
                      <c r="D1" t="s"><v>10</v></c>
                      <c r="E1" t="s"><v>11</v></c>
                    </row>
                    <row r="2">
                      <c r="A2" t="s"><v>14</v></c>
                      <c r="B2"><v>1</v></c>
                      <c r="C2"><v>0.25</v></c>
                      <c r="D2"><v>40</v></c>
                      <c r="E2" t="s"><v>13</v></c>
                    </row>
                  </sheetData>
                </worksheet>
                """.trimIndent(),
            )
        }
        return out.toByteArray()
    }
}

private class BreastRuleNoOpPhotoStore : BabyPhotoStore {
    override suspend fun importPhoto(sourceUriString: String): Result<String> = Result.success("")
    override suspend fun deletePhoto(photoPath: String) = Unit
    override suspend fun cleanupUnusedPhotos(activePhotoPath: String?) = Unit
    override suspend fun deleteAllPhotos() = Unit
}

private class NoOpBackupSettingsStore : BackupSettingsStore {
    private val state = MutableStateFlow(BackupSettings())
    override fun observeSettings(): Flow<BackupSettings> = state
    override suspend fun getSettings(): BackupSettings = state.value
    override suspend fun recordDataChanged(epochMs: Long) = Unit
    override suspend fun recordBackupSuccess(epochMs: Long, clearAutoBackupError: Boolean) = Unit
    override suspend fun setReminderEnabled(enabled: Boolean, nowEpochMs: Long) = Unit
    override suspend fun setReminderIntervalDays(days: Int, nowEpochMs: Long) = Unit
    override suspend fun snoozeReminderUntil(untilEpochMs: Long) = Unit
    override suspend fun setAutoBackupEnabled(enabled: Boolean, nowEpochMs: Long) = Unit
    override suspend fun setAutoBackupIntervalDays(days: Int, nowEpochMs: Long) = Unit
    override suspend fun setAutoBackupFolder(treeUri: String?, displayName: String?) = Unit
    override suspend fun setLastAutoBackupError(errorMessage: String?) = Unit
    override suspend fun applyRestoredSettings(snapshot: BackupAppSettingsSnapshot, nowEpochMs: Long) = Unit
    override suspend fun restoreExactSettings(snapshot: BackupSettings) = Unit
    override suspend fun onAllDataReset() = Unit
}
