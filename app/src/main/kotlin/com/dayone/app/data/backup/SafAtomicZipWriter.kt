package com.dayone.app.data.backup

import com.dayone.app.domain.backup.AUTO_BACKUP_FILE_PREFIX
import com.dayone.app.domain.backup.BACKUP_FILE_SUFFIX
import com.dayone.app.domain.backup.BackupReminderPolicy
import com.dayone.app.domain.backup.BackupRotationEntry
import com.dayone.app.domain.backup.MAX_AUTO_BACKUP_FILES
import com.dayone.app.domain.backup.SafBackupWriteException
import com.dayone.app.domain.backup.TEMP_BACKUP_FILE_SUFFIX

/** Minimal metadata representing a single regular file inside a SAF backup directory. */
data class SafDocEntry(
    val id: String,
    val name: String,
    val lastModifiedEpochMs: Long,
)

/** Abstract directory operations enabling pure-JVM testing of atomic SAF backup writes. */
interface SafDirectoryOps {
    fun listFiles(): List<SafDocEntry>
    fun createFile(mimeType: String, name: String): SafDocEntry?
    fun writeBytes(id: String, bytes: ByteArray)
    fun readBytes(id: String): ByteArray?
    fun renameTo(id: String, newName: String): Boolean
    fun delete(id: String): Boolean
}

/**
 * Performs safe, verified SAF `.zip` writes using a temporary `.tmp` file, exact read-back
 * verification, collision-free naming, atomic rename (with verified copy fallback when a SAF
 * provider does not support rename), and strict auto-backup-only rotation.
 */
object SafAtomicZipWriter {

    private const val MIME_OCTET_STREAM = "application/octet-stream"
    private const val MIME_ZIP = "application/zip"
    private const val STALE_TEMP_AGE_MS = 60L * 60L * 1000L

    fun writeAndRotate(
        dir: SafDirectoryOps,
        requestedFileName: String,
        zipBytes: ByteArray,
        maxKeep: Int = MAX_AUTO_BACKUP_FILES,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): String {
        val existingNames = dir.listFiles().map { it.name }.toSet()
        val finalName = resolveUniqueFileName(requestedFileName, existingNames)
        val tempName = "${finalName.removeSuffix(BACKUP_FILE_SUFFIX)}$TEMP_BACKUP_FILE_SUFFIX"

        val tempDoc = dir.createFile(MIME_OCTET_STREAM, tempName)
            ?: throw SafBackupWriteException(
                message = "Δεν ήταν δυνατή η δημιουργία προσωρινού αρχείου $tempName στον φάκελο backup.",
                isRetryable = true,
            )

        val committedDocId: String
        try {
            dir.writeBytes(tempDoc.id, zipBytes)
            val tempReadBack = dir.readBytes(tempDoc.id)
            if (tempReadBack == null || tempReadBack.size != zipBytes.size || !tempReadBack.contentEquals(zipBytes)) {
                runCatching { dir.delete(tempDoc.id) }
                throw SafBackupWriteException(
                    message = "Αποτυχία επαλήθευσης εγγραφής του προσωρινού αρχείου backup.",
                    isRetryable = true,
                )
            }

            if (dir.renameTo(tempDoc.id, finalName)) {
                committedDocId = tempDoc.id
            } else {
                // Provider does not support rename: create final file, write + verify, then remove temp.
                val finalDoc = dir.createFile(MIME_ZIP, finalName)
                    ?: run {
                        runCatching { dir.delete(tempDoc.id) }
                        throw SafBackupWriteException(
                            message = "Δεν ήταν δυνατή η δημιουργία του αρχείου $finalName στον φάκελο backup.",
                            isRetryable = true,
                        )
                    }
                try {
                    dir.writeBytes(finalDoc.id, zipBytes)
                    val finalReadBack = dir.readBytes(finalDoc.id)
                    if (finalReadBack == null || finalReadBack.size != zipBytes.size || !finalReadBack.contentEquals(zipBytes)) {
                        runCatching { dir.delete(finalDoc.id) }
                        runCatching { dir.delete(tempDoc.id) }
                        throw SafBackupWriteException(
                            message = "Αποτυχία επαλήθευσης του τελικού αρχείου backup $finalName.",
                            isRetryable = true,
                        )
                    }
                } catch (e: SafBackupWriteException) {
                    throw e
                } catch (t: Throwable) {
                    runCatching { dir.delete(finalDoc.id) }
                    runCatching { dir.delete(tempDoc.id) }
                    throw t
                }
                runCatching { dir.delete(tempDoc.id) }
                committedDocId = finalDoc.id
            }
        } catch (e: SafBackupWriteException) {
            throw e
        } catch (t: Throwable) {
            runCatching { dir.delete(tempDoc.id) }
            throw t
        }

        // Rotation & stale orphan .tmp cleanup (never touches manual backups or foreign files).
        runCatching {
            val currentFiles = dir.listFiles()
            val entries = currentFiles.map { doc ->
                BackupRotationEntry(
                    id = doc.id,
                    name = doc.name,
                    lastModifiedEpochMs = doc.lastModifiedEpochMs,
                )
            }
            val toDeleteIds = BackupReminderPolicy.selectBackupsToDelete(
                files = entries,
                maxKeep = maxKeep,
                protectedIds = setOf(committedDocId),
            ).map { it.id }.toSet()

            currentFiles.forEach { doc ->
                val isStaleAutoTemp = doc.id != committedDocId &&
                    doc.name.startsWith(AUTO_BACKUP_FILE_PREFIX) &&
                    doc.name.endsWith(TEMP_BACKUP_FILE_SUFFIX) &&
                    (nowEpochMs - doc.lastModifiedEpochMs) > STALE_TEMP_AGE_MS
                if (doc.id in toDeleteIds || isStaleAutoTemp) {
                    runCatching { dir.delete(doc.id) }
                }
            }
        }

        return finalName
    }

    internal fun resolveUniqueFileName(requestedFileName: String, existingNames: Set<String>): String {
        if (requestedFileName !in existingNames) return requestedFileName
        val base = requestedFileName.removeSuffix(BACKUP_FILE_SUFFIX)
        var counter = 2
        while (true) {
            val candidate = "${base}_$counter$BACKUP_FILE_SUFFIX"
            if (candidate !in existingNames) return candidate
            counter++
        }
    }
}
