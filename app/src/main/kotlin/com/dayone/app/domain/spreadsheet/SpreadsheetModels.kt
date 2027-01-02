package com.dayone.app.domain.spreadsheet

import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import java.time.LocalDate

/**
 * Conflict resolution policy applied when importing records from a spreadsheet backup.
 */
enum class ImportStrategy {
    /** Inserts new dates and overwrites matching dates while preserving untouched existing dates. */
    MERGE_UPSERT,

    /** Removes all existing daily records and feeding slots before inserting the imported data. */
    REPLACE_ALL,
}

/**
 * Supported spreadsheet backup formats for local offline export and import.
 */
enum class SpreadsheetFileFormat {
    XLSX,
    CSV,
}

/**
 * Validated import payload returned by [SpreadsheetExportFormatter.parse] before database persistence.
 */
data class ParsedSpreadsheetImport(
    val format: SpreadsheetFileFormat,
    val records: List<DayRecord>,
    val totalSlotsCount: Int,
    val actualWeightsCount: Int,
    val minDate: LocalDate?,
    val maxDate: LocalDate?,
    val actualHeightsCount: Int = 0,
)

/**
 * Outcome of parsing and validating an `.xlsx` or `.csv` spreadsheet byte array.
 */
sealed interface SpreadsheetParseResult {
    /** Successful parse carrying validated [data]. */
    data class Success(val data: ParsedSpreadsheetImport) : SpreadsheetParseResult

    /** Failed parse carrying a localized Greek error [message]. */
    data class Error(val message: String) : SpreadsheetParseResult
}

/**
 * Canonical Greek sheet names and column headers shared across CSV and XLSX codecs.
 */
object SpreadsheetSchema {
    const val SHEET_DAILY_SUMMARY = "Ημερήσια_Σύνοψη"
    const val SHEET_FEEDING_SLOTS = "Χρονικά_Διαστήματα_Ταΐσματος"
    const val KPI_SUPPLEMENT_PER_FEEDING_HEADER = "Συμπλήρωμα_ανά_Θηλασμό_ml"
    const val HEIGHT_CM_HEADER = "Ύψος_cm"
    const val ACTUAL_HEIGHT_HEADER = "Πραγματική_Μέτρηση_Ύψους"

    val REQUIRED_DAILY_SUMMARY_HEADERS = listOf(
        "Ημερομηνία",
        "Μητρικός_Θηλασμός",
        "Πλήθος_Θηλασμών",
        "Σύνολο_Συμπληρώματος_ml",
        "Ούρηση",
        "Κένωση",
        "Βάρος_g",
        "Πραγματική_Ζύγιση",
    )

    val DAILY_SUMMARY_HEADERS = REQUIRED_DAILY_SUMMARY_HEADERS +
        KPI_SUPPLEMENT_PER_FEEDING_HEADER +
        HEIGHT_CM_HEADER +
        ACTUAL_HEIGHT_HEADER

    val FEEDING_SLOTS_HEADERS = listOf(
        "Ημερομηνία",
        "Αύξων_Αριθμός",
        "Ώρα_Έναρξης",
        "Συμπλήρωμα_ml",
        "Σημείωση",
    )
}

/**
 * Typed cell value emitted by [SpreadsheetValidationHelpers.buildExportTables] for CSV/XLSX writers.
 */
internal sealed interface ExportCell {
    data class TextCell(val text: String) : ExportCell
    data class NumberCell(val numericText: String) : ExportCell
    data object EmptyCell : ExportCell
}

/**
 * Resolved column indices for the daily summary header row, supporting optional KPI aliases.
 */
internal data class DailyHeaderIndices(
    val dateIdx: Int,
    val breastMilkIdx: Int,
    val feedCountIdx: Int,
    val suppSumIdx: Int,
    val urineIdx: Int,
    val stoolIdx: Int,
    val weightIdx: Int,
    val actualWeightIdx: Int,
    val kpiIdx: Int?,
    val heightIdx: Int? = null,
    val actualHeightIdx: Int? = null,
)

/**
 * Parsed feeding-slot row preserving its explicit sequence number for stable ordering.
 */
internal data class ParsedSlotRow(
    val sequenceNumber: Int,
    val slot: FeedingSlot,
)
