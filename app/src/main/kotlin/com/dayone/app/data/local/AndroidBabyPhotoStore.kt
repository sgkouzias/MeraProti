package com.dayone.app.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import com.dayone.app.domain.backup.BackupZipCodec
import com.dayone.app.domain.backup.runCatchingExceptCancellation
import com.dayone.app.domain.storage.BabyPhotoStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Android implementation of [BabyPhotoStore] that decodes, EXIF-orients, downscales, and persists
 * baby profile photos as JPEG files inside `filesDir/baby_photos`.
 */
class AndroidBabyPhotoStore(
    context: Context,
) : BabyPhotoStore {

    private val appContext = context.applicationContext
    private val photosDir: File by lazy {
        File(appContext.filesDir, PHOTOS_DIR_NAME).apply { mkdirs() }
    }

    override suspend fun importPhoto(sourceUriString: String): Result<String> = withContext(Dispatchers.IO) {
        runCatchingExceptCancellation {
            val uri = Uri.parse(sourceUriString)
            val bitmap = decodeDownscaledBitmap(uri)
                ?: error("Δεν ήταν δυνατή η αποκωδικοποίηση της εικόνας.")

            try {
                photosDir.mkdirs()
                val fileName = "baby_photo_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg"
                val outFile = File(photosDir, fileName)
                FileOutputStream(outFile).use { output ->
                    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) {
                        error("Αποτυχία αποθήκευσης εικόνας.")
                    }
                    output.flush()
                }
                outFile.absolutePath
            } finally {
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
        }
    }

    override suspend fun deletePhoto(photoPath: String) {
        withContext(Dispatchers.IO) {
            runCatchingExceptCancellation {
                val baseDir = photosDir.canonicalFile
                val target = File(photoPath).canonicalFile
                if (target.parentFile == baseDir && target.exists()) {
                    target.delete()
                }
            }
        }
    }

    override suspend fun cleanupUnusedPhotos(activePhotoPath: String?) {
        withContext(Dispatchers.IO) {
            runCatchingExceptCancellation {
                val baseDir = photosDir.canonicalFile
                if (!baseDir.exists()) return@runCatchingExceptCancellation

                val activeCanonical = activePhotoPath
                    ?.takeIf { it.isNotBlank() }
                    ?.let { runCatching { File(it).canonicalFile }.getOrNull() }

                baseDir.listFiles()?.forEach { file ->
                    val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return@forEach
                    if (canonical.isFile && canonical != activeCanonical) {
                        canonical.delete()
                    }
                }
            }
        }
    }

    override suspend fun deleteAllPhotos() {
        withContext(Dispatchers.IO) {
            runCatchingExceptCancellation {
                val baseDir = photosDir.canonicalFile
                if (!baseDir.exists()) return@runCatchingExceptCancellation
                baseDir.listFiles()?.forEach { file ->
                    val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return@forEach
                    if (canonical.isFile && canonical.parentFile == baseDir) {
                        canonical.delete()
                    }
                }
            }
        }
    }

    override suspend fun getPhotoSizeBytes(photoPath: String): Long? = withContext(Dispatchers.IO) {
        if (photoPath.isBlank()) return@withContext null
        runCatchingExceptCancellation {
            val baseDir = photosDir.canonicalFile
            val target = File(photoPath).canonicalFile
            if (target.parentFile == baseDir && target.isFile) {
                target.length()
            } else {
                null
            }
        }.getOrNull()
    }

    override suspend fun readPhotoBytes(photoPath: String): ByteArray? = withContext(Dispatchers.IO) {
        if (photoPath.isBlank()) return@withContext null
        runCatchingExceptCancellation {
            val baseDir = photosDir.canonicalFile
            val target = File(photoPath).canonicalFile
            if (target.parentFile == baseDir && target.isFile) {
                target.readBytes()
            } else {
                null
            }
        }.getOrNull()
    }

    override suspend fun importPhotoBytes(bytes: ByteArray): Result<String> = withContext(Dispatchers.IO) {
        runCatchingExceptCancellation {
            if (bytes.isEmpty()) {
                error("Η εικόνα προφίλ είναι κενή.")
            }
            if (bytes.size.toLong() > BackupZipCodec.MAX_PHOTO_BYTES) {
                error("Η εικόνα προφίλ υπερβαίνει το επιτρεπτό όριο (10 MB).")
            }
            if (!BackupZipCodec.isValidJpegHeader(bytes)) {
                error("Η εικόνα προφίλ δεν έχει έγκυρη επικεφαλίδα JPEG.")
            }
            val boundsOptions = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOptions)
            val rawW = boundsOptions.outWidth
            val rawH = boundsOptions.outHeight
            if (rawW <= 0 || rawH <= 0) {
                error("Δεν ήταν δυνατή η αποκωδικοποίηση της εικόνας προφίλ.")
            }
            if (rawW > MAX_SOURCE_DIMENSION_PX || rawH > MAX_SOURCE_DIMENSION_PX ||
                rawW.toLong() * rawH.toLong() > MAX_SOURCE_PIXELS
            ) {
                error("Οι διαστάσεις της εικόνας προφίλ υπερβαίνουν το ασφαλές όριο.")
            }
            val mimeType = boundsOptions.outMimeType
            if (mimeType != null && !mimeType.equals("image/jpeg", ignoreCase = true)) {
                error("Η εικόνα προφίλ πρέπει να είναι σε μορφή JPEG.")
            }

            var sampleSize = 1
            while (maxOf(rawW / sampleSize, rawH / sampleSize) > MAX_DIMENSION_PX * 2) {
                sampleSize *= 2
            }
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)
                ?: error("Δεν ήταν δυνατή η αποκωδικοποίηση της εικόνας προφίλ.")

            val orientation = runCatching {
                ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

            val oriented = applyExifOrientation(decoded, orientation)
            if (oriented !== decoded && !decoded.isRecycled) {
                decoded.recycle()
            }

            val maxDim = maxOf(oriented.width, oriented.height)
            val bitmapToSave = if (maxDim > MAX_DIMENSION_PX) {
                val scale = MAX_DIMENSION_PX.toFloat() / maxDim.toFloat()
                val targetW = (oriented.width * scale).roundToInt().coerceAtLeast(1)
                val targetH = (oriented.height * scale).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(oriented, targetW, targetH, true).also { scaled ->
                    if (scaled !== oriented && !oriented.isRecycled) {
                        oriented.recycle()
                    }
                }
            } else {
                oriented
            }

            try {
                photosDir.mkdirs()
                val fileName = "baby_photo_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg"
                val outFile = File(photosDir, fileName)
                FileOutputStream(outFile).use { output ->
                    if (!bitmapToSave.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) {
                        error("Αποτυχία αποθήκευσης εικόνας προφίλ.")
                    }
                    output.flush()
                }
                outFile.absolutePath
            } finally {
                if (!bitmapToSave.isRecycled) {
                    bitmapToSave.recycle()
                }
            }
        }
    }

    private fun decodeDownscaledBitmap(uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(appContext.contentResolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val width = info.size.width
                val height = info.size.height
                if (width <= 0 || height <= 0 ||
                    width > MAX_SOURCE_DIMENSION_PX || height > MAX_SOURCE_DIMENSION_PX ||
                    width.toLong() * height.toLong() > MAX_SOURCE_PIXELS
                ) {
                    error("Οι διαστάσεις της εικόνας υπερβαίνουν το ασφαλές όριο.")
                }
                val maxDim = maxOf(width, height)
                if (maxDim > MAX_DIMENSION_PX && width > 0 && height > 0) {
                    val scale = MAX_DIMENSION_PX.toFloat() / maxDim.toFloat()
                    val targetW = (width * scale).roundToInt().coerceAtLeast(1)
                    val targetH = (height * scale).roundToInt().coerceAtLeast(1)
                    decoder.setTargetSize(targetW, targetH)
                }
            }
        }

        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        appContext.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOptions)
        } ?: return null

        val rawW = boundsOptions.outWidth
        val rawH = boundsOptions.outHeight
        if (rawW <= 0 || rawH <= 0) return null
        if (rawW > MAX_SOURCE_DIMENSION_PX || rawH > MAX_SOURCE_DIMENSION_PX ||
            rawW.toLong() * rawH.toLong() > MAX_SOURCE_PIXELS
        ) {
            return null
        }

        var sampleSize = 1
        while (maxOf(rawW / sampleSize, rawH / sampleSize) > MAX_DIMENSION_PX * 2) {
            sampleSize *= 2
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = appContext.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: return null

        val orientation = runCatching {
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val oriented = applyExifOrientation(decoded, orientation)
        if (oriented !== decoded && !decoded.isRecycled) {
            decoded.recycle()
        }

        val maxDim = maxOf(oriented.width, oriented.height)
        if (maxDim <= MAX_DIMENSION_PX) {
            return oriented
        }

        val scale = MAX_DIMENSION_PX.toFloat() / maxDim.toFloat()
        val targetW = (oriented.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (oriented.height * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(oriented, targetW, targetH, true)
        if (scaled !== oriented && !oriented.isRecycled) {
            oriented.recycle()
        }
        return scaled
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    companion object {
        private const val PHOTOS_DIR_NAME = "baby_photos"
        private const val MAX_DIMENSION_PX = 512
        private const val MAX_SOURCE_DIMENSION_PX = 16_384
        private const val MAX_SOURCE_PIXELS = 64_000_000L
        private const val JPEG_QUALITY = 90
    }
}
