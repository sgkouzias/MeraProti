package com.dayone.app.domain.backup

import com.dayone.app.domain.sheets.GoogleSheetsCodec
import com.dayone.app.domain.sheets.GoogleSheetsXlsxCodec
import com.dayone.app.domain.sheets.SheetsParseResult
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Encodes and decodes full offline backup `.zip` archives containing strictly:
 * - `history.xlsx` (exact existing XLSX export)
 * - `profile_settings.json` (profile, settings, and `backupSchemaVersion: 1`)
 * - `baby_photo.jpg` (optional; included only when a saved profile photo exists)
 */
class BackupZipCodec {

    fun encode(
        historyXlsxBytes: ByteArray,
        metadata: BackupMetadataPayload,
        babyPhotoBytes: ByteArray? = null,
        maxOutputBytes: Long = MAX_BACKUP_ZIP_BYTES,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val boundedOut = BoundedOutputStream(out, maxOutputBytes)
        ZipOutputStream(boundedOut, StandardCharsets.UTF_8).use { zip ->
            writeEntry(zip, ENTRY_HISTORY_XLSX, historyXlsxBytes)
            val jsonBytes = BackupJsonCodec.encode(metadata).toByteArray(StandardCharsets.UTF_8)
            writeEntry(zip, ENTRY_PROFILE_SETTINGS_JSON, jsonBytes)
            if (babyPhotoBytes != null && babyPhotoBytes.isNotEmpty()) {
                writeEntry(zip, ENTRY_BABY_PHOTO_JPG, babyPhotoBytes)
            }
        }
        return out.toByteArray()
    }

    /**
     * Returns `true` when [bytes] is a ZIP archive containing `history.xlsx` (distinguishing
     * full backup `.zip` bundles from raw `.xlsx` workbooks).
     */
    fun isBackupZip(bytes: ByteArray): Boolean {
        if (!GoogleSheetsXlsxCodec.isZipArchive(bytes)) return false
        return runCatching {
            var count = 0
            ZipInputStream(ByteArrayInputStream(bytes), StandardCharsets.UTF_8).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    count++
                    if (count > MAX_ZIP_ENTRIES) return false
                    if (!entry.isDirectory && isSafeEntryName(entry.name) && entry.name == ENTRY_HISTORY_XLSX) {
                        return true
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
            false
        }.getOrDefault(false)
    }

    /**
     * Extracts and validates a backup `.zip` archive with strict allowlist, duplicate-entry,
     * entry-count, size, JPEG-header, and path-traversal guards, delegating `history.xlsx`
     * validation to [sheetsCodec].
     */
    fun decode(bytes: ByteArray, sheetsCodec: GoogleSheetsCodec): BackupZipParseResult {
        if (!GoogleSheetsXlsxCodec.isZipArchive(bytes)) {
            return BackupZipParseResult.Error("Το επιλεγμένο αρχείο δεν είναι έγκυρο .zip αντίγραφο.")
        }

        val extracted = try {
            readBoundedEntries(bytes)
        } catch (e: Exception) {
            return BackupZipParseResult.Error(
                "Αδυναμία ανάγνωσης του αρχείου .zip (${e.message ?: "μη έγκυρο αρχείο"}).",
            )
        }

        val historyBytes = extracted[ENTRY_HISTORY_XLSX]
            ?: return BackupZipParseResult.Error(
                "Το αρχείο .zip δεν περιέχει το απαιτούμενο αρχείο $ENTRY_HISTORY_XLSX.",
            )

        val sheetsImport = when (val result = sheetsCodec.parse(historyBytes)) {
            is SheetsParseResult.Success -> result.data
            is SheetsParseResult.Error -> return BackupZipParseResult.Error(
                "Μη έγκυρο $ENTRY_HISTORY_XLSX μέσα στο .zip: ${result.message}",
            )
        }

        val metadata = extracted[ENTRY_PROFILE_SETTINGS_JSON]?.let { jsonBytes ->
            val json = try {
                StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(jsonBytes))
                    .toString()
            } catch (_: CharacterCodingException) {
                return BackupZipParseResult.Error(
                    "Το αρχείο $ENTRY_PROFILE_SETTINGS_JSON δεν περιέχει έγκυρη κωδικοποίηση UTF-8.",
                )
            }
            when (val decoded = BackupJsonCodec.decode(json)) {
                is BackupMetadataDecodeResult.Success -> decoded.payload
                is BackupMetadataDecodeResult.Error -> return BackupZipParseResult.Error(decoded.message)
            }
        }

        val hasPhotoEntry = extracted.containsKey(ENTRY_BABY_PHOTO_JPG)
        val rawPhotoBytes = extracted[ENTRY_BABY_PHOTO_JPG]
        if (hasPhotoEntry && (rawPhotoBytes == null || rawPhotoBytes.isEmpty())) {
            return BackupZipParseResult.Error(
                "Η φωτογραφία προφίλ ($ENTRY_BABY_PHOTO_JPG) στο αντίγραφο είναι κενή.",
            )
        }
        if (rawPhotoBytes != null && !isValidJpegHeader(rawPhotoBytes)) {
            return BackupZipParseResult.Error(
                "Η φωτογραφία προφίλ ($ENTRY_BABY_PHOTO_JPG) δεν έχει έγκυρη επικεφαλίδα JPEG.",
            )
        }

        if (metadata?.profile?.hasPhoto == true && rawPhotoBytes == null) {
            return BackupZipParseResult.Error(
                "Το αντίγραφο δηλώνει φωτογραφία προφίλ, αλλά λείπει το αρχείο $ENTRY_BABY_PHOTO_JPG.",
            )
        }
        if (metadata != null && rawPhotoBytes != null && metadata.profile?.hasPhoto != true) {
            return BackupZipParseResult.Error(
                "Ασυνεπή μεταδεδομένα αντιγράφου: περιέχεται $ENTRY_BABY_PHOTO_JPG ενώ το προφίλ δεν δηλώνει φωτογραφία.",
            )
        }

        return BackupZipParseResult.Success(
            ParsedBackupZip(
                sheetsImport = sheetsImport,
                metadata = metadata,
                babyPhotoBytes = rawPhotoBytes,
            ),
        )
    }

    private fun writeEntry(zip: ZipOutputStream, name: String, data: ByteArray) {
        val entry = ZipEntry(name)
        zip.putNextEntry(entry)
        zip.write(data)
        zip.closeEntry()
    }

    private fun readBoundedEntries(bytes: ByteArray): Map<String, ByteArray> {
        val result = linkedMapOf<String, ByteArray>()
        val seenLowerNames = hashSetOf<String>()
        var totalBytes = 0L
        var entryCount = 0
        val buffer = ByteArray(8192)

        ZipInputStream(ByteArrayInputStream(bytes), StandardCharsets.UTF_8).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entryCount++
                if (entryCount > MAX_ZIP_ENTRIES) {
                    error("υπερβολικός αριθμός αρχείων στο .zip")
                }
                val name = entry.name
                if (!isSafeEntryName(name)) {
                    error("μη ασφαλής διαδρομή αρχείου στο .zip")
                }
                if (entry.isDirectory) {
                    error("μη επιτρεπτός φάκελος '$name' στο .zip")
                }
                val lowerName = name.lowercase(Locale.ROOT)
                if (!seenLowerNames.add(lowerName)) {
                    error("διπλότυπο αρχείο '$name' στο .zip")
                }
                if (name !in ALLOWED_ENTRIES) {
                    error("μη επιτρεπτό αρχείο '$name' στο .zip")
                }

                val out = ByteArrayOutputStream()
                var entryBytes = 0L
                var read = zip.read(buffer)
                while (read > 0) {
                    entryBytes += read
                    totalBytes += read
                    if (totalBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                        error("το αποσυμπιεσμένο μέγεθος υπερβαίνει τα 25 MB")
                    }
                    if (name == ENTRY_PROFILE_SETTINGS_JSON && entryBytes > MAX_METADATA_JSON_BYTES) {
                        error("το αρχείο $ENTRY_PROFILE_SETTINGS_JSON υπερβαίνει το επιτρεπτό όριο (256 KB)")
                    }
                    if (name == ENTRY_BABY_PHOTO_JPG && entryBytes > MAX_PHOTO_BYTES) {
                        error("η φωτογραφία προφίλ υπερβαίνει τα 10 MB")
                    }
                    out.write(buffer, 0, read)
                    read = zip.read(buffer)
                }
                result[name] = out.toByteArray()
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return result
    }

    private fun isSafeEntryName(name: String): Boolean {
        if (name.isBlank()) return false
        if (name.contains('\u0000')) return false
        if (name.startsWith("/") || name.startsWith("\\")) return false
        if (name.contains("\\")) return false
        val segments = name.split('/')
        return segments.none { it == ".." }
    }

    private class BoundedOutputStream(
        private val delegate: OutputStream,
        private val maxBytes: Long,
    ) : OutputStream() {
        private var written = 0L

        override fun write(b: Int) {
            ensureCapacity(1L)
            delegate.write(b)
            written += 1L
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            ensureCapacity(len.toLong())
            delegate.write(b, off, len)
            written += len.toLong()
        }

        override fun flush() {
            delegate.flush()
        }

        private fun ensureCapacity(additional: Long) {
            val projected = written + additional
            if (projected > maxBytes) {
                throw BackupZipTooLargeException(
                    actualBytes = projected,
                    maxBytes = maxBytes,
                )
            }
        }
    }

    companion object {
        private val ALLOWED_ENTRIES = setOf(
            ENTRY_HISTORY_XLSX,
            ENTRY_PROFILE_SETTINGS_JSON,
            ENTRY_BABY_PHOTO_JPG,
        )
        private const val MAX_ZIP_ENTRIES = 32
        private const val MAX_TOTAL_UNCOMPRESSED_BYTES = MAX_BACKUP_ZIP_BYTES
        internal const val MAX_METADATA_JSON_BYTES = 256L * 1024L
        internal const val MAX_PHOTO_BYTES = 10L * 1024L * 1024L

        /** Returns `true` when [bytes] begins with the standard JPEG magic header (`FF D8 FF`). */
        fun isValidJpegHeader(bytes: ByteArray): Boolean =
            bytes.size >= 4 &&
                bytes[0] == 0xFF.toByte() &&
                bytes[1] == 0xD8.toByte() &&
                bytes[2] == 0xFF.toByte()
    }
}
