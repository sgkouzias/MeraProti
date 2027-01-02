package com.dayone.app.domain.backup

import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.spreadsheet.ParsedSpreadsheetImport
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

const val BACKUP_SCHEMA_VERSION = 1
const val ENTRY_HISTORY_XLSX = "history.xlsx"
const val ENTRY_PROFILE_SETTINGS_JSON = "profile_settings.json"
const val ENTRY_BABY_PHOTO_JPG = "baby_photo.jpg"
const val BACKUP_FILE_PREFIX = "meraproti_backup_"
const val AUTO_BACKUP_FILE_PREFIX = "meraproti_autobackup_"
const val BACKUP_FILE_SUFFIX = ".zip"
const val TEMP_BACKUP_FILE_SUFFIX = ".tmp"
const val MAX_AUTO_BACKUP_FILES = 5
const val MAX_BACKUP_ZIP_MB = 25
const val MAX_BACKUP_ZIP_BYTES = MAX_BACKUP_ZIP_MB.toLong() * 1024L * 1024L
const val MILLIS_PER_DAY = 86_400_000L
const val DEFAULT_SNOOZE_MILLIS = 24L * 60L * 60L * 1000L

val ALLOWED_BACKUP_INTERVAL_DAYS = listOf(7, 14, 30)

internal val BACKUP_TIMESTAMP_SECONDS_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss", Locale.US)

private val SAFE_SUFFIX_REGEX = Regex("[^a-z0-9]")

/** Persisted backup reminder and SAF auto-backup configuration and runtime timestamps. */
data class BackupSettings(
    val lastBackupEpochMs: Long = 0L,
    val lastDataChangeEpochMs: Long = 0L,
    val reminderEnabled: Boolean = false,
    val reminderIntervalDays: Int = 7,
    val reminderSnoozedUntilEpochMs: Long = 0L,
    val autoBackupEnabled: Boolean = false,
    val autoBackupTreeUri: String? = null,
    val autoBackupFolderDisplayName: String? = null,
    val autoBackupIntervalDays: Int = 7,
    val lastAutoBackupError: String? = null,
    val settingsCorrupted: Boolean = false,
)

/** Snapshot of backup-related app preferences serialized inside `profile_settings.json`. */
data class BackupAppSettingsSnapshot(
    val reminderEnabled: Boolean = false,
    val reminderIntervalDays: Int = 7,
    val autoBackupEnabled: Boolean = false,
    val autoBackupIntervalDays: Int = 7,
)

/** Snapshot of baby profile fields serialized inside `profile_settings.json` (without device paths). */
data class BackupProfileSnapshot(
    val name: String = "",
    val gender: BabyGender? = null,
    val birthDate: LocalDate? = null,
    val isOnboardingCompleted: Boolean = true,
    val recordAlertsEnabled: Boolean = true,
    val hasPhoto: Boolean = false,
)

/** Top-level metadata payload stored as `profile_settings.json` inside `.zip` backups. */
data class BackupMetadataPayload(
    val backupSchemaVersion: Int = BACKUP_SCHEMA_VERSION,
    val exportedAtEpochMs: Long,
    val profile: BackupProfileSnapshot?,
    val settings: BackupAppSettingsSnapshot,
)

/** Validated contents extracted from a `meraproti_backup_*.zip` archive. */
data class ParsedBackupZip(
    val sheetsImport: ParsedSpreadsheetImport,
    val metadata: BackupMetadataPayload? = null,
    val babyPhotoBytes: ByteArray? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ParsedBackupZip) return false
        if (sheetsImport != other.sheetsImport) return false
        if (metadata != other.metadata) return false
        if (babyPhotoBytes == null && other.babyPhotoBytes == null) return true
        if (babyPhotoBytes == null || other.babyPhotoBytes == null) return false
        return babyPhotoBytes.contentEquals(other.babyPhotoBytes)
    }

    override fun hashCode(): Int {
        var result = sheetsImport.hashCode()
        result = 31 * result + (metadata?.hashCode() ?: 0)
        result = 31 * result + (babyPhotoBytes?.contentHashCode() ?: 0)
        return result
    }
}

/** Outcome of reading and validating a `.zip` backup archive. */
sealed interface BackupZipParseResult {
    data class Success(val data: ParsedBackupZip) : BackupZipParseResult
    data class Error(val message: String) : BackupZipParseResult
}

/** Minimal metadata used to sort and rotate SAF backup `.zip` files. */
data class BackupRotationEntry(
    val id: String,
    val name: String,
    val lastModifiedEpochMs: Long,
)

/** Non-retryable exception raised when a backup `.zip` exceeds the configured max size policy. */
class BackupZipTooLargeException(
    val actualBytes: Long,
    val maxBytes: Long = MAX_BACKUP_ZIP_BYTES,
    message: String = formatBackupZipTooLargeMessage(actualBytes, maxBytes),
) : Exception(message)

/** Formats a clear, user-facing Greek message when a backup `.zip` exceeds [maxBytes]. */
fun formatBackupZipTooLargeMessage(
    actualBytes: Long,
    maxBytes: Long = MAX_BACKUP_ZIP_BYTES,
): String {
    val bytesPerMb = 1024.0 * 1024.0
    val actualMb = String.format(Locale.US, "%.1f", actualBytes / bytesPerMb).replace('.', ',')
    val maxMb = String.format(Locale.US, "%.0f", maxBytes / bytesPerMb)
    return "Το πλήρες αντίγραφο (.zip) ($actualMb MB) υπερβαίνει το μέγιστο επιτρεπτό όριο των $maxMb MB. Αφαιρέστε ή αντικαταστήστε τη φωτογραφία προφίλ ή εξαγάγετε ξεχωριστά το ιστορικό (.xlsx/.csv)."
}

/** Snapshot of a generated backup `.zip` bound to the data-change state when reading began. */
data class BackupZipSnapshot(
    val bytes: ByteArray,
    val snapshotEpochMs: Long,
    val capturedDataChangeEpochMs: Long,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BackupZipSnapshot) return false
        return snapshotEpochMs == other.snapshotEpochMs &&
            capturedDataChangeEpochMs == other.capturedDataChangeEpochMs &&
            bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = bytes.contentHashCode()
        result = 31 * result + snapshotEpochMs.hashCode()
        result = 31 * result + capturedDataChangeEpochMs.hashCode()
        return result
    }
}

/**
 * Resolves the `lastBackupEpochMs` to record after a backup write succeeds so that mutations made
 * during snapshot creation/writing (even within the same millisecond) stay pending for backup.
 */
fun resolveRecordedBackupEpochMs(
    snapshotEpochMs: Long,
    capturedDataChangeEpochMs: Long,
    latestDataChangeEpochMs: Long,
): Long =
    if (latestDataChangeEpochMs > capturedDataChangeEpochMs && latestDataChangeEpochMs <= snapshotEpochMs) {
        (latestDataChangeEpochMs - 1L).coerceAtLeast(1L)
    } else {
        snapshotEpochMs
    }

/** Outcome of writing and rotating a SAF auto-backup archive. */
data class SafBackupWriteResult(
    val fileName: String,
    val rotationWarning: String? = null,
)

/** Outcome of a single scheduled or manual SAF auto-backup execution. */
sealed interface AutoBackupRunResult {
    data class Success(
        val fileName: String,
        val rotationWarning: String? = null,
    ) : AutoBackupRunResult
    data class Skipped(val reason: String) : AutoBackupRunResult
    data class Error(
        val message: String,
        val isRetryable: Boolean = false,
        val isPermissionRevoked: Boolean = false,
    ) : AutoBackupRunResult
}

/** Formats the canonical manual backup filename `meraproti_backup_YYYY-MM-DD_HHmmss.zip`. */
fun formatBackupZipFileName(
    epochMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    val timestamp = Instant.ofEpochMilli(epochMs).atZone(zoneId).format(BACKUP_TIMESTAMP_SECONDS_FORMATTER)
    return "$BACKUP_FILE_PREFIX$timestamp$BACKUP_FILE_SUFFIX"
}

/**
 * Formats a collision-free auto-backup filename `meraproti_autobackup_YYYY-MM-DD_HHmmss_<suffix>.zip`
 * so repeated runs within the same minute or second never overwrite an earlier backup.
 */
fun formatAutoBackupZipFileName(
    epochMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    uniqueSuffix: String = String.format(Locale.US, "%03d", Math.floorMod(epochMs, 1000L)),
): String {
    val timestamp = Instant.ofEpochMilli(epochMs).atZone(zoneId).format(BACKUP_TIMESTAMP_SECONDS_FORMATTER)
    val sanitizedSuffix = uniqueSuffix.lowercase(Locale.US).replace(SAFE_SUFFIX_REGEX, "").take(12)
    return if (sanitizedSuffix.isNotEmpty()) {
        "${AUTO_BACKUP_FILE_PREFIX}${timestamp}_$sanitizedSuffix$BACKUP_FILE_SUFFIX"
    } else {
        "$AUTO_BACKUP_FILE_PREFIX$timestamp$BACKUP_FILE_SUFFIX"
    }
}

/**
 * Runs [block] returning a [Result], rethrowing [CancellationException] so cooperative coroutine
 * cancellation is never swallowed.
 */
internal inline fun <T> runCatchingExceptCancellation(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    Result.failure(e)
}

/** Rethrows `this` when it is a [CancellationException]. */
internal fun Throwable.rethrowIfCancellation() {
    if (this is CancellationException) throw this
}
