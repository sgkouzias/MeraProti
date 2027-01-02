package com.dayone.app

import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.HeightDisplay
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.domain.model.allowsSupplementMl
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
import com.dayone.app.domain.validation.DuplicateFeedingSlotTimeException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

open class FakeDayOneRepository(
    private val deviceId: String = "00000000-0000-0000-0000-00000000000a",
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
    private val onLocalDataMutatedForSync: suspend () -> Unit = {},
) : DayOneRepository {

    private val recordsState = MutableStateFlow<Map<LocalDate, DayRecord>>(emptyMap())
    private val babyProfileState = MutableStateFlow<BabyProfile?>(null)
    private var nextSlotId = 1L

    // Sync metadata mirrors used for multi-device unit tests.
    private var infantMeta: SyncRecordMeta? = null
    private val slotMetaById = mutableMapOf<Long, SyncRecordMeta>()
    private val deletedSlotsByUuid = mutableMapOf<String, SyncFeedingRecord>()
    private val diaperMetaByDate = mutableMapOf<LocalDate, SyncRecordMeta>()
    private val weightMetaByDate = mutableMapOf<LocalDate, SyncRecordMeta>()
    private val heightMetaByDate = mutableMapOf<LocalDate, SyncRecordMeta>()

    override fun observeBabyProfile(): Flow<BabyProfile?> = babyProfileState

    override suspend fun getBabyProfile(): BabyProfile? = babyProfileState.value

    override suspend fun saveBabyProfile(profile: BabyProfile) {
        babyProfileState.value = profile
        val existing = infantMeta
        infantMeta = SyncRecordMeta(
            uuid = existing?.uuid ?: SyncUuidGenerator.randomUuid(),
            revision = (existing?.revision ?: 0L) + 1L,
            deviceId = deviceId,
            deletedAtEpochMs = null,
        )
        onLocalDataMutatedForSync()
    }

    override fun observeRecordsInRange(
        startDate: LocalDate,
        endDate: LocalDate,
    ): Flow<List<DayRecord>> = recordsState.map { map ->
        map.entries
            .filter { (date, _) -> !date.isBefore(startDate) && !date.isAfter(endDate) }
            .sortedBy { it.key }
            .map { it.value }
    }

    override fun observeDayRecord(date: LocalDate): Flow<DayRecord?> =
        recordsState.map { it[date] }

    override fun observeLatestActualWeightBefore(date: LocalDate): Flow<WeightDisplay?> =
        recordsState.map { findLatestActualWeightBefore(it, date) }

    override fun observeLatestActualHeightBefore(date: LocalDate): Flow<HeightDisplay?> =
        recordsState.map { findLatestActualHeightBefore(it, date) }

    override fun observeLatestStoolDateBefore(date: LocalDate): Flow<LocalDate?> =
        recordsState.map { map ->
            map.values
                .filter { it.date.isBefore(date) && it.stoolCount > 0 }
                .map { it.date }
                .maxOrNull()
        }

    override fun observeLatestFeedingSlot(): Flow<FeedingSlot?> =
        recordsState.map { map ->
            map.values
                .asSequence()
                .flatMap { it.feedingSlots.asSequence() }
                .maxWithOrNull(
                    compareBy<FeedingSlot> { it.dayDate }
                        .thenBy { it.timeMinutesOfDay }
                        .thenBy { it.orderIndex }
                        .thenBy { it.id },
                )
        }

    override suspend fun getAllDayRecords(): List<DayRecord> =
        recordsState.value.values.sortedBy { it.date }

    override suspend fun getBackupDatabaseSnapshot(): Pair<List<DayRecord>, BabyProfile?> =
        getAllDayRecords() to babyProfileState.value

    override suspend fun getSyncDatabaseSnapshot(localDeviceId: String): SyncSnapshot {
        val infant = babyProfileState.value?.let { p ->
            val meta = infantMeta ?: SyncRecordMeta(SyncUuidGenerator.randomUuid(), 1L, localDeviceId)
            SyncInfantRecord(
                meta = meta,
                name = p.name,
                gender = p.gender,
                birthDate = p.birthDate,
                isOnboardingCompleted = p.isOnboardingCompleted,
                recordAlertsEnabled = p.recordAlertsEnabled,
            )
        }

        val feedings = mutableListOf<SyncFeedingRecord>()
        val diapers = mutableListOf<SyncDiaperRecord>()
        val weights = mutableListOf<SyncWeightRecord>()
        val heights = mutableListOf<SyncHeightRecord>()

        val allDates = (recordsState.value.keys + diaperMetaByDate.keys + weightMetaByDate.keys + heightMetaByDate.keys).sorted()
        for (date in allDates) {
            val rec = recordsState.value[date]
            val dm = diaperMetaByDate[date]
            if (dm != null || (rec != null && (rec.urineCount > 0 || rec.stoolCount > 0))) {
                val meta = dm ?: SyncRecordMeta(SyncUuidGenerator.forDiapers(date), 1L, localDeviceId)
                diapers.add(
                    SyncDiaperRecord(
                        meta = meta,
                        date = date,
                        urineCount = if (meta.isDeleted) 0 else (rec?.urineCount ?: 0),
                        stoolCount = if (meta.isDeleted) 0 else (rec?.stoolCount ?: 0),
                    ),
                )
            }
            val wm = weightMetaByDate[date]
            val hasWeight = rec?.isActualWeightMeasurement == true && rec.weightGrams != null
            if (wm != null || hasWeight) {
                val meta = wm ?: SyncRecordMeta(SyncUuidGenerator.forWeight(date), 1L, localDeviceId)
                weights.add(
                    SyncWeightRecord(
                        meta = meta,
                        date = date,
                        weightGrams = if (meta.isDeleted) null else rec?.weightGrams,
                    ),
                )
            }
            val hm = heightMetaByDate[date]
            val hasHeight = rec?.isActualHeightMeasurement == true && rec.heightMm != null
            if (hm != null || hasHeight) {
                val meta = hm ?: SyncRecordMeta(SyncUuidGenerator.forHeight(date), 1L, localDeviceId)
                heights.add(
                    SyncHeightRecord(
                        meta = meta,
                        date = date,
                        heightMm = if (meta.isDeleted) null else rec?.heightMm,
                    ),
                )
            }
            rec?.feedingSlots?.forEach { slot ->
                val meta = slotMetaById[slot.id] ?: SyncRecordMeta(SyncUuidGenerator.randomUuid(), 1L, localDeviceId)
                feedings.add(
                    SyncFeedingRecord(
                        meta = meta,
                        dayDate = slot.dayDate,
                        timeMinutesOfDay = slot.timeMinutesOfDay,
                        feedingType = slot.feedingType,
                        amountMl = if (slot.feedingType.allowsSupplementMl) slot.amountMl else null,
                        note = slot.note.trim(),
                        orderIndex = slot.orderIndex,
                    ),
                )
            }
        }
        feedings.addAll(deletedSlotsByUuid.values)

        return SyncSnapshot(
            schemaVersion = SYNC_SCHEMA_VERSION,
            updatedAtEpochMs = clockEpochMs(),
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
        snapshot.infant?.let { infant ->
            infantMeta = infant.meta
            if (!infant.meta.isDeleted) {
                val existingPhoto = babyProfileState.value?.photoPath
                babyProfileState.value = BabyProfile(
                    name = infant.name,
                    gender = infant.gender,
                    birthDate = infant.birthDate,
                    isOnboardingCompleted = infant.isOnboardingCompleted,
                    photoPath = existingPhoto,
                    recordAlertsEnabled = infant.recordAlertsEnabled,
                )
            } else {
                babyProfileState.value = null
            }
        }

        val idByUuid = slotMetaById.entries.associate { (id, meta) -> meta.uuid to id }.toMutableMap()
        slotMetaById.clear()
        deletedSlotsByUuid.clear()

        val liveSlotsByDate = mutableMapOf<LocalDate, MutableList<FeedingSlot>>()
        for (slot in snapshot.feedings) {
            if (slot.meta.isDeleted) {
                if ((slot.meta.deletedAtEpochMs ?: 0L) > tombstoneCutoffEpochMs) {
                    deletedSlotsByUuid[slot.meta.uuid] = slot
                }
                continue
            }
            val id = idByUuid[slot.meta.uuid] ?: nextSlotId++
            slotMetaById[id] = slot.meta
            liveSlotsByDate.getOrPut(slot.dayDate) { mutableListOf() }.add(
                FeedingSlot(
                    id = id,
                    dayDate = slot.dayDate,
                    timeMinutesOfDay = slot.timeMinutesOfDay,
                    feedingType = slot.feedingType,
                    amountMl = if (slot.feedingType.allowsSupplementMl) slot.amountMl else null,
                    note = slot.note.trim(),
                    orderIndex = slot.orderIndex,
                ),
            )
        }

        diaperMetaByDate.clear()
        weightMetaByDate.clear()
        heightMetaByDate.clear()
        val diapersByDate = snapshot.diapers.associateBy { it.date }
        val weightsByDate = snapshot.weights.associateBy { it.date }
        val heightsByDate = snapshot.heights.associateBy { it.date }
        val allDates = (diapersByDate.keys + weightsByDate.keys + heightsByDate.keys + liveSlotsByDate.keys).sorted()

        val nextRecords = mutableMapOf<LocalDate, DayRecord>()
        for (date in allDates) {
            val d = diapersByDate[date]
            val w = weightsByDate[date]
            val h = heightsByDate[date]
            if (d != null) diaperMetaByDate[date] = d.meta
            if (w != null) weightMetaByDate[date] = w.meta
            if (h != null) heightMetaByDate[date] = h.meta
            val liveWeight = w != null && !w.meta.isDeleted && w.weightGrams != null
            val liveHeight = h != null && !h.meta.isDeleted && h.heightMm != null
            val sortedSlots = liveSlotsByDate[date].orEmpty()
                .sortedWith(compareBy<FeedingSlot> { it.timeMinutesOfDay }.thenBy { it.orderIndex }.thenBy { it.id })
            nextRecords[date] = DayRecord(
                date = date,
                urineCount = if (d != null && !d.meta.isDeleted) d.urineCount else 0,
                stoolCount = if (d != null && !d.meta.isDeleted) d.stoolCount else 0,
                weightGrams = if (liveWeight) w.weightGrams else null,
                isActualWeightMeasurement = liveWeight,
                feedingSlots = sortedSlots,
                heightMm = if (liveHeight) h.heightMm else null,
                isActualHeightMeasurement = liveHeight,
            )
        }
        recordsState.value = nextRecords
    }

    override suspend fun importDayRecords(records: List<DayRecord>, strategy: ImportStrategy) {
        val current = when (strategy) {
            ImportStrategy.MERGE_UPSERT -> recordsState.value.toMutableMap()
            ImportStrategy.REPLACE_ALL -> mutableMapOf()
        }
        for (record in records) {
            val assignedSlots = record.feedingSlots.mapIndexed { idx, slot ->
                val slotId = if (slot.id == 0L) nextSlotId++ else slot.id
                slotMetaById[slotId] = SyncRecordMeta(SyncUuidGenerator.randomUuid(), 1L, deviceId)
                slot.copy(id = slotId, dayDate = record.date, orderIndex = idx)
            }
            current[record.date] = record.copy(feedingSlots = assignedSlots)
        }
        recordsState.value = current
        onLocalDataMutatedForSync()
    }

    override suspend fun restoreBackupSnapshot(
        records: List<DayRecord>,
        strategy: ImportStrategy,
        profile: BabyProfile?,
        clearProfile: Boolean,
    ) {
        importDayRecords(records, strategy)
        if (profile != null) {
            babyProfileState.value = profile
        } else if (clearProfile && strategy == ImportStrategy.REPLACE_ALL) {
            babyProfileState.value = null
        }
    }

    override suspend fun restoreExactSnapshot(
        records: List<DayRecord>,
        profile: BabyProfile?,
    ) {
        importDayRecords(records, ImportStrategy.REPLACE_ALL)
        babyProfileState.value = profile
    }

    override suspend fun getLatestActualWeightBefore(date: LocalDate): WeightDisplay? =
        findLatestActualWeightBefore(recordsState.value, date)

    override suspend fun getLatestActualHeightBefore(date: LocalDate): HeightDisplay? =
        findLatestActualHeightBefore(recordsState.value, date)

    override suspend fun getSlotCountForDay(date: LocalDate): Int =
        recordsState.value[date]?.feedingSlots?.size ?: 0

    override suspend fun saveDayRecord(record: DayRecord) {
        val current = recordsState.value.toMutableMap()
        val prev = current[record.date]
        val existingSlots = prev?.feedingSlots ?: record.feedingSlots
        current[record.date] = record.copy(feedingSlots = existingSlots)
        recordsState.value = current

        val prevD = diaperMetaByDate[record.date]
        if (prev == null || prev.urineCount != record.urineCount || prev.stoolCount != record.stoolCount) {
            if (record.urineCount > 0 || record.stoolCount > 0 || prevD != null) {
                diaperMetaByDate[record.date] = SyncRecordMeta(
                    uuid = prevD?.uuid ?: SyncUuidGenerator.forDiapers(record.date),
                    revision = (prevD?.revision ?: 0L) + 1L,
                    deviceId = deviceId,
                )
            }
        }
        val prevW = weightMetaByDate[record.date]
        val prevLiveW = prev?.isActualWeightMeasurement == true && prev.weightGrams != null
        val newLiveW = record.isActualWeightMeasurement && record.weightGrams != null
        if (newLiveW && (!prevLiveW || prev.weightGrams != record.weightGrams)) {
            weightMetaByDate[record.date] = SyncRecordMeta(
                uuid = prevW?.uuid ?: SyncUuidGenerator.forWeight(record.date),
                revision = (prevW?.revision ?: 0L) + 1L,
                deviceId = deviceId,
            )
        } else if (!newLiveW && prevLiveW) {
            weightMetaByDate[record.date] = SyncRecordMeta(
                uuid = prevW?.uuid ?: SyncUuidGenerator.forWeight(record.date),
                revision = (prevW?.revision ?: 0L) + 1L,
                deviceId = deviceId,
                deletedAtEpochMs = clockEpochMs(),
            )
        }
        val prevH = heightMetaByDate[record.date]
        val prevLiveH = prev?.isActualHeightMeasurement == true && prev.heightMm != null
        val newLiveH = record.isActualHeightMeasurement && record.heightMm != null
        if (newLiveH && (!prevLiveH || prev.heightMm != record.heightMm)) {
            heightMetaByDate[record.date] = SyncRecordMeta(
                uuid = prevH?.uuid ?: SyncUuidGenerator.forHeight(record.date),
                revision = (prevH?.revision ?: 0L) + 1L,
                deviceId = deviceId,
            )
        } else if (!newLiveH && prevLiveH) {
            heightMetaByDate[record.date] = SyncRecordMeta(
                uuid = prevH?.uuid ?: SyncUuidGenerator.forHeight(record.date),
                revision = (prevH?.revision ?: 0L) + 1L,
                deviceId = deviceId,
                deletedAtEpochMs = clockEpochMs(),
            )
        }
        onLocalDataMutatedForSync()
    }

    override suspend fun addFeedingSlot(slot: FeedingSlot): Long {
        val current = recordsState.value.toMutableMap()
        val existing = current[slot.dayDate] ?: DayRecord(date = slot.dayDate)
        if (
            DayOneValidator.hasDuplicateSlotTime(
                candidateDayDate = slot.dayDate,
                candidateTimeMinutes = slot.timeMinutesOfDay,
                existingSlots = existing.feedingSlots,
                excludingSlotId = null,
            )
        ) {
            throw DuplicateFeedingSlotTimeException(slot.dayDate, slot.timeMinutesOfDay)
        }
        val assignedId = if (slot.id == 0L) nextSlotId++ else slot.id
        val inserted = slot.copy(id = assignedId)
        slotMetaById[assignedId] = SyncRecordMeta(SyncUuidGenerator.randomUuid(), 1L, deviceId)
        val updatedSlots = (existing.feedingSlots + inserted)
            .sortedWith(compareBy<FeedingSlot> { it.timeMinutesOfDay }.thenBy { it.orderIndex }.thenBy { it.id })
        current[slot.dayDate] = existing.copy(feedingSlots = updatedSlots)
        recordsState.value = current
        onLocalDataMutatedForSync()
        return assignedId
    }

    override suspend fun updateFeedingSlot(slot: FeedingSlot) {
        val current = recordsState.value.toMutableMap()
        val existing = current[slot.dayDate] ?: return
        if (
            DayOneValidator.hasDuplicateSlotTime(
                candidateDayDate = slot.dayDate,
                candidateTimeMinutes = slot.timeMinutesOfDay,
                existingSlots = existing.feedingSlots,
                excludingSlotId = slot.id,
            )
        ) {
            throw DuplicateFeedingSlotTimeException(slot.dayDate, slot.timeMinutesOfDay)
        }
        val prevMeta = slotMetaById[slot.id]
        slotMetaById[slot.id] = SyncRecordMeta(
            uuid = prevMeta?.uuid ?: SyncUuidGenerator.randomUuid(),
            revision = (prevMeta?.revision ?: 0L) + 1L,
            deviceId = deviceId,
        )
        val updatedSlots = existing.feedingSlots
            .map { if (it.id == slot.id) slot else it }
            .sortedWith(compareBy<FeedingSlot> { it.timeMinutesOfDay }.thenBy { it.orderIndex }.thenBy { it.id })
        current[slot.dayDate] = existing.copy(feedingSlots = updatedSlots)
        recordsState.value = current
        onLocalDataMutatedForSync()
    }

    override suspend fun deleteFeedingSlot(slotId: Long) {
        val current = recordsState.value.toMutableMap()
        current.entries.forEach { (date, record) ->
            val target = record.feedingSlots.firstOrNull { it.id == slotId }
            if (target != null) {
                val prevMeta = slotMetaById.remove(slotId)
                val uuid = prevMeta?.uuid ?: SyncUuidGenerator.randomUuid()
                val tombstone = SyncFeedingRecord(
                    meta = SyncRecordMeta(
                        uuid = uuid,
                        revision = (prevMeta?.revision ?: 0L) + 1L,
                        deviceId = deviceId,
                        deletedAtEpochMs = clockEpochMs(),
                    ),
                    dayDate = target.dayDate,
                    timeMinutesOfDay = target.timeMinutesOfDay,
                    feedingType = target.feedingType,
                    amountMl = if (target.feedingType.allowsSupplementMl) target.amountMl else null,
                    note = target.note.trim(),
                    orderIndex = target.orderIndex,
                )
                deletedSlotsByUuid[uuid] = tombstone
                current[date] = record.copy(
                    feedingSlots = record.feedingSlots.filterNot { it.id == slotId },
                )
            }
        }
        recordsState.value = current
        onLocalDataMutatedForSync()
    }

    override suspend fun clearAllData() {
        recordsState.value = emptyMap()
        babyProfileState.value = null
        infantMeta = null
        slotMetaById.clear()
        deletedSlotsByUuid.clear()
        diaperMetaByDate.clear()
        weightMetaByDate.clear()
        heightMetaByDate.clear()
    }

    private fun findLatestActualWeightBefore(
        map: Map<LocalDate, DayRecord>,
        date: LocalDate,
    ): WeightDisplay? = map.values
        .filter { it.date.isBefore(date) && it.isActualWeightMeasurement && it.weightGrams != null }
        .maxByOrNull { it.date }
        ?.let {
            WeightDisplay(
                grams = it.weightGrams!!,
                isActual = true,
                measuredOnDate = it.date,
            )
        }

    private fun findLatestActualHeightBefore(
        map: Map<LocalDate, DayRecord>,
        date: LocalDate,
    ): HeightDisplay? = map.values
        .filter { it.date.isBefore(date) && it.isActualHeightMeasurement && it.heightMm != null }
        .maxByOrNull { it.date }
        ?.let {
            HeightDisplay(
                heightMm = it.heightMm!!,
                isActual = true,
                measuredOnDate = it.date,
            )
        }
}
