package com.dayone.app.data.repository

import com.dayone.app.data.local.dao.DayOneDao
import com.dayone.app.data.mapper.toActualWeightDisplay
import com.dayone.app.data.mapper.toDomain
import com.dayone.app.data.mapper.toEntity
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.domain.repository.DayOneRepository
import com.dayone.app.domain.sheets.ImportStrategy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/**
 * Room-backed implementation of [DayOneRepository] mapping database entities to domain models.
 */
class DayOneRepositoryImpl(
    private val dao: DayOneDao,
    private val onDataChanged: suspend () -> Unit = {},
) : DayOneRepository {

    override fun observeBabyProfile(): Flow<BabyProfile?> =
        dao.observeBabyProfile().map { it?.toDomain() }

    override suspend fun getBabyProfile(): BabyProfile? =
        dao.getBabyProfile()?.toDomain()

    override suspend fun saveBabyProfile(profile: BabyProfile) {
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

    override suspend fun getAllDayRecords(): List<DayRecord> =
        dao.getAllRecordsWithSlots().map { it.toDomain() }

    override suspend fun getBackupDatabaseSnapshot(): Pair<List<DayRecord>, BabyProfile?> {
        val (records, profile) = dao.readBackupDatabaseSnapshot()
        return records.map { it.toDomain() } to profile?.toDomain()
    }

    override suspend fun importDayRecords(records: List<DayRecord>, strategy: ImportStrategy) {
        val mapped = mapRecordsForImport(records)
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
        val mapped = mapRecordsForImport(records)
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
        val mapped = mapRecordsForImport(records)
        dao.restoreExactSnapshot(mapped, profile?.toEntity())
    }

    private fun mapRecordsForImport(records: List<DayRecord>) = records.map { record ->
        val dayEntity = record.toEntity()
        val slotEntities = record.feedingSlots.mapIndexed { idx, slot ->
            slot.copy(id = 0L, dayDate = record.date, orderIndex = idx).toEntity()
        }
        dayEntity to slotEntities
    }

    override suspend fun getLatestActualWeightBefore(date: LocalDate): WeightDisplay? =
        dao.getLatestActualWeightBefore(date.toString())?.toActualWeightDisplay()

    override suspend fun getSlotCountForDay(date: LocalDate): Int =
        dao.getSlotCountForDay(date.toString())

    override suspend fun saveDayRecord(record: DayRecord) {
        dao.upsertDayRecordAndSyncSupplement(record.toEntity())
        onDataChanged()
    }

    override suspend fun addFeedingSlot(slot: FeedingSlot): Long =
        dao.ensureDayAndInsertSlot(slot.toEntity()).also {
            onDataChanged()
        }

    override suspend fun updateFeedingSlot(slot: FeedingSlot) {
        dao.updateSlotAndSyncTotal(slot.toEntity())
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
