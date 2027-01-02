package com.dayone.app.domain.sync

import com.dayone.app.domain.backup.runCatchingExceptCancellation
import com.dayone.app.domain.repository.DayOneRepository
import com.dayone.app.domain.validation.DayOneValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Ephemeral runtime state exposed by [CloudSyncCoordinator] for UI progress and conflict dialogs. */
data class CloudSyncRuntimeState(
    val isSyncing: Boolean = false,
    val pendingProfileConflict: ProfileConflictPrompt? = null,
)

/**
 * Coordinates opt-in record-level synchronization against a user-chosen shared Drive SAF document
 * (`meraproti-sync.json`), independent of auto-backup `.zip` archives.
 *
 * ## 5-Step Sync Cycle
 * 1. **Read & validate** the remote file (size, strict UTF-8, schema version, domain sanitization).
 *    Empty bytes are treated as [SyncSnapshot.EMPTY]; corrupt/truncated files abort safely without
 *    touching the local database or overwriting the remote file.
 * 2. **Merge** with local Room state via [SyncMergeEngine] (single-transaction write via
 *    [DayOneRepository.applyMergedSyncSnapshot]). If both devices hold distinct active infant
 *    profile UUIDs, pauses with [SyncRunResult.ProfileConflict] so the user decides.
 * 3. **Pre-first-sync safety backup:** Before the very first merge completes, invokes
 *    [createPreSyncLocalBackup] to create a local plaintext `.zip` backup in app-private storage.
 * 4. **Optimistic re-read before write:** Because Google Drive does not provide atomic writes or
 *    locks, re-reads the remote file and compares its SHA-256 hash before writing. If the other
 *    parent wrote concurrently, re-decodes and re-merges (up to [MAX_CONCURRENT_WRITE_RETRIES])
 *    instead of overwriting their changes.
 * 5. **Failure recovery:** Offline errors, revoked SAF permissions, or invalid files leave the
 *    local database untouched, record a discreet *«Δεν συγχρονίστηκε»* status, and retry on the
 *    next eligible entry or manual trigger.
 *
 * ## Trigger Guards
 * - **Foreground/entry sync cooldown ([entryCooldownMs]):** Shared between cold-start entry and
 *   `Lifecycle.Event.ON_RESUME` so returning from background without `Activity.recreate()` checks
 *   for remote updates while avoiding redundant network/SAF work during `Activity.recreate()` or
 *   rapid orientation changes.
 * - **Single-flight guard:** Suppresses overlapping foreground triggers while a sync is already
 *   in flight (`isSyncing`, `syncMutex`, or active `foregroundSyncJob`).
 * - **Mutation debounce ([mutationDebounceMs]):** Coalesces rapid local edits (10–30 s window)
 *   into a single background sync without blocking the UI.
 */
class CloudSyncCoordinator(
    private val repository: DayOneRepository,
    private val settingsStore: SyncSettingsStore,
    private val fileGateway: SyncFileGateway,
    private val createPreSyncLocalBackup: suspend (fileName: String) -> Result<String>,
    private val scope: CoroutineScope,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val entryCooldownMs: Long = DEFAULT_ENTRY_COOLDOWN_MS,
    private val mutationDebounceMs: Long = DEFAULT_MUTATION_DEBOUNCE_MS,
    private val onSyncDataMerged: suspend () -> Unit = {},
) {
    private val syncMutex = Mutex()
    private val _state = MutableStateFlow(CloudSyncRuntimeState())
    val state: StateFlow<CloudSyncRuntimeState> = _state.asStateFlow()

    @Volatile
    private var lastEntryCheckEpochMs: Long = 0L

    private val entryTriggerLock = Any()
    private var foregroundSyncJob: Job? = null

    private var debounceJob: Job? = null
    private val debounceLock = Any()

    /**
     * Triggers a non-blocking foreground sync (used on initial launch and `Lifecycle.Event.ON_RESUME`)
     * if sync is enabled, a file is linked, no sync is currently in flight, and at least
     * [entryCooldownMs] has elapsed since the previous eligible foreground check.
     */
    fun triggerEntrySyncIfEligible() {
        val now: Long
        val previous: Long
        synchronized(entryTriggerLock) {
            // Single-flight guard: suppress overlapping foreground syncs across resume/recreate.
            if (_state.value.isSyncing || syncMutex.isLocked || foregroundSyncJob?.isActive == true) {
                return
            }
            now = clock.millis()
            previous = lastEntryCheckEpochMs
            // Shared entry cooldown (default 60 s) prevents redundant SAF/network checks on rapid resumes.
            if (previous > 0L && now - previous < entryCooldownMs) {
                return
            }
            lastEntryCheckEpochMs = now
            val newJob = scope.launch {
                try {
                    if (_state.value.isSyncing || syncMutex.isLocked) {
                        return@launch
                    }
                    val settings = runCatchingExceptCancellation { settingsStore.getSettings() }.getOrNull()
                        ?: return@launch
                    if (!settings.syncEnabled || settings.syncFileUri.isNullOrBlank()) {
                        synchronized(entryTriggerLock) {
                            if (lastEntryCheckEpochMs == now) {
                                lastEntryCheckEpochMs = previous
                            }
                        }
                        return@launch
                    }
                    runCatchingExceptCancellation {
                        syncNow()
                    }
                } finally {
                    val self = coroutineContext[Job]
                    synchronized(entryTriggerLock) {
                        if (foregroundSyncJob === self) {
                            foregroundSyncJob = null
                        }
                    }
                }
            }
            foregroundSyncJob = if (newJob.isActive) newJob else null
        }
    }

    /**
     * Marks pending local changes and schedules a debounced sync (~15 s) if opt-in sync is active.
     */
    fun onLocalDataMutated() {
        scope.launch {
            val settings = runCatchingExceptCancellation { settingsStore.getSettings() }.getOrNull()
                ?: return@launch
            if (!settings.syncEnabled || settings.syncFileUri.isNullOrBlank()) {
                return@launch
            }
            runCatchingExceptCancellation { settingsStore.markPendingLocalChanges(true) }
            scheduleDebouncedSync()
        }
    }

    /** Cancels any pending debounce timer and schedules a sync after [mutationDebounceMs]. */
    fun scheduleDebouncedSync() {
        synchronized(debounceLock) {
            debounceJob?.cancel()
            debounceJob = scope.launch {
                delay(mutationDebounceMs)
                val settings = runCatchingExceptCancellation { settingsStore.getSettings() }.getOrNull()
                    ?: return@launch
                if (settings.syncEnabled && !settings.syncFileUri.isNullOrBlank()) {
                    runCatchingExceptCancellation { syncNow() }
                }
            }
        }
    }

    /** Clears the pending profile conflict prompt without performing any write. */
    fun dismissProfileConflict() {
        _state.update { it.copy(pendingProfileConflict = null) }
    }

    /** Stops sync and cancels pending debounced/foreground jobs while leaving the Drive file untouched. */
    suspend fun disableSync() {
        cancelPendingDebounce()
        cancelPendingForegroundSync()
        _state.update { it.copy(pendingProfileConflict = null) }
        settingsStore.setSyncEnabled(false)
    }

    /**
     * Clears local sync state, cancels pending jobs, and releases the persisted SAF URI grant
     * during app reset. Never modifies or deletes the shared Drive file.
     */
    suspend fun resetLocalSyncState() {
        cancelPendingDebounce()
        cancelPendingForegroundSync()
        _state.update { CloudSyncRuntimeState() }
        synchronized(entryTriggerLock) {
            lastEntryCheckEpochMs = 0L
        }
        val currentUri = runCatchingExceptCancellation { settingsStore.getSettings().syncFileUri }.getOrNull()
        fileGateway.releasePersistableDocumentPermission(currentUri)
        settingsStore.clearOnAppReset()
    }

    /**
     * Executes a full 5-step serialized sync cycle.
     *
     * Pass [profileResolution] after the user answers the *«Ποιο προφίλ κρατάμε;»* conflict dialog.
     */
    suspend fun syncNow(
        profileResolution: ProfileConflictResolution? = null,
    ): SyncRunResult = syncMutex.withLock {
        val now = clock.millis()
        val settings = settingsStore.getSettings()
        if (!settings.syncEnabled) {
            return@withLock SyncRunResult.Skipped("Ο συγχρονισμός είναι απενεργοποιημένος.")
        }
        val uriString = settings.syncFileUri?.takeIf { it.isNotBlank() }
            ?: return@withLock SyncRunResult.Skipped("Δεν έχει επιλεγεί αρχείο συγχρονισμού.")

        if (!fileGateway.hasPersistedReadWritePermission(uriString)) {
            val message = "Δεν συγχρονίστηκε: ανακλήθηκε η άδεια πρόσβασης στο αρχείο Google Drive. Επιλέξτε το ξανά."
            settingsStore.recordSyncFailure(now, message, permissionRevoked = true)
            return@withLock SyncRunResult.PermissionRevoked(message)
        }

        _state.update { it.copy(isSyncing = true) }
        try {
            val deviceId = settingsStore.getOrCreateDeviceId()
            val validator = DayOneValidator(clock)

            // 1. Initial read & strict validation
            val initialRead = when (val readRes = fileGateway.readFile(uriString)) {
                is SyncFileReadResult.PermissionRevoked -> {
                    val message = "Δεν συγχρονίστηκε: ${readRes.message}"
                    settingsStore.recordSyncFailure(now, message, permissionRevoked = true)
                    return@withLock SyncRunResult.PermissionRevoked(message)
                }
                is SyncFileReadResult.Error -> {
                    val message = "Δεν συγχρονίστηκε: ${readRes.message}"
                    settingsStore.recordSyncFailure(now, message, permissionRevoked = false)
                    return@withLock SyncRunResult.Error(message, isCorruptFile = false)
                }
                is SyncFileReadResult.Content -> readRes
            }

            var currentRemoteHash = initialRead.sha256Hex
            var remoteSnapshot: SyncSnapshot
            var totalSanitizedBreastMl = 0

            val initialDecode = decodeRemoteContent(initialRead.bytes, validator)
            when (initialDecode) {
                is RemoteDecodeOutcome.Corrupt -> {
                    val message = "Δεν συγχρονίστηκε: ${initialDecode.message} Τα τοπικά δεδομένα έμειναν ανέπαφα."
                    settingsStore.recordSyncFailure(now, message, permissionRevoked = false)
                    return@withLock SyncRunResult.Error(message, isCorruptFile = true)
                }
                is RemoteDecodeOutcome.Valid -> {
                    remoteSnapshot = initialDecode.snapshot
                    totalSanitizedBreastMl += initialDecode.sanitizedBreastMlCount
                }
            }

            var createdPreSyncBackup = false
            var wroteRemote = false
            var appliedAnyLocalMerge = false
            var activeResolution = profileResolution
            val tombstoneCutoff = now - TOMBSTONE_RETENTION_MS
            // Sync payload (meraproti-sync.json) is strictly separate from backup .zip and excludes photos.

            for (attempt in 0..MAX_CONCURRENT_WRITE_RETRIES) {
                val localSnapshot = repository.getSyncDatabaseSnapshot(deviceId)

                // 2. Merge deterministically
                val outcome = SyncMergeEngine.merge(
                    local = localSnapshot,
                    remote = remoteSnapshot,
                    localDeviceId = deviceId,
                    nowEpochMs = now,
                    profileResolution = activeResolution,
                )

                val mergedOutcome = when (outcome) {
                    is SyncMergeEngine.MergeOutcome.ProfileConflict -> {
                        val prompt = ProfileConflictPrompt(
                            localProfile = outcome.localProfile,
                            remoteProfile = outcome.remoteProfile,
                        )
                        _state.update { it.copy(pendingProfileConflict = prompt) }
                        return@withLock SyncRunResult.ProfileConflict(prompt)
                    }
                    is SyncMergeEngine.MergeOutcome.Merged -> outcome
                }

                // 3. Automatic local backup ZIP BEFORE first merge commits anything
                if (!settings.hasCompletedFirstSync && !createdPreSyncBackup) {
                    val backupFileName = formatPreSyncBackupFileName(now)
                    val backupResult = try {
                        createPreSyncLocalBackup(backupFileName)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Result.failure(e)
                    }
                    if (backupResult.isFailure) {
                        val reason = backupResult.exceptionOrNull()?.message ?: "άγνωστο σφάλμα"
                        val message = "Δεν συγχρονίστηκε: αποτυχία δημιουργίας τοπικού αντιγράφου ασφαλείας πριν την πρώτη συγχώνευση ($reason)."
                        settingsStore.recordSyncFailure(now, message, permissionRevoked = false)
                        return@withLock SyncRunResult.Error(message)
                    }
                    createdPreSyncBackup = true
                }

                // Clear resolved conflict prompt once we're past the conflict check
                if (_state.value.pendingProfileConflict != null) {
                    _state.update { it.copy(pendingProfileConflict = null) }
                }

                // 4. Optimistic re-read before write when we need to update the shared Drive file
                if (mergedOutcome.remoteNeedsWrite) {
                    val reRead = when (val reReadRes = fileGateway.readFile(uriString)) {
                        is SyncFileReadResult.PermissionRevoked -> {
                            val message = "Δεν συγχρονίστηκε: ${reReadRes.message}"
                            settingsStore.recordSyncFailure(now, message, permissionRevoked = true)
                            return@withLock SyncRunResult.PermissionRevoked(message)
                        }
                        is SyncFileReadResult.Error -> {
                            val message = "Δεν συγχρονίστηκε: ${reReadRes.message}"
                            settingsStore.recordSyncFailure(now, message, permissionRevoked = false)
                            return@withLock SyncRunResult.Error(message)
                        }
                        is SyncFileReadResult.Content -> reReadRes
                    }

                    if (reRead.sha256Hex != currentRemoteHash) {
                        // Optimistic re-read invariant: concurrent write detected via SHA-256 mismatch;
                        // re-decode and re-merge instead of overwriting the other parent's update.
                        if (attempt >= MAX_CONCURRENT_WRITE_RETRIES) {
                            val message = "Δεν συγχρονίστηκε: το αρχείο ενημερώθηκε ταυτόχρονα από άλλη συσκευή. Δοκιμάστε ξανά."
                            settingsStore.recordSyncFailure(now, message, permissionRevoked = false)
                            return@withLock SyncRunResult.Error(message)
                        }
                        val reDecode = decodeRemoteContent(reRead.bytes, validator)
                        when (reDecode) {
                            is RemoteDecodeOutcome.Corrupt -> {
                                val message = "Δεν συγχρονίστηκε: ${reDecode.message} Τα τοπικά δεδομένα έμειναν ανέπαφα."
                                settingsStore.recordSyncFailure(now, message, permissionRevoked = false)
                                return@withLock SyncRunResult.Error(message, isCorruptFile = true)
                            }
                            is RemoteDecodeOutcome.Valid -> {
                                currentRemoteHash = reRead.sha256Hex
                                remoteSnapshot = reDecode.snapshot
                                totalSanitizedBreastMl += reDecode.sanitizedBreastMlCount
                                activeResolution = profileResolution
                                continue
                            }
                        }
                    }

                    // Commit merged snapshot to Room in one single transaction BEFORE writing remote
                    if (mergedOutcome.localChanged) {
                        repository.applyMergedSyncSnapshot(mergedOutcome.snapshot, tombstoneCutoff)
                        appliedAnyLocalMerge = true
                    }

                    // Encode & write verified JSON to Drive SAF
                    val encodedBytes = SyncSnapshotCodec.encodeToBytes(mergedOutcome.snapshot)
                    when (val writeRes = fileGateway.writeFile(uriString, encodedBytes)) {
                        is SyncFileWriteResult.PermissionRevoked -> {
                            val message = "Δεν συγχρονίστηκε: ${writeRes.message}"
                            settingsStore.recordSyncFailure(now, message, permissionRevoked = true)
                            return@withLock SyncRunResult.PermissionRevoked(message)
                        }
                        is SyncFileWriteResult.Error -> {
                            val message = "Δεν συγχρονίστηκε: ${writeRes.message}"
                            settingsStore.recordSyncFailure(now, message, permissionRevoked = false)
                            return@withLock SyncRunResult.Error(message)
                        }
                        is SyncFileWriteResult.Success -> {
                            wroteRemote = true
                            break
                        }
                    }
                } else {
                    // Remote already matches merged content: commit local merge if needed
                    if (mergedOutcome.localChanged) {
                        repository.applyMergedSyncSnapshot(mergedOutcome.snapshot, tombstoneCutoff)
                        appliedAnyLocalMerge = true
                    }
                    break
                }
            }

            if (appliedAnyLocalMerge) {
                runCatchingExceptCancellation { onSyncDataMerged() }
            }

            settingsStore.recordSyncSuccess(
                epochMs = now,
                markFirstSyncCompleted = true,
            )

            SyncRunResult.Success(
                mergedAtEpochMs = now,
                wroteRemote = wroteRemote,
                sanitizedBreastMlCount = totalSanitizedBreastMl,
                createdPreSyncBackup = createdPreSyncBackup,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = "Δεν συγχρονίστηκε: ${e.message ?: "άγνωστο σφάλμα"}."
            runCatchingExceptCancellation {
                settingsStore.recordSyncFailure(now, message, permissionRevoked = false)
            }
            SyncRunResult.Error(message)
        } finally {
            _state.update { it.copy(isSyncing = false) }
        }
    }

    private fun cancelPendingDebounce() {
        synchronized(debounceLock) {
            debounceJob?.cancel()
            debounceJob = null
        }
    }

    private fun cancelPendingForegroundSync() {
        synchronized(entryTriggerLock) {
            foregroundSyncJob?.cancel()
            foregroundSyncJob = null
        }
    }

    private sealed interface RemoteDecodeOutcome {
        data class Valid(val snapshot: SyncSnapshot, val sanitizedBreastMlCount: Int) : RemoteDecodeOutcome
        data class Corrupt(val message: String) : RemoteDecodeOutcome
    }

    private fun decodeRemoteContent(bytes: ByteArray, validator: DayOneValidator): RemoteDecodeOutcome {
        if (bytes.isEmpty() || bytes.all { it == ' '.code.toByte() || it == '\n'.code.toByte() || it == '\r'.code.toByte() || it == '\t'.code.toByte() }) {
            return RemoteDecodeOutcome.Valid(SyncSnapshot.EMPTY, sanitizedBreastMlCount = 0)
        }
        return when (val decoded = SyncSnapshotCodec.decodeBytes(bytes, validator)) {
            is SyncSnapshotDecodeResult.Success ->
                RemoteDecodeOutcome.Valid(decoded.snapshot, decoded.sanitizedBreastMlCount)
            is SyncSnapshotDecodeResult.Error ->
                RemoteDecodeOutcome.Corrupt(decoded.message)
        }
    }

    companion object {
        const val DEFAULT_ENTRY_COOLDOWN_MS: Long = 60_000L
        const val DEFAULT_MUTATION_DEBOUNCE_MS: Long = 15_000L
        const val MAX_CONCURRENT_WRITE_RETRIES: Int = 3

        private val PRE_SYNC_TIMESTAMP_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.US)

        fun formatPreSyncBackupFileName(epochMs: Long): String {
            val stamp = Instant.ofEpochMilli(epochMs)
                .atZone(ZoneId.systemDefault())
                .format(PRE_SYNC_TIMESTAMP_FORMATTER)
            return "meraproti_presync_backup_${stamp}.zip"
        }
    }
}
