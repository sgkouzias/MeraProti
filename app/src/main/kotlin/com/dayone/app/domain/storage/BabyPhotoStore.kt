package com.dayone.app.domain.storage

/**
 * Storage contract for importing, deleting, and cleaning up local baby profile photos.
 */
interface BabyPhotoStore {
    /** Copies and downscales the image at [sourceUriString] into app-private storage. */
    suspend fun importPhoto(sourceUriString: String): Result<String>

    /** Deletes the stored photo at [photoPath] when it resides inside the app-private photo directory. */
    suspend fun deletePhoto(photoPath: String)

    /** Deletes all stored photos except [activePhotoPath], if non-blank. */
    suspend fun cleanupUnusedPhotos(activePhotoPath: String?)

    /** Deletes every stored profile photo inside the app-private photo directory. */
    suspend fun deleteAllPhotos()

    /** Returns the on-disk byte size for [photoPath] without reading the file into memory, or `null` if unavailable. */
    suspend fun getPhotoSizeBytes(photoPath: String): Long? = null

    /** Reads raw JPEG bytes for [photoPath] when stored inside the app-private photo directory. */
    suspend fun readPhotoBytes(photoPath: String): ByteArray? = null

    /** Decodes, downscales if needed, and persists [bytes] into app-private photo storage. */
    suspend fun importPhotoBytes(bytes: ByteArray): Result<String> =
        Result.failure(UnsupportedOperationException("Not implemented"))
}
