package com.dayone.app.domain.backup

import android.net.Uri
import com.dayone.app.data.local.ExportedSheetsFile
import com.dayone.app.domain.sheets.SheetsFileFormat
import java.time.LocalDate

/**
 * Abstraction over local export file writes, direct SAF document saves, and bounded import reads
 * so sync/backup ViewModel logic stays testable without Android `Context`.
 */
interface SheetsExportGateway {
    suspend fun writeExportFile(
        bytes: ByteArray,
        format: SheetsFileFormat,
        date: LocalDate = LocalDate.now(),
    ): Result<ExportedSheetsFile>

    suspend fun writeBackupZipFile(
        bytes: ByteArray,
        fileName: String,
    ): Result<ExportedSheetsFile>

    suspend fun writeZipToUri(
        uri: Uri,
        bytes: ByteArray,
    ): Result<String>

    suspend fun readImportBytes(uri: Uri): Result<Pair<String, ByteArray>>
}
