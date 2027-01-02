package com.dayone.app.domain.sync

import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.FeedingType
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.util.UUID

/** Current JSON schema version for the shared `meraproti-sync.json` file. */
const val SYNC_SCHEMA_VERSION: Int = 1

/** Default filename for the opt-in Google Drive SAF sync file (strictly separate from backup ZIPs). */
const val SYNC_FILE_DEFAULT_NAME: String = "meraproti-sync.json"

/** Number of days deleted records are retained as tombstones before garbage collection. */
const val TOMBSTONE_RETENTION_DAYS: Long = 90L

/** Tombstone retention window in milliseconds (90 days). */
const val TOMBSTONE_RETENTION_MS: Long = TOMBSTONE_RETENTION_DAYS * 24L * 60L * 60L * 1000L

/** Hard upper bound on serialized `meraproti-sync.json` file size (10 MB). */
const val MAX_SYNC_JSON_BYTES: Int = 10 * 1024 * 1024

/** Hard upper bound on total feeding records in a single sync snapshot. */
const val MAX_SYNC_FEEDINGS_TOTAL: Int = 50_000

/** Hard upper bound on total daily records per category in a single sync snapshot. */
const val MAX_SYNC_DAYS_TOTAL: Int = 5_000

/**
 * Generates stable UUIDs for synchronized records.
 *
 * Date-keyed singleton sub-records (diapers, weight, height) use deterministic UUID v3 values
 * derived from their calendar date so two offline devices logging on the same date merge onto
 * the same logical key instead of colliding on SQLite primary keys. Infant profiles and feeding
 * slots use random UUID v4 identifiers.
 */
object SyncUuidGenerator {
    fun randomUuid(): String = UUID.randomUUID().toString()

    fun forDiapers(date: LocalDate): String = deterministicUuid("meraproti:diapers:$date")

    fun forWeight(date: LocalDate): String = deterministicUuid("meraproti:weight:$date")

    fun forHeight(date: LocalDate): String = deterministicUuid("meraproti:height:$date")

    private fun deterministicUuid(key: String): String =
        UUID.nameUUIDFromBytes(key.toByteArray(StandardCharsets.UTF_8)).toString()
}

/**
 * Common sync metadata attached to every independently mergeable record.
 *
 * Conflict resolution compares [revision] first and breaks ties deterministically using
 * [deviceId] (lexicographical order), avoiding reliance on wall-clock timestamps across devices.
 */
data class SyncRecordMeta(
    val uuid: String,
    val revision: Long,
    val deviceId: String,
    val deletedAtEpochMs: Long? = null,
) {
    /** True when this record represents a deletion tombstone. */
    val isDeleted: Boolean
        get() = deletedAtEpochMs != null
}

/**
 * Synchronizable singleton baby profile record.
 *
 * Profile photos are intentionally excluded from `meraproti-sync.json` in `v1.2.0` and always
 * remain local (and inside full backup `.zip` archives).
 */
data class SyncInfantRecord(
    val meta: SyncRecordMeta,
    val name: String = "",
    val gender: BabyGender? = null,
    val birthDate: LocalDate? = null,
    val isOnboardingCompleted: Boolean = false,
    val recordAlertsEnabled: Boolean = true,
)

/** Synchronizable individual feeding interval identified by [SyncRecordMeta.uuid]. */
data class SyncFeedingRecord(
    val meta: SyncRecordMeta,
    val dayDate: LocalDate,
    val timeMinutesOfDay: Int,
    val feedingType: FeedingType,
    val amountMl: Int? = null,
    val note: String = "",
    val orderIndex: Int = 0,
)

/** Synchronizable daily diaper counters keyed deterministically per calendar [date]. */
data class SyncDiaperRecord(
    val meta: SyncRecordMeta,
    val date: LocalDate,
    val urineCount: Int = 0,
    val stoolCount: Int = 0,
)

/** Synchronizable daily actual weight measurement keyed deterministically per calendar [date]. */
data class SyncWeightRecord(
    val meta: SyncRecordMeta,
    val date: LocalDate,
    val weightGrams: Float? = null,
)

/** Synchronizable daily actual height measurement in canonical integer millimeters (`mm`). */
data class SyncHeightRecord(
    val meta: SyncRecordMeta,
    val date: LocalDate,
    val heightMm: Int? = null,
)

/**
 * Complete validated record-level snapshot persisted to `meraproti-sync.json`.
 *
 * Strictly excludes profile photos and local app settings.
 */
data class SyncSnapshot(
    val schemaVersion: Int = SYNC_SCHEMA_VERSION,
    val updatedAtEpochMs: Long = 0L,
    val lastWriterDeviceId: String = "",
    val infant: SyncInfantRecord? = null,
    val feedings: List<SyncFeedingRecord> = emptyList(),
    val diapers: List<SyncDiaperRecord> = emptyList(),
    val weights: List<SyncWeightRecord> = emptyList(),
    val heights: List<SyncHeightRecord> = emptyList(),
) {
    /** True when the snapshot carries no infant profile and no records across any category. */
    val isEmptyContent: Boolean
        get() = infant == null &&
            feedings.isEmpty() &&
            diapers.isEmpty() &&
            weights.isEmpty() &&
            heights.isEmpty()

    /** Returns `true` when record contents match [other], ignoring envelope timestamps/writer ID. */
    fun hasSameContentAs(other: SyncSnapshot): Boolean =
        infant == other.infant &&
            feedings == other.feedings &&
            diapers == other.diapers &&
            weights == other.weights &&
            heights == other.heights

    companion object {
        val EMPTY = SyncSnapshot()
    }
}

/** Persisted opt-in Drive SAF sync preferences and status metadata (stored separately from backup settings). */
data class DriveSyncSettings(
    val deviceId: String = "",
    val syncEnabled: Boolean = false,
    val syncFileUri: String? = null,
    val syncFileDisplayName: String? = null,
    val hasCompletedFirstSync: Boolean = false,
    val lastSyncSuccessEpochMs: Long = 0L,
    val lastSyncAttemptEpochMs: Long = 0L,
    val lastSyncError: String? = null,
    val isPermissionRevoked: Boolean = false,
    val hasPendingLocalChanges: Boolean = false,
)

/** User decision when local and remote devices have distinct active infant profile UUIDs before first merge. */
enum class ProfileConflictResolution {
    KEEP_LOCAL,
    KEEP_REMOTE,
}

/** Conflict descriptor surfaced to the user via the *«Ποιο προφίλ κρατάμε;»* picker. */
data class ProfileConflictPrompt(
    val localProfile: SyncInfantRecord,
    val remoteProfile: SyncInfantRecord,
)

/** Outcome of a single [CloudSyncCoordinator.syncNow] execution. */
sealed interface SyncRunResult {
    data class Success(
        val mergedAtEpochMs: Long,
        val wroteRemote: Boolean,
        val sanitizedBreastMlCount: Int = 0,
        val createdPreSyncBackup: Boolean = false,
    ) : SyncRunResult

    data class ProfileConflict(val conflict: ProfileConflictPrompt) : SyncRunResult

    data class PermissionRevoked(val message: String) : SyncRunResult

    data class Skipped(val reason: String) : SyncRunResult

    data class Error(
        val message: String,
        val isCorruptFile: Boolean = false,
    ) : SyncRunResult
}
