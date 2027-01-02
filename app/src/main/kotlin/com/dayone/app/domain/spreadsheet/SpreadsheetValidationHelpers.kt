package com.dayone.app.domain.spreadsheet

import com.dayone.app.domain.formatter.GREEK_LOCALE
import com.dayone.app.domain.formatter.HeightFormatter
import com.dayone.app.domain.formatter.HeightInputParseResult
import com.dayone.app.domain.formatter.formatTimeMinutes
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.computeSupplementPerFeedingMl
import com.dayone.app.domain.model.effectiveSupplementMl
import com.dayone.app.domain.model.sumSupplementMlInSlots
import com.dayone.app.domain.usecase.ResolveHeightCarryForwardUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.domain.validation.ValidationError
import com.dayone.app.domain.validation.ValidationResult
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Shared schema-matching, table-building, parsing, and domain-validation helpers used by
 * [SpreadsheetExportFormatter] for both CSV and XLSX workflows.
 *
 * Enforces domain invariants including the `breast`/`ml` disallow rule (aligned with the `v1.2.0`
 * snapshot import validator): explicit breastfeeding (`Μητρικός`/`breast`) rows with positive `ml`
 * are rejected on import, and legacy records export `0` ml for breastfeeding entries.
 */
internal class SpreadsheetValidationHelpers(
    private val resolveWeightCarryForward: ResolveWeightCarryForwardUseCase = ResolveWeightCarryForwardUseCase(),
    private val validator: DayOneValidator = DayOneValidator(),
    private val resolveHeightCarryForward: ResolveHeightCarryForwardUseCase = ResolveHeightCarryForwardUseCase(),
) {

    /**
     * Converts sorted [records] into exportable daily-summary and feeding-slot cell matrices,
     * applying weight/height carry-forward flags and per-feeding supplement KPIs.
     */
    fun buildExportTables(records: List<DayRecord>): Pair<List<List<ExportCell>>, List<List<ExportCell>>> {
        val sortedRecords = records.sortedBy { it.date }
        val dates = sortedRecords.map { it.date }
        val recordsByDate = sortedRecords.associateBy { it.date }
        val resolvedWeights = resolveWeightCarryForward.resolveSeries(
            dates = dates,
            recordsByDate = recordsByDate,
            priorActualWeight = null,
        )
        val resolvedHeights = resolveHeightCarryForward.resolveSeries(
            dates = dates,
            recordsByDate = recordsByDate,
            priorActualHeight = null,
        )

        val dailyRows = ArrayList<List<ExportCell>>(sortedRecords.size)
        val slotRows = ArrayList<List<ExportCell>>()

        for (record in sortedRecords) {
            val sortedSlots = record.feedingSlots
                .sortedWith(compareBy<FeedingSlot> { it.timeMinutesOfDay }.thenBy { it.orderIndex }.thenBy { it.id })

            val resolvedWeight = resolvedWeights[record.date]
            val weightCell = if (resolvedWeight != null) {
                ExportCell.NumberCell(formatNumber(resolvedWeight.grams))
            } else {
                ExportCell.EmptyCell
            }
            val actualWeightFlag = when {
                resolvedWeight == null -> ExportCell.EmptyCell
                resolvedWeight.isActual -> ExportCell.TextCell("Ναι")
                else -> ExportCell.TextCell("Όχι")
            }

            val resolvedHeight = resolvedHeights[record.date]
            val heightCell = if (resolvedHeight != null) {
                ExportCell.NumberCell(HeightFormatter.formatExportCm(resolvedHeight.heightMm))
            } else {
                ExportCell.EmptyCell
            }
            val actualHeightFlag = when {
                resolvedHeight == null -> ExportCell.EmptyCell
                resolvedHeight.isActual -> ExportCell.TextCell("Ναι")
                else -> ExportCell.TextCell("Όχι")
            }

            val totalSupplementMl = sumSupplementMlInSlots(sortedSlots)
            val kpiPerFeeding = computeSupplementPerFeedingMl(totalSupplementMl, sortedSlots.size)
            val kpiCell = if (kpiPerFeeding != null) {
                ExportCell.NumberCell(formatNumber(kpiPerFeeding))
            } else {
                ExportCell.EmptyCell
            }

            dailyRows.add(
                listOf(
                    ExportCell.TextCell(record.date.toString()),
                    ExportCell.TextCell(if (record.hasBreastMilk) "Ναι" else "Όχι"),
                    ExportCell.NumberCell(sortedSlots.size.toString()),
                    ExportCell.NumberCell(totalSupplementMl.toString()),
                    ExportCell.NumberCell(record.urineCount.coerceAtLeast(0).toString()),
                    ExportCell.NumberCell(record.stoolCount.coerceAtLeast(0).toString()),
                    weightCell,
                    actualWeightFlag,
                    kpiCell,
                    heightCell,
                    actualHeightFlag,
                ),
            )

            sortedSlots.forEachIndexed { index, slot ->
                slotRows.add(
                    listOf(
                        ExportCell.TextCell(record.date.toString()),
                        ExportCell.NumberCell((index + 1).toString()),
                        ExportCell.TextCell(formatTimeMinutes(slot.timeMinutesOfDay)),
                        ExportCell.NumberCell(slot.effectiveSupplementMl.toString()),
                        ExportCell.TextCell(formatSlotNoteForExport(slot)),
                    ),
                )
            }
        }

        return dailyRows to slotRows
    }

    /**
     * Validates raw table matrices extracted from CSV or XLSX and constructs a [SpreadsheetParseResult].
     */
    fun buildValidatedImport(
        format: SpreadsheetFileFormat,
        dailyTableRows: List<List<String>>,
        slotTableRows: List<List<String>>,
    ): SpreadsheetParseResult {
        val cleanDaily = dailyTableRows.filter { row -> row.any { it.isNotBlank() } }
        val cleanSlots = slotTableRows.filter { row -> row.any { it.isNotBlank() } }

        val dailyIndices = cleanDaily.firstOrNull()?.let(::resolveDailyHeaderIndices)
        if (dailyIndices == null) {
            return SpreadsheetParseResult.Error(
                "Οι επικεφαλίδες του πίνακα «${SpreadsheetSchema.SHEET_DAILY_SUMMARY}» δεν συμφωνούν με το σχήμα: ${SpreadsheetSchema.REQUIRED_DAILY_SUMMARY_HEADERS.joinToString(", ")}.",
            )
        }
        if (cleanSlots.isEmpty() || !rowMatchesHeaders(cleanSlots.first(), SpreadsheetSchema.FEEDING_SLOTS_HEADERS)) {
            return SpreadsheetParseResult.Error(
                "Οι επικεφαλίδες του πίνακα «${SpreadsheetSchema.SHEET_FEEDING_SLOTS}» δεν συμφωνούν με το σχήμα: ${SpreadsheetSchema.FEEDING_SLOTS_HEADERS.joinToString(", ")}.",
            )
        }

        val parsedSlotsByDate = linkedMapOf<LocalDate, MutableList<ParsedSlotRow>>()
        for (idx in 1 until cleanSlots.size) {
            val row = cleanSlots[idx]
            val rowNum = idx + 1
            val dateStr = row.getOrElse(0) { "" }.trim()
            val seqStr = row.getOrElse(1) { "" }.trim()
            val timeStr = row.getOrElse(2) { "" }.trim()
            val amountStr = row.getOrElse(3) { "" }.trim()
            val rawNoteCell = row.getOrElse(4) { "" }.trim()
            val noteRaw = if (format == SpreadsheetFileFormat.CSV) {
                SpreadsheetCsvCodec.deneutralizeFormula(rawNoteCell)
            } else {
                rawNoteCell
            }

            val date = parseFlexibleDate(dateStr)
                ?: return SpreadsheetParseResult.Error("Μη έγκυρη ημερομηνία «$dateStr» στον πίνακα «${SpreadsheetSchema.SHEET_FEEDING_SLOTS}» (γραμμή $rowNum).")

            val seqNum = parseNonNegativeInt(seqStr)
                ?: return SpreadsheetParseResult.Error("Μη έγκυρος αύξων αριθμός «$seqStr» στον πίνακα διαστημάτων (γραμμή $rowNum).")
            if (seqNum < 1) {
                return SpreadsheetParseResult.Error("Ο αύξων αριθμός ταΐσματος πρέπει να είναι >= 1 ($date, γραμμή $rowNum).")
            }

            val timeMinutes = parseFlexibleTimeMinutes(timeStr)
                ?: return SpreadsheetParseResult.Error("Μη έγκυρη ώρα έναρξης «$timeStr» στον πίνακα διαστημάτων (γραμμή $rowNum, αναμένεται HH:mm).")

            val amountMl = if (amountStr.isBlank()) {
                0
            } else {
                parseNonNegativeInt(amountStr)
                    ?: return SpreadsheetParseResult.Error("Μη έγκυρο ποσό ml «$amountStr» στον πίνακα διαστημάτων (γραμμή $rowNum).")
            }
            if (amountMl > DayOneValidator.MAX_SLOT_AMOUNT_ML) {
                return SpreadsheetParseResult.Error(
                    "Το ποσό ml «$amountMl» στον πίνακα διαστημάτων υπερβαίνει το όριο των ${DayOneValidator.MAX_SLOT_AMOUNT_ML} ml ανά γεύμα (γραμμή $rowNum).",
                )
            }

            val (feedingType, noteText) = parseSlotNoteFromImport(noteRaw, amountMl)
            val slot = FeedingSlot(
                id = 0L,
                dayDate = date,
                timeMinutesOfDay = timeMinutes,
                feedingType = feedingType,
                amountMl = amountMl.takeIf { it > 0 },
                note = noteText,
                orderIndex = seqNum - 1,
            )
            val slotValidation = validator.validateSlotFields(slot)
            if (slotValidation is ValidationResult.Invalid) {
                return SpreadsheetParseResult.Error(
                    validationErrorImportMessage(slotValidation.reason, "γραμμή $rowNum, $date"),
                )
            }
            val list = parsedSlotsByDate.getOrPut(date) { mutableListOf() }
            list.add(ParsedSlotRow(sequenceNumber = seqNum, slot = slot))
        }

        val dailyByDate = linkedMapOf<LocalDate, DayRecord>()
        for (idx in 1 until cleanDaily.size) {
            val row = cleanDaily[idx]
            val rowNum = idx + 1

            val dateStr = row.getOrElse(dailyIndices.dateIdx) { "" }.trim()
            val breastMilkStr = row.getOrElse(dailyIndices.breastMilkIdx) { "" }.trim()
            val feedCountStr = row.getOrElse(dailyIndices.feedCountIdx) { "" }.trim()
            val suppSumStr = row.getOrElse(dailyIndices.suppSumIdx) { "" }.trim()
            val urineStr = row.getOrElse(dailyIndices.urineIdx) { "" }.trim()
            val stoolStr = row.getOrElse(dailyIndices.stoolIdx) { "" }.trim()
            val weightStr = row.getOrElse(dailyIndices.weightIdx) { "" }.trim()
            val actualWeightStr = row.getOrElse(dailyIndices.actualWeightIdx) { "" }.trim()
            val heightStr = dailyIndices.heightIdx?.let { row.getOrElse(it) { "" }.trim() }.orEmpty()
            val actualHeightStr = dailyIndices.actualHeightIdx?.let { row.getOrElse(it) { "" }.trim() }.orEmpty()

            val date = parseFlexibleDate(dateStr)
                ?: return SpreadsheetParseResult.Error("Μη έγκυρη ημερομηνία «$dateStr» στον πίνακα «${SpreadsheetSchema.SHEET_DAILY_SUMMARY}» (γραμμή $rowNum).")

            if (dailyByDate.containsKey(date)) {
                return SpreadsheetParseResult.Error("Διπλότυπη ημερομηνία «$date» στον πίνακα «${SpreadsheetSchema.SHEET_DAILY_SUMMARY}».")
            }

            // Validated for schema compliance; hasBreastMilk is derived automatically from imported slots.
            parseGreekBoolean(breastMilkStr)
                ?: return SpreadsheetParseResult.Error("Μη έγκυρη τιμή «$breastMilkStr» στη στήλη Μητρικός_Θηλασμός (γραμμή $rowNum, αναμένεται Ναι/Όχι).")

            if (feedCountStr.isNotBlank()) {
                parseNonNegativeInt(feedCountStr)
                    ?: return SpreadsheetParseResult.Error("Μη έγκυρο Πλήθος_Θηλασμών «$feedCountStr» (γραμμή $rowNum).")
            }

            if (suppSumStr.isNotBlank()) {
                parseNonNegativeInt(suppSumStr)
                    ?: return SpreadsheetParseResult.Error("Μη έγκυρο Σύνολο_Συμπληρώματος_ml «$suppSumStr» (γραμμή $rowNum).")
            }

            val urineCount = if (urineStr.isBlank()) {
                0
            } else {
                parseNonNegativeInt(urineStr)
                    ?: return SpreadsheetParseResult.Error("Μη έγκυρη τιμή Ούρηση «$urineStr» (γραμμή $rowNum).")
            }
            if (urineCount > DayOneValidator.MAX_DIAPER_COUNT) {
                return SpreadsheetParseResult.Error(
                    "Η τιμή Ούρηση «$urineCount» υπερβαίνει το όριο των ${DayOneValidator.MAX_DIAPER_COUNT} ανά ημέρα (γραμμή $rowNum).",
                )
            }

            val stoolCount = if (stoolStr.isBlank()) {
                0
            } else {
                parseNonNegativeInt(stoolStr)
                    ?: return SpreadsheetParseResult.Error("Μη έγκυρη τιμή Κένωση «$stoolStr» (γραμμή $rowNum).")
            }
            if (stoolCount > DayOneValidator.MAX_DIAPER_COUNT) {
                return SpreadsheetParseResult.Error(
                    "Η τιμή Κένωση «$stoolCount» υπερβαίνει το όριο των ${DayOneValidator.MAX_DIAPER_COUNT} ανά ημέρα (γραμμή $rowNum).",
                )
            }

            val parsedWeight = if (weightStr.isBlank()) {
                null
            } else {
                parsePositiveFloat(weightStr)
                    ?: return SpreadsheetParseResult.Error("Μη έγκυρο Βάρος_g «$weightStr» (γραμμή $rowNum, πρέπει να είναι θετικός αριθμός).")
            }
            if (parsedWeight != null &&
                (parsedWeight < DayOneValidator.MIN_WEIGHT_GRAMS || parsedWeight > DayOneValidator.MAX_WEIGHT_GRAMS)
            ) {
                return SpreadsheetParseResult.Error(
                    "Το Βάρος_g «$weightStr» είναι εκτός επιτρεπτού εύρους 250 – 25.000 g (γραμμή $rowNum).",
                )
            }

            val isActualWeight = when {
                actualWeightStr.isBlank() -> false
                else -> parseGreekBoolean(actualWeightStr)
                    ?: return SpreadsheetParseResult.Error("Μη έγκυρη τιμή Πραγματική_Ζύγιση «$actualWeightStr» (γραμμή $rowNum, αναμένεται Ναι/Όχι).")
            }

            if (isActualWeight && parsedWeight == null) {
                return SpreadsheetParseResult.Error("Δηλώθηκε Πραγματική_Ζύγιση = Ναι χωρίς τιμή βάρους για την ημέρα $date (γραμμή $rowNum).")
            }

            val parsedHeightMm = when (val heightParsed = HeightFormatter.parseInputCm(heightStr)) {
                HeightInputParseResult.Empty -> null
                HeightInputParseResult.InvalidFormat,
                HeightInputParseResult.NonPositive ->
                    return SpreadsheetParseResult.Error("Μη έγκυρο Ύψος_cm «$heightStr» (γραμμή $rowNum, πρέπει να είναι θετικός αριθμός).")
                is HeightInputParseResult.Parsed -> heightParsed.heightMm
            }
            if (parsedHeightMm != null && parsedHeightMm !in DayOneValidator.MIN_HEIGHT_MM..DayOneValidator.MAX_HEIGHT_MM) {
                return SpreadsheetParseResult.Error(
                    "Το Ύψος_cm «$heightStr» είναι εκτός επιτρεπτού εύρους ${DayOneValidator.MIN_HEIGHT_CM} – ${DayOneValidator.MAX_HEIGHT_CM} cm (γραμμή $rowNum).",
                )
            }
            val isActualHeight = when {
                actualHeightStr.isBlank() -> false
                else -> parseGreekBoolean(actualHeightStr)
                    ?: return SpreadsheetParseResult.Error("Μη έγκυρη τιμή Πραγματική_Μέτρηση_Ύψους «$actualHeightStr» (γραμμή $rowNum, αναμένεται Ναι/Όχι).")
            }
            if (isActualHeight && parsedHeightMm == null) {
                return SpreadsheetParseResult.Error("Δηλώθηκε Πραγματική_Μέτρηση_Ύψους = Ναι χωρίς τιμή ύψους για την ημέρα $date (γραμμή $rowNum).")
            }

            val slotsForDay = parsedSlotsByDate[date]
                .orEmpty()
                .sortedWith(compareBy<ParsedSlotRow> { it.sequenceNumber }.thenBy { it.slot.timeMinutesOfDay })
                .mapIndexed { slotIdx, item -> item.slot.copy(orderIndex = slotIdx) }

            val dayRecord = DayRecord(
                date = date,
                urineCount = urineCount,
                stoolCount = stoolCount,
                weightGrams = if (isActualWeight) parsedWeight else null,
                isActualWeightMeasurement = isActualWeight && parsedWeight != null,
                feedingSlots = slotsForDay,
                heightMm = if (isActualHeight) parsedHeightMm else null,
                isActualHeightMeasurement = isActualHeight && parsedHeightMm != null,
            )
            val recordValidation = validator.validateDayRecord(dayRecord)
            if (recordValidation is ValidationResult.Invalid) {
                return SpreadsheetParseResult.Error(
                    validationErrorImportMessage(recordValidation.reason, "γραμμή $rowNum, $date"),
                )
            }
            dailyByDate[date] = dayRecord
        }

        // Handle dates present only in Table 2 by constructing a DayRecord for them safely
        for ((date, rawSlots) in parsedSlotsByDate) {
            if (!dailyByDate.containsKey(date)) {
                val sortedSlots = rawSlots
                    .sortedWith(compareBy<ParsedSlotRow> { it.sequenceNumber }.thenBy { it.slot.timeMinutesOfDay })
                    .mapIndexed { slotIdx, item -> item.slot.copy(orderIndex = slotIdx) }
                val dayRecord = DayRecord(
                    date = date,
                    feedingSlots = sortedSlots,
                )
                val recordValidation = validator.validateDayRecord(dayRecord)
                if (recordValidation is ValidationResult.Invalid) {
                    return SpreadsheetParseResult.Error(
                        validationErrorImportMessage(recordValidation.reason, date.toString()),
                    )
                }
                dailyByDate[date] = dayRecord
            }
        }

        val finalRecords = dailyByDate.values.sortedBy { it.date }
        if (finalRecords.isEmpty()) {
            return SpreadsheetParseResult.Error("Δεν βρέθηκαν καταχωρήσεις ημερών για εισαγωγή στο αρχείο.")
        }

        val totalSlots = finalRecords.sumOf { it.feedingSlots.size }
        val actualWeights = finalRecords.count { it.isActualWeightMeasurement && it.weightGrams != null }
        val actualHeights = finalRecords.count { it.isActualHeightMeasurement && it.heightMm != null }

        return SpreadsheetParseResult.Success(
            ParsedSpreadsheetImport(
                format = format,
                records = finalRecords,
                totalSlotsCount = totalSlots,
                actualWeightsCount = actualWeights,
                minDate = finalRecords.firstOrNull()?.date,
                maxDate = finalRecords.lastOrNull()?.date,
                actualHeightsCount = actualHeights,
            ),
        )
    }

    private fun formatSlotNoteForExport(slot: FeedingSlot): String {
        val typeLabel = when (slot.feedingType) {
            FeedingType.BREAST -> "Μητρικός"
            FeedingType.SUPPLEMENT -> "Συμπλήρωμα"
            FeedingType.MIXED -> "Μικτό"
        }
        val cleanNote = slot.note.trim()
        return if (cleanNote.isBlank()) typeLabel else "$typeLabel | $cleanNote"
    }

    private fun parseSlotNoteFromImport(rawNote: String, amountMl: Int): Pair<FeedingType, String> {
        val trimmed = rawNote.trim()
        if (trimmed.isBlank()) {
            val inferred = if (amountMl > 0) FeedingType.SUPPLEMENT else FeedingType.BREAST
            return inferred to ""
        }

        val parts = trimmed.split('|', limit = 2)
        val firstToken = parts[0].trim()
        val parsedType = matchFeedingType(firstToken)
        if (parsedType != null) {
            val remainder = if (parts.size > 1) parts[1].trim() else ""
            return parsedType to remainder
        }

        val fallbackType = if (amountMl > 0) FeedingType.MIXED else FeedingType.BREAST
        return fallbackType to trimmed
    }

    private fun matchFeedingType(token: String): FeedingType? =
        when (token.lowercase(GREEK_LOCALE)) {
            "μητρικός", "μητρικος", "breast" -> FeedingType.BREAST
            "συμπλήρωμα", "συμπληρωμα", "supplement" -> FeedingType.SUPPLEMENT
            "μικτό", "μικτο", "mixed" -> FeedingType.MIXED
            else -> null
        }

    private fun parseFlexibleDate(raw: String): LocalDate? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        try {
            return LocalDate.parse(trimmed)
        } catch (_: DateTimeParseException) {
            // Fall through to serial date check
        }
        val serialDouble = trimmed.replace(',', '.').toDoubleOrNull() ?: return null
        val serialDays = serialDouble.toLong()
        if (serialDays < 20_000L || serialDays > 100_000L) return null
        return LocalDate.of(1899, 12, 30).plusDays(serialDays)
    }

    private fun parseFlexibleTimeMinutes(raw: String): Int? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        val colonMatch = TIME_REGEX.matchEntire(trimmed)
        if (colonMatch != null) {
            val hours = colonMatch.groupValues[1].toIntOrNull() ?: return null
            val minutes = colonMatch.groupValues[2].toIntOrNull() ?: return null
            if (hours !in 0..23 || minutes !in 0..59) return null
            return hours * 60 + minutes
        }

        // Google Sheets / Excel fractional day serial (0.0 .. < 1.0)
        val fraction = trimmed.replace(',', '.').toDoubleOrNull() ?: return null
        if (fraction < 0.0 || fraction >= 1.0) return null
        return (fraction * 1440.0).roundToInt().coerceIn(0, 1439)
    }

    private fun parseGreekBoolean(raw: String): Boolean? =
        when (raw.trim().lowercase(GREEK_LOCALE)) {
            "ναι", "yes", "true", "1" -> true
            "όχι", "οχι", "no", "false", "0" -> false
            else -> null
        }

    private fun parseNonNegativeInt(raw: String): Int? {
        val trimmed = raw.trim()
        trimmed.toIntOrNull()?.let { return it.takeIf { v -> v >= 0 } }
        val asDouble = trimmed.replace(',', '.').toDoubleOrNull() ?: return null
        if (!asDouble.isFinite() || asDouble < 0.0) return null
        val rounded = asDouble.roundToInt()
        return if (abs(asDouble - rounded) < 1e-4) rounded else null
    }

    private fun parsePositiveFloat(raw: String): Float? {
        val normalized = raw.trim().replace(',', '.')
        val value = normalized.toFloatOrNull() ?: return null
        return if (value.isFinite() && value > 0f) value else null
    }

    private fun formatNumber(value: Float): String {
        val rounded = value.roundToInt()
        return if (abs(value - rounded) < 0.01f) {
            rounded.toString()
        } else {
            String.format(Locale.US, "%.1f", value)
        }
    }

    private fun validationErrorImportMessage(error: ValidationError, context: String): String = when (error) {
        ValidationError.NEGATIVE_URINE_COUNT ->
            "Μη έγκυρη τιμή Ούρηση: δεν μπορεί να είναι αρνητική ($context)."
        ValidationError.URINE_COUNT_TOO_HIGH ->
            "Η τιμή Ούρηση υπερβαίνει το όριο των ${DayOneValidator.MAX_DIAPER_COUNT} ανά ημέρα ($context)."
        ValidationError.NEGATIVE_STOOL_COUNT ->
            "Μη έγκυρη τιμή Κένωση: δεν μπορεί να είναι αρνητική ($context)."
        ValidationError.STOOL_COUNT_TOO_HIGH ->
            "Η τιμή Κένωση υπερβαίνει το όριο των ${DayOneValidator.MAX_DIAPER_COUNT} ανά ημέρα ($context)."
        ValidationError.INVALID_WEIGHT_GRAMS ->
            "Το Βάρος_g είναι εκτός επιτρεπτού εύρους 250 – 25.000 g ($context)."
        ValidationError.INVALID_HEIGHT_CM ->
            "Το Ύψος_cm πρέπει να είναι θετικός αριθμός σε cm ($context)."
        ValidationError.HEIGHT_OUT_OF_RANGE ->
            "Το Ύψος_cm είναι εκτός επιτρεπτού εύρους ${DayOneValidator.MIN_HEIGHT_CM} – ${DayOneValidator.MAX_HEIGHT_CM} cm ($context)."
        ValidationError.NEGATIVE_SLOT_AMOUNT_ML ->
            "Τα ml συμπληρώματος δεν μπορούν να είναι αρνητικά ($context)."
        ValidationError.BREAST_FEEDING_ML_NOT_ALLOWED ->
            "Η ποσότητα σε ml δεν επιτρέπεται στον μητρικό θηλασμό ($context)."
        ValidationError.SLOT_AMOUNT_ML_TOO_HIGH ->
            "Τα ml ανά γεύμα υπερβαίνουν το όριο των ${DayOneValidator.MAX_SLOT_AMOUNT_ML} ml ($context)."
        ValidationError.DAILY_SUPPLEMENT_ML_TOO_HIGH ->
            "Το ημερήσιο σύνολο συμπληρώματος υπερβαίνει το όριο των ${DayOneValidator.MAX_DAILY_SUPPLEMENT_ML} ml ($context)."
        ValidationError.INVALID_TIME_MINUTES ->
            "Μη έγκυρη ώρα έναρξης στον πίνακα διαστημάτων ($context)."
        ValidationError.DUPLICATE_SLOT_TIME ->
            "Υπάρχει ήδη καταχώρηση ταΐσματος για αυτή την ακριβή ώρα ($context)."
        ValidationError.SLOT_NOTE_TOO_LONG ->
            "Η σημείωση στον πίνακα διαστημάτων υπερβαίνει τους ${DayOneValidator.MAX_SLOT_NOTE_LENGTH} χαρακτήρες ($context)."
        ValidationError.TOO_MANY_SLOTS_PER_DAY ->
            "Υπερβολικά πολλά διαστήματα ταΐσματος την ίδια ημέρα (έως ${DayOneValidator.MAX_SLOTS_PER_DAY}) ($context)."
        ValidationError.BABY_NAME_TOO_LONG ->
            "Το όνομα νεογνού υπερβαίνει τους ${DayOneValidator.MAX_BABY_NAME_LENGTH} χαρακτήρες ($context)."
        ValidationError.INVALID_BABY_NAME ->
            "Το όνομα νεογνού περιέχει μη έγκυρους χαρακτήρες ελέγχου ($context)."
        ValidationError.BIRTH_DATE_REQUIRED ->
            "Η ημερομηνία γέννησης είναι υποχρεωτική ($context)."
        ValidationError.FUTURE_BIRTH_DATE_NOT_ALLOWED ->
            "Η ημερομηνία γέννησης δεν μπορεί να είναι μελλοντική ($context)."
        ValidationError.FUTURE_DATE_NOT_ALLOWED ->
            "Δεν επιτρέπεται καταχώρηση σε μελλοντική ημερομηνία ($context)."
        ValidationError.FUTURE_TIME_NOT_ALLOWED ->
            "Δεν επιτρέπεται καταχώρηση σε μελλοντική ώρα ($context)."
    }

    companion object {
        private val TIME_REGEX = Regex("^(\\d{1,2}):(\\d{2})(?::\\d{2})?$")
        private val OPTIONAL_KPI_HEADER_ALIASES = setOf(
            SpreadsheetSchema.KPI_SUPPLEMENT_PER_FEEDING_HEADER.lowercase(GREEK_LOCALE),
            "συμπλήρωμα_ανά_θηλασμό",
            "συμπληρωμα_ανα_θηλασμο_ml",
            "συμπληρωμα_ανα_θηλασμο",
            "συμπλήρωμα ανά θηλασμό",
            "kpi",
            "supplement_per_feeding",
            "supplement_per_feeding_ml",
        )

        private val OPTIONAL_HEIGHT_HEADER_ALIASES = setOf(
            SpreadsheetSchema.HEIGHT_CM_HEADER.lowercase(GREEK_LOCALE),
            "υψος_cm",
            "ύψος (cm)",
            "υψος (cm)",
            "height_cm",
        )
        private val OPTIONAL_ACTUAL_HEIGHT_HEADER_ALIASES = setOf(
            SpreadsheetSchema.ACTUAL_HEIGHT_HEADER.lowercase(GREEK_LOCALE),
            "πραγματικη_μετρηση_υψους",
            "is_actual_height",
        )

        /** Resolves required daily-summary header indices, tolerating optional KPI and height column variants. */
        fun resolveDailyHeaderIndices(row: List<String>): DailyHeaderIndices? {
            val headerMap = linkedMapOf<String, Int>()
            row.forEachIndexed { idx, raw ->
                val trimmed = raw.trim()
                if (trimmed.isNotEmpty() && !headerMap.containsKey(trimmed)) {
                    headerMap[trimmed] = idx
                }
            }
            val req = SpreadsheetSchema.REQUIRED_DAILY_SUMMARY_HEADERS
            val dateIdx = headerMap[req[0]] ?: return null
            val breastMilkIdx = headerMap[req[1]] ?: return null
            val feedCountIdx = headerMap[req[2]] ?: return null
            val suppSumIdx = headerMap[req[3]] ?: return null
            val urineIdx = headerMap[req[4]] ?: return null
            val stoolIdx = headerMap[req[5]] ?: return null
            val weightIdx = headerMap[req[6]] ?: return null
            val actualWeightIdx = headerMap[req[7]] ?: return null

            val kpiIdx = row.indexOfFirst { cell ->
                val normalized = cell.trim().lowercase(GREEK_LOCALE)
                normalized in OPTIONAL_KPI_HEADER_ALIASES
            }.takeIf { it >= 0 }

            val heightIdx = row.indexOfFirst { cell ->
                val normalized = cell.trim().lowercase(GREEK_LOCALE)
                normalized in OPTIONAL_HEIGHT_HEADER_ALIASES
            }.takeIf { it >= 0 }

            val actualHeightIdx = row.indexOfFirst { cell ->
                val normalized = cell.trim().lowercase(GREEK_LOCALE)
                normalized in OPTIONAL_ACTUAL_HEIGHT_HEADER_ALIASES
            }.takeIf { it >= 0 }

            return DailyHeaderIndices(
                dateIdx = dateIdx,
                breastMilkIdx = breastMilkIdx,
                feedCountIdx = feedCountIdx,
                suppSumIdx = suppSumIdx,
                urineIdx = urineIdx,
                stoolIdx = stoolIdx,
                weightIdx = weightIdx,
                actualWeightIdx = actualWeightIdx,
                kpiIdx = kpiIdx,
                heightIdx = heightIdx,
                actualHeightIdx = actualHeightIdx,
            )
        }

        /** Checks whether the leading cells of [row] exactly match [expectedHeaders]. */
        fun rowMatchesHeaders(row: List<String>, expectedHeaders: List<String>): Boolean {
            if (row.size < expectedHeaders.size) return false
            return expectedHeaders.indices.all { i ->
                row[i].trim() == expectedHeaders[i]
            }
        }

        /** Returns `true` when [row] is blank or holds a single bracketed section marker (`[...]`). */
        fun isSectionMarkerOrBlank(row: List<String>): Boolean {
            val nonBlank = row.filter { it.isNotBlank() }
            if (nonBlank.isEmpty()) return true
            val first = nonBlank.first().trim()
            return nonBlank.size == 1 && first.startsWith("[") && first.endsWith("]")
        }
    }
}
