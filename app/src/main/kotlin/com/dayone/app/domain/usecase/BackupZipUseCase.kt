package com.dayone.app.domain.usecase

import com.dayone.app.domain.backup.BACKUP_SCHEMA_VERSION
import com.dayone.app.domain.backup.BackupAppSettingsSnapshot
import com.dayone.app.domain.backup.BackupJsonCodec
import com.dayone.app.domain.backup.BackupMetadataPayload
import com.dayone.app.domain.backup.BackupProfileSnapshot
import com.dayone.app.domain.backup.BackupSettings
import com.dayone.app.domain.backup.BackupSettingsStore
import com.dayone.app.domain.backup.BackupZipCodec
import com.dayone.app.domain.backup.BackupZipParseResult
import com.dayone.app.domain.backup.BackupZipSnapshot
import com.dayone.app.domain.backup.BackupZipTooLargeException
import com.dayone.app.domain.backup.MAX_BACKUP_ZIP_BYTES
import com.dayone.app.domain.backup.ParsedBackupZip
import com.dayone.app.domain.backup.rethrowIfCancellation
import com.dayone.app.domain.backup.runCatchingExceptCancellation
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.allowsSupplementMl
import com.dayone.app.domain.repository.DayOneRepository
import com.dayone.app.domain.spreadsheet.SpreadsheetExportFormatter
import com.dayone.app.domain.spreadsheet.ImportStrategy
import com.dayone.app.domain.storage.BabyPhotoStore
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.domain.validation.ValidationError
import com.dayone.app.domain.validation.ValidationResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets
import java.time.LocalDate

/**
 * Coordinates creating, validating, and restoring full plaintext offline `.zip` backups containing:
 * `history.xlsx`, `profile_settings.json`, and optional `baby_photo.jpg`.
 */
class BackupZipUseCase(
    private val repository: DayOneRepository,
    private val sheetsCodec: SpreadsheetExportFormatter,
    private val photoStore: BabyPhotoStore,
    private val settingsStore: BackupSettingsStore,
    private val zipCodec: BackupZipCodec = BackupZipCodec(),
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
    private val maxBackupZipBytes: Long = MAX_BACKUP_ZIP_BYTES,
    private val referenceYearProvider: () -> Int = { LocalDate.now().year },
) {

    /**
     * Builds a full backup `.zip` snapshot using a transactional DB read paired with a
     * `lastDataChangeEpochMs` consistency check (retrying once if a mutation raced mid-read),
     * enforcing [maxBackupZipBytes] before reading large photos into memory or encoding the ZIP.
     */
    suspend fun createBackupZipSnapshot(snapshotEpochMs: Long = clockEpochMs()): BackupZipSnapshot {
        var records = emptyList<com.dayone.app.domain.model.DayRecord>()
        var profile: BabyProfile? = null
        var settings = BackupSettings()
        var photoBytes: ByteArray? = null
        var capturedDataChangeEpochMs = 0L

        for (attempt in 0 until MAX_SNAPSHOT_ATTEMPTS) {
            val preDataChangeEpochMs = settingsStore.getSettings().lastDataChangeEpochMs
            val (dbRecords, dbProfile) = repository.getBackupDatabaseSnapshot()
            val currentSettings = settingsStore.getSettings()
            val photoPath = dbProfile?.photoPath?.takeIf { it.isNotBlank() }
            val currentPhotoBytes = if (photoPath != null) {
                val photoSize = photoStore.getPhotoSizeBytes(photoPath)
                if (photoSize != null && photoSize > maxBackupZipBytes) {
                    throw BackupZipTooLargeException(
                        actualBytes = photoSize,
                        maxBytes = maxBackupZipBytes,
                    )
                }
                photoStore.readPhotoBytes(photoPath)?.takeIf { it.isNotEmpty() }
            } else {
                null
            }
            val postDataChangeEpochMs = settingsStore.getSettings().lastDataChangeEpochMs

            records = dbRecords
            profile = dbProfile
            settings = currentSettings
            photoBytes = currentPhotoBytes
            capturedDataChangeEpochMs = minOf(preDataChangeEpochMs, postDataChangeEpochMs)

            if (postDataChangeEpochMs == preDataChangeEpochMs) {
                break
            }
        }

        val historyXlsxBytes = sheetsCodec.exportToXlsx(records)
        val metadata = BackupMetadataPayload(
            backupSchemaVersion = BACKUP_SCHEMA_VERSION,
            exportedAtEpochMs = snapshotEpochMs,
            profile = profile?.let {
                BackupProfileSnapshot(
                    name = it.name,
                    gender = it.gender,
                    birthDate = it.birthDate,
                    isOnboardingCompleted = it.isOnboardingCompleted,
                    recordAlertsEnabled = it.recordAlertsEnabled,
                    hasPhoto = photoBytes != null,
                )
            },
            settings = BackupAppSettingsSnapshot(
                reminderEnabled = settings.reminderEnabled,
                reminderIntervalDays = settings.reminderIntervalDays,
                autoBackupEnabled = settings.autoBackupEnabled,
                autoBackupIntervalDays = settings.autoBackupIntervalDays,
            ),
        )

        val metadataBytes = BackupJsonCodec.encode(metadata).toByteArray(StandardCharsets.UTF_8)
        val uncompressedBytes = historyXlsxBytes.size.toLong() +
            metadataBytes.size.toLong() +
            (photoBytes?.size?.toLong() ?: 0L)
        if (uncompressedBytes > maxBackupZipBytes) {
            throw BackupZipTooLargeException(
                actualBytes = uncompressedBytes,
                maxBytes = maxBackupZipBytes,
            )
        }

        val zipBytes = zipCodec.encode(
            historyXlsxBytes = historyXlsxBytes,
            metadata = metadata,
            babyPhotoBytes = photoBytes,
            maxOutputBytes = maxBackupZipBytes,
        )
        val effectiveBytes = maxOf(zipBytes.size.toLong(), uncompressedBytes)
        if (effectiveBytes > maxBackupZipBytes) {
            throw BackupZipTooLargeException(
                actualBytes = effectiveBytes,
                maxBytes = maxBackupZipBytes,
            )
        }

        return BackupZipSnapshot(
            bytes = zipBytes,
            snapshotEpochMs = snapshotEpochMs,
            capturedDataChangeEpochMs = capturedDataChangeEpochMs,
        )
    }

    /** Builds a full backup `.zip` byte array from current database, settings, and photo state. */
    suspend fun createBackupZip(): ByteArray = createBackupZipSnapshot().bytes

    /** Returns `true` when [bytes] is a full backup `.zip` containing `history.xlsx`. */
    fun isBackupZip(bytes: ByteArray): Boolean = zipCodec.isBackupZip(bytes)

    /** Extracts and validates a full backup `.zip` archive. */
    fun parseBackupZip(bytes: ByteArray): BackupZipParseResult =
        zipCodec.decode(bytes, sheetsCodec)

    /**
     * Restores history records using [strategy] and optionally restores profile, baby photo, and
     * app backup settings from [parsed] with strict staging, cross-validation (including the
     * `breast`/`ml` disallow rule aligned with the `v1.2.0` snapshot import validator), and exact
     * rollback across Room, DataStore, and staged photo files (including on coroutine cancellation).
     *
     * Explicit `metadata.profile` policy when [restoreProfileAndSettings] is `true` and
     * `parsed.metadata != null`:
     * - When `metadata.profile != null`: restores the profile preserving
     *   [BackupProfileSnapshot.isOnboardingCompleted] as stored in the backup, and preserves the
     *   existing local photo when `hasPhoto == false`.
     * - When `metadata.profile == null` and [strategy] is [ImportStrategy.REPLACE_ALL]: clears the
     *   existing local profile in the DB transaction and removes its unused photo file only after
     *   DB, DataStore, and [onAfterSettingsCommitted] succeed.
     * - When `metadata.profile == null` and [strategy] is [ImportStrategy.MERGE_UPSERT]: keeps the
     *   existing local profile and photo untouched.
     *
     * @return `true` when the active baby profile photo changed (imported new photo or cleared
     *   previous photo on `REPLACE_ALL` with `profile == null`), so UI can clear avatar caches.
     */
    suspend fun restoreFromBackupZip(
        parsed: ParsedBackupZip,
        strategy: ImportStrategy,
        restoreProfileAndSettings: Boolean,
        onAfterSettingsCommitted: suspend (BackupSettings) -> Unit = {},
    ): Boolean {
        val metadata = parsed.metadata
        val shouldRestoreMeta = restoreProfileAndSettings && metadata != null
        val profileSnapshot = if (shouldRestoreMeta) metadata.profile else null
        val shouldClearProfile = shouldRestoreMeta &&
            profileSnapshot == null &&
            strategy == ImportStrategy.REPLACE_ALL

        // 1. Pre-flight cross-validation before ANY mutation to DB, photos, or DataStore.
        val hasInvalidBreastMl = parsed.sheetsImport.records.any { record ->
            record.feedingSlots.any { slot ->
                !slot.feedingType.allowsSupplementMl && (slot.amountMl ?: 0) > 0
            }
        }
        if (hasInvalidBreastMl) {
            error("Η ποσότητα σε ml δεν επιτρέπεται σε εγγραφές μητρικού θηλασμού στο αντίγραφο.")
        }
        if (shouldRestoreMeta) {
            if (profileSnapshot != null) {
                when (val nameCheck = DayOneValidator().validateBabyName(profileSnapshot.name)) {
                    is ValidationResult.Valid -> Unit
                    is ValidationResult.Invalid -> {
                        val message = when (nameCheck.reason) {
                            ValidationError.BABY_NAME_TOO_LONG ->
                                "Το όνομα προφίλ στο backup υπερβαίνει το όριο των ${DayOneValidator.MAX_BABY_NAME_LENGTH} χαρακτήρων."
                            else ->
                                "Το όνομα προφίλ στο backup περιέχει μη έγκυρους χαρακτήρες ελέγχου."
                        }
                        error(message)
                    }
                }
                val birthDate = profileSnapshot.birthDate
                if (birthDate != null &&
                    !BackupJsonCodec.isSupportedBirthYear(birthDate.year, referenceYearProvider())
                ) {
                    error("Η ημερομηνία γέννησης στο backup είναι εκτός επιτρεπτού εύρους.")
                }
            }
            val photoBytes = parsed.babyPhotoBytes
            val hasPhotoBytes = photoBytes != null && photoBytes.isNotEmpty()
            if (profileSnapshot?.hasPhoto == true) {
                check(hasPhotoBytes) {
                    "Λείπει ή είναι κενή η φωτογραφία προφίλ (baby_photo.jpg) στο αντίγραφο."
                }
                check(BackupZipCodec.isValidJpegHeader(photoBytes)) {
                    "Η φωτογραφία προφίλ (baby_photo.jpg) δεν έχει έγκυρη επικεφαλίδα JPEG."
                }
            } else if (hasPhotoBytes) {
                error("Ασυνεπή μεταδεδομένα αντιγράφου: περιέχεται baby_photo.jpg ενώ το προφίλ δεν δηλώνει φωτογραφία.")
            }
        }

        // 2. Capture full rollback snapshot (Room + DataStore) before any mutation.
        val (previousRecords, previousProfile) = repository.getBackupDatabaseSnapshot()
        val previousPhotoPath = previousProfile?.photoPath?.takeIf { it.isNotBlank() }
        val previousSettings = settingsStore.getSettings()

        // 3. Stage the new photo file first; if decoding/saving fails, nothing else has been touched.
        var stagedNewPhotoPath: String? = null
        if (shouldRestoreMeta && profileSnapshot?.hasPhoto == true) {
            val photoBytes = parsed.babyPhotoBytes
                ?: error("Λείπει η φωτογραφία προφίλ (baby_photo.jpg) στο αντίγραφο.")
            stagedNewPhotoPath = photoStore.importPhotoBytes(photoBytes).getOrElse { err ->
                err.rethrowIfCancellation()
                throw IllegalStateException(
                    "Αποτυχία επαναφοράς φωτογραφίας προφίλ: ${err.message ?: "μη έγκυρη εικόνα"}.",
                    err,
                )
            }
        }

        // 4. Build target profile preserving isOnboardingCompleted from backup and local photo when hasPhoto == false.
        val targetProfile = if (shouldRestoreMeta && profileSnapshot != null) {
            val effectivePhotoPath = if (profileSnapshot.hasPhoto) {
                stagedNewPhotoPath
            } else {
                previousPhotoPath
            }
            BabyProfile(
                name = profileSnapshot.name,
                gender = profileSnapshot.gender,
                birthDate = profileSnapshot.birthDate,
                isOnboardingCompleted = profileSnapshot.isOnboardingCompleted,
                photoPath = effectivePhotoPath,
                recordAlertsEnabled = profileSnapshot.recordAlertsEnabled,
            )
        } else {
            null
        }

        // 5. Commit records + profile atomically inside a single DB transaction.
        try {
            repository.restoreBackupSnapshot(
                records = parsed.sheetsImport.records,
                strategy = strategy,
                profile = targetProfile,
                clearProfile = shouldClearProfile,
            )
        } catch (err: Throwable) {
            if (stagedNewPhotoPath != null) {
                withContext(NonCancellable) {
                    // Only remove the staged photo if we confirm the DB profile does not reference it.
                    val currentProfileResult = runCatching { repository.getBabyProfile() }
                    if (currentProfileResult.isSuccess && currentProfileResult.getOrNull()?.photoPath != stagedNewPhotoPath) {
                        runCatching { photoStore.deletePhoto(stagedNewPhotoPath) }
                            .onFailure { cleanupError -> err.addSuppressed(cleanupError) }
                    }
                }
            }
            throw err
        }

        // 6. Apply restored settings and post-commit hook; roll back DataStore + DB + staged photo on any failure or cancellation.
        var settingsCommitted = false
        try {
            if (shouldRestoreMeta) {
                settingsStore.applyRestoredSettings(
                    snapshot = metadata.settings,
                    nowEpochMs = clockEpochMs(),
                )
                settingsCommitted = true
                val updatedSettings = settingsStore.getSettings()
                onAfterSettingsCommitted(updatedSettings)
            } else {
                settingsStore.recordDataChanged(clockEpochMs())
                settingsCommitted = true
            }
        } catch (err: Throwable) {
            val (settingsRollbackResult, dbRollbackResult) = withContext(NonCancellable) {
                val settingsRb = if (settingsCommitted) {
                    runCatching { settingsStore.restoreExactSettings(previousSettings) }
                } else {
                    Result.success(Unit)
                }
                val dbRb = runCatching {
                    repository.restoreExactSnapshot(previousRecords, previousProfile)
                }
                if (dbRb.isSuccess && stagedNewPhotoPath != null) {
                    runCatching { photoStore.deletePhoto(stagedNewPhotoPath) }
                        .onFailure { cleanupError -> err.addSuppressed(cleanupError) }
                }
                settingsRb to dbRb
            }

            if (err is CancellationException) {
                settingsRollbackResult.exceptionOrNull()?.let { err.addSuppressed(it) }
                dbRollbackResult.exceptionOrNull()?.let { err.addSuppressed(it) }
                throw err
            }
            if (dbRollbackResult.isSuccess && settingsRollbackResult.isSuccess) {
                throw err
            }

            // Rollback failed: preserve stagedNewPhotoPath if Room may still reference it.
            val combined = IllegalStateException(
                "Αποτυχία επαναφοράς ρυθμίσεων και αποτυχία επαναφοράς της προηγούμενης κατάστασης: ${err.message ?: "άγνωστο σφάλμα"}.",
                err,
            )
            settingsRollbackResult.exceptionOrNull()?.let { combined.addSuppressed(it) }
            dbRollbackResult.exceptionOrNull()?.let { combined.addSuppressed(it) }
            throw combined
        }

        // 7. Only after DB + settings + hook succeed, clean up orphaned old photo files if replaced or cleared.
        if (stagedNewPhotoPath != null) {
            runCatchingExceptCancellation { photoStore.cleanupUnusedPhotos(stagedNewPhotoPath) }
        } else if (shouldClearProfile && previousPhotoPath != null) {
            runCatchingExceptCancellation { photoStore.cleanupUnusedPhotos(null) }
        }
        return (stagedNewPhotoPath != null && stagedNewPhotoPath != previousPhotoPath) ||
            (shouldClearProfile && previousPhotoPath != null)
    }

    private companion object {
        const val MAX_SNAPSHOT_ATTEMPTS = 2
    }
}
