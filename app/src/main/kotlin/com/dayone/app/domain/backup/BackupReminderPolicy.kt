package com.dayone.app.domain.backup

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pure domain rules governing in-app backup reminder eligibility, auto-backup dirty checks,
 * and SAF `.zip` rotation (retaining the newest [MAX_AUTO_BACKUP_FILES] backups).
 */
object BackupReminderPolicy {

    /** Normalizes any interval input to the supported `{7, 14, 30}` day options. */
    fun normalizeIntervalDays(days: Int): Int =
        if (days in ALLOWED_BACKUP_INTERVAL_DAYS) days else 7

    /** Returns `true` when an in-app backup reminder banner should be shown at [nowEpochMs]. */
    fun isReminderDue(settings: BackupSettings, nowEpochMs: Long): Boolean {
        if (!settings.reminderEnabled) return false
        if (settings.reminderSnoozedUntilEpochMs > nowEpochMs) return false
        if (settings.lastBackupEpochMs <= 0L) return true
        val intervalMs = normalizeIntervalDays(settings.reminderIntervalDays) * MILLIS_PER_DAY
        return (nowEpochMs - settings.lastBackupEpochMs) >= intervalMs
    }

    /** Returns whole days elapsed since [lastBackupEpochMs], or `null` if never backed up. */
    fun daysSinceLastBackup(lastBackupEpochMs: Long, nowEpochMs: Long): Int? {
        if (lastBackupEpochMs <= 0L) return null
        return ((nowEpochMs - lastBackupEpochMs).coerceAtLeast(0L) / MILLIS_PER_DAY).toInt()
    }

    /** Returns `true` when auto-backup should write a new archive (no prior backup or newer changes). */
    fun hasPendingChangesForAutoBackup(settings: BackupSettings): Boolean =
        settings.lastBackupEpochMs <= 0L || settings.lastDataChangeEpochMs > settings.lastBackupEpochMs

    private val AUTO_BACKUP_FILE_REGEX = Regex(
        "^meraproti_autobackup_(\\d{4}-\\d{2}-\\d{2}_\\d{6})(?:_([a-z0-9]{1,12}))?(?:_(\\d+))?(?: \\((\\d{1,3})\\))?\\.zip$",
    )
    private val AUTO_BACKUP_TEMP_REGEX = Regex(
        "^meraproti_autobackup_(\\d{4}-\\d{2}-\\d{2}_\\d{6})(?:_([a-z0-9]{1,12}))?(?:_(\\d+))?(?: \\((\\d{1,3})\\))?\\.tmp$",
    )
    private val AUTO_BACKUP_TIMESTAMP_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss", Locale.US)

    private data class AutoBackupSortKey(
        val timestamp: String,
        val suffix: String,
        val underscoreCounter: Int,
        val parenCounter: Int,
        val rawName: String,
    ) : Comparable<AutoBackupSortKey> {
        override fun compareTo(other: AutoBackupSortKey): Int {
            val tsCmp = timestamp.compareTo(other.timestamp)
            if (tsCmp != 0) return tsCmp
            val suffixCmp = suffix.compareTo(other.suffix)
            if (suffixCmp != 0) return suffixCmp
            val counterCmp = underscoreCounter.compareTo(other.underscoreCounter)
            if (counterCmp != 0) return counterCmp
            val parenCmp = parenCounter.compareTo(other.parenCounter)
            if (parenCmp != 0) return parenCmp
            return rawName.compareTo(other.rawName)
        }
    }

    /** Matches strictly auto-backup archive names created by WorkManager/SAF (`meraproti_autobackup_*.zip`), including provider collision suffixes like ` (1)`. */
    fun isAutoBackupZipFileName(name: String): Boolean =
        AUTO_BACKUP_FILE_REGEX.matches(name)

    /** Matches strictly auto-backup temporary files (`meraproti_autobackup_*.tmp`), including provider collision suffixes like ` (1)`. */
    fun isAutoBackupTempFileName(name: String): Boolean =
        AUTO_BACKUP_TEMP_REGEX.matches(name)

    /** Extracts the embedded timestamp from an auto-backup `.zip` or `.tmp` filename, or `null` if invalid. */
    internal fun extractAutoBackupTimestampEpochMs(
        name: String,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long? {
        val match = AUTO_BACKUP_FILE_REGEX.matchEntire(name)
            ?: AUTO_BACKUP_TEMP_REGEX.matchEntire(name)
            ?: return null
        val timestampPart = match.groupValues[1]
        return runCatching {
            LocalDateTime.parse(timestampPart, AUTO_BACKUP_TIMESTAMP_FORMATTER)
                .atZone(zoneId)
                .toInstant()
                .toEpochMilli()
        }.getOrNull()
    }

    private fun parseSortKey(name: String): AutoBackupSortKey {
        val match = AUTO_BACKUP_FILE_REGEX.matchEntire(name)
        return if (match != null) {
            AutoBackupSortKey(
                timestamp = match.groupValues[1],
                suffix = match.groupValues[2],
                underscoreCounter = match.groupValues[3].toIntOrNull() ?: 0,
                parenCounter = match.groupValues[4].toIntOrNull() ?: 0,
                rawName = name,
            )
        } else {
            AutoBackupSortKey(
                timestamp = "",
                suffix = "",
                underscoreCounter = 0,
                parenCounter = 0,
                rawName = name,
            )
        }
    }

    /**
     * Selects older `meraproti_autobackup_*.zip` entries to delete so at most [maxKeep] newest
     * auto-backups remain. Manual backups (`meraproti_backup_*.zip`), foreign `.zip` files, `.tmp`
     * files, and [protectedIds] are never selected for deletion.
     *
     * When any matching file reports `lastModifiedEpochMs <= 0L` (common with cloud SAF providers),
     * ordering falls back purely to the structured filename timestamp and collision counters so a
     * newly written cloud archive is never treated as older than earlier backups.
     */
    fun selectBackupsToDelete(
        files: List<BackupRotationEntry>,
        maxKeep: Int = MAX_AUTO_BACKUP_FILES,
        protectedIds: Set<String> = emptySet(),
    ): List<BackupRotationEntry> {
        val safeKeep = maxKeep.coerceAtLeast(1)
        val matched = files.filter { isAutoBackupZipFileName(it.name) }
        val hasUnknownTimestamp = matched.any { it.lastModifiedEpochMs <= 0L }

        val comparator = if (hasUnknownTimestamp) {
            compareByDescending<BackupRotationEntry> { parseSortKey(it.name) }
        } else {
            compareByDescending<BackupRotationEntry> { it.lastModifiedEpochMs }
                .thenByDescending { parseSortKey(it.name) }
        }

        val protectedEntries = matched.filter { it.id in protectedIds }
        val nonProtectedSorted = matched
            .filterNot { it.id in protectedIds }
            .sortedWith(comparator)
        val nonProtectedKeepCount = (safeKeep - protectedEntries.size).coerceAtLeast(0)
        return nonProtectedSorted.drop(nonProtectedKeepCount)
    }
}
