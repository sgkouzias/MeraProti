package com.dayone.app.data.sync

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.net.toUri
import com.dayone.app.domain.sync.MAX_SYNC_JSON_BYTES
import com.dayone.app.domain.sync.SYNC_FILE_DEFAULT_NAME
import com.dayone.app.domain.sync.SyncFileGateway
import com.dayone.app.domain.sync.SyncFileReadResult
import com.dayone.app.domain.sync.SyncFileWriteResult
import com.dayone.app.domain.sync.SyncSnapshotCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * Android Storage Access Framework implementation of [SyncFileGateway] for the shared
 * `meraproti-sync.json` file.
 *
 * ## SAF Permission Guards
 * - Always requests both `FLAG_GRANT_READ_URI_PERMISSION` and `FLAG_GRANT_WRITE_URI_PERMISSION`
 *   persistably via `takePersistableUriPermission`.
 * - Verifies `persistedUriPermissions` before every read/write so revoked Drive/document access
 *   fails gracefully with [SyncFileReadResult.PermissionRevoked] /
 *   [SyncFileWriteResult.PermissionRevoked] instead of crashing.
 * - Bounds reads to [MAX_SYNC_JSON_BYTES] (10 MB) and verifies written payloads via SHA-256
 *   read-back before reporting success.
 */
class SafSyncFileStorage(
    context: Context,
) : SyncFileGateway {

    private val appContext = context.applicationContext

    /**
     * Takes persistable read/write permission for the shared sync document [uri] and resolves its
     * display name.
     */
    fun takePersistableDocumentPermission(uri: Uri): Result<String> = runCatching {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        appContext.contentResolver.takePersistableUriPermission(uri, flags)
        resolveDisplayName(uri)
    }

    override fun hasPersistedReadWritePermission(uriString: String): Boolean {
        val targetUri = runCatching { uriString.toUri() }.getOrNull() ?: return false
        return appContext.contentResolver.persistedUriPermissions.any { permission ->
            permission.uri == targetUri && permission.isReadPermission && permission.isWritePermission
        }
    }

    override fun releasePersistableDocumentPermission(uriString: String?) {
        if (uriString.isNullOrBlank()) return
        runCatching {
            val uri = uriString.toUri()
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            appContext.contentResolver.releasePersistableUriPermission(uri, flags)
        }.onFailure { error ->
            Log.w(TAG, "Best-effort release of persisted sync document URI failed", error)
        }
    }

    override suspend fun readFile(uriString: String): SyncFileReadResult = withContext(Dispatchers.IO) {
        try {
            val uri = uriString.toUri()
            if (!hasPersistedReadWritePermission(uriString)) {
                return@withContext SyncFileReadResult.PermissionRevoked(
                    "Ανακλήθηκε η άδεια πρόσβασης στο αρχείο συγχρονισμού.",
                )
            }
            val bytes = readBoundedBytes(uri)
            SyncFileReadResult.Content(
                bytes = bytes,
                sha256Hex = SyncSnapshotCodec.sha256Hex(bytes),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            SyncFileReadResult.PermissionRevoked(
                "Ανακλήθηκε η άδεια πρόσβασης στο αρχείο συγχρονισμού.",
            )
        } catch (e: IOException) {
            SyncFileReadResult.Error(
                "Αδυναμία ανάγνωσης αρχείου συγχρονισμού (${e.message ?: "σφάλμα σύνδεσης"}).",
            )
        } catch (e: Exception) {
            SyncFileReadResult.Error(
                e.message ?: "Αδυναμία ανάγνωσης αρχείου συγχρονισμού.",
            )
        }
    }

    override suspend fun writeFile(
        uriString: String,
        bytes: ByteArray,
    ): SyncFileWriteResult = withContext(Dispatchers.IO) {
        try {
            if (bytes.size > MAX_SYNC_JSON_BYTES) {
                return@withContext SyncFileWriteResult.Error(
                    "Το αρχείο συγχρονισμού υπερβαίνει το όριο μεγέθους (10 MB).",
                )
            }
            val uri = uriString.toUri()
            if (!hasPersistedReadWritePermission(uriString)) {
                return@withContext SyncFileWriteResult.PermissionRevoked(
                    "Ανακλήθηκε η άδεια εγγραφής στο αρχείο συγχρονισμού.",
                )
            }

            val outStream = appContext.contentResolver.openOutputStream(uri, "wt")
                ?: appContext.contentResolver.openOutputStream(uri)
                ?: return@withContext SyncFileWriteResult.Error(
                    "Αδυναμία ανοίγματος του αρχείου συγχρονισμού για εγγραφή.",
                )
            outStream.use { out ->
                out.write(bytes)
                out.flush()
            }

            val expectedHash = SyncSnapshotCodec.sha256Hex(bytes)
            val verifiedBytes = readBoundedBytes(uri)
            val actualHash = SyncSnapshotCodec.sha256Hex(verifiedBytes)
            if (actualHash != expectedHash) {
                return@withContext SyncFileWriteResult.Error(
                    "Αποτυχία επαλήθευσης εγγραφής του αρχείου συγχρονισμού.",
                )
            }
            SyncFileWriteResult.Success(actualHash)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            SyncFileWriteResult.PermissionRevoked(
                "Ανακλήθηκε η άδεια εγγραφής στο αρχείο συγχρονισμού.",
            )
        } catch (e: IOException) {
            SyncFileWriteResult.Error(
                "Αδυναμία εγγραφής στο αρχείο συγχρονισμού (${e.message ?: "σφάλμα σύνδεσης"}).",
            )
        } catch (e: Exception) {
            SyncFileWriteResult.Error(
                e.message ?: "Αδυναμία εγγραφής στο αρχείο συγχρονισμού.",
            )
        }
    }

    private fun readBoundedBytes(uri: Uri): ByteArray {
        val reportedSize = resolveSizeBytes(uri)
        if (reportedSize != null && reportedSize > MAX_SYNC_JSON_BYTES.toLong()) {
            throw IOException("Το αρχείο υπερβαίνει το επιτρεπτό όριο (10 MB).")
        }
        val input = appContext.contentResolver.openInputStream(uri)
            ?: throw IOException("Αδυναμία ανοίγματος του αρχείου για ανάγνωση.")
        return input.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0L
            var read = stream.read(buffer)
            while (read > 0) {
                total += read
                if (total > MAX_SYNC_JSON_BYTES.toLong()) {
                    throw IOException("Το αρχείο υπερβαίνει το επιτρεπτό όριο (10 MB).")
                }
                out.write(buffer, 0, read)
                read = stream.read(buffer)
            }
            out.toByteArray()
        }
    }

    private fun resolveDisplayName(uri: Uri): String =
        runCatching {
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
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: SYNC_FILE_DEFAULT_NAME

    private fun resolveSizeBytes(uri: Uri): Long? =
        runCatching {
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

    private companion object {
        const val TAG = "SafSyncFileStorage"
    }
}
