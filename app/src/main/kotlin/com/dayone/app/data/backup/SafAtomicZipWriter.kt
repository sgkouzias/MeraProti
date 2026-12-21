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
        val failedTempCleanupIds = mutableSetOf<String>()
        try {
            dir.writeBytes(tempDoc.id, zipBytes)
            val tempReadBack = dir.readBytes(tempDoc.id)
            if (tempReadBack == null || tempReadBack.size != zipBytes.size || !tempReadBack.contentEquals(zipBytes)) {
                deleteBestEffort(dir, tempDoc.id)
                throw SafBackupWriteException(
                    message = "Αποτυχία επαλήθευσης εγγραφής του προσωρινού αρχείου backup.",
                    isRetryable = true,
                )
            }

            val renamed = dir.renameTo(tempDoc.id, finalName)
            val renameHasExpectedName = renamed != null &&
                isExpectedCommittedAutoBackupName(renamed.name, finalName) &&
                renamed.name !in existingNames
            if (renameHasExpectedName) {
                committedDocId = renamed.id
                actualCommittedName = renamed.name
            } else {
                // Provider does not support rename or returned an unexpected/colliding/.tmp name:
                // create final file, verify actual name, write + verify content, then remove temp.
                val tempIdToCleanup = renamed?.id ?: tempDoc.id
                val finalDoc = dir.createFile(MIME_ZIP, finalName)
                    ?: run {
                        deleteBestEffort(dir, tempIdToCleanup)
                        throw SafBackupWriteException(
                            message = "Δεν ήταν δυνατή η δημιουργία του αρχείου $finalName στον φάκελο backup.",
                            isRetryable = true,
                        )
                    }
                if (!isExpectedCommittedAutoBackupName(finalDoc.name, finalName) ||
                    finalDoc.name in existingNames
                ) {
                    deleteBestEffort(dir, finalDoc.id)
                    deleteBestEffort(dir, tempIdToCleanup)
                    throw SafBackupWriteException(
                        message = "Ο πάροχος αποθήκευσης επέστρεψε μη αναμενόμενο όνομα αρχείου (${finalDoc.name}).",
                        isRetryable = false,
                    )
                }
                try {
                    dir.writeBytes(finalDoc.id, zipBytes)
                    val finalReadBack = dir.readBytes(finalDoc.id)
                    if (finalReadBack == null || finalReadBack.size != zipBytes.size || !finalReadBack.contentEquals(zipBytes)) {
                        deleteBestEffort(dir, finalDoc.id)
                        deleteBestEffort(dir, tempIdToCleanup)
                        throw SafBackupWriteException(
                            message = "Αποτυχία επαλήθευσης του τελικού αρχείου backup ${finalDoc.name}.",
                            isRetryable = true,
                        )
                    }
                } catch (e: SafBackupWriteException) {
                    throw e
                } catch (t: Throwable) {
                    deleteBestEffort(dir, finalDoc.id, suppressedOn = t)
                    deleteBestEffort(dir, tempIdToCleanup, suppressedOn = t)
                    throw t
                }
                val tempDeleted = runCatching { dir.delete(tempIdToCleanup) }.getOrDefault(false)
                if (!tempDeleted) {
                    failedTempCleanupIds.add(tempIdToCleanup)
                }
                committedDocId = finalDoc.id
                actualCommittedName = finalDoc.name
            }
        } catch (e: SafBackupWriteException) {
            throw e
        } catch (t: Throwable) {
            deleteBestEffort(dir, tempDoc.id, suppressedOn = t)
            throw t
        }

        // Rotation & stale orphan .tmp cleanup (never touches manual backups or foreign files).
        val rotationWarning = runRotationAndCleanup(
            dir = dir,
            committedDocId = committedDocId,
            expectedFinalName = finalName,
            actualCommittedName = actualCommittedName,
            failedTempCleanupIds = failedTempCleanupIds,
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
        expectedFinalName: String,
        actualCommittedName: String,
        failedTempCleanupIds: Set<String>,
        maxKeep: Int,
        nowEpochMs: Long,
        zoneId: ZoneId,
    ): String? {
        val currentFilesResult = runCatching { dir.listFiles() }
        val currentFiles = currentFilesResult.getOrElse { err ->
            return "Το backup αποθηκεύτηκε ($actualCommittedName), αλλά απέτυχε η ανάγνωση του φακέλου για επαλήθευση και εκκαθάριση παλαιότερων αντιγράφων (${err.message ?: "σφάλμα SAF"})."
        }

        val warnings = mutableListOf<String>()
        val committedVerified = currentFiles.any {
            it.id == committedDocId && isExpectedCommittedAutoBackupName(it.name, expectedFinalName)
        }
        if (!committedVerified) {
            warnings.add("δεν επαληθεύτηκε το τελικό όνομα ($actualCommittedName) στη λίστα του φακέλου SAF")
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
        var failedStaleTempDeletes = 0
        currentFiles.forEach { doc ->
            if (doc.id in toDeleteIds) {
                val deleted = runCatching { dir.delete(doc.id) }.getOrDefault(false)
                if (!deleted) {
                    failedRotationDeletes++
                }
            } else if (doc.id != committedDocId &&
                doc.id !in failedTempCleanupIds &&
                BackupReminderPolicy.isAutoBackupTempFileName(doc.name)
            ) {
                val effectiveModified = if (doc.lastModifiedEpochMs > 0L) {
                    doc.lastModifiedEpochMs
                } else {
                    BackupReminderPolicy.extractAutoBackupTimestampEpochMs(doc.name, zoneId)
                }
                if (effectiveModified != null && (nowEpochMs - effectiveModified) > STALE_TEMP_AGE_MS) {
                    val deleted = runCatching { dir.delete(doc.id) }.getOrDefault(false)
                    if (!deleted) {
                        failedStaleTempDeletes++
                    }
                }
            }
        }

        val failedTempCleanups = failedTempCleanupIds.size + failedStaleTempDeletes
        if (failedRotationDeletes > 0) {
            warnings.add("δεν ήταν δυνατή η διαγραφή $failedRotationDeletes παλαιότερων αυτόματων αντιγράφων στον φάκελο SAF")
        }
        if (failedTempCleanups > 0) {
            warnings.add("δεν ήταν δυνατός ο καθαρισμός $failedTempCleanups προσωρινών αρχείων (.tmp) στον φάκελο SAF")
        }

        return if (warnings.isNotEmpty()) {
            "Το backup αποθηκεύτηκε ($actualCommittedName), αλλά ${warnings.joinToString(" και ")}."
        } else {
            null
        }
    }

    /**
     * Deletes strictly auto-backup archives (`meraproti_autobackup_*.zip`) and auto-backup
     * temporary files (`meraproti_autobackup_*.tmp`), then re-lists [dir] to verify no auto-backup
     * `.zip` or `.tmp` archive remains. Manual backups and unrelated files are never deleted.
     */
    fun deleteAutoBackupFiles(dir: SafDirectoryOps): Result<Int> {
        val initialFiles = runCatching { dir.listFiles() }.getOrElse { err ->
            return Result.failure(
                SafBackupWriteException(
                    message = "Απέτυχε η ανάγνωση του φακέλου backup για διαγραφή των εξωτερικών αντιγράφων (${err.message ?: "σφάλμα SAF"}).",
                    isRetryable = true,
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
                    isRetryable = true,
                    cause = err,
                ),
            )
        }
        val remainingAutoZips = remainingFiles.filter { BackupReminderPolicy.isAutoBackupZipFileName(it.name) }
        val remainingAutoTemps = remainingFiles.filter { BackupReminderPolicy.isAutoBackupTempFileName(it.name) }
        if (failedDeleteNames.isNotEmpty() || remainingAutoZips.isNotEmpty() || remainingAutoTemps.isNotEmpty()) {
            val parts = buildList {
                if (remainingAutoZips.isNotEmpty()) add("${remainingAutoZips.size} αντίγραφα (.zip)")
                if (remainingAutoTemps.isNotEmpty()) add("${remainingAutoTemps.size} προσωρινά αρχεία (.tmp)")
            }
            val detail = if (parts.isNotEmpty()) parts.joinToString(" και ") else "${failedDeleteNames.size} αρχεία"
            return Result.failure(
                SafBackupWriteException(
                    message = "Δεν επαληθεύτηκε η πλήρης διαγραφή των εξωτερικών αυτόματων backup (απομένουν $detail στον φάκελο SAF).",
                    isRetryable = true,
                ),
            )
        }

        return Result.success(deletedCount)
    }

    private fun deleteBestEffort(
        dir: SafDirectoryOps,
        docId: String,
        suppressedOn: Throwable? = null,
    ) {
        runCatching { dir.delete(docId) }.fold(
            onSuccess = {},
            onFailure = { cleanupError ->
                if (suppressedOn != null) {
                    suppressedOn.addSuppressed(cleanupError)
                }
            },
        )
    }

    internal fun isExpectedCommittedAutoBackupName(
        actualName: String,
        expectedFinalName: String,
    ): Boolean {
        if (!BackupReminderPolicy.isAutoBackupZipFileName(actualName)) return false
        if (actualName == expectedFinalName) return true
        val expectedBase = expectedFinalName.removeSuffix(BACKUP_FILE_SUFFIX)
        val parenSuffixRegex = Regex("^${Regex.escape(expectedBase)} \\(\\d{1,3}\\)\\.zip$")
        return parenSuffixRegex.matches(actualName)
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
