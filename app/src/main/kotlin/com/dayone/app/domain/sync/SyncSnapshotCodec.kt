package com.dayone.app.domain.sync

import com.dayone.app.domain.backup.BackupJsonCodec
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.allowsSupplementMl
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.domain.validation.ValidationResult
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.LocalDate
import java.util.UUID

/** Result of decoding and validating a `meraproti-sync.json` payload. */
sealed interface SyncSnapshotDecodeResult {
    data class Success(
        val snapshot: SyncSnapshot,
        val sanitizedBreastMlCount: Int = 0,
    ) : SyncSnapshotDecodeResult

    data class Error(val message: String) : SyncSnapshotDecodeResult
}

/**
 * Hardened pure-Kotlin RFC 8259 JSON encoder and recursive-descent parser for [SyncSnapshot]
 * (`meraproti-sync.json`).
 *
 * ## Security & Validation Guarantees
 * - **Strict UTF-8:** Decodes bytes using `CodingErrorAction.REPORT` so truncated or invalid byte
 *   sequences fail explicitly instead of silently corrupting text.
 * - **Bounds:** Rejects files larger than [MAX_SYNC_JSON_BYTES], JSON nesting deeper than
 *   [MAX_JSON_DEPTH], more than [MAX_SYNC_FEEDINGS_TOTAL] feedings, or more than
 *   [MAX_SYNC_DAYS_TOTAL] daily entries per category.
 * - **Strict Allowlists:** Rejects duplicate keys, unknown keys (including `photoPath` /
 *   `photoBytes` — photos are excluded from sync in `v1.2.0`), raw control characters (`< 0x20`),
 *   unpaired UTF-16 surrogates, and trailing garbage.
 * - **Domain Sanitization:** Enforces schema version, UUID syntax, non-future dates/timestamps,
 *   weight/height/diaper bounds via [DayOneValidator], per-day feeding slot/ml caps, and strips any
 *   positive `amountMl` from exclusive breastfeeding (`FeedingType.BREAST`) records while counting
 *   sanitized occurrences.
 */
object SyncSnapshotCodec {

    const val MAX_JSON_DEPTH: Int = 32

    private val ALLOWED_ROOT_KEYS = setOf(
        "schemaVersion",
        "updatedAtEpochMs",
        "lastWriterDeviceId",
        "infant",
        "feedings",
        "diapers",
        "weights",
        "heights",
    )
    private val ALLOWED_META_KEYS = setOf("uuid", "revision", "deviceId", "deletedAtEpochMs")
    private val ALLOWED_INFANT_KEYS = ALLOWED_META_KEYS + setOf(
        "name",
        "gender",
        "birthDate",
        "isOnboardingCompleted",
        "recordAlertsEnabled",
    )
    private val ALLOWED_FEEDING_KEYS = ALLOWED_META_KEYS + setOf(
        "dayDate",
        "timeMinutesOfDay",
        "feedingType",
        "amountMl",
        "note",
        "orderIndex",
    )
    private val ALLOWED_DIAPER_KEYS = ALLOWED_META_KEYS + setOf("date", "urineCount", "stoolCount")
    private val ALLOWED_WEIGHT_KEYS = ALLOWED_META_KEYS + setOf("date", "weightGrams")
    private val ALLOWED_HEIGHT_KEYS = ALLOWED_META_KEYS + setOf("date", "heightMm")

    /** Computes lowercase hex SHA-256 hash of [bytes] for optimistic concurrency comparisons. */
    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val hex = CharArray(digest.size * 2)
        val alphabet = "0123456789abcdef"
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            hex[i * 2] = alphabet[v ushr 4]
            hex[i * 2 + 1] = alphabet[v and 0x0F]
        }
        return String(hex)
    }

    /** Encodes [snapshot] into canonical UTF-8 JSON bytes enforcing [MAX_SYNC_JSON_BYTES]. */
    fun encodeToBytes(snapshot: SyncSnapshot): ByteArray {
        val bytes = encode(snapshot).toByteArray(StandardCharsets.UTF_8)
        require(bytes.size <= MAX_SYNC_JSON_BYTES) {
            "Το αρχείο συγχρονισμού υπερβαίνει το όριο μεγέθους (${MAX_SYNC_JSON_BYTES / (1024 * 1024)} MB)."
        }
        return bytes
    }

    /** Encodes [snapshot] into a canonical RFC 8259 JSON string without photo data. */
    fun encode(snapshot: SyncSnapshot): String {
        val sb = StringBuilder(1024)
        sb.append('{')
        sb.append("\"schemaVersion\":").append(snapshot.schemaVersion).append(',')
        sb.append("\"updatedAtEpochMs\":").append(snapshot.updatedAtEpochMs).append(',')
        sb.append("\"lastWriterDeviceId\":").append(quoteString(snapshot.lastWriterDeviceId)).append(',')
        sb.append("\"infant\":")
        if (snapshot.infant == null) {
            sb.append("null")
        } else {
            appendInfant(sb, snapshot.infant)
        }
        sb.append(",\"feedings\":[")
        snapshot.feedings.forEachIndexed { idx, item ->
            if (idx > 0) sb.append(',')
            appendFeeding(sb, item)
        }
        sb.append("],\"diapers\":[")
        snapshot.diapers.forEachIndexed { idx, item ->
            if (idx > 0) sb.append(',')
            appendDiaper(sb, item)
        }
        sb.append("],\"weights\":[")
        snapshot.weights.forEachIndexed { idx, item ->
            if (idx > 0) sb.append(',')
            appendWeight(sb, item)
        }
        sb.append("],\"heights\":[")
        snapshot.heights.forEachIndexed { idx, item ->
            if (idx > 0) sb.append(',')
            appendHeight(sb, item)
        }
        sb.append("]}")
        return sb.toString()
    }

    /** Decodes and strictly validates raw UTF-8 [bytes] into a [SyncSnapshot]. */
    fun decodeBytes(
        bytes: ByteArray,
        validator: DayOneValidator = DayOneValidator(),
    ): SyncSnapshotDecodeResult {
        if (bytes.isEmpty()) {
            return SyncSnapshotDecodeResult.Error("Το αρχείο συγχρονισμού είναι κενό.")
        }
        if (bytes.size > MAX_SYNC_JSON_BYTES) {
            return SyncSnapshotDecodeResult.Error(
                "Το αρχείο συγχρονισμού υπερβαίνει το επιτρεπτό όριο μεγέθους.",
            )
        }
        val text = try {
            StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            return SyncSnapshotDecodeResult.Error(
                "Το αρχείο συγχρονισμού δεν περιέχει έγκυρη κωδικοποίηση UTF-8.",
            )
        }
        return decode(text, validator)
    }

    /** Decodes and strictly validates a JSON string into a [SyncSnapshot]. */
    fun decode(
        json: String,
        validator: DayOneValidator = DayOneValidator(),
    ): SyncSnapshotDecodeResult {
        if (json.isBlank()) {
            return SyncSnapshotDecodeResult.Error("Το αρχείο συγχρονισμού είναι κενό.")
        }
        if (json.toByteArray(StandardCharsets.UTF_8).size > MAX_SYNC_JSON_BYTES) {
            return SyncSnapshotDecodeResult.Error(
                "Το αρχείο συγχρονισμού υπερβαίνει το επιτρεπτό όριο μεγέθους.",
            )
        }

        val root = try {
            MiniJsonParser(json).parseRootObject()
        } catch (e: IllegalArgumentException) {
            return SyncSnapshotDecodeResult.Error(
                "Κατεστραμμένο ή μη έγκυρο αρχείο συγχρονισμού (${e.message ?: "σφάλμα σύνταξης"}).",
            )
        }

        root.keys.firstOrNull { it !in ALLOWED_ROOT_KEYS }?.let { unknown ->
            return SyncSnapshotDecodeResult.Error("Μη επιτρεπτό άγνωστο πεδίο '$unknown'.")
        }

        val schemaVersionRaw = root["schemaVersion"]
        if (schemaVersionRaw !is Long) {
            return SyncSnapshotDecodeResult.Error("Λείπει έγκυρος ακέραιος schemaVersion.")
        }
        if (schemaVersionRaw != SYNC_SCHEMA_VERSION.toLong()) {
            return SyncSnapshotDecodeResult.Error(
                "Μη υποστηριζόμενη έκδοση συγχρονισμού ($schemaVersionRaw). Υποστηρίζεται η $SYNC_SCHEMA_VERSION.",
            )
        }

        val updatedAtRaw = root["updatedAtEpochMs"]
        val updatedAtEpochMs = when (updatedAtRaw) {
            null -> 0L
            is Long -> if (updatedAtRaw >= 0L) updatedAtRaw else {
                return SyncSnapshotDecodeResult.Error("Μη έγκυρο updatedAtEpochMs.")
            }
            else -> return SyncSnapshotDecodeResult.Error("Μη έγκυρο updatedAtEpochMs.")
        }

        val lastWriterDeviceId = when (val raw = root["lastWriterDeviceId"]) {
            null -> ""
            is String -> if (raw.length <= 128 && raw.none { it.isISOControl() }) raw else {
                return SyncSnapshotDecodeResult.Error("Μη έγκυρο lastWriterDeviceId.")
            }
            else -> return SyncSnapshotDecodeResult.Error("Μη έγκυρο lastWriterDeviceId.")
        }

        val now = validator.currentLocalDateTime()
        val today = now.toLocalDate()

        val infant = when (val rawInfant = root["infant"]) {
            null -> null
            is Map<*, *> -> decodeInfant(rawInfant, validator, today).getOrElse {
                return SyncSnapshotDecodeResult.Error(it.message ?: "Μη έγκυρο προφίλ.")
            }
            else -> return SyncSnapshotDecodeResult.Error("Μη έγκυρο πεδίο infant.")
        }

        var sanitizedBreastMlCount = 0
        val feedingsList = root["feedings"]?.let { raw ->
            raw as? List<*> ?: return SyncSnapshotDecodeResult.Error("Μη έγκυρη λίστα feedings.")
        }.orEmpty()
        if (feedingsList.size > MAX_SYNC_FEEDINGS_TOTAL) {
            return SyncSnapshotDecodeResult.Error("Υπέρβαση μέγιστου πλήθους θηλασμών.")
        }
        val seenFeedingUuids = HashSet<String>(feedingsList.size)
        val feedings = ArrayList<SyncFeedingRecord>(feedingsList.size)
        for (item in feedingsList) {
            val map = item as? Map<*, *> ?: return SyncSnapshotDecodeResult.Error("Μη έγκυρη εγγραφή θηλασμού.")
            val decoded = decodeFeeding(map, validator, now).getOrElse {
                return SyncSnapshotDecodeResult.Error(it.message ?: "Μη έγκυρη εγγραφή θηλασμού.")
            }
            if (!seenFeedingUuids.add(decoded.first.meta.uuid)) {
                return SyncSnapshotDecodeResult.Error("Διπλότυπο UUID θηλασμού: ${decoded.first.meta.uuid}.")
            }
            feedings.add(decoded.first)
            if (decoded.second) sanitizedBreastMlCount++
        }

        // Enforce per-day active slot and total supplement ml caps.
        val activeFeedingsByDay = feedings.filter { !it.meta.isDeleted }.groupBy { it.dayDate }
        for ((date, daySlots) in activeFeedingsByDay) {
            if (daySlots.size > DayOneValidator.MAX_SLOTS_PER_DAY) {
                return SyncSnapshotDecodeResult.Error("Υπέρβαση ορίου διαστημάτων ταΐσματος την ημέρα $date.")
            }
            val dailyMl = daySlots.sumOf { if (it.feedingType.allowsSupplementMl) (it.amountMl ?: 0) else 0 }
            if (validator.validateDailySupplementTotal(dailyMl) is ValidationResult.Invalid) {
                return SyncSnapshotDecodeResult.Error("Υπέρβαση ημερήσιου ορίου συμπληρώματος την ημέρα $date.")
            }
        }

        val diapersList = root["diapers"]?.let { raw ->
            raw as? List<*> ?: return SyncSnapshotDecodeResult.Error("Μη έγκυρη λίστα diapers.")
        }.orEmpty()
        if (diapersList.size > MAX_SYNC_DAYS_TOTAL) {
            return SyncSnapshotDecodeResult.Error("Υπέρβαση μέγιστου πλήθους ημερών πανών.")
        }
        val seenDiaperUuids = HashSet<String>(diapersList.size)
        val diapers = ArrayList<SyncDiaperRecord>(diapersList.size)
        for (item in diapersList) {
            val map = item as? Map<*, *> ?: return SyncSnapshotDecodeResult.Error("Μη έγκυρη εγγραφή πανών.")
            val decoded = decodeDiaper(map, today).getOrElse {
                return SyncSnapshotDecodeResult.Error(it.message ?: "Μη έγκυρη εγγραφή πανών.")
            }
            if (!seenDiaperUuids.add(decoded.meta.uuid)) {
                return SyncSnapshotDecodeResult.Error("Διπλότυπο UUID πανών: ${decoded.meta.uuid}.")
            }
            diapers.add(decoded)
        }

        val weightsList = root["weights"]?.let { raw ->
            raw as? List<*> ?: return SyncSnapshotDecodeResult.Error("Μη έγκυρη λίστα weights.")
        }.orEmpty()
        if (weightsList.size > MAX_SYNC_DAYS_TOTAL) {
            return SyncSnapshotDecodeResult.Error("Υπέρβαση μέγιστου πλήθους ζυγίσεων.")
        }
        val seenWeightUuids = HashSet<String>(weightsList.size)
        val weights = ArrayList<SyncWeightRecord>(weightsList.size)
        for (item in weightsList) {
            val map = item as? Map<*, *> ?: return SyncSnapshotDecodeResult.Error("Μη έγκυρη εγγραφή βάρους.")
            val decoded = decodeWeight(map, today).getOrElse {
                return SyncSnapshotDecodeResult.Error(it.message ?: "Μη έγκυρη εγγραφή βάρους.")
            }
            if (!seenWeightUuids.add(decoded.meta.uuid)) {
                return SyncSnapshotDecodeResult.Error("Διπλότυπο UUID βάρους: ${decoded.meta.uuid}.")
            }
            weights.add(decoded)
        }

        val heightsList = root["heights"]?.let { raw ->
            raw as? List<*> ?: return SyncSnapshotDecodeResult.Error("Μη έγκυρη λίστα heights.")
        }.orEmpty()
        if (heightsList.size > MAX_SYNC_DAYS_TOTAL) {
            return SyncSnapshotDecodeResult.Error("Υπέρβαση μέγιστου πλήθους μετρήσεων ύψους.")
        }
        val seenHeightUuids = HashSet<String>(heightsList.size)
        val heights = ArrayList<SyncHeightRecord>(heightsList.size)
        for (item in heightsList) {
            val map = item as? Map<*, *> ?: return SyncSnapshotDecodeResult.Error("Μη έγκυρη εγγραφή ύψους.")
            val decoded = decodeHeight(map, validator, today).getOrElse {
                return SyncSnapshotDecodeResult.Error(it.message ?: "Μη έγκυρη εγγραφή ύψους.")
            }
            if (!seenHeightUuids.add(decoded.meta.uuid)) {
                return SyncSnapshotDecodeResult.Error("Διπλότυπο UUID ύψους: ${decoded.meta.uuid}.")
            }
            heights.add(decoded)
        }

        return SyncSnapshotDecodeResult.Success(
            snapshot = SyncSnapshot(
                schemaVersion = SYNC_SCHEMA_VERSION,
                updatedAtEpochMs = updatedAtEpochMs,
                lastWriterDeviceId = lastWriterDeviceId,
                infant = infant,
                feedings = feedings,
                diapers = diapers,
                weights = weights,
                heights = heights,
            ),
            sanitizedBreastMlCount = sanitizedBreastMlCount,
        )
    }

    private fun decodeMeta(map: Map<*, *>, label: String): Result<SyncRecordMeta> = runCatching {
        val rawUuid = map["uuid"] as? String
            ?: throw IllegalArgumentException("Λείπει uuid στο $label.")
        require(isValidUuid(rawUuid)) { "Μη έγκυρο uuid στο $label." }

        val revision = map["revision"] as? Long
            ?: throw IllegalArgumentException("Λείπει revision στο $label.")
        require(revision >= 1L) { "Μη έγκυρο revision ($revision) στο $label." }

        val deviceId = map["deviceId"] as? String
            ?: throw IllegalArgumentException("Λείπει deviceId στο $label.")
        require(deviceId.isNotBlank() && deviceId.length <= 128 && deviceId.none { it.isISOControl() }) {
            "Μη έγκυρο deviceId στο $label."
        }

        val deletedAt = when (val rawDeleted = map["deletedAtEpochMs"]) {
            null -> null
            is Long -> {
                require(rawDeleted >= 0L) { "Μη έγκυρο deletedAtEpochMs στο $label." }
                rawDeleted
            }
            else -> throw IllegalArgumentException("Μη έγκυρο deletedAtEpochMs στο $label.")
        }

        SyncRecordMeta(
            uuid = rawUuid,
            revision = revision,
            deviceId = deviceId,
            deletedAtEpochMs = deletedAt,
        )
    }

    private fun decodeInfant(
        map: Map<*, *>,
        validator: DayOneValidator,
        today: LocalDate,
    ): Result<SyncInfantRecord> = runCatching {
        map.keys.firstOrNull { it !in ALLOWED_INFANT_KEYS }?.let { unknown ->
            throw IllegalArgumentException("Μη επιτρεπτό πεδίο 'infant.$unknown'.")
        }
        val meta = decodeMeta(map, "infant").getOrThrow()
        val name = when (val rawName = map["name"]) {
            null -> ""
            is String -> rawName
            else -> throw IllegalArgumentException("Μη έγκυρο infant.name.")
        }
        require(validator.validateBabyName(name) is ValidationResult.Valid) {
            "Μη έγκυρο όνομα προφίλ στο αρχείο συγχρονισμού."
        }
        val gender = when (val rawGender = map["gender"]) {
            null -> null
            is String -> runCatching { BabyGender.valueOf(rawGender) }.getOrNull()
                ?: throw IllegalArgumentException("Μη έγκυρο infant.gender.")
            else -> throw IllegalArgumentException("Μη έγκυρο infant.gender.")
        }
        val birthDate = when (val rawDate = map["birthDate"]) {
            null -> null
            is String -> if (rawDate.isBlank()) null else {
                val parsed = runCatching { LocalDate.parse(rawDate) }.getOrNull()
                    ?: throw IllegalArgumentException("Μη έγκυρο infant.birthDate.")
                require(BackupJsonCodec.isSupportedBirthYear(parsed.year, today.year)) {
                    "Η ημερομηνία γέννησης είναι εκτός επιτρεπτού εύρους."
                }
                require(!parsed.isAfter(today)) {
                    "Η ημερομηνία γέννησης δεν μπορεί να είναι μελλοντική."
                }
                parsed
            }
            else -> throw IllegalArgumentException("Μη έγκυρο infant.birthDate.")
        }
        val isOnboardingCompleted = parseOptionalBoolean(map, "isOnboardingCompleted", true)
            ?: throw IllegalArgumentException("Μη έγκυρο infant.isOnboardingCompleted.")
        val recordAlertsEnabled = parseOptionalBoolean(map, "recordAlertsEnabled", true)
            ?: throw IllegalArgumentException("Μη έγκυρο infant.recordAlertsEnabled.")

        SyncInfantRecord(
            meta = meta,
            name = name,
            gender = gender,
            birthDate = birthDate,
            isOnboardingCompleted = isOnboardingCompleted,
            recordAlertsEnabled = recordAlertsEnabled,
        )
    }

    private fun decodeFeeding(
        map: Map<*, *>,
        validator: DayOneValidator,
        now: java.time.LocalDateTime,
    ): Result<Pair<SyncFeedingRecord, Boolean>> = runCatching {
        map.keys.firstOrNull { it !in ALLOWED_FEEDING_KEYS }?.let { unknown ->
            throw IllegalArgumentException("Μη επιτρεπτό πεδίο 'feeding.$unknown'.")
        }
        val meta = decodeMeta(map, "feeding").getOrThrow()
        val dayDate = parseRequiredDate(map, "dayDate", "feeding")
        val timeMinutes = (map["timeMinutesOfDay"] as? Long)?.toInt()
            ?: throw IllegalArgumentException("Μη έγκυρο feeding.timeMinutesOfDay.")
        require(timeMinutes in DayOneValidator.MIN_TIME_MINUTES..DayOneValidator.MAX_TIME_MINUTES) {
            "Μη έγκυρη ώρα θηλασμού ($timeMinutes)."
        }
        if (!meta.isDeleted) {
            require(!validator.isFutureTimestamp(dayDate, timeMinutes, now)) {
                "Δεν επιτρέπεται μελλοντικός θηλασμός ($dayDate)."
            }
        }
        val typeRaw = map["feedingType"] as? String
            ?: throw IllegalArgumentException("Λείπει feeding.feedingType.")
        val feedingType = runCatching { FeedingType.valueOf(typeRaw) }.getOrNull()
            ?: throw IllegalArgumentException("Μη έγκυρος τύπος θηλασμού '$typeRaw'.")

        val rawAmount = when (val raw = map["amountMl"]) {
            null -> null
            is Long -> {
                require(raw in Int.MIN_VALUE..Int.MAX_VALUE) { "Μη έγκυρο feeding.amountMl." }
                raw.toInt()
            }
            else -> throw IllegalArgumentException("Μη έγκυρο feeding.amountMl.")
        }
        if (rawAmount != null) {
            require(rawAmount >= DayOneValidator.MIN_SLOT_AMOUNT_ML) {
                "Αρνητική ποσότητα ml στο feeding."
            }
        }
        val sanitizedBreastMl = !feedingType.allowsSupplementMl && (rawAmount ?: 0) > 0
        val effectiveAmount = if (!feedingType.allowsSupplementMl) {
            null
        } else {
            if (rawAmount != null) {
                require(rawAmount <= DayOneValidator.MAX_SLOT_AMOUNT_ML) {
                    "Υπέρβαση μέγιστης ποσότητας ml ανά τάισμα ($rawAmount)."
                }
            }
            rawAmount
        }

        val note = when (val rawNote = map["note"]) {
            null -> ""
            is String -> rawNote.trim()
            else -> throw IllegalArgumentException("Μη έγκυρο feeding.note.")
        }
        require(note.length <= DayOneValidator.MAX_SLOT_NOTE_LENGTH) {
            "Η σημείωση θηλασμού υπερβαίνει το όριο των ${DayOneValidator.MAX_SLOT_NOTE_LENGTH} χαρακτήρων."
        }
        require(note.none { it.isISOControl() && it != '\n' && it != '\r' && it != '\t' }) {
            "Μη έγκυροι χαρακτήρες ελέγχου στη σημείωση θηλασμού."
        }

        val orderIndex = when (val rawOrder = map["orderIndex"]) {
            null -> 0
            is Long -> {
                require(rawOrder in 0..Int.MAX_VALUE.toLong()) { "Μη έγκυρο feeding.orderIndex." }
                rawOrder.toInt()
            }
            else -> throw IllegalArgumentException("Μη έγκυρο feeding.orderIndex.")
        }

        SyncFeedingRecord(
            meta = meta,
            dayDate = dayDate,
            timeMinutesOfDay = timeMinutes,
            feedingType = feedingType,
            amountMl = effectiveAmount,
            note = note,
            orderIndex = orderIndex,
        ) to sanitizedBreastMl
    }

    private fun decodeDiaper(
        map: Map<*, *>,
        today: LocalDate,
    ): Result<SyncDiaperRecord> = runCatching {
        map.keys.firstOrNull { it !in ALLOWED_DIAPER_KEYS }?.let { unknown ->
            throw IllegalArgumentException("Μη επιτρεπτό πεδίο 'diaper.$unknown'.")
        }
        val meta = decodeMeta(map, "diaper").getOrThrow()
        val date = parseRequiredDate(map, "date", "diaper")
        if (!meta.isDeleted) {
            require(!date.isAfter(today)) { "Δεν επιτρέπεται μελλοντική ημερομηνία πανών ($date)." }
        }
        val urine = (map["urineCount"] as? Long)?.toInt()
            ?: throw IllegalArgumentException("Μη έγκυρο diaper.urineCount.")
        val stool = (map["stoolCount"] as? Long)?.toInt()
            ?: throw IllegalArgumentException("Μη έγκυρο diaper.stoolCount.")
        require(urine in DayOneValidator.MIN_DIAPER_COUNT..DayOneValidator.MAX_DIAPER_COUNT) {
            "Μη έγκυρος αριθμός ουρήσεων ($urine)."
        }
        require(stool in DayOneValidator.MIN_DIAPER_COUNT..DayOneValidator.MAX_DIAPER_COUNT) {
            "Μη έγκυρος αριθμός κενώσεων ($stool)."
        }
        SyncDiaperRecord(meta = meta, date = date, urineCount = urine, stoolCount = stool)
    }

    private fun decodeWeight(
        map: Map<*, *>,
        today: LocalDate,
    ): Result<SyncWeightRecord> = runCatching {
        map.keys.firstOrNull { it !in ALLOWED_WEIGHT_KEYS }?.let { unknown ->
            throw IllegalArgumentException("Μη επιτρεπτό πεδίο 'weight.$unknown'.")
        }
        val meta = decodeMeta(map, "weight").getOrThrow()
        val date = parseRequiredDate(map, "date", "weight")
        if (!meta.isDeleted) {
            require(!date.isAfter(today)) { "Δεν επιτρέπεται μελλοντική ημερομηνία βάρους ($date)." }
        }
        val weightGrams = when (val raw = map["weightGrams"]) {
            null -> null
            is Number -> raw.toFloat()
            else -> throw IllegalArgumentException("Μη έγκυρο weight.weightGrams.")
        }
        if (!meta.isDeleted && weightGrams != null) {
            require(
                weightGrams.isFinite() &&
                    weightGrams in DayOneValidator.MIN_WEIGHT_GRAMS..DayOneValidator.MAX_WEIGHT_GRAMS,
            ) { "Μη έγκυρη τιμή βάρους ($weightGrams g)." }
        }
        SyncWeightRecord(meta = meta, date = date, weightGrams = if (meta.isDeleted) null else weightGrams)
    }

    private fun decodeHeight(
        map: Map<*, *>,
        validator: DayOneValidator,
        today: LocalDate,
    ): Result<SyncHeightRecord> = runCatching {
        map.keys.firstOrNull { it !in ALLOWED_HEIGHT_KEYS }?.let { unknown ->
            throw IllegalArgumentException("Μη επιτρεπτό πεδίο 'height.$unknown'.")
        }
        val meta = decodeMeta(map, "height").getOrThrow()
        val date = parseRequiredDate(map, "date", "height")
        if (!meta.isDeleted) {
            require(!date.isAfter(today)) { "Δεν επιτρέπεται μελλοντική ημερομηνία ύψους ($date)." }
        }
        val heightMm = when (val raw = map["heightMm"]) {
            null -> null
            is Long -> {
                require(raw in Int.MIN_VALUE..Int.MAX_VALUE) { "Μη έγκυρο height.heightMm." }
                raw.toInt()
            }
            else -> throw IllegalArgumentException("Μη έγκυρο height.heightMm.")
        }
        if (!meta.isDeleted && heightMm != null) {
            require(validator.validateHeightMm(heightMm) is ValidationResult.Valid) {
                "Μη έγκυρη τιμή ύψους ($heightMm mm)."
            }
        }
        SyncHeightRecord(meta = meta, date = date, heightMm = if (meta.isDeleted) null else heightMm)
    }

    private fun parseRequiredDate(map: Map<*, *>, key: String, label: String): LocalDate {
        val raw = map[key] as? String
            ?: throw IllegalArgumentException("Λείπει $label.$key.")
        return runCatching { LocalDate.parse(raw) }.getOrNull()
            ?: throw IllegalArgumentException("Μη έγκυρη ημερομηνία $label.$key ($raw).")
    }

    private fun parseOptionalBoolean(map: Map<*, *>, key: String, defaultValue: Boolean): Boolean? {
        if (!map.containsKey(key) || map[key] == null) return defaultValue
        return map[key] as? Boolean
    }

    private fun isValidUuid(value: String): Boolean =
        value.length == 36 && runCatching { UUID.fromString(value) }.isSuccess

    private fun appendMeta(sb: StringBuilder, meta: SyncRecordMeta) {
        sb.append("\"uuid\":").append(quoteString(meta.uuid)).append(',')
        sb.append("\"revision\":").append(meta.revision).append(',')
        sb.append("\"deviceId\":").append(quoteString(meta.deviceId)).append(',')
        sb.append("\"deletedAtEpochMs\":")
        if (meta.deletedAtEpochMs == null) sb.append("null") else sb.append(meta.deletedAtEpochMs)
    }

    private fun appendInfant(sb: StringBuilder, infant: SyncInfantRecord) {
        sb.append('{')
        appendMeta(sb, infant.meta)
        sb.append(",\"name\":").append(quoteString(infant.name))
        sb.append(",\"gender\":").append(infant.gender?.let { quoteString(it.name) } ?: "null")
        sb.append(",\"birthDate\":").append(infant.birthDate?.let { quoteString(it.toString()) } ?: "null")
        sb.append(",\"isOnboardingCompleted\":").append(infant.isOnboardingCompleted)
        sb.append(",\"recordAlertsEnabled\":").append(infant.recordAlertsEnabled)
        sb.append('}')
    }

    private fun appendFeeding(sb: StringBuilder, slot: SyncFeedingRecord) {
        val sanitizedAmount = if (slot.feedingType.allowsSupplementMl) slot.amountMl else null
        sb.append('{')
        appendMeta(sb, slot.meta)
        sb.append(",\"dayDate\":").append(quoteString(slot.dayDate.toString()))
        sb.append(",\"timeMinutesOfDay\":").append(slot.timeMinutesOfDay)
        sb.append(",\"feedingType\":").append(quoteString(slot.feedingType.name))
        sb.append(",\"amountMl\":").append(sanitizedAmount ?: "null")
        sb.append(",\"note\":").append(quoteString(slot.note.trim()))
        sb.append(",\"orderIndex\":").append(slot.orderIndex)
        sb.append('}')
    }

    private fun appendDiaper(sb: StringBuilder, diaper: SyncDiaperRecord) {
        sb.append('{')
        appendMeta(sb, diaper.meta)
        sb.append(",\"date\":").append(quoteString(diaper.date.toString()))
        sb.append(",\"urineCount\":").append(diaper.urineCount)
        sb.append(",\"stoolCount\":").append(diaper.stoolCount)
        sb.append('}')
    }

    private fun appendWeight(sb: StringBuilder, weight: SyncWeightRecord) {
        sb.append('{')
        appendMeta(sb, weight.meta)
        sb.append(",\"date\":").append(quoteString(weight.date.toString()))
        sb.append(",\"weightGrams\":")
        val grams = weight.weightGrams
        if (grams == null || !grams.isFinite() || weight.meta.isDeleted) {
            sb.append("null")
        } else {
            sb.append(grams)
        }
        sb.append('}')
    }

    private fun appendHeight(sb: StringBuilder, height: SyncHeightRecord) {
        sb.append('{')
        appendMeta(sb, height.meta)
        sb.append(",\"date\":").append(quoteString(height.date.toString()))
        sb.append(",\"heightMm\":").append(if (height.meta.isDeleted) "null" else (height.heightMm ?: "null"))
        sb.append('}')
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
                                val firstChar = readUnicodeEscapeCodeUnit().toChar()
                                when {
                                    firstChar.isHighSurrogate() -> {
                                        if (pos + 2 > input.length || input[pos] != '\\' || input[pos + 1] != 'u') {
                                            throw IllegalArgumentException("ασύζευκτο high surrogate escape")
                                        }
                                        pos += 2
                                        val secondChar = readUnicodeEscapeCodeUnit().toChar()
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
                            throw IllegalArgumentException("μη επιτρεπτός χαρακτήρας ελέγχου")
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
            val code = hex.toIntOrNull(16) ?: throw IllegalArgumentException("μη έγκυρο \\u$hex")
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
            while (pos < input.length && input[pos].let { it == ' ' || it == '\t' || it == '\n' || it == '\r' }) {
                pos++
            }
        }

        private fun peek(): Char? = if (pos < input.length) input[pos] else null

        private fun expect(expected: Char) {
            if (pos >= input.length || input[pos] != expected) {
                throw IllegalArgumentException("αναμενόταν '$expected'")
            }
            pos++
        }
    }
}
