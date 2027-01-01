package com.dayone.app.domain.backup

import com.dayone.app.domain.json.StrictJson
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.domain.validation.ValidationError
import com.dayone.app.domain.validation.ValidationResult
import java.time.LocalDate

/** Result of decoding `profile_settings.json` from a `.zip` backup archive. */
sealed interface BackupMetadataDecodeResult {
    data class Success(val payload: BackupMetadataPayload) : BackupMetadataDecodeResult
    data class Error(val message: String) : BackupMetadataDecodeResult
}

/**
 * Pure Kotlin RFC 8259 JSON encoder and validator for [BackupMetadataPayload], delegating
 * low-level hardened parsing, escaping, and strict UTF-8 decoding to [StrictJson].
 */
object BackupJsonCodec {

    const val MAX_JSON_DEPTH = StrictJson.DEFAULT_MAX_JSON_DEPTH
    const val MAX_JSON_LENGTH = 256 * 1024
    internal const val MIN_SUPPORTED_BIRTH_YEAR = 2000
    internal const val MAX_BIRTH_YEAR_FUTURE_OFFSET = 1

    private val ALLOWED_ROOT_KEYS = setOf(
        "backupSchemaVersion",
        "exportedAtEpochMs",
        "profile",
        "settings",
    )
    private val ALLOWED_PROFILE_KEYS = setOf(
        "name",
        "gender",
        "birthDate",
        "isOnboardingCompleted",
        "recordAlertsEnabled",
        "hasPhoto",
    )
    private val ALLOWED_SETTINGS_KEYS = setOf(
        "reminderEnabled",
        "reminderIntervalDays",
        "autoBackupEnabled",
        "autoBackupIntervalDays",
    )

    internal fun maxSupportedBirthYear(referenceYear: Int = LocalDate.now().year): Int =
        referenceYear + MAX_BIRTH_YEAR_FUTURE_OFFSET

    internal fun isSupportedBirthYear(year: Int, referenceYear: Int = LocalDate.now().year): Boolean =
        year in MIN_SUPPORTED_BIRTH_YEAR..maxSupportedBirthYear(referenceYear)

    private val validator = DayOneValidator()

    fun encode(payload: BackupMetadataPayload): String {
        val sb = StringBuilder(256)
        sb.append('{')
        sb.append("\"backupSchemaVersion\":").append(payload.backupSchemaVersion).append(',')
        sb.append("\"exportedAtEpochMs\":").append(payload.exportedAtEpochMs).append(',')
        sb.append("\"profile\":")
        val profile = payload.profile
        if (profile == null) {
            sb.append("null")
        } else {
            sb.append('{')
            sb.append("\"name\":").append(StrictJson.quoteString(profile.name)).append(',')
            sb.append("\"gender\":")
            if (profile.gender == null) {
                sb.append("null")
            } else {
                sb.append(StrictJson.quoteString(profile.gender.name))
            }
            sb.append(',')
            sb.append("\"birthDate\":")
            if (profile.birthDate == null) {
                sb.append("null")
            } else {
                sb.append(StrictJson.quoteString(profile.birthDate.toString()))
            }
            sb.append(',')
            sb.append("\"isOnboardingCompleted\":").append(profile.isOnboardingCompleted).append(',')
            sb.append("\"recordAlertsEnabled\":").append(profile.recordAlertsEnabled).append(',')
            sb.append("\"hasPhoto\":").append(profile.hasPhoto)
            sb.append('}')
        }
        sb.append(',')
        sb.append("\"settings\":{")
        sb.append("\"reminderEnabled\":").append(payload.settings.reminderEnabled).append(',')
        sb.append("\"reminderIntervalDays\":")
            .append(BackupReminderPolicy.normalizeIntervalDays(payload.settings.reminderIntervalDays))
            .append(',')
        sb.append("\"autoBackupEnabled\":").append(payload.settings.autoBackupEnabled).append(',')
        sb.append("\"autoBackupIntervalDays\":")
            .append(BackupReminderPolicy.normalizeIntervalDays(payload.settings.autoBackupIntervalDays))
        sb.append('}')
        sb.append('}')
        return sb.toString()
    }

    fun decode(
        json: String,
        referenceYear: Int = LocalDate.now().year,
    ): BackupMetadataDecodeResult {
        if (json.isBlank()) {
            return BackupMetadataDecodeResult.Error("Το αρχείο profile_settings.json είναι κενό.")
        }
        if (json.length > MAX_JSON_LENGTH) {
            return BackupMetadataDecodeResult.Error(
                "Το αρχείο profile_settings.json υπερβαίνει το επιτρεπτό όριο μεγέθους.",
            )
        }
        val root = try {
            StrictJson.parseRootObject(json, MAX_JSON_DEPTH)
        } catch (e: IllegalArgumentException) {
            return BackupMetadataDecodeResult.Error(
                "Μη έγκυρο αρχείο profile_settings.json (${e.message ?: "σφάλμα σύνταξης"}).",
            )
        }

        val versionRaw = root["backupSchemaVersion"]
        if (versionRaw !is Long) {
            return BackupMetadataDecodeResult.Error(
                "Λείπει ή δεν είναι έγκυρος ακέραιος το backupSchemaVersion στο profile_settings.json.",
            )
        }
        if (versionRaw != BACKUP_SCHEMA_VERSION.toLong()) {
            return BackupMetadataDecodeResult.Error(
                "Μη υποστηριζόμενη έκδοση backup ($versionRaw). Υποστηρίζεται η έκδοση $BACKUP_SCHEMA_VERSION.",
            )
        }
        val schemaVersion = versionRaw.toInt()

        root.keys.firstOrNull { it !in ALLOWED_ROOT_KEYS }?.let { unknownKey ->
            return BackupMetadataDecodeResult.Error(
                "Μη επιτρεπτό άγνωστο πεδίο '$unknownKey' στο profile_settings.json.",
            )
        }

        val exportedAtRaw = root["exportedAtEpochMs"]
        val exportedAtEpochMs = when (exportedAtRaw) {
            null -> 0L
            is Long -> if (exportedAtRaw >= 0L) {
                exportedAtRaw
            } else {
                return BackupMetadataDecodeResult.Error(
                    "Μη έγκυρο πεδίο exportedAtEpochMs στο profile_settings.json.",
                )
            }
            else -> return BackupMetadataDecodeResult.Error(
                "Μη έγκυρο πεδίο exportedAtEpochMs στο profile_settings.json.",
            )
        }

        val profileObj = when (val raw = root["profile"]) {
            null -> null
            is Map<*, *> -> raw
            else -> return BackupMetadataDecodeResult.Error(
                "Μη έγκυρο πεδίο profile στο profile_settings.json.",
            )
        }

        val profile = if (profileObj == null) {
            null
        } else {
            profileObj.keys.firstOrNull { it !in ALLOWED_PROFILE_KEYS }?.let { unknownKey ->
                return BackupMetadataDecodeResult.Error(
                    "Μη επιτρεπτό άγνωστο πεδίο 'profile.$unknownKey' στο profile_settings.json.",
                )
            }
            val name = when (val rawName = profileObj["name"]) {
                null -> ""
                is String -> rawName
                else -> return BackupMetadataDecodeResult.Error(
                    "Μη έγκυρο πεδίο profile.name στο profile_settings.json.",
                )
            }
            when (val nameCheck = validator.validateBabyName(name)) {
                is ValidationResult.Valid -> Unit
                is ValidationResult.Invalid -> {
                    val message = when (nameCheck.reason) {
                        ValidationError.BABY_NAME_TOO_LONG ->
                            "Το όνομα προφίλ στο backup υπερβαίνει το όριο των ${DayOneValidator.MAX_BABY_NAME_LENGTH} χαρακτήρων."
                        else ->
                            "Το όνομα προφίλ στο backup περιέχει μη έγκυρους χαρακτήρες ελέγχου."
                    }
                    return BackupMetadataDecodeResult.Error(message)
                }
            }

            val gender = when (val rawGender = profileObj["gender"]) {
                null -> null
                is String -> runCatching { BabyGender.valueOf(rawGender) }.getOrNull()
                    ?: return BackupMetadataDecodeResult.Error(
                        "Μη έγκυρο πεδίο profile.gender ($rawGender) στο profile_settings.json.",
                    )
                else -> return BackupMetadataDecodeResult.Error(
                    "Μη έγκυρο πεδίο profile.gender στο profile_settings.json.",
                )
            }

            val birthDate = when (val rawDate = profileObj["birthDate"]) {
                null -> null
                is String -> if (rawDate.isBlank()) {
                    null
                } else {
                    val parsed = runCatching { LocalDate.parse(rawDate) }.getOrNull()
                        ?: return BackupMetadataDecodeResult.Error(
                            "Μη έγκυρη ημερομηνία profile.birthDate ($rawDate) στο profile_settings.json.",
                        )
                    if (!isSupportedBirthYear(parsed.year, referenceYear)) {
                        val maxYear = maxSupportedBirthYear(referenceYear)
                        return BackupMetadataDecodeResult.Error(
                            "Η ημερομηνία γέννησης profile.birthDate ($rawDate) είναι εκτός επιτρεπτού εύρους ($MIN_SUPPORTED_BIRTH_YEAR–$maxYear).",
                        )
                    }
                    parsed
                }
                else -> return BackupMetadataDecodeResult.Error(
                    "Μη έγκυρο πεδίο profile.birthDate στο profile_settings.json.",
                )
            }

            val isOnboardingCompleted = StrictJson.parseOptionalBoolean(profileObj, "isOnboardingCompleted", defaultValue = true)
                ?: return BackupMetadataDecodeResult.Error(
                    "Μη έγκυρο πεδίο profile.isOnboardingCompleted στο profile_settings.json.",
                )
            val recordAlertsEnabled = StrictJson.parseOptionalBoolean(profileObj, "recordAlertsEnabled", defaultValue = true)
                ?: return BackupMetadataDecodeResult.Error(
                    "Μη έγκυρο πεδίο profile.recordAlertsEnabled στο profile_settings.json.",
                )
            val hasPhoto = StrictJson.parseOptionalBoolean(profileObj, "hasPhoto", defaultValue = false)
                ?: return BackupMetadataDecodeResult.Error(
                    "Μη έγκυρο πεδίο profile.hasPhoto στο profile_settings.json.",
                )

            BackupProfileSnapshot(
                name = name,
                gender = gender,
                birthDate = birthDate,
                isOnboardingCompleted = isOnboardingCompleted,
                recordAlertsEnabled = recordAlertsEnabled,
                hasPhoto = hasPhoto,
            )
        }

        val settingsObj = when (val rawSettings = root["settings"]) {
            null -> null
            is Map<*, *> -> rawSettings
            else -> return BackupMetadataDecodeResult.Error(
                "Μη έγκυρο πεδίο settings στο profile_settings.json.",
            )
        }

        val settings = if (settingsObj == null) {
            BackupAppSettingsSnapshot()
        } else {
            settingsObj.keys.firstOrNull { it !in ALLOWED_SETTINGS_KEYS }?.let { unknownKey ->
                return BackupMetadataDecodeResult.Error(
                    "Μη επιτρεπτό άγνωστο πεδίο 'settings.$unknownKey' στο profile_settings.json.",
                )
            }
            val reminderEnabled = StrictJson.parseOptionalBoolean(settingsObj, "reminderEnabled", defaultValue = false)
                ?: return BackupMetadataDecodeResult.Error(
                    "Μη έγκυρο πεδίο settings.reminderEnabled στο profile_settings.json.",
                )
            val reminderIntervalRaw = parseOptionalPositiveInt(settingsObj, "reminderIntervalDays", defaultValue = 7)
                ?: return BackupMetadataDecodeResult.Error(
                    "Μη έγκυρο πεδίο settings.reminderIntervalDays στο profile_settings.json.",
                )
            val autoBackupEnabled = StrictJson.parseOptionalBoolean(settingsObj, "autoBackupEnabled", defaultValue = false)
                ?: return BackupMetadataDecodeResult.Error(
                    "Μη έγκυρο πεδίο settings.autoBackupEnabled στο profile_settings.json.",
                )
            val autoBackupIntervalRaw = parseOptionalPositiveInt(settingsObj, "autoBackupIntervalDays", defaultValue = 7)
                ?: return BackupMetadataDecodeResult.Error(
                    "Μη έγκυρο πεδίο settings.autoBackupIntervalDays στο profile_settings.json.",
                )
            BackupAppSettingsSnapshot(
                reminderEnabled = reminderEnabled,
                reminderIntervalDays = BackupReminderPolicy.normalizeIntervalDays(reminderIntervalRaw),
                autoBackupEnabled = autoBackupEnabled,
                autoBackupIntervalDays = BackupReminderPolicy.normalizeIntervalDays(autoBackupIntervalRaw),
            )
        }

        return BackupMetadataDecodeResult.Success(
            BackupMetadataPayload(
                backupSchemaVersion = schemaVersion,
                exportedAtEpochMs = exportedAtEpochMs,
                profile = profile,
                settings = settings,
            ),
        )
    }

    private fun parseOptionalPositiveInt(map: Map<*, *>, key: String, defaultValue: Int): Int? {
        if (!map.containsKey(key) || map[key] == null) return defaultValue
        val raw = map[key] as? Long ?: return null
        if (raw <= 0L || raw > Int.MAX_VALUE.toLong()) return null
        return raw.toInt()
    }
}
