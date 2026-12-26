package com.dayone.app.domain.sheets

import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.usecase.ResolveHeightCarryForwardUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.validation.DayOneValidator

/**
 * Facade coordinating spreadsheet export/import across [GoogleSheetsXlsxCodec],
 * [GoogleSheetsCsvCodec], and [GoogleSheetsValidationHelpers].
 *
 * Keeps formula-injection protection enabled for CSV text exports and enforces domain validation
 * bounds on every imported row.
 */
class GoogleSheetsCodec(
    resolveWeightCarryForward: ResolveWeightCarryForwardUseCase = ResolveWeightCarryForwardUseCase(),
    validator: DayOneValidator = DayOneValidator(),
    resolveHeightCarryForward: ResolveHeightCarryForwardUseCase = ResolveHeightCarryForwardUseCase(),
) {

    private val validationHelpers = GoogleSheetsValidationHelpers(
        resolveWeightCarryForward = resolveWeightCarryForward,
        validator = validator,
        resolveHeightCarryForward = resolveHeightCarryForward,
    )

    /** Exports [records] to a two-sheet `.xlsx` workbook byte array. */
    fun exportToXlsx(records: List<DayRecord>): ByteArray {
        val (dailyRows, slotRows) = validationHelpers.buildExportTables(records)
        return GoogleSheetsXlsxCodec.encode(dailyRows, slotRows)
    }

    /** Exports [records] to a UTF-8 `.csv` byte array with formula neutralization. */
    fun exportToCsv(records: List<DayRecord>): ByteArray {
        val (dailyRows, slotRows) = validationHelpers.buildExportTables(records)
        return GoogleSheetsCsvCodec.encode(dailyRows, slotRows)
    }

    /** Auto-detects `.xlsx` vs `.csv` from [bytes], parses tables, and validates domain bounds. */
    fun parse(bytes: ByteArray): SheetsParseResult {
        if (bytes.isEmpty()) {
            return SheetsParseResult.Error("Το αρχείο είναι κενό.")
        }

        return if (GoogleSheetsXlsxCodec.isZipArchive(bytes)) {
            when (val decoded = GoogleSheetsXlsxCodec.decodeTables(bytes)) {
                is XlsxDecodeResult.Success -> validationHelpers.buildValidatedImport(
                    format = SheetsFileFormat.XLSX,
                    dailyTableRows = decoded.dailyRows,
                    slotTableRows = decoded.slotRows,
                )
                is XlsxDecodeResult.Error -> SheetsParseResult.Error(decoded.message)
            }
        } else {
            when (val decoded = GoogleSheetsCsvCodec.decodeTables(bytes)) {
                is CsvDecodeResult.Success -> validationHelpers.buildValidatedImport(
                    format = SheetsFileFormat.CSV,
                    dailyTableRows = decoded.dailyRows,
                    slotTableRows = decoded.slotRows,
                )
                is CsvDecodeResult.Error -> SheetsParseResult.Error(decoded.message)
            }
        }
    }

    companion object {
        /** Delegates CSV formula neutralization to [GoogleSheetsCsvCodec.neutralizeFormula]. */
        internal fun neutralizeCsvFormula(value: String): String =
            GoogleSheetsCsvCodec.neutralizeFormula(value)

        /** Delegates CSV formula un-escaping on import to [GoogleSheetsCsvCodec.deneutralizeFormula]. */
        internal fun deneutralizeCsvFormula(value: String): String =
            GoogleSheetsCsvCodec.deneutralizeFormula(value)

        /** Delegates RFC 4180 CSV cell formatting to [GoogleSheetsCsvCodec.formatCell]. */
        internal fun formatCsvCell(value: String, neutralizeFormulas: Boolean = true): String =
            GoogleSheetsCsvCodec.formatCell(value, neutralizeFormulas)
    }
}
