package com.dayone.app.data.local

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.dayone.app.domain.backup.BackupZipTooLargeException
import com.dayone.app.domain.backup.MAX_BACKUP_ZIP_BYTES
import com.dayone.app.domain.backup.ArchiveBackupGateway
import com.dayone.app.domain.backup.runCatchingExceptCancellation
import com.dayone.app.domain.spreadsheet.SpreadsheetFileFormat
import com.dayone.app.domain.storage.ExportFileCleaner
import com.dayone.app.ui.share.DaySummaryShareManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.util.UUID

data class ExportedArchiveFile(
    val file: File,
    val contentUri: Uri,
    val mimeType: String,
    val displayName: String,
)

/**
 * Pure-JVM testable non-destructive local and stream write helpers that enforce size limits
 * upfront, avoid overwriting existing destinations, write via temp files where supported, and
 * verify persisted content byte-for-byte.
 */
internal object NonDestructiveFileWriter {

    private const val CHUNK_SIZE = 8192

    fun resolveUniqueLocalFile(dir: File, requestedFileName: String): File {
        val candidate = File(dir, requestedFileName)
        if (!candidate.exists()) return candidate
        val dotIdx = requestedFileName.lastIndexOf('.')
        val base = if (dotIdx > 0) requestedFileName.substring(0, dotIdx) else requestedFileName
        val ext = if (dotIdx > 0) requestedFileName.substring(dotIdx) else ""
        var counter = 2
        while (true) {
            val next = File(dir, "${base}_$counter$ext")
            if (!next.exists()) return next
            counter++
        }
    }

    fun writeLocalFileNonDestructively(
        dir: File,
        requestedFileName: String,
        bytes: ByteArray,
        maxBytes: Long? = null,
    ): File {
        if (maxBytes != null && bytes.size.toLong() > maxBytes) {
            throw BackupZipTooLargeException(bytes.size.toLong(), maxBytes)
        }
        dir.mkdirs()
        val targetFile = resolveUniqueLocalFile(dir, requestedFileName)
        val tempFile = File(dir, ".${targetFile.name}.${UUID.randomUUID().toString().take(8)}.tmp")
        try {
            FileOutputStream(tempFile).use { output ->
                var offset = 0
                while (offset < bytes.size) {
                    val count = minOf(CHUNK_SIZE, bytes.size - offset)
                    output.write(bytes, offset, count)
                    offset += count
                }
                output.flush()
            }
            if (tempFile.length() != bytes.size.toLong()) {
                throw IOException("Η επαλήθευση μεγέθους του προσωρινού αρχείου ${targetFile.name} απέτυχε.")
            }
            val finalTarget = if (targetFile.exists()) {
                resolveUniqueLocalFile(dir, requestedFileName)
            } else {
                targetFile
            }
            if (!tempFile.renameTo(finalTarget)) {
                throw IOException("Αδυναμία μετακίνησης του προσωρινού αρχείου στο ${finalTarget.name}.")
            }
            return finalTarget
        } catch (err: Throwable) {
            runCatching {
                if (tempFile.exists()) tempFile.delete()
            }.onFailure { cleanupError ->
                err.addSuppressed(cleanupError)
            }
            throw err
        }
    }

    fun writeZipToStreamNonDestructively(
        bytes: ByteArray,
        maxBytes: Long = MAX_BACKUP_ZIP_BYTES,
        hasExistingContent: () -> Boolean,
        openOutput: () -> OutputStream,
        openInput: () -> InputStream,
    ) {
        if (bytes.size.toLong() > maxBytes) {
            throw BackupZipTooLargeException(bytes.size.toLong(), maxBytes)
        }
        if (hasExistingContent()) {
            throw IOException(
                "Ο επιλεγμένος προορισμός περιέχει ήδη δεδομένα. Επιλέξτε νέο αρχείο για να μην αντικατασταθεί υπάρχον αντίγραφο.",
            )
        }

        openOutput().use { out ->
            var offset = 0
            while (offset < bytes.size) {
                val count = minOf(CHUNK_SIZE, bytes.size - offset)
                out.write(bytes, offset, count)
                offset += count
            }
            out.flush()
        }

        openInput().use { input ->
            val buffer = ByteArray(CHUNK_SIZE)
            var offset = 0
            var read = input.read(buffer)
            while (read > 0) {
                if (offset + read > bytes.size) {
                    throw IOException("Η επαλήθευση μεγέθους/περιεχομένου του αντιγράφου .zip απέτυχε.")
                }
                for (i in 0 until read) {
                    if (buffer[i] != bytes[offset + i]) {
                        throw IOException("Η επαλήθευση μεγέθους/περιεχομένου του αντιγράφου .zip απέτυχε.")
                    }
                }
                offset += read
                read = input.read(buffer)
            }
            if (offset != bytes.size) {
                throw IOException("Η επαλήθευση μεγέθους/περιεχομένου του αντιγράφου .zip απέτυχε.")
            }
        }
    }
}

/**
 * Manages app-private spreadsheet export files, `FileProvider` sharing intents, and bounded import
 * reads for `.xlsx` and `.csv` backups.
 */
class ArchiveBackupManager(
    context: Context,
) : ExportFileCleaner, ArchiveBackupGateway {

    private val appContext = context.applicationContext
    private val exportsDir: File by lazy {
        File(appContext.filesDir, EXPORTS_DIR_NAME).apply { mkdirs() }
    }

    override suspend fun writeExportFile(
        bytes: ByteArray,
        format: SpreadsheetFileFormat,
        date: LocalDate,
    ): Result<ExportedArchiveFile> = withContext(Dispatchers.IO) {
        runCatchingExceptCancellation {
            val extension = when (format) {
                SpreadsheetFileFormat.XLSX -> "xlsx"
                SpreadsheetFileFormat.CSV -> "csv"
            }
            val mimeType = when (format) {
                SpreadsheetFileFormat.XLSX -> MIME_XLSX
                SpreadsheetFileFormat.CSV -> MIME_CSV
            }
            val requestedFileName = "MeraProti_Export_${date}.$extension"
            val outFile = NonDestructiveFileWriter.writeLocalFileNonDestructively(
                dir = exportsDir,
                requestedFileName = requestedFileName,
                bytes = bytes,
            )
            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                outFile,
            )
            ExportedArchiveFile(
                file = outFile,
                contentUri = uri,
                mimeType = mimeType,
                displayName = outFile.name,
            )
        }
    }

    override suspend fun writeBackupZipFile(
        bytes: ByteArray,
        fileName: String,
    ): Result<ExportedArchiveFile> = withContext(Dispatchers.IO) {
        runCatchingExceptCancellation {
            val outFile = NonDestructiveFileWriter.writeLocalFileNonDestructively(
                dir = exportsDir,
                requestedFileName = fileName,
                bytes = bytes,
                maxBytes = MAX_BACKUP_ZIP_BYTES,
            )
            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                outFile,
            )
            ExportedArchiveFile(
                file = outFile,
                contentUri = uri,
                mimeType = MIME_ZIP,
                displayName = outFile.name,
            )
        }
    }

    fun buildShareIntent(exported: ExportedArchiveFile): Intent {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = exported.mimeType
            putExtra(Intent.EXTRA_STREAM, exported.contentUri)
            putExtra(Intent.EXTRA_SUBJECT, exported.displayName)
            putExtra(Intent.EXTRA_TEXT, "Δεδομένα ιστορικού Μέρα Πρώτη")
            clipData = ClipData.newUri(appContext.contentResolver, exported.displayName, exported.contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, "Κοινοποίηση αρχείου ιστορικού").apply {
            clipData = sendIntent.clipData
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /**
     * Writes a full plaintext `.zip` backup directly to a user-chosen SAF document [uri] without
     * overwriting an existing non-empty destination, and verifies the persisted content via
     * byte-for-byte read-back before returning success.
     */
    override suspend fun writeZipToUri(
        uri: Uri,
        bytes: ByteArray,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatchingExceptCancellation {
            NonDestructiveFileWriter.writeZipToStreamNonDestructively(
                bytes = bytes,
                maxBytes = MAX_BACKUP_ZIP_BYTES,
                hasExistingContent = { hasExistingUriContent(uri) },
                openOutput = {
                    appContext.contentResolver.openOutputStream(uri, "wt")
                        ?: appContext.contentResolver.openOutputStream(uri)
                        ?: throw IOException("Δεν ήταν δυνατή η εγγραφή στον επιλεγμένο προορισμό.")
                },
                openInput = {
                    appContext.contentResolver.openInputStream(uri)
                        ?: throw IOException("Δεν ήταν δυνατή η επαλήθευση του αποθηκευμένου αντιγράφου.")
                },
            )
            resolveDisplayName(uri) ?: "meraproti_backup.zip"
        }
    }

    override suspend fun readImportBytes(uri: Uri): Result<Pair<String, ByteArray>> = withContext(Dispatchers.IO) {
        runCatchingExceptCancellation {
            val displayName = resolveDisplayName(uri) ?: "Αρχείο ιστορικού"
            val reportedSize = resolveSizeBytes(uri)
            if (reportedSize != null && reportedSize > MAX_BACKUP_ZIP_BYTES) {
                error("Το επιλεγμένο αρχείο υπερβαίνει το επιτρεπτό όριο μεγέθους (25 MB).")
            }
            val bytes = appContext.contentResolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0L
                var read = input.read(buffer)
                while (read > 0) {
                    total += read
                    if (total > MAX_BACKUP_ZIP_BYTES) {
                        error("Το επιλεγμένο αρχείο υπερβαίνει το επιτρεπτό όριο μεγέθους (25 MB).")
                    }
                    out.write(buffer, 0, read)
                    read = input.read(buffer)
                }
                out.toByteArray()
            } ?: error("Δεν ήταν δυνατή η ανάγνωση του επιλεγμένου αρχείου.")

            displayName to bytes
        }
    }

    override suspend fun clearExportFiles() {
        withContext(Dispatchers.IO) {
            runCatchingExceptCancellation {
                val baseDir = exportsDir.canonicalFile
                if (!baseDir.exists()) return@runCatchingExceptCancellation
                baseDir.listFiles()?.forEach { file ->
                    val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return@forEach
                    if (canonical.isFile && canonical.parentFile == baseDir) {
                        canonical.delete()
                    }
                }
            }
            runCatchingExceptCancellation {
                val shareDir = File(appContext.cacheDir, DaySummaryShareManager.SHARE_CACHE_SUBDIR)
                DaySummaryShareManager.cleanAllSharePngs(shareDir)
            }
        }
    }

    private fun hasExistingUriContent(uri: Uri): Boolean {
        val reportedSize = resolveSizeBytes(uri)
        if (reportedSize != null && reportedSize > 0L) {
            return true
        }
        return runCatching {
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                input.read() >= 0
            } ?: false
        }.getOrDefault(false)
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun resolveSizeBytes(uri: Uri): Long? {
        return runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    companion object {
        private const val EXPORTS_DIR_NAME = "exports"
        private const val MIME_XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        private const val MIME_CSV = "text/csv"
        private const val MIME_ZIP = "application/zip"
    }
}
