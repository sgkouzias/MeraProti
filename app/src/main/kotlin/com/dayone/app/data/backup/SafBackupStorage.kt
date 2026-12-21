package com.dayone.app.data.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.dayone.app.domain.backup.MAX_BACKUP_ZIP_BYTES
import com.dayone.app.domain.backup.SafBackupGateway
import com.dayone.app.domain.backup.SafBackupWriteException
import com.dayone.app.domain.backup.SafBackupWriteResult
import com.dayone.app.domain.backup.formatBackupZipTooLargeMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * Manages persisted Android Storage Access Framework (SAF) directory permissions, atomic verified
 * `meraproti_autobackup_*.zip` writes, strict auto-backup rotation, and optional cleanup on reset.
 */
class SafBackupStorage(
    context: Context,
) : SafBackupGateway {
    private val appContext = context.applicationContext

    /**
     * Takes persistable read/write permission for [treeUri] and returns a human-readable folder name.
     */
    override fun takePersistableTreePermission(treeUri: Uri): Result<String> = runCatching {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        appContext.contentResolver.takePersistableUriPermission(treeUri, flags)
        resolveFolderDisplayName(treeUri)
    }

    /** Safely releases a previously persisted read/write SAF URI permission, if any. */
    override fun releasePersistableTreePermission(treeUriString: String?) {
        if (treeUriString.isNullOrBlank()) return
        runCatching {
            val treeUri = treeUriString.toUri()
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            appContext.contentResolver.releasePersistableUriPermission(treeUri, flags)
        }.onFailure { error ->
            Log.w(TAG, "Best-effort release of persisted SAF URI permission failed", error)
        }
    }

    /** Returns `true` when [treeUri] still holds persisted read and write permissions. */
    override fun hasPersistedReadWritePermission(treeUri: Uri): Boolean =
        appContext.contentResolver.persistedUriPermissions.any { permission ->
            permission.uri == treeUri && permission.isReadPermission && permission.isWritePermission
        }

    /**
     * Atomically writes [zipBytes] into [treeUriString] (temp file → read-back verify → rename)
     * and deletes older `meraproti_autobackup_*.zip` files beyond [maxKeep].
     */
    override suspend fun writeZipWithRotation(
        treeUriString: String,
        fileName: String,
        zipBytes: ByteArray,
        maxKeep: Int,
    ): Result<SafBackupWriteResult> = withContext(Dispatchers.IO) {
        try {
            if (zipBytes.size.toLong() > MAX_BACKUP_ZIP_BYTES) {
                return@withContext Result.failure(
                    SafBackupWriteException(
                        message = formatBackupZipTooLargeMessage(zipBytes.size.toLong(), MAX_BACKUP_ZIP_BYTES),
                        isRetryable = false,
                    ),
                )
            }

            val treeUri = treeUriString.toUri()
            if (!hasPersistedReadWritePermission(treeUri)) {
                return@withContext Result.failure(
                    SafBackupWriteException(
                        message = "Ανακλήθηκε η άδεια πρόσβασης στον φάκελο backup. Επιλέξτε ξανά φάκελο.",
                        isRetryable = false,
                        isPermissionRevoked = true,
                    ),
                )
            }

            val treeDir = DocumentFile.fromTreeUri(appContext, treeUri)
                ?: return@withContext Result.failure(
                    SafBackupWriteException(
                        message = "Ο επιλεγμένος φάκελος backup δεν είναι διαθέσιμος.",
                        isRetryable = false,
                    ),
                )
            if (!treeDir.exists() || !treeDir.isDirectory || !treeDir.canWrite()) {
                return@withContext Result.failure(
                    SafBackupWriteException(
                        message = "Ο επιλεγμένος φάκελος backup διαγράφηκε ή δεν επιτρέπει εγγραφή.",
                        isRetryable = false,
                    ),
                )
            }

            val writeResult = SafAtomicZipWriter.writeAndRotate(
                dir = DocumentFileDirectoryOps(treeDir),
                requestedFileName = fileName,
                zipBytes = zipBytes,
                maxKeep = maxKeep,
                nowEpochMs = System.currentTimeMillis(),
            )
            Result.success(writeResult)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SafBackupWriteException) {
            Result.failure(e)
        } catch (e: SecurityException) {
            Result.failure(
                SafBackupWriteException(
                    message = "Ανακλήθηκε η άδεια πρόσβασης στον φάκελο backup. Επιλέξτε ξανά φάκελο.",
                    isRetryable = false,
                    isPermissionRevoked = true,
                    cause = e,
                ),
            )
        } catch (e: IOException) {
            Result.failure(
                SafBackupWriteException(
                    message = "Παροδικό σφάλμα εγγραφής backup στον φάκελο SAF: ${e.message ?: "σφάλμα I/O"}.",
                    isRetryable = true,
                    cause = e,
                ),
            )
        } catch (e: Exception) {
            Result.failure(
                SafBackupWriteException(
                    message = e.message ?: "Αποτυχία αποθήκευσης backup στον επιλεγμένο φάκελο.",
                    isRetryable = false,
                    cause = e,
                ),
            )
        }
    }

    /**
     * Deletes strictly auto-backup archives (`meraproti_autobackup_*.zip`) inside [treeUriString].
     * Manual backups and unrelated files are never deleted.
     */
    override suspend fun deleteAutoBackupFiles(treeUriString: String): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val treeUri = treeUriString.toUri()
            if (!hasPersistedReadWritePermission(treeUri)) {
                return@withContext Result.failure(
                    SafBackupWriteException(
                        message = "Δεν υπάρχει πλέον άδεια πρόσβασης στον φάκελο backup για διαγραφή των εξωτερικών αντιγράφων.",
                        isRetryable = false,
                        isPermissionRevoked = true,
                    ),
                )
            }
            val treeDir = DocumentFile.fromTreeUri(appContext, treeUri)
            if (treeDir == null || !treeDir.exists() || !treeDir.isDirectory) {
                return@withContext Result.failure(
                    SafBackupWriteException(
                        message = "Ο επιλεγμένος φάκελος backup δεν είναι διαθέσιμος για επαλήθευση ή διαγραφή των εξωτερικών αντιγράφων.",
                        isRetryable = false,
                    ),
                )
            }
            SafAtomicZipWriter.deleteAutoBackupFiles(DocumentFileDirectoryOps(treeDir))
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            Result.failure(
                SafBackupWriteException(
                    message = "Δεν υπάρχει πλέον άδεια πρόσβασης στον φάκελο backup για διαγραφή των εξωτερικών αντιγράφων.",
                    isRetryable = false,
                    isPermissionRevoked = true,
                    cause = e,
                ),
            )
        } catch (e: Exception) {
            Result.failure(
                SafBackupWriteException(
                    message = e.message ?: "Αποτυχία διαγραφής των εξωτερικών αυτόματων αντιγράφων.",
                    isRetryable = false,
                    cause = e,
                ),
            )
        }
    }

    private inner class DocumentFileDirectoryOps(
        private val treeDir: DocumentFile,
    ) : SafDirectoryOps {

        private val cachedDocs = mutableMapOf<String, DocumentFile>()

        override fun listFiles(): List<SafDocEntry> {
            val docs = treeDir.listFiles().filter { it.isFile }
            cachedDocs.clear()
            return docs.mapNotNull { doc ->
                val name = doc.name ?: return@mapNotNull null
                val id = doc.uri.toString()
                cachedDocs[id] = doc
                SafDocEntry(
                    id = id,
                    name = name,
                    lastModifiedEpochMs = doc.lastModified(),
                )
            }
        }

        override fun createFile(mimeType: String, name: String): SafDocEntry? {
            val created = treeDir.createFile(mimeType, name) ?: return null
            val id = created.uri.toString()
            cachedDocs[id] = created
            return SafDocEntry(
                id = id,
                name = created.name ?: name,
                lastModifiedEpochMs = created.lastModified(),
            )
        }

        override fun writeBytes(id: String, bytes: ByteArray) {
            val uri = resolveUri(id)
            val stream = appContext.contentResolver.openOutputStream(uri, "wt")
                ?: appContext.contentResolver.openOutputStream(uri)
                ?: throw IOException("Αδυναμία ανοίγματος ροής εγγραφής.")
            stream.use { out ->
                out.write(bytes)
                out.flush()
            }
        }

        override fun readBytes(id: String): ByteArray? {
            val uri = resolveUri(id)
            return appContext.contentResolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0L
                var read = input.read(buffer)
                while (read > 0) {
                    total += read
                    if (total > MAX_BACKUP_ZIP_BYTES) {
                        throw IOException("Το αρχείο επαλήθευσης υπερβαίνει το επιτρεπτό όριο.")
                    }
                    out.write(buffer, 0, read)
                    read = input.read(buffer)
                }
                out.toByteArray()
            }
        }

        override fun renameTo(id: String, newName: String): SafDocEntry? {
            val doc = cachedDocs[id] ?: return null
            val renamed = runCatching { doc.renameTo(newName) }.getOrDefault(false)
            if (!renamed) return null
            val newUri = doc.uri
            val newId = newUri.toString()
            if (newId != id) {
                cachedDocs.remove(id)
                cachedDocs[newId] = doc
            }
            val actualName = runCatching { doc.name }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: runCatching { DocumentFile.fromSingleUri(appContext, newUri)?.name }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                ?: runCatching {
                    treeDir.listFiles().firstOrNull { it.uri == newUri }?.name
                }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: ""
            val modified = runCatching { doc.lastModified() }.getOrDefault(0L)
            return SafDocEntry(
                id = newId,
                name = actualName,
                lastModifiedEpochMs = modified,
            )
        }

        override fun delete(id: String): Boolean {
            val doc = cachedDocs.remove(id) ?: return false
            return runCatching { doc.delete() }.getOrDefault(false)
        }

        private fun resolveUri(id: String): Uri = cachedDocs[id]?.uri ?: id.toUri()
    }

    private fun resolveFolderDisplayName(treeUri: Uri): String {
        val docName = runCatching {
            DocumentFile.fromTreeUri(appContext, treeUri)?.name
        }.getOrNull()?.takeIf { it.isNotBlank() }
        if (docName != null) return docName

        val lastSegment = treeUri.lastPathSegment?.let(Uri::decode)?.takeIf { it.isNotBlank() }
        return lastSegment?.substringAfterLast(':')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "Επιλεγμένος φάκελος"
    }

    private companion object {
        private const val TAG = "SafBackupStorage"
    }
}
