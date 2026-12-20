package com.dayone.app.domain.usecase

import com.dayone.app.domain.backup.BACKUP_SCHEMA_VERSION
import com.dayone.app.domain.backup.BackupAppSettingsSnapshot
import com.dayone.app.domain.backup.BackupJsonCodec
import com.dayone.app.domain.backup.BackupMetadataPayload
import com.dayone.app.domain.backup.BackupProfileSnapshot
import com.dayone.app.domain.backup.BackupSettingsStore
import com.dayone.app.domain.backup.BackupZipCodec
import com.dayone.app.domain.backup.BackupZipParseResult
import com.dayone.app.domain.backup.BackupZipSnapshot
import com.dayone.app.domain.backup.BackupZipTooLargeException
import com.dayone.app.domain.backup.MAX_BACKUP_ZIP_BYTES
import com.dayone.app.domain.backup.ParsedBackupZip
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.repository.DayOneRepository
import com.dayone.app.domain.sheets.GoogleSheetsCodec
import com.dayone.app.domain.sheets.ImportStrategy
import com.dayone.app.domain.storage.BabyPhotoStore
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.domain.validation.ValidationError
import com.dayone.app.domain.validation.ValidationResult
import java.nio.charset.StandardCharsets

/**
 * Coordinates creating, validating, and restoring full offline `.zip` backups containing:
 * `history.xlsx`, `profile_settings.json`, and optional `baby_photo.jpg`.
 */
class BackupZipUseCase(
    private val repository: DayOneRepository,
    private val sheetsCodec: GoogleSheetsCodec,
    private val photoStore: BabyPhotoStore,
    private val settingsStore: BackupSettingsStore,
    private val zipCodec: BackupZipCodec = BackupZipCodec(),
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
    private val maxBackupZipBytes: Long = MAX_BACKUP_ZIP_BYTES,
) {

    /**
     * Builds a full backup `.zip` snapshot bound to the `lastDataChangeEpochMs` captured before
     * reading DB/profile/photo state, enforcing [maxBackupZipBytes] upfront.
     */
    suspend fun createBackupZipSnapshot(snapshotEpochMs: Long = clockEpochMs()): BackupZipSnapshot {
        val capturedDataChangeEpochMs = settingsStore.getSettings().lastDataChangeEpochMs
        val records = repository.getAllDayRecords()
        val historyXlsxBytes = sheetsCodec.exportToXlsx(records)
        val profile = repository.getBabyProfile()
        val settings = settingsStore.getSettings()
        val photoBytes = profile?.photoPath
            ?.takeIf { it.isNotBlank() }
            ?.let { path -> photoStore.readPhotoBytes(path) }
            ?.takeIf { it.isNotEmpty() }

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
        val zipBytes = zipCodec.encode(
            historyXlsxBytes = historyXlsxBytes,
            metadata = metadata,
            babyPhotoBytes = photoBytes,
        )
        val uncompressedBytes = historyXlsxBytes.size.toLong() +
            metadataBytes.size.toLong() +
            (photoBytes?.size?.toLong() ?: 0L)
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
     * app backup settings from [parsed] with strict staging, cross-validation, and rollback.
     *
     * Never deletes the existing profile photo when `hasPhoto == false`, or when validation,
     * image decoding, DB commit, or settings commit fails.
     *
     * @return `true` when a new baby photo was persisted and activated (so UI can clear avatar caches).
     */
    suspend fun restoreFromBackupZip(
        parsed: ParsedBackupZip,
        strategy: ImportStrategy,
        restoreProfileAndSettings: Boolean,
    ): Boolean {
        val metadata = parsed.metadata
        val shouldRestoreMeta = restoreProfileAndSettings && metadata != null
        val profileSnapshot = if (shouldRestoreMeta) metadata.profile else null

        // 1. Pre-flight cross-validation before ANY mutation to DB, photos, or DataStore.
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
                    birthDate.year !in BackupJsonCodec.MIN_SUPPORTED_BIRTH_YEAR..BackupJsonCodec.MAX_SUPPORTED_BIRTH_YEAR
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

        // 2. Capture rollback snapshot before any mutation.
        val previousRecords = repository.getAllDayRecords()
        val previousProfile = repository.getBabyProfile()
        val previousPhotoPath = previousProfile?.photoPath?.takeIf { it.isNotBlank() }

        // 3. Stage the new photo file first; if decoding/saving fails, nothing else has been touched.
        var stagedNewPhotoPath: String? = null
        if (shouldRestoreMeta && profileSnapshot?.hasPhoto == true) {
            val photoBytes = parsed.babyPhotoBytes
                ?: error("Λείπει η φωτογραφία προφίλ (baby_photo.jpg) στο αντίγραφο.")
            stagedNewPhotoPath = photoStore.importPhotoBytes(photoBytes).getOrElse { err ->
                throw IllegalStateException(
                    "Αποτυχία επαναφοράς φωτογραφίας προφίλ: ${err.message ?: "μη έγκυρη εικόνα"}.",
                    err,
                )
            }
        }

        // 4. Preserve previousPhotoPath when hasPhoto == false (never wipe existing local photo).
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
                isOnboardingCompleted = true,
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
            )
        } catch (err: Throwable) {
            if (stagedNewPhotoPath != null) {
                // Only remove the staged photo if we confirm the DB profile does not reference it.
                val currentProfileResult = runCatching { repository.getBabyProfile() }
                if (currentProfileResult.isSuccess && currentProfileResult.getOrNull()?.photoPath != stagedNewPhotoPath) {
                    runCatching { photoStore.deletePhoto(stagedNewPhotoPath) }
                }
            }
            throw err
        }

        // 6. Apply restored settings; roll back DB & staged photo only if rollback succeeds.
        if (shouldRestoreMeta) {
            try {
                settingsStore.applyRestoredSettings(
                    snapshot = metadata.settings,
                    nowEpochMs = clockEpochMs(),
                )
            } catch (err: Throwable) {
                val rollbackResult = runCatching {
                    repository.restoreExactSnapshot(previousRecords, previousProfile)
                }
                if (rollbackResult.isSuccess) {
                    stagedNewPhotoPath?.let { runCatching { photoStore.deletePhoto(it) } }
                    throw err
                }
                // Rollback failed: keep stagedNewPhotoPath because Room may still reference it.
                val combined = IllegalStateException(
                    "Αποτυχία επαναφοράς ρυθμίσεων και αποτυχία επαναφοράς της βάσης στην προηγούμενη κατάσταση: ${err.message ?: "άγνωστο σφάλμα"}.",
                    err,
                )
                rollbackResult.exceptionOrNull()?.let { combined.addSuppressed(it) }
                throw combined
            }
        } else {
            runCatching { settingsStore.recordDataChanged(clockEpochMs()) }
        }

        // 7. Only after DB + settings succeed, clean up orphaned old photo files if replaced.
        if (stagedNewPhotoPath != null) {
            runCatching { photoStore.cleanupUnusedPhotos(stagedNewPhotoPath) }
        }
        return stagedNewPhotoPath != null && stagedNewPhotoPath != previousPhotoPath
    }
}
