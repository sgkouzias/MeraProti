package com.dayone.app.domain.backup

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
 * Pure Kotlin RFC 8259 JSON encoder and hardened recursive-descent parser for
 * [BackupMetadataPayload] so JVM unit tests run without Android `org.json` stubs.
 */
object BackupJsonCodec {

    const val MAX_JSON_DEPTH = 32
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
            sb.append("\"name\":").append(quoteString(profile.name)).append(',')
            sb.append("\"gender\":")
            if (profile.gender == null) {
                sb.append("null")
            } else {
                sb.append(quoteString(profile.gender.name))
            }
            sb.append(',')
            sb.append("\"birthDate\":")
            if (profile.birthDate == null) {
                sb.append("null")
            } else {
                sb.append(quoteString(profile.birthDate.toString()))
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
            MiniJsonParser(json).parseRootObject()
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

            val isOnboardingCompleted = parseOptionalBoolean(profileObj, "isOnboardingCompleted", defaultValue = true)
                ?: return BackupMetadataDecodeResult.Error(
                    "Μη έγκυρο πεδίο profile.isOnboardingCompleted στο profile_settings.json.",
                )
            val recordAlertsEnabled = parseOptionalBoolean(profileObj, "recordAlertsEnabled", defaultValue = true)
                ?: return BackupMetadataDecodeResult.Error(
                    "Μη έγκυρο πεδίο profile.recordAlertsEnabled στο profile_settings.json.",
                )
            val hasPhoto = parseOptionalBoolean(profileObj, "hasPhoto", defaultValue = false)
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
            val reminderEnabled = parseOptionalBoolean(settingsObj, "reminderEnabled", defaultValue = false)
                ?: return BackupMetadataDecodeResult.Error(
                    "Μη έγκυρο πεδίο settings.reminderEnabled στο profile_settings.json.",
                )
            val reminderIntervalRaw = parseOptionalPositiveInt(settingsObj, "reminderIntervalDays", defaultValue = 7)
                ?: return BackupMetadataDecodeResult.Error(
                    "Μη έγκυρο πεδίο settings.reminderIntervalDays στο profile_settings.json.",
                )
            val autoBackupEnabled = parseOptionalBoolean(settingsObj, "autoBackupEnabled", defaultValue = false)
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

    private fun parseOptionalBoolean(map: Map<*, *>, key: String, defaultValue: Boolean): Boolean? {
        if (!map.containsKey(key) || map[key] == null) return defaultValue
        return map[key] as? Boolean
    }

    private fun parseOptionalPositiveInt(map: Map<*, *>, key: String, defaultValue: Int): Int? {
        if (!map.containsKey(key) || map[key] == null) return defaultValue
        val raw = map[key] as? Long ?: return null
        if (raw <= 0L || raw > Int.MAX_VALUE.toLong()) return null
        return raw.toInt()
    }

    private fun quoteString(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append("\\u")
                    sb.append(ch.code.toString(16).padStart(4, '0'))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private class MiniJsonParser(private val input: String) {
        private var pos = 0
        private var depth = 0

        fun parseRootObject(): Map<String, Any?> {
            skipWhitespace()
            val value = parseObject()
            skipWhitespace()
            if (pos != input.length) {
                throw IllegalArgumentException("μη αναμενόμενοι χαρακτήρες στο τέλος")
            }
            return value
        }

        private fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= input.length) throw IllegalArgumentException("απρόσμενο τέλος JSON")
            return when (input[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("μη αναμενόμενος χαρακτήρας '${input[pos]}'")
            }
        }

        private fun enterContainer() {
            depth++
            if (depth > MAX_JSON_DEPTH) {
                throw IllegalArgumentException("υπέρβαση μέγιστου βάθους JSON ($MAX_JSON_DEPTH)")
            }
        }

        private fun exitContainer() {
            depth--
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            enterContainer()
            try {
                val map = linkedMapOf<String, Any?>()
                skipWhitespace()
                if (peek() == '}') {
                    pos++
                    return map
                }
                while (true) {
                    skipWhitespace()
                    val key = parseString()
                    if (map.containsKey(key)) {
                        throw IllegalArgumentException("διπλότυπο κλειδί JSON '$key'")
                    }
                    skipWhitespace()
                    expect(':')
                    val value = parseValue()
                    map[key] = value
                    skipWhitespace()
                    when (peek()) {
                        ',' -> pos++
                        '}' -> {
                            pos++
                            return map
                        }
                        else -> throw IllegalArgumentException("αναμενόταν ',' ή '}'")
                    }
                }
            } finally {
                exitContainer()
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            enterContainer()
            try {
                val list = mutableListOf<Any?>()
                skipWhitespace()
                if (peek() == ']') {
                    pos++
                    return list
                }
                while (true) {
                    list.add(parseValue())
                    skipWhitespace()
                    when (peek()) {
                        ',' -> pos++
                        ']' -> {
                            pos++
                            return list
                        }
                        else -> throw IllegalArgumentException("αναμενόταν ',' ή ']'")
                    }
                }
            } finally {
                exitContainer()
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < input.length) {
                val ch = input[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= input.length) throw IllegalArgumentException("ημιτελές escape sequence")
                        when (val esc = input[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                val firstCode = readUnicodeEscapeCodeUnit()
                                val firstChar = firstCode.toChar()
                                when {
                                    firstChar.isHighSurrogate() -> {
                                        if (pos + 2 > input.length || input[pos] != '\\' || input[pos + 1] != 'u') {
                                            throw IllegalArgumentException("ασύζευκτο high surrogate escape")
                                        }
                                        pos += 2
                                        val secondCode = readUnicodeEscapeCodeUnit()
                                        val secondChar = secondCode.toChar()
                                        if (!secondChar.isLowSurrogate()) {
                                            throw IllegalArgumentException("μη έγκυρο ζεύγος surrogate escape")
                                        }
                                        sb.append(firstChar)
                                        sb.append(secondChar)
                                    }
                                    firstChar.isLowSurrogate() -> {
                                        throw IllegalArgumentException("ασύζευκτο low surrogate escape")
                                    }
                                    else -> sb.append(firstChar)
                                }
                            }
                            else -> throw IllegalArgumentException("άγνωστο escape '\\$esc'")
                        }
                    }
                    else -> {
                        if (ch.code < 0x20) {
                            throw IllegalArgumentException("μη επιτρεπτός χαρακτήρας ελέγχου (0x${ch.code.toString(16).padStart(2, '0')})")
                        }
                        when {
                            ch.isHighSurrogate() -> {
                                if (pos >= input.length || !input[pos].isLowSurrogate()) {
                                    throw IllegalArgumentException("ασύζευκτο high surrogate στο JSON")
                                }
                                sb.append(ch)
                                sb.append(input[pos++])
                            }
                            ch.isLowSurrogate() -> {
                                throw IllegalArgumentException("ασύζευκτο low surrogate στο JSON")
                            }
                            else -> sb.append(ch)
                        }
                    }
                }
            }
            throw IllegalArgumentException("μη κλειστό string")
        }

        private fun readUnicodeEscapeCodeUnit(): Int {
            if (pos + 4 > input.length) {
                throw IllegalArgumentException("μη έγκυρο \\u escape")
            }
            val hex = input.substring(pos, pos + 4)
            val code = hex.toIntOrNull(16)
                ?: throw IllegalArgumentException("μη έγκυρο \\u$hex")
            pos += 4
            return code
        }

        private fun parseNumber(): Number {
            val start = pos
            if (peek() == '-') pos++
            if (pos >= input.length || !input[pos].isDigit()) {
                throw IllegalArgumentException("μη έγκυρος αριθμός")
            }
            if (input[pos] == '0') {
                pos++
            } else {
                while (pos < input.length && input[pos].isDigit()) pos++
            }
            var isFloating = false
            if (peek() == '.') {
                isFloating = true
                pos++
                if (pos >= input.length || !input[pos].isDigit()) {
                    throw IllegalArgumentException("μη έγκυρος δεκαδικός αριθμός")
                }
                while (pos < input.length && input[pos].isDigit()) pos++
            }
            if (peek() == 'e' || peek() == 'E') {
                isFloating = true
                pos++
                if (peek() == '+' || peek() == '-') pos++
                if (pos >= input.length || !input[pos].isDigit()) {
                    throw IllegalArgumentException("μη έγκυρος εκθέτης")
                }
                while (pos < input.length && input[pos].isDigit()) pos++
            }
            val token = input.substring(start, pos)
            return if (isFloating) {
                token.toDoubleOrNull() ?: throw IllegalArgumentException("μη έγκυρος αριθμός $token")
            } else {
                token.toLongOrNull() ?: token.toDoubleOrNull()
                    ?: throw IllegalArgumentException("μη έγκυρος αριθμός $token")
            }
        }

        private fun parseLiteral(literal: String, value: Any?): Any? {
            if (!input.startsWith(literal, pos)) {
                throw IllegalArgumentException("αναμενόταν $literal")
            }
            pos += literal.length
            return value
        }

        private fun skipWhitespace() {
            while (pos < input.length && input[pos].isJsonWhitespace()) {
                pos++
            }
        }

        private fun Char.isJsonWhitespace(): Boolean =
            this == ' ' || this == '\t' || this == '\n' || this == '\r'

        private fun peek(): Char? = if (pos < input.length) input[pos] else null

        private fun expect(expected: Char) {
            if (pos >= input.length || input[pos] != expected) {
                throw IllegalArgumentException("αναμενόταν '$expected'")
            }
            pos++
        }
    }
}
