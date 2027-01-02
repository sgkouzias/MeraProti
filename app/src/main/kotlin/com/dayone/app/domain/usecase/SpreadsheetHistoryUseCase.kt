package com.dayone.app.domain.usecase

import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.repository.DayOneRepository
import com.dayone.app.domain.spreadsheet.SpreadsheetExportFormatter
import com.dayone.app.domain.spreadsheet.ImportStrategy
import com.dayone.app.domain.spreadsheet.SpreadsheetParseResult

/**
 * Coordinates exporting DayOne records to `.xlsx`/`.csv` and parsing/importing spreadsheet backups.
 */
class SpreadsheetHistoryUseCase(
    private val repository: DayOneRepository,
    private val formatter: SpreadsheetExportFormatter,
) {

    /** Returns `(dayRecordsCount, feedingSlotsCount)` currently persisted in the database. */
    suspend fun getCurrentDatabaseSummary(): Pair<Int, Int> {
        val records = repository.getAllDayRecords()
        return records.size to records.sumOf { it.feedingSlots.size }
    }

    /** Exports all persisted day records as a Google Sheets-compatible `.xlsx` workbook. */
    suspend fun exportXlsx(): ByteArray {
        val records = repository.getAllDayRecords()
        return formatter.exportToXlsx(records)
    }

    /** Exports all persisted day records as UTF-8 `.csv` bytes. */
    suspend fun exportCsv(): ByteArray {
        val records = repository.getAllDayRecords()
        return formatter.exportToCsv(records)
    }

    /** Parses spreadsheet [bytes] (`.xlsx` or `.csv`) into a [SpreadsheetParseResult]. */
    fun parseImport(bytes: ByteArray): SpreadsheetParseResult = formatter.parse(bytes)

    /** Persists parsed [records] using [strategy] (`MERGE_UPSERT` or `REPLACE_ALL`). */
    suspend fun applyImport(records: List<DayRecord>, strategy: ImportStrategy) {
        repository.importDayRecords(records, strategy)
    }
}
