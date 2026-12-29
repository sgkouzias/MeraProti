package com.dayone.app

import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.HeightDisplay
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.domain.repository.DayOneRepository
import com.dayone.app.domain.sheets.ImportStrategy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

open class FakeDayOneRepository : DayOneRepository {

    private val recordsState = MutableStateFlow<Map<LocalDate, DayRecord>>(emptyMap())
    private val babyProfileState = MutableStateFlow<BabyProfile?>(null)
    private var nextSlotId = 1L

    override fun observeBabyProfile(): Flow<BabyProfile?> = babyProfileState

    override suspend fun getBabyProfile(): BabyProfile? = babyProfileState.value

    override suspend fun saveBabyProfile(profile: BabyProfile) {
        babyProfileState.value = profile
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

    override suspend fun getAllDayRecords(): List<DayRecord> =
        recordsState.value.values.sortedBy { it.date }

    override suspend fun getBackupDatabaseSnapshot(): Pair<List<DayRecord>, BabyProfile?> =
        getAllDayRecords() to babyProfileState.value

    override suspend fun importDayRecords(records: List<DayRecord>, strategy: ImportStrategy) {
        val current = when (strategy) {
            ImportStrategy.MERGE_UPSERT -> recordsState.value.toMutableMap()
            ImportStrategy.REPLACE_ALL -> mutableMapOf()
        }
        for (record in records) {
            val assignedSlots = record.feedingSlots.mapIndexed { idx, slot ->
                val slotId = if (slot.id == 0L) nextSlotId++ else slot.id
                slot.copy(id = slotId, dayDate = record.date, orderIndex = idx)
            }
            current[record.date] = record.copy(feedingSlots = assignedSlots)
        }
        recordsState.value = current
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
        val existingSlots = current[record.date]?.feedingSlots ?: record.feedingSlots
        current[record.date] = record.copy(feedingSlots = existingSlots)
        recordsState.value = current
    }

    override suspend fun addFeedingSlot(slot: FeedingSlot): Long {
        val current = recordsState.value.toMutableMap()
        val assignedId = if (slot.id == 0L) nextSlotId++ else slot.id
        val inserted = slot.copy(id = assignedId)
        val existing = current[slot.dayDate] ?: DayRecord(date = slot.dayDate)
        val updatedSlots = (existing.feedingSlots + inserted)
            .sortedWith(compareBy<FeedingSlot> { it.timeMinutesOfDay }.thenBy { it.orderIndex }.thenBy { it.id })
        current[slot.dayDate] = existing.copy(feedingSlots = updatedSlots)
        recordsState.value = current
        return assignedId
    }

    override suspend fun updateFeedingSlot(slot: FeedingSlot) {
        val current = recordsState.value.toMutableMap()
        val existing = current[slot.dayDate] ?: return
        val updatedSlots = existing.feedingSlots
            .map { if (it.id == slot.id) slot else it }
            .sortedWith(compareBy<FeedingSlot> { it.timeMinutesOfDay }.thenBy { it.orderIndex }.thenBy { it.id })
        current[slot.dayDate] = existing.copy(feedingSlots = updatedSlots)
        recordsState.value = current
    }

    override suspend fun deleteFeedingSlot(slotId: Long) {
        val current = recordsState.value.toMutableMap()
        current.entries.forEach { (date, record) ->
            if (record.feedingSlots.any { it.id == slotId }) {
                current[date] = record.copy(
                    feedingSlots = record.feedingSlots.filterNot { it.id == slotId },
                )
            }
        }
        recordsState.value = current
    }

    override suspend fun clearAllData() {
        recordsState.value = emptyMap()
        babyProfileState.value = null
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
