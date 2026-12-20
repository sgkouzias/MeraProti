package com.dayone.app.data.backup

import com.dayone.app.domain.backup.BACKUP_FILE_SUFFIX
import com.dayone.app.domain.backup.BackupReminderPolicy
import com.dayone.app.domain.backup.BackupRotationEntry
import com.dayone.app.domain.backup.MAX_AUTO_BACKUP_FILES
import com.dayone.app.domain.backup.MAX_BACKUP_ZIP_BYTES
import com.dayone.app.domain.backup.SafBackupWriteException
import com.dayone.app.domain.backup.SafBackupWriteResult
import com.dayone.app.domain.backup.TEMP_BACKUP_FILE_SUFFIX
import com.dayone.app.domain.backup.formatBackupZipTooLargeMessage
import java.time.ZoneId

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
    /** Renames [id] to [newName] and returns the actual post-rename entry (with refreshed id/name), or `null` on failure. */
    fun renameTo(id: String, newName: String): SafDocEntry?
    fun delete(id: String): Boolean
}

/**
 * Performs safe, verified SAF `.zip` writes using a temporary `.tmp` file, exact read-back
 * verification, collision-free naming, verified post-rename name checks (with verified copy
 * fallback when a SAF provider does not support rename), strict auto-backup-only rotation with
 * surfaced warnings, and verified auto-backup deletion.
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
        maxBackupZipBytes: Long = MAX_BACKUP_ZIP_BYTES,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): SafBackupWriteResult {
        if (zipBytes.size.toLong() > maxBackupZipBytes) {
            throw SafBackupWriteException(
                message = formatBackupZipTooLargeMessage(zipBytes.size.toLong(), maxBackupZipBytes),
                isRetryable = false,
            )
        }

        val existingNames = dir.listFiles().map { it.name }.toSet()
        val finalName = resolveUniqueFileName(requestedFileName, existingNames)
        val tempName = "${finalName.removeSuffix(BACKUP_FILE_SUFFIX)}$TEMP_BACKUP_FILE_SUFFIX"

        val tempDoc = dir.createFile(MIME_OCTET_STREAM, tempName)
            ?: throw SafBackupWriteException(
                message = "Δεν ήταν δυνατή η δημιουργία προσωρινού αρχείου $tempName στον φάκελο backup.",
                isRetryable = true,
            )

        val committedDocId: String
        val actualCommittedName: String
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

            val renamed = dir.renameTo(tempDoc.id, finalName)
            if (renamed != null && BackupReminderPolicy.isAutoBackupZipFileName(renamed.name)) {
                committedDocId = renamed.id
                actualCommittedName = renamed.name
            } else {
                // Provider does not support rename or returned an unexpected/.tmp name:
                // create final file, verify actual name, write + verify content, then remove temp.
                val tempIdToCleanup = renamed?.id ?: tempDoc.id
                val finalDoc = dir.createFile(MIME_ZIP, finalName)
                    ?: run {
                        runCatching { dir.delete(tempIdToCleanup) }
                        throw SafBackupWriteException(
                            message = "Δεν ήταν δυνατή η δημιουργία του αρχείου $finalName στον φάκελο backup.",
                            isRetryable = true,
                        )
                    }
                if (!BackupReminderPolicy.isAutoBackupZipFileName(finalDoc.name)) {
                    runCatching { dir.delete(finalDoc.id) }
                    runCatching { dir.delete(tempIdToCleanup) }
                    throw SafBackupWriteException(
                        message = "Ο πάροχος αποθήκευσης επέστρεψε μη αναμενόμενο όνομα αρχείου (${finalDoc.name}).",
                        isRetryable = false,
                    )
                }
                try {
                    dir.writeBytes(finalDoc.id, zipBytes)
                    val finalReadBack = dir.readBytes(finalDoc.id)
                    if (finalReadBack == null || finalReadBack.size != zipBytes.size || !finalReadBack.contentEquals(zipBytes)) {
                        runCatching { dir.delete(finalDoc.id) }
                        runCatching { dir.delete(tempIdToCleanup) }
                        throw SafBackupWriteException(
                            message = "Αποτυχία επαλήθευσης του τελικού αρχείου backup ${finalDoc.name}.",
                            isRetryable = true,
                        )
                    }
                } catch (e: SafBackupWriteException) {
                    throw e
                } catch (t: Throwable) {
                    runCatching { dir.delete(finalDoc.id) }
                    runCatching { dir.delete(tempIdToCleanup) }
                    throw t
                }
                runCatching { dir.delete(tempIdToCleanup) }
                committedDocId = finalDoc.id
                actualCommittedName = finalDoc.name
            }
        } catch (e: SafBackupWriteException) {
            throw e
        } catch (t: Throwable) {
            runCatching { dir.delete(tempDoc.id) }
            throw t
        }

        // Rotation & stale orphan .tmp cleanup (never touches manual backups or foreign files).
        val rotationWarning = runRotationAndCleanup(
            dir = dir,
            committedDocId = committedDocId,
            actualCommittedName = actualCommittedName,
            maxKeep = maxKeep,
            nowEpochMs = nowEpochMs,
            zoneId = zoneId,
        )

        return SafBackupWriteResult(
            fileName = actualCommittedName,
            rotationWarning = rotationWarning,
        )
    }

    private fun runRotationAndCleanup(
        dir: SafDirectoryOps,
        committedDocId: String,
        actualCommittedName: String,
        maxKeep: Int,
        nowEpochMs: Long,
        zoneId: ZoneId,
    ): String? {
        val currentFilesResult = runCatching { dir.listFiles() }
        val currentFiles = currentFilesResult.getOrElse { err ->
            return "Το backup αποθηκεύτηκε ($actualCommittedName), αλλά απέτυχε η ανάγνωση του φακέλου για εκκαθάριση παλαιότερων αντιγράφων (${err.message ?: "σφάλμα SAF"})."
        }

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

        var failedRotationDeletes = 0
        currentFiles.forEach { doc ->
            if (doc.id in toDeleteIds) {
                val deleted = runCatching { dir.delete(doc.id) }.getOrDefault(false)
                if (!deleted) {
                    failedRotationDeletes++
                }
            } else if (doc.id != committedDocId && BackupReminderPolicy.isAutoBackupTempFileName(doc.name)) {
                val effectiveModified = if (doc.lastModifiedEpochMs > 0L) {
                    doc.lastModifiedEpochMs
                } else {
                    BackupReminderPolicy.extractAutoBackupTimestampEpochMs(doc.name, zoneId)
                }
                if (effectiveModified != null && (nowEpochMs - effectiveModified) > STALE_TEMP_AGE_MS) {
                    runCatching { dir.delete(doc.id) }
                }
            }
        }

        return if (failedRotationDeletes > 0) {
            "Το backup αποθηκεύτηκε ($actualCommittedName), αλλά δεν ήταν δυνατή η διαγραφή $failedRotationDeletes παλαιότερων αυτόματων αντιγράφων στον φάκελο SAF."
        } else {
            null
        }
    }

    /**
     * Deletes strictly auto-backup archives (`meraproti_autobackup_*.zip`) and auto-backup
     * temporary files (`meraproti_autobackup_*.tmp`), then re-lists [dir] to verify no auto-backup
     * `.zip` archive remains. Manual backups and unrelated files are never deleted.
     */
    fun deleteAutoBackupFiles(dir: SafDirectoryOps): Result<Int> {
        val initialFiles = runCatching { dir.listFiles() }.getOrElse { err ->
            return Result.failure(
                SafBackupWriteException(
                    message = "Απέτυχε η ανάγνωση του φακέλου backup για διαγραφή των εξωτερικών αντιγράφων (${err.message ?: "σφάλμα SAF"}).",
                    isRetryable = false,
                    cause = err,
                ),
            )
        }

        var deletedCount = 0
        val failedDeleteNames = mutableListOf<String>()
        initialFiles.forEach { doc ->
            val isAutoZip = BackupReminderPolicy.isAutoBackupZipFileName(doc.name)
            val isAutoTemp = BackupReminderPolicy.isAutoBackupTempFileName(doc.name)
            if (isAutoZip || isAutoTemp) {
                val deleted = runCatching { dir.delete(doc.id) }.getOrDefault(false)
                if (deleted) {
                    if (isAutoZip) deletedCount++
                } else {
                    failedDeleteNames.add(doc.name)
                }
            }
        }

        val remainingFiles = runCatching { dir.listFiles() }.getOrElse { err ->
            return Result.failure(
                SafBackupWriteException(
                    message = "Δεν επαληθεύτηκε η πλήρης διαγραφή των εξωτερικών αυτόματων backup (${err.message ?: "αδυναμία ανάγνωσης φακέλου SAF"}).",
                    isRetryable = false,
                    cause = err,
                ),
            )
        }
        val remainingAutoZips = remainingFiles.filter { BackupReminderPolicy.isAutoBackupZipFileName(it.name) }
        if (failedDeleteNames.isNotEmpty() || remainingAutoZips.isNotEmpty()) {
            val remainingCount = remainingAutoZips.size
            return Result.failure(
                SafBackupWriteException(
                    message = "Δεν επαληθεύτηκε η πλήρης διαγραφή των εξωτερικών αυτόματων backup (απομένουν $remainingCount αρχεία στον φάκελο SAF).",
                    isRetryable = false,
                ),
            )
        }

        return Result.success(deletedCount)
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
