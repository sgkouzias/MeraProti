package com.dayone.app.domain.spreadsheet

import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.usecase.ResolveHeightCarryForwardUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.validation.DayOneValidator

/**
 * Facade coordinating spreadsheet export/import across [SpreadsheetXlsxCodec],
 * [SpreadsheetCsvCodec], and [SpreadsheetValidationHelpers].
 *
 * Keeps formula-injection protection enabled for CSV text exports and enforces domain validation
 * bounds on every imported row.
 */
class SpreadsheetExportFormatter(
    resolveWeightCarryForward: ResolveWeightCarryForwardUseCase = ResolveWeightCarryForwardUseCase(),
    validator: DayOneValidator = DayOneValidator(),
    resolveHeightCarryForward: ResolveHeightCarryForwardUseCase = ResolveHeightCarryForwardUseCase(),
) {

    private val validationHelpers = SpreadsheetValidationHelpers(
        resolveWeightCarryForward = resolveWeightCarryForward,
        validator = validator,
        resolveHeightCarryForward = resolveHeightCarryForward,
    )

    /** Exports [records] to a two-sheet `.xlsx` workbook byte array. */
    fun exportToXlsx(records: List<DayRecord>): ByteArray {
        val (dailyRows, slotRows) = validationHelpers.buildExportTables(records)
        return SpreadsheetXlsxCodec.encode(dailyRows, slotRows)
    }

    /** Exports [records] to a UTF-8 `.csv` byte array with formula neutralization. */
    fun exportToCsv(records: List<DayRecord>): ByteArray {
        val (dailyRows, slotRows) = validationHelpers.buildExportTables(records)
        return SpreadsheetCsvCodec.encode(dailyRows, slotRows)
    }

    /** Auto-detects `.xlsx` vs `.csv` from [bytes], parses tables, and validates domain bounds. */
    fun parse(bytes: ByteArray): SpreadsheetParseResult {
        if (bytes.isEmpty()) {
            return SpreadsheetParseResult.Error("Το αρχείο είναι κενό.")
        }

        return if (SpreadsheetXlsxCodec.isZipArchive(bytes)) {
            when (val decoded = SpreadsheetXlsxCodec.decodeTables(bytes)) {
                is XlsxDecodeResult.Success -> validationHelpers.buildValidatedImport(
                    format = SpreadsheetFileFormat.XLSX,
                    dailyTableRows = decoded.dailyRows,
                    slotTableRows = decoded.slotRows,
                )
                is XlsxDecodeResult.Error -> SpreadsheetParseResult.Error(decoded.message)
            }
        } else {
            when (val decoded = SpreadsheetCsvCodec.decodeTables(bytes)) {
                is CsvDecodeResult.Success -> validationHelpers.buildValidatedImport(
                    format = SpreadsheetFileFormat.CSV,
                    dailyTableRows = decoded.dailyRows,
                    slotTableRows = decoded.slotRows,
                )
                is CsvDecodeResult.Error -> SpreadsheetParseResult.Error(decoded.message)
            }
        }
    }

    companion object {
        /** Delegates CSV formula neutralization to [SpreadsheetCsvCodec.neutralizeFormula]. */
        internal fun neutralizeCsvFormula(value: String): String =
            SpreadsheetCsvCodec.neutralizeFormula(value)

        /** Delegates CSV formula un-escaping on import to [SpreadsheetCsvCodec.deneutralizeFormula]. */
        internal fun deneutralizeCsvFormula(value: String): String =
            SpreadsheetCsvCodec.deneutralizeFormula(value)

        /** Delegates RFC 4180 CSV cell formatting to [SpreadsheetCsvCodec.formatCell]. */
        internal fun formatCsvCell(value: String, neutralizeFormulas: Boolean = true): String =
            SpreadsheetCsvCodec.formatCell(value, neutralizeFormulas)
    }
}
