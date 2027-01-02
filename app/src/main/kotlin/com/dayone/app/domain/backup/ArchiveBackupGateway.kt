package com.dayone.app.domain.backup

import android.net.Uri
import com.dayone.app.data.local.ExportedArchiveFile
import com.dayone.app.domain.spreadsheet.SpreadsheetFileFormat
import java.time.LocalDate

/**
 * Abstraction over local export file writes, direct SAF document saves, and bounded import reads
 * so sync/backup ViewModel logic stays testable without Android `Context`.
 */
interface ArchiveBackupGateway {
    suspend fun writeExportFile(
        bytes: ByteArray,
        format: SpreadsheetFileFormat,
        date: LocalDate = LocalDate.now(),
    ): Result<ExportedArchiveFile>

    suspend fun writeBackupZipFile(
        bytes: ByteArray,
        fileName: String,
    ): Result<ExportedArchiveFile>

    suspend fun writeZipToUri(
        uri: Uri,
        bytes: ByteArray,
    ): Result<String>

    suspend fun readImportBytes(uri: Uri): Result<Pair<String, ByteArray>>
}
