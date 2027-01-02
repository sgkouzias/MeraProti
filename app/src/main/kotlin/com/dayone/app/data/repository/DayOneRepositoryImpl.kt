package com.dayone.app.data.repository

import com.dayone.app.data.local.dao.DayOneDao
import com.dayone.app.data.local.entity.BabyProfileEntity
import com.dayone.app.data.local.entity.DayRecordEntity
import com.dayone.app.data.local.entity.FeedingSlotEntity
import com.dayone.app.data.mapper.toActualHeightDisplay
import com.dayone.app.data.mapper.toActualWeightDisplay
import com.dayone.app.data.mapper.toDomain
import com.dayone.app.data.mapper.toEntity
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.HeightDisplay
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.domain.model.allowsSupplementMl
import com.dayone.app.domain.model.sanitizeForPersistence
import com.dayone.app.domain.repository.DayOneRepository
import com.dayone.app.domain.spreadsheet.ImportStrategy
import com.dayone.app.domain.sync.SYNC_SCHEMA_VERSION
import com.dayone.app.domain.sync.SyncDiaperRecord
import com.dayone.app.domain.sync.SyncFeedingRecord
import com.dayone.app.domain.sync.SyncHeightRecord
import com.dayone.app.domain.sync.SyncInfantRecord
import com.dayone.app.domain.sync.SyncRecordMeta
import com.dayone.app.domain.sync.SyncSnapshot
import com.dayone.app.domain.sync.SyncUuidGenerator
import com.dayone.app.domain.sync.SyncWeightRecord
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
 * breastfeeding (`FeedingType.BREAST`) via [requireNoBreastFeedingMl], exact-minute (`HH:mm`)
 * active feeding-slot uniqueness in [addFeedingSlot] / [updateFeedingSlot] (via [dao] transactions
 * with edit self-exclusion and soft-delete tombstone exclusion), and persistence sanitization.
 * Stamps sync metadata (`UUID`, `revision`, `deviceId`, tombstone `deletedAtEpochMs`) on local
 * mutations and triggers [onDataChanged] (for backup dirty-tracking) and [onLocalDataMutatedForSync]
 * (for debounced opt-in Drive sync). Remote sync merges applied via [applyMergedSyncSnapshot] do
 * not trigger [onLocalDataMutatedForSync], preventing sync loops.
 */
class DayOneRepositoryImpl(
    private val dao: DayOneDao,
    private val onDataChanged: suspend () -> Unit = {},
    private val clock: Clock = Clock.systemDefaultZone(),
    private val deviceIdProvider: suspend () -> String = { DEFAULT_LOCAL_DEVICE_ID },
    private val onLocalDataMutatedForSync: suspend () -> Unit = {},
) : DayOneRepository {

    private val validator = DayOneValidator(clock)

    private suspend fun notifyLocalMutation() {
        onDataChanged()
        onLocalDataMutatedForSync()
    }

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
        val deviceId = deviceIdProvider()
        val existing = dao.getBabyProfileRaw()
        val syncUuid = existing?.syncUuid?.takeIf { it.isNotBlank() } ?: SyncUuidGenerator.randomUuid()
        val nextRevision = (existing?.syncRevision ?: 0L) + 1L
        dao.upsertBabyProfile(
            profile.toEntity().copy(
                syncUuid = syncUuid,
                syncRevision = nextRevision,
                syncDeviceId = deviceId,
                deletedAtEpochMs = null,
            ),
        )
        notifyLocalMutation()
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

    override fun observeLatestFeedingSlot(): Flow<FeedingSlot?> =
        dao.observeLatestFeedingSlot().map { it?.toDomain() }

    override suspend fun getAllDayRecords(): List<DayRecord> =
        dao.getAllRecordsWithSlots().map { it.toDomain() }

    override suspend fun getBackupDatabaseSnapshot(): Pair<List<DayRecord>, BabyProfile?> {
        val (records, profile) = dao.readBackupDatabaseSnapshot()
        return records.map { it.toDomain() } to profile?.toDomain()
    }

    override suspend fun getSyncDatabaseSnapshot(localDeviceId: String): SyncSnapshot {
        val (profileEntity, dayRows, slotRows) = dao.readSyncDatabaseSnapshot()

        val infant = profileEntity?.takeIf { it.syncRevision > 0L || it.isOnboardingCompleted || it.birthDate != null || it.name.isNotBlank() }?.let { row ->
            val uuid = row.syncUuid.takeIf { it.isNotBlank() } ?: SyncUuidGenerator.randomUuid()
            val rev = row.syncRevision.coerceAtLeast(1L)
            val dev = row.syncDeviceId.takeIf { it.isNotBlank() } ?: localDeviceId
            SyncInfantRecord(
                meta = SyncRecordMeta(
                    uuid = uuid,
                    revision = rev,
                    deviceId = dev,
                    deletedAtEpochMs = row.deletedAtEpochMs,
                ),
                name = row.name,
                gender = row.gender?.let { raw -> runCatching { BabyGender.valueOf(raw) }.getOrNull() },
                birthDate = row.birthDate?.let { raw -> runCatching { LocalDate.parse(raw) }.getOrNull() },
                isOnboardingCompleted = row.isOnboardingCompleted,
                recordAlertsEnabled = row.recordAlertsEnabled,
            )
        }

        val feedings = slotRows.mapNotNull { slot ->
            val parsedDate = runCatching { LocalDate.parse(slot.dayDate) }.getOrNull() ?: return@mapNotNull null
            val resolvedType = runCatching { FeedingType.valueOf(slot.feedingType) }.getOrDefault(FeedingType.BREAST)
            val uuid = slot.syncUuid.takeIf { it.isNotBlank() } ?: SyncUuidGenerator.randomUuid()
            val rev = slot.syncRevision.coerceAtLeast(1L)
            val dev = slot.syncDeviceId.takeIf { it.isNotBlank() } ?: localDeviceId
            SyncFeedingRecord(
                meta = SyncRecordMeta(
                    uuid = uuid,
                    revision = rev,
                    deviceId = dev,
                    deletedAtEpochMs = slot.deletedAtEpochMs,
                ),
                dayDate = parsedDate,
                timeMinutesOfDay = slot.timeMinutesOfDay,
                feedingType = resolvedType,
                amountMl = if (resolvedType.allowsSupplementMl) slot.amountMl else null,
                note = slot.note.trim(),
                orderIndex = slot.orderIndex,
            )
        }

        val diapers = ArrayList<SyncDiaperRecord>()
        val weights = ArrayList<SyncWeightRecord>()
        val heights = ArrayList<SyncHeightRecord>()

        for (day in dayRows) {
            val date = runCatching { LocalDate.parse(day.date) }.getOrNull() ?: continue
            if (day.syncRevision > 0L || day.urineCount > 0 || day.stoolCount > 0 || day.deletedAtEpochMs != null) {
                diapers.add(
                    SyncDiaperRecord(
                        meta = SyncRecordMeta(
                            uuid = day.syncUuid.takeIf { it.isNotBlank() } ?: SyncUuidGenerator.forDiapers(date),
                            revision = day.syncRevision.coerceAtLeast(1L),
                            deviceId = day.syncDeviceId.takeIf { it.isNotBlank() } ?: localDeviceId,
                            deletedAtEpochMs = day.deletedAtEpochMs,
                        ),
                        date = date,
                        urineCount = day.urineCount,
                        stoolCount = day.stoolCount,
                    ),
                )
            }
            val hasWeight = day.isActualWeightMeasurement && day.weightGrams != null
            if (day.weightSyncRevision > 0L || hasWeight || day.weightDeletedAtEpochMs != null) {
                weights.add(
                    SyncWeightRecord(
                        meta = SyncRecordMeta(
                            uuid = day.weightSyncUuid.takeIf { it.isNotBlank() } ?: SyncUuidGenerator.forWeight(date),
                            revision = day.weightSyncRevision.coerceAtLeast(1L),
                            deviceId = day.weightSyncDeviceId.takeIf { it.isNotBlank() } ?: localDeviceId,
                            deletedAtEpochMs = day.weightDeletedAtEpochMs,
                        ),
                        date = date,
                        weightGrams = if (day.weightDeletedAtEpochMs == null && hasWeight) day.weightGrams else null,
                    ),
                )
            }
            val hasHeight = day.isActualHeightMeasurement && day.heightMm != null
            if (day.heightSyncRevision > 0L || hasHeight || day.heightDeletedAtEpochMs != null) {
                heights.add(
                    SyncHeightRecord(
                        meta = SyncRecordMeta(
                            uuid = day.heightSyncUuid.takeIf { it.isNotBlank() } ?: SyncUuidGenerator.forHeight(date),
                            revision = day.heightSyncRevision.coerceAtLeast(1L),
                            deviceId = day.heightSyncDeviceId.takeIf { it.isNotBlank() } ?: localDeviceId,
                            deletedAtEpochMs = day.heightDeletedAtEpochMs,
                        ),
                        date = date,
                        heightMm = if (day.heightDeletedAtEpochMs == null && hasHeight) day.heightMm else null,
                    ),
                )
            }
        }

        return SyncSnapshot(
            schemaVersion = SYNC_SCHEMA_VERSION,
            updatedAtEpochMs = clock.millis(),
            lastWriterDeviceId = localDeviceId,
            infant = infant,
            feedings = feedings,
            diapers = diapers,
            weights = weights,
            heights = heights,
        )
    }

    override suspend fun applyMergedSyncSnapshot(
        snapshot: SyncSnapshot,
        tombstoneCutoffEpochMs: Long,
    ) {
        val profileEntity = snapshot.infant?.let { infant ->
            BabyProfileEntity(
                id = BabyProfileEntity.SINGLETON_ID,
                name = infant.name,
                gender = infant.gender?.name,
                birthDate = infant.birthDate?.toString(),
                isOnboardingCompleted = infant.isOnboardingCompleted,
                photoPath = null, // Preserved inside DayOneDao.applyMergedSyncSnapshot
                recordAlertsEnabled = infant.recordAlertsEnabled,
                syncUuid = infant.meta.uuid,
                syncRevision = infant.meta.revision,
                syncDeviceId = infant.meta.deviceId,
                deletedAtEpochMs = infant.meta.deletedAtEpochMs,
            )
        }

        val diapersByDate = snapshot.diapers.associateBy { it.date }
        val weightsByDate = snapshot.weights.associateBy { it.date }
        val heightsByDate = snapshot.heights.associateBy { it.date }
        val allDates = (diapersByDate.keys + weightsByDate.keys + heightsByDate.keys).sorted()

        val dayEntities = allDates.map { date ->
            val d = diapersByDate[date]
            val w = weightsByDate[date]
            val h = heightsByDate[date]
            val liveWeight = w != null && !w.meta.isDeleted && w.weightGrams != null
            val liveHeight = h != null && !h.meta.isDeleted && h.heightMm != null
            DayRecordEntity(
                date = date.toString(),
                urineCount = if (d != null && !d.meta.isDeleted) d.urineCount else 0,
                stoolCount = if (d != null && !d.meta.isDeleted) d.stoolCount else 0,
                weightGrams = if (liveWeight) w.weightGrams else null,
                isActualWeightMeasurement = liveWeight,
                heightMm = if (liveHeight) h.heightMm else null,
                isActualHeightMeasurement = liveHeight,
                syncUuid = d?.meta?.uuid ?: SyncUuidGenerator.forDiapers(date),
                syncRevision = d?.meta?.revision ?: 0L,
                syncDeviceId = d?.meta?.deviceId.orEmpty(),
                deletedAtEpochMs = d?.meta?.deletedAtEpochMs,
                weightSyncUuid = w?.meta?.uuid ?: SyncUuidGenerator.forWeight(date),
                weightSyncRevision = w?.meta?.revision ?: 0L,
                weightSyncDeviceId = w?.meta?.deviceId.orEmpty(),
                weightDeletedAtEpochMs = w?.meta?.deletedAtEpochMs,
                heightSyncUuid = h?.meta?.uuid ?: SyncUuidGenerator.forHeight(date),
                heightSyncRevision = h?.meta?.revision ?: 0L,
                heightSyncDeviceId = h?.meta?.deviceId.orEmpty(),
                heightDeletedAtEpochMs = h?.meta?.deletedAtEpochMs,
            )
        }

        val slotEntities = snapshot.feedings.map { slot ->
            FeedingSlotEntity(
                id = 0L,
                dayDate = slot.dayDate.toString(),
                timeMinutesOfDay = slot.timeMinutesOfDay,
                feedingType = slot.feedingType.name,
                amountMl = if (slot.feedingType.allowsSupplementMl) slot.amountMl else null,
                note = slot.note.trim(),
                orderIndex = slot.orderIndex,
                syncUuid = slot.meta.uuid,
                syncRevision = slot.meta.revision,
                syncDeviceId = slot.meta.deviceId,
                deletedAtEpochMs = slot.meta.deletedAtEpochMs,
            )
        }

        dao.applyMergedSyncSnapshot(
            profile = profileEntity,
            dayRecords = dayEntities,
            feedingSlots = slotEntities,
            tombstoneCutoffEpochMs = tombstoneCutoffEpochMs,
        )
        // Notify backup dirty tracking only — never trigger debounced sync from a remote merge.
        onDataChanged()
    }

    override suspend fun importDayRecords(records: List<DayRecord>, strategy: ImportStrategy) {
        records.forEach { record ->
            requireNotFutureRecord(record)
            requireValidHeight(record)
            requireNoBreastFeedingMl(record)
        }
        val deviceId = deviceIdProvider()
        val mapped = mapRecordsForImport(records, sanitize = true, deviceId = deviceId)
        when (strategy) {
            ImportStrategy.MERGE_UPSERT -> dao.importDayRecordsMerge(mapped)
            ImportStrategy.REPLACE_ALL -> dao.importDayRecordsReplaceAll(mapped)
        }
        notifyLocalMutation()
    }

    override suspend fun restoreBackupSnapshot(
        records: List<DayRecord>,
        strategy: ImportStrategy,
        profile: BabyProfile?,
        clearProfile: Boolean,
    ) {
        records.forEach(::requireNoBreastFeedingMl)
        val deviceId = deviceIdProvider()
        val mapped = mapRecordsForImport(records, sanitize = true, deviceId = deviceId)
        val existingProfile = dao.getBabyProfileRaw()
        val profileEntity = profile?.toEntity()?.copy(
            syncUuid = existingProfile?.syncUuid?.takeIf { it.isNotBlank() } ?: SyncUuidGenerator.randomUuid(),
            syncRevision = (existingProfile?.syncRevision ?: 0L) + 1L,
            syncDeviceId = deviceId,
            deletedAtEpochMs = null,
        )
        when (strategy) {
            ImportStrategy.MERGE_UPSERT -> dao.restoreBackupMerge(mapped, profileEntity)
            ImportStrategy.REPLACE_ALL -> dao.restoreBackupReplaceAll(mapped, profileEntity, clearProfile)
        }
    }

    override suspend fun restoreExactSnapshot(
        records: List<DayRecord>,
        profile: BabyProfile?,
    ) {
        val deviceId = deviceIdProvider()
        val mapped = mapRecordsForImport(records, sanitize = false, deviceId = deviceId)
        val existingProfile = dao.getBabyProfileRaw()
        val profileEntity = profile?.toEntity()?.copy(
            syncUuid = existingProfile?.syncUuid?.takeIf { it.isNotBlank() } ?: SyncUuidGenerator.randomUuid(),
            syncRevision = (existingProfile?.syncRevision ?: 0L) + 1L,
            syncDeviceId = deviceId,
            deletedAtEpochMs = null,
        )
        dao.restoreExactSnapshot(mapped, profileEntity)
    }

    private suspend fun mapRecordsForImport(
        records: List<DayRecord>,
        sanitize: Boolean,
        deviceId: String,
    ) = records.map { record ->
        val existing = dao.getDayRecordByDateRaw(record.date.toString())
        val dayEntity = buildDayRecordEntityWithSync(record, existing, deviceId, clock.millis())
        val slotEntities = record.feedingSlots.mapIndexed { idx, slot ->
            val baseSlot = if (sanitize) slot.sanitizeForPersistence() else slot
            baseSlot.copy(id = 0L, dayDate = record.date, orderIndex = idx).toEntity().copy(
                syncUuid = SyncUuidGenerator.randomUuid(),
                syncRevision = 1L,
                syncDeviceId = deviceId,
                deletedAtEpochMs = null,
            )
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
        val deviceId = deviceIdProvider()
        val existing = dao.getDayRecordByDateRaw(record.date.toString())
        val entity = buildDayRecordEntityWithSync(record, existing, deviceId, clock.millis())
        dao.upsertDayRecordAndSyncSupplement(entity)
        notifyLocalMutation()
    }

    private fun buildDayRecordEntityWithSync(
        record: DayRecord,
        existing: DayRecordEntity?,
        deviceId: String,
        nowMs: Long,
    ): DayRecordEntity {
        val base = record.toEntity()

        // Diapers metadata
        val diapersUuid = existing?.syncUuid?.takeIf { it.isNotBlank() } ?: SyncUuidGenerator.forDiapers(record.date)
        val diapersChanged = existing == null ||
            existing.urineCount != base.urineCount ||
            existing.stoolCount != base.stoolCount ||
            existing.deletedAtEpochMs != null
        val diapersHasData = base.urineCount > 0 || base.stoolCount > 0
        val (diapersRev, diapersDev, diapersDeleted) = when {
            existing == null && diapersHasData -> Triple(1L, deviceId, null)
            existing == null -> Triple(0L, "", null)
            diapersChanged -> Triple(existing.syncRevision + 1L, deviceId, null)
            else -> Triple(existing.syncRevision, existing.syncDeviceId, existing.deletedAtEpochMs)
        }

        // Weight metadata (with tombstone on clearing an actual measurement)
        val weightUuid = existing?.weightSyncUuid?.takeIf { it.isNotBlank() } ?: SyncUuidGenerator.forWeight(record.date)
        val existingHasLiveWeight = existing != null &&
            existing.isActualWeightMeasurement &&
            existing.weightGrams != null &&
            existing.weightDeletedAtEpochMs == null
        val newHasLiveWeight = base.isActualWeightMeasurement && base.weightGrams != null
        val (weightRev, weightDev, weightDeleted) = when {
            newHasLiveWeight && (!existingHasLiveWeight || existing.weightGrams != base.weightGrams) ->
                Triple((existing?.weightSyncRevision ?: 0L) + 1L, deviceId, null)
            !newHasLiveWeight && existingHasLiveWeight ->
                Triple(existing.weightSyncRevision + 1L, deviceId, nowMs)
            else -> Triple(
                existing?.weightSyncRevision ?: 0L,
                existing?.weightSyncDeviceId.orEmpty(),
                existing?.weightDeletedAtEpochMs,
            )
        }

        // Height metadata (with tombstone on clearing an actual measurement)
        val heightUuid = existing?.heightSyncUuid?.takeIf { it.isNotBlank() } ?: SyncUuidGenerator.forHeight(record.date)
        val existingHasLiveHeight = existing != null &&
            existing.isActualHeightMeasurement &&
            existing.heightMm != null &&
            existing.heightDeletedAtEpochMs == null
        val newHasLiveHeight = base.isActualHeightMeasurement && base.heightMm != null
        val (heightRev, heightDev, heightDeleted) = when {
            newHasLiveHeight && (!existingHasLiveHeight || existing.heightMm != base.heightMm) ->
                Triple((existing?.heightSyncRevision ?: 0L) + 1L, deviceId, null)
            !newHasLiveHeight && existingHasLiveHeight ->
                Triple(existing.heightSyncRevision + 1L, deviceId, nowMs)
            else -> Triple(
                existing?.heightSyncRevision ?: 0L,
                existing?.heightSyncDeviceId.orEmpty(),
                existing?.heightDeletedAtEpochMs,
            )
        }

        return base.copy(
            syncUuid = diapersUuid,
            syncRevision = diapersRev,
            syncDeviceId = diapersDev,
            deletedAtEpochMs = diapersDeleted,
            weightSyncUuid = weightUuid,
            weightSyncRevision = weightRev,
            weightSyncDeviceId = weightDev,
            weightDeletedAtEpochMs = weightDeleted,
            heightSyncUuid = heightUuid,
            heightSyncRevision = heightRev,
            heightSyncDeviceId = heightDev,
            heightDeletedAtEpochMs = heightDeleted,
        )
    }

    override suspend fun addFeedingSlot(slot: FeedingSlot): Long {
        requireNotFutureSlot(slot)
        requireNoBreastFeedingMl(slot)
        val deviceId = deviceIdProvider()
        val entity = slot.sanitizeForPersistence().toEntity().copy(
            syncUuid = SyncUuidGenerator.randomUuid(),
            syncRevision = 1L,
            syncDeviceId = deviceId,
            deletedAtEpochMs = null,
        )
        return dao.ensureDayAndInsertSlot(entity).also {
            notifyLocalMutation()
        }
    }

    override suspend fun updateFeedingSlot(slot: FeedingSlot) {
        requireNotFutureSlot(slot)
        requireNoBreastFeedingMl(slot)
        val deviceId = deviceIdProvider()
        val existing = dao.getFeedingSlotByIdRaw(slot.id)
        val entity = slot.sanitizeForPersistence().toEntity().copy(
            syncUuid = existing?.syncUuid?.takeIf { it.isNotBlank() } ?: SyncUuidGenerator.randomUuid(),
            syncRevision = (existing?.syncRevision ?: 0L) + 1L,
            syncDeviceId = deviceId,
            deletedAtEpochMs = null,
        )
        dao.updateSlotAndSyncTotal(entity)
        notifyLocalMutation()
    }

    override suspend fun deleteFeedingSlot(slotId: Long) {
        val deviceId = deviceIdProvider()
        dao.softDeleteSlotAndSyncTotal(slotId, clock.millis(), deviceId)
        notifyLocalMutation()
    }

    override suspend fun clearAllData() {
        dao.clearAllData()
    }

    companion object {
        internal const val DEFAULT_LOCAL_DEVICE_ID = "00000000-0000-0000-0000-000000000001"
    }
}
