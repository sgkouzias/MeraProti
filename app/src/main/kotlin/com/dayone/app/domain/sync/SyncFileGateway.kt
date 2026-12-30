package com.dayone.app.domain.sync

/** Result of reading the shared `meraproti-sync.json` document via SAF. */
sealed interface SyncFileReadResult {
    data class Content(val bytes: ByteArray, val sha256Hex: String) : SyncFileReadResult
    data class PermissionRevoked(val message: String) : SyncFileReadResult
    data class Error(val message: String) : SyncFileReadResult
}

/** Result of writing the merged `meraproti-sync.json` document via SAF with read-back verification. */
sealed interface SyncFileWriteResult {
    data class Success(val sha256Hex: String) : SyncFileWriteResult
    data class PermissionRevoked(val message: String) : SyncFileWriteResult
    data class Error(val message: String) : SyncFileWriteResult
}

/**
 * Abstraction over Android Storage Access Framework document access for the shared
 * `meraproti-sync.json` file (independent of auto-backup `.zip` folder permissions).
 */
interface SyncFileGateway {
    fun hasPersistedReadWritePermission(uriString: String): Boolean
    fun releasePersistableDocumentPermission(uriString: String?)
    suspend fun readFile(uriString: String): SyncFileReadResult
    suspend fun writeFile(uriString: String, bytes: ByteArray): SyncFileWriteResult
}
