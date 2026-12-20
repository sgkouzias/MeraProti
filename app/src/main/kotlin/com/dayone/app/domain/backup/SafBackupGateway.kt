package com.dayone.app.domain.backup

import android.net.Uri

/**
 * Typed exception raised during SAF backup operations so [com.dayone.app.data.backup.AutoBackupWorker]
 * can distinguish transient retryable I/O errors from permanent/revoked-permission failures.
 */
class SafBackupWriteException(
    message: String,
    val isRetryable: Boolean,
    val isPermissionRevoked: Boolean = false,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Abstraction over Android Storage Access Framework directory operations for auto-backup writes,
 * rotation, permission lifecycle, and optional cleanup during reset.
 */
interface SafBackupGateway {
    fun takePersistableTreePermission(treeUri: Uri): Result<String>
    fun releasePersistableTreePermission(treeUriString: String?)
    fun hasPersistedReadWritePermission(treeUri: Uri): Boolean
    suspend fun writeZipWithRotation(
        treeUriString: String,
        fileName: String,
        zipBytes: ByteArray,
        maxKeep: Int = MAX_AUTO_BACKUP_FILES,
    ): Result<SafBackupWriteResult>
    suspend fun deleteAutoBackupFiles(treeUriString: String): Result<Int>
}
