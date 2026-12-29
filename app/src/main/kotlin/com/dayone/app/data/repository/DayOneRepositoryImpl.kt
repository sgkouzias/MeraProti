package com.dayone.app.data.repository

import com.dayone.app.data.local.dao.DayOneDao
import com.dayone.app.data.mapper.toActualHeightDisplay
import com.dayone.app.data.mapper.toActualWeightDisplay
import com.dayone.app.data.mapper.toDomain
import com.dayone.app.data.mapper.toEntity
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.HeightDisplay
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.domain.model.allowsSupplementMl
import com.dayone.app.domain.model.sanitizeForPersistence
import com.dayone.app.domain.repository.DayOneRepository
import com.dayone.app.domain.sheets.ImportStrategy
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.domain.validation.ValidationError
import com.dayone.app.domain.validation.ValidationResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.LocalDate

/**
 * Room-backed implementation of [DayOneRepository] mapping database entities to domain models.
 *
 * Enforces write-time invariants before delegating to [dao]: local `ZoneId` future-date/timestamp
 * guards, height range validation (`30–150 cm`), rejection of positive `ml` on exclusive
 * breastfeeding (`FeedingType.BREAST`) via [requireNoBreastFeedingMl], and persistence sanitization.
 * Triggers [onDataChanged] after committed mutations so backup dirty-tracking stays accurate.
 */
class DayOneRepositoryImpl(
    private val dao: DayOneDao,
    private val onDataChanged: suspend () -> Unit = {},
    private val clock: Clock = Clock.systemDefaultZone(),
) : DayOneRepository {

    private val validator = DayOneValidator(clock)

    private fun requireNotFutureBirthDate(birthDate: LocalDate?) {
        if (birthDate != null && validator.isFutureDate(birthDate)) {
            throw IllegalArgumentException("Birth date cannot be in the future: $birthDate")
        }
    }

    private fun requireNotFutureRecord(record: DayRecord) {
        val now = validator.currentLocalDateTime()
        if (record.date.isAfter(now.toLocalDate())) {
            throw IllegalArgumentException("Cannot save record for a future date: ${record.date}")
        }
        for (slot in record.feedingSlots) {
            if (validator.isFutureTimestamp(slot.dayDate, slot.timeMinutesOfDay, now)) {
                throw IllegalArgumentException("Cannot save feeding slot in the future: ${slot.dayDate} ${slot.timeMinutesOfDay}")
            }
        }
    }

    private fun requireValidHeight(record: DayRecord) {
        when (val result = validator.validateHeightMm(record.heightMm)) {
            ValidationResult.Valid -> Unit
            is ValidationResult.Invalid -> {
                val message = when (result.reason) {
                    ValidationError.HEIGHT_OUT_OF_RANGE ->
                        "Το ύψος πρέπει να είναι μεταξύ ${DayOneValidator.MIN_HEIGHT_CM} cm και ${DayOneValidator.MAX_HEIGHT_CM} cm (${record.heightMm} mm)."
                    else ->
                        "Μη έγκυρη τιμή ύψους: ${record.heightMm}."
                }
                throw IllegalArgumentException(message)
            }
        }
    }

    private fun requireNotFutureSlot(slot: FeedingSlot) {
        val now = validator.currentLocalDateTime()
        if (validator.isFutureTimestamp(slot.dayDate, slot.timeMinutesOfDay, now)) {
            throw IllegalArgumentException("Cannot save feeding slot in the future: ${slot.dayDate} ${slot.timeMinutesOfDay}")
        }
    }

    /** Rejects exclusive breastfeeding ([FeedingType.BREAST]) slots carrying a positive `ml` amount. */
    private fun requireNoBreastFeedingMl(slot: FeedingSlot) {
        if (!slot.feedingType.allowsSupplementMl && (slot.amountMl ?: 0) > 0) {
            throw IllegalArgumentException("Supplement ml is not allowed for breast feeding: ${slot.amountMl}")
        }
    }

    private fun requireNoBreastFeedingMl(record: DayRecord) {
        record.feedingSlots.forEach(::requireNoBreastFeedingMl)
    }

    override fun observeBabyProfile(): Flow<BabyProfile?> =
        dao.observeBabyProfile().map { it?.toDomain() }

    override suspend fun getBabyProfile(): BabyProfile? =
        dao.getBabyProfile()?.toDomain()

    override suspend fun saveBabyProfile(profile: BabyProfile) {
        requireNotFutureBirthDate(profile.birthDate)
        dao.upsertBabyProfile(profile.toEntity())
        onDataChanged()
    }

    override fun observeRecordsInRange(
        startDate: LocalDate,
        endDate: LocalDate,
    ): Flow<List<DayRecord>> =
        dao.observeRecordsInRange(startDate.toString(), endDate.toString())
            .map { list -> list.map { it.toDomain() } }

    override fun observeDayRecord(date: LocalDate): Flow<DayRecord?> =
        dao.observeDayWithSlots(date.toString())
            .map { it?.toDomain() }

    override fun observeLatestActualWeightBefore(date: LocalDate): Flow<WeightDisplay?> =
        dao.observeLatestActualWeightBefore(date.toString())
            .map { it?.toActualWeightDisplay() }

    override fun observeLatestActualHeightBefore(date: LocalDate): Flow<HeightDisplay?> =
        dao.observeLatestActualHeightBefore(date.toString())
            .map { it?.toActualHeightDisplay() }

    override fun observeLatestStoolDateBefore(date: LocalDate): Flow<LocalDate?> =
        dao.observeLatestStoolDateBefore(date.toString())
            .map { raw -> raw?.let { runCatching { LocalDate.parse(it) }.getOrNull() } }

    override suspend fun getAllDayRecords(): List<DayRecord> =
        dao.getAllRecordsWithSlots().map { it.toDomain() }

    override suspend fun getBackupDatabaseSnapshot(): Pair<List<DayRecord>, BabyProfile?> {
        val (records, profile) = dao.readBackupDatabaseSnapshot()
        return records.map { it.toDomain() } to profile?.toDomain()
    }

    override suspend fun importDayRecords(records: List<DayRecord>, strategy: ImportStrategy) {
        records.forEach { record ->
            requireNotFutureRecord(record)
            requireValidHeight(record)
            requireNoBreastFeedingMl(record)
        }
        val mapped = mapRecordsForImport(records, sanitize = true)
        when (strategy) {
            ImportStrategy.MERGE_UPSERT -> dao.importDayRecordsMerge(mapped)
            ImportStrategy.REPLACE_ALL -> dao.importDayRecordsReplaceAll(mapped)
        }
        onDataChanged()
    }

    override suspend fun restoreBackupSnapshot(
        records: List<DayRecord>,
        strategy: ImportStrategy,
        profile: BabyProfile?,
        clearProfile: Boolean,
    ) {
        records.forEach(::requireNoBreastFeedingMl)
        val mapped = mapRecordsForImport(records, sanitize = true)
        val profileEntity = profile?.toEntity()
        when (strategy) {
            ImportStrategy.MERGE_UPSERT -> dao.restoreBackupMerge(mapped, profileEntity)
            ImportStrategy.REPLACE_ALL -> dao.restoreBackupReplaceAll(mapped, profileEntity, clearProfile)
        }
    }

    override suspend fun restoreExactSnapshot(
        records: List<DayRecord>,
        profile: BabyProfile?,
    ) {
        val mapped = mapRecordsForImport(records, sanitize = false)
        dao.restoreExactSnapshot(mapped, profile?.toEntity())
    }

    private fun mapRecordsForImport(records: List<DayRecord>, sanitize: Boolean) = records.map { record ->
        val dayEntity = record.toEntity()
        val slotEntities = record.feedingSlots.mapIndexed { idx, slot ->
            val baseSlot = if (sanitize) slot.sanitizeForPersistence() else slot
            baseSlot.copy(id = 0L, dayDate = record.date, orderIndex = idx).toEntity()
        }
        dayEntity to slotEntities
    }

    override suspend fun getLatestActualWeightBefore(date: LocalDate): WeightDisplay? =
        dao.getLatestActualWeightBefore(date.toString())?.toActualWeightDisplay()

    override suspend fun getLatestActualHeightBefore(date: LocalDate): HeightDisplay? =
        dao.getLatestActualHeightBefore(date.toString())?.toActualHeightDisplay()

    override suspend fun getSlotCountForDay(date: LocalDate): Int =
        dao.getSlotCountForDay(date.toString())

    override suspend fun saveDayRecord(record: DayRecord) {
        requireNotFutureRecord(record)
        requireValidHeight(record)
        requireNoBreastFeedingMl(record)
        dao.upsertDayRecordAndSyncSupplement(record.toEntity())
        onDataChanged()
    }

    override suspend fun addFeedingSlot(slot: FeedingSlot): Long {
        requireNotFutureSlot(slot)
        requireNoBreastFeedingMl(slot)
        return dao.ensureDayAndInsertSlot(slot.sanitizeForPersistence().toEntity()).also {
            onDataChanged()
        }
    }

    override suspend fun updateFeedingSlot(slot: FeedingSlot) {
        requireNotFutureSlot(slot)
        requireNoBreastFeedingMl(slot)
        dao.updateSlotAndSyncTotal(slot.sanitizeForPersistence().toEntity())
        onDataChanged()
    }

    override suspend fun deleteFeedingSlot(slotId: Long) {
        dao.deleteSlotAndSyncTotal(slotId)
        onDataChanged()
    }

    override suspend fun clearAllData() {
        dao.clearAllData()
    }
}
