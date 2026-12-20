package com.dayone.app.domain.sheets

import java.nio.charset.StandardCharsets

/**
 * Result of extracting raw daily-summary and feeding-slot tables from a CSV payload.
 */
internal sealed interface CsvDecodeResult {
    data class Success(
        val dailyRows: List<List<String>>,
        val slotRows: List<List<String>>,
    ) : CsvDecodeResult

    data class Error(val message: String) : CsvDecodeResult
}

/**
 * Encodes and decodes dual-section UTF-8 CSV backups with RFC 4180 quoting and spreadsheet formula
 * injection neutralization.
 */
internal object GoogleSheetsCsvCodec {

    private val FORMULA_TRIGGER_CHARS = charArrayOf('=', '+', '-', '@', '\t', '\r')

    /**
     * Serializes [dailyRows] and [slotRows] as a UTF-8 CSV (with BOM and CRLF line endings)
     * compatible with Google Sheets and Excel, neutralizing formula prefixes in text cells.
     */
    fun encode(
        dailyRows: List<List<ExportCell>>,
        slotRows: List<List<ExportCell>>,
    ): ByteArray {
        val sb = StringBuilder()
        sb.append('\uFEFF')

        sb.append(csvRow(listOf("[${GoogleSheetsSchema.SHEET_DAILY_SUMMARY}]"))).append("\r\n")
        sb.append(csvRow(GoogleSheetsSchema.DAILY_SUMMARY_HEADERS)).append("\r\n")
        dailyRows.forEach { row ->
            sb.append(csvExportRow(row)).append("\r\n")
        }

        sb.append("\r\n")
        sb.append(csvRow(listOf("[${GoogleSheetsSchema.SHEET_FEEDING_SLOTS}]"))).append("\r\n")
        sb.append(csvRow(GoogleSheetsSchema.FEEDING_SLOTS_HEADERS)).append("\r\n")
        slotRows.forEach { row ->
            sb.append(csvExportRow(row)).append("\r\n")
        }

        return sb.toString().toByteArray(StandardCharsets.UTF_8)
    }

    /**
     * Decodes a CSV byte array into raw daily-summary and feeding-slot tables, detecting `,` or `;`
     * delimiters automatically.
     */
    fun decodeTables(bytes: ByteArray): CsvDecodeResult {
        val rawText = bytes.toString(StandardCharsets.UTF_8).removePrefix("\uFEFF")
        val nonEmptyLines = rawText.lineSequence().filter { it.isNotBlank() }.toList()
        if (nonEmptyLines.isEmpty()) {
            return CsvDecodeResult.Error("Το αρχείο CSV είναι κενό.")
        }

        val delimiter = detectDelimiter(nonEmptyLines)
        val allRows = parseRecords(rawText, delimiter)

        val dailyHeaderIdx = allRows.indexOfFirst {
            GoogleSheetsValidationHelpers.resolveDailyHeaderIndices(it) != null
        }
        if (dailyHeaderIdx < 0) {
            return CsvDecodeResult.Error(
                "Δεν βρέθηκαν οι έγκυρες επικεφαλίδες για τον πίνακα «${GoogleSheetsSchema.SHEET_DAILY_SUMMARY}».",
            )
        }

        val slotsHeaderIdx = allRows.indexOfFirst {
            GoogleSheetsValidationHelpers.rowMatchesHeaders(it, GoogleSheetsSchema.FEEDING_SLOTS_HEADERS)
        }
        if (slotsHeaderIdx < 0) {
            return CsvDecodeResult.Error(
                "Δεν βρέθηκαν οι έγκυρες επικεφαλίδες για τον πίνακα «${GoogleSheetsSchema.SHEET_FEEDING_SLOTS}».",
            )
        }

        val dailyEnd = if (slotsHeaderIdx > dailyHeaderIdx) slotsHeaderIdx else allRows.size
        val slotsEnd = if (dailyHeaderIdx > slotsHeaderIdx) dailyHeaderIdx else allRows.size

        val dailyRows = allRows.subList(dailyHeaderIdx, dailyEnd)
            .filterNot(GoogleSheetsValidationHelpers::isSectionMarkerOrBlank)
        val slotsRows = allRows.subList(slotsHeaderIdx, slotsEnd)
            .filterNot(GoogleSheetsValidationHelpers::isSectionMarkerOrBlank)

        return CsvDecodeResult.Success(dailyRows = dailyRows, slotRows = slotsRows)
    }

    /** Returns `true` when [value] starts with a spreadsheet formula trigger (ignoring leading spaces). */
    private fun startsWithFormulaTrigger(value: String): Boolean {
        if (value.isEmpty()) return false
        val first = value[0]
        if (first in FORMULA_TRIGGER_CHARS) return true
        val trimmedLeadingSpaces = value.trimStart(' ')
        return trimmedLeadingSpaces.isNotEmpty() && trimmedLeadingSpaces[0] in FORMULA_TRIGGER_CHARS
    }

    /**
     * Returns `true` when [value] starts with zero or more apostrophes followed by a spreadsheet
     * formula trigger (ignoring leading spaces after the apostrophes), enabling lossless bijection
     * on CSV round-trip (`=foo` <-> `'=foo` <-> `''=foo`).
     */
    private fun startsWithOptionalApostrophesThenTrigger(value: String): Boolean {
        var idx = 0
        while (idx < value.length && value[idx] == '\'') {
            idx++
        }
        return idx < value.length && startsWithFormulaTrigger(value.substring(idx))
    }

    /**
     * Prefixes values starting with spreadsheet formula trigger characters (`=`, `+`, `-`, `@`,
     * `\t`, `\r`, or leading spaces followed by a trigger) — as well as values already prefixed
     * with one or more apostrophes before such a trigger — with a single apostrophe (`'`).
     */
    fun neutralizeFormula(value: String): String =
        if (startsWithOptionalApostrophesThenTrigger(value)) "'$value" else value

    /**
     * Removes a single leading apostrophe inserted exclusively to neutralize a formula trigger
     * (including values originally starting with apostrophes before a trigger), leaving ordinary
     * apostrophe text untouched (e.g. `"'αριστερό"` stays `"'αριστερό"`, `"'"` stays `"'"`).
     */
    fun deneutralizeFormula(value: String): String =
        if (value.length >= 2 && value[0] == '\'' && startsWithOptionalApostrophesThenTrigger(value.substring(1))) {
            value.substring(1)
        } else {
            value
        }

    /**
     * Formats a single CSV cell using RFC 4180 quoting and optional formula neutralization.
     */
    fun formatCell(value: String, neutralizeFormulas: Boolean = true): String {
        val safe = if (neutralizeFormulas) neutralizeFormula(value) else value
        return if (
            safe.contains(',') ||
            safe.contains('"') ||
            safe.contains('\n') ||
            safe.contains('\r') ||
            safe.contains(';') ||
            safe.contains('\t')
        ) {
            "\"${safe.replace("\"", "\"\"")}\""
        } else {
            safe
        }
    }

    private fun csvRow(fields: List<String>): String =
        fields.joinToString(",") { formatCell(it, neutralizeFormulas = true) }

    private fun csvExportRow(cells: List<ExportCell>): String =
        cells.joinToString(",") { cell ->
            when (cell) {
                is ExportCell.TextCell -> formatCell(cell.text, neutralizeFormulas = true)
                is ExportCell.NumberCell -> formatCell(cell.numericText, neutralizeFormulas = false)
                ExportCell.EmptyCell -> ""
            }
        }

    private fun detectDelimiter(lines: List<String>): Char {
        val sample = lines.take(10)
        var commaOutsideQuotes = 0
        var semiOutsideQuotes = 0
        for (line in sample) {
            var inQuotes = false
            for (ch in line) {
                when (ch) {
                    '"' -> inQuotes = !inQuotes
                    ',' -> if (!inQuotes) commaOutsideQuotes++
                    ';' -> if (!inQuotes) semiOutsideQuotes++
                }
            }
        }
        return if (semiOutsideQuotes > commaOutsideQuotes) ';' else ','
    }

    private fun parseRecords(text: String, delimiter: Char): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var currentRow = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0

        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    delimiter -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                    }
                    '\r' -> {
                        if (i + 1 < text.length && text[i + 1] == '\n') i++
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rows.add(currentRow)
                        currentRow = ArrayList()
                    }
                    '\n' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rows.add(currentRow)
                        currentRow = ArrayList()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }

        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            rows.add(currentRow)
        }
        return rows
    }
}
