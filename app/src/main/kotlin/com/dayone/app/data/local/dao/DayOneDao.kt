package com.dayone.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.dayone.app.data.local.entity.BabyProfileEntity
import com.dayone.app.data.local.entity.DayRecordEntity
import com.dayone.app.data.local.entity.DayRecordWithSlots
import com.dayone.app.data.local.entity.FeedingSlotEntity
import com.dayone.app.data.mapper.toDomain
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.domain.validation.DuplicateFeedingSlotTimeException
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

@Dao
interface DayOneDao {

    @Query("SELECT * FROM baby_profile WHERE id = 1 AND deletedAtEpochMs IS NULL LIMIT 1")
    fun observeBabyProfile(): Flow<BabyProfileEntity?>

    @Query("SELECT * FROM baby_profile WHERE id = 1 AND deletedAtEpochMs IS NULL LIMIT 1")
    suspend fun getBabyProfile(): BabyProfileEntity?

    @Query("SELECT * FROM baby_profile WHERE id = 1 LIMIT 1")
    suspend fun getBabyProfileRaw(): BabyProfileEntity?

    @Upsert
    suspend fun upsertBabyProfile(profile: BabyProfileEntity)

    @Transaction
    @Query("SELECT * FROM day_records ORDER BY date ASC")
    suspend fun getAllRecordsWithSlots(): List<DayRecordWithSlots>

    @Query("SELECT * FROM day_records ORDER BY date ASC")
    suspend fun getAllDayRecordsRaw(): List<DayRecordEntity>

    @Query("SELECT * FROM day_records WHERE date = :date LIMIT 1")
    suspend fun getDayRecordByDateRaw(date: String): DayRecordEntity?

    @Query("SELECT * FROM feeding_slots ORDER BY dayDate ASC, timeMinutesOfDay ASC, orderIndex ASC, id ASC")
    suspend fun getAllFeedingSlotsRaw(): List<FeedingSlotEntity>

    @Query("SELECT * FROM feeding_slots WHERE id = :slotId LIMIT 1")
    suspend fun getFeedingSlotByIdRaw(slotId: Long): FeedingSlotEntity?

    @Query("SELECT * FROM feeding_slots WHERE syncUuid = :syncUuid LIMIT 1")
    suspend fun getFeedingSlotBySyncUuid(syncUuid: String): FeedingSlotEntity?

    @Query(
        """
        SELECT * FROM feeding_slots
        WHERE deletedAtEpochMs IS NULL
        ORDER BY dayDate DESC, timeMinutesOfDay DESC, orderIndex DESC, id DESC
        LIMIT 1
        """,
    )
    fun observeLatestFeedingSlot(): Flow<FeedingSlotEntity?>

    @Transaction
    suspend fun readBackupDatabaseSnapshot(): Pair<List<DayRecordWithSlots>, BabyProfileEntity?> =
        getAllRecordsWithSlots() to getBabyProfile()

    @Transaction
    suspend fun readSyncDatabaseSnapshot(): Triple<BabyProfileEntity?, List<DayRecordEntity>, List<FeedingSlotEntity>> =
        Triple(getBabyProfileRaw(), getAllDayRecordsRaw(), getAllFeedingSlotsRaw())

    @Transaction
    @Query("SELECT * FROM day_records WHERE date BETWEEN :startDate AND :endDate ORDER BY date ASC")
    fun observeRecordsInRange(startDate: String, endDate: String): Flow<List<DayRecordWithSlots>>

    @Transaction
    @Query("SELECT * FROM day_records WHERE date = :date LIMIT 1")
    fun observeDayWithSlots(date: String): Flow<DayRecordWithSlots?>

    @Query(
        """
        SELECT * FROM day_records
        WHERE date < :date
          AND isActualWeightMeasurement = 1
          AND weightGrams IS NOT NULL
          AND weightDeletedAtEpochMs IS NULL
        ORDER BY date DESC
        LIMIT 1
        """,
    )
    fun observeLatestActualWeightBefore(date: String): Flow<DayRecordEntity?>

    @Query(
        """
        SELECT * FROM day_records
        WHERE date < :date
          AND isActualWeightMeasurement = 1
          AND weightGrams IS NOT NULL
          AND weightDeletedAtEpochMs IS NULL
        ORDER BY date DESC
        LIMIT 1
        """,
    )
    suspend fun getLatestActualWeightBefore(date: String): DayRecordEntity?

    @Query(
        """
        SELECT * FROM day_records
        WHERE date < :date
          AND isActualHeightMeasurement = 1
          AND heightMm IS NOT NULL
          AND heightDeletedAtEpochMs IS NULL
        ORDER BY date DESC
        LIMIT 1
        """,
    )
    fun observeLatestActualHeightBefore(date: String): Flow<DayRecordEntity?>

    @Query(
        """
        SELECT * FROM day_records
        WHERE date < :date
          AND isActualHeightMeasurement = 1
          AND heightMm IS NOT NULL
          AND heightDeletedAtEpochMs IS NULL
        ORDER BY date DESC
        LIMIT 1
        """,
    )
    suspend fun getLatestActualHeightBefore(date: String): DayRecordEntity?

    @Query(
        """
        SELECT date FROM day_records
        WHERE date < :date
          AND stoolCount > 0
          AND deletedAtEpochMs IS NULL
        ORDER BY date DESC
        LIMIT 1
        """,
    )
    fun observeLatestStoolDateBefore(date: String): Flow<String?>

    @Query("SELECT COUNT(*) FROM feeding_slots WHERE dayDate = :date AND deletedAtEpochMs IS NULL")
    suspend fun getSlotCountForDay(date: String): Int

    @Query(
        """
        SELECT * FROM feeding_slots
        WHERE dayDate = :date
          AND deletedAtEpochMs IS NULL
        """,
    )
    suspend fun getActiveFeedingSlotsForDay(date: String): List<FeedingSlotEntity>

    /**
     * Uses Room @Upsert (INSERT ... ON CONFLICT DO UPDATE) rather than REPLACE so that
     * updating a DayRecordEntity never deletes the row and never cascades onto feeding_slots.
     */
    @Upsert
    suspend fun upsertDayRecord(record: DayRecordEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDayIfAbsent(record: DayRecordEntity): Long

    @Insert
    suspend fun insertFeedingSlot(slot: FeedingSlotEntity): Long

    @Query(
        """
        UPDATE day_records
        SET hasBreastMilk = EXISTS(
                SELECT 1
                FROM feeding_slots
                WHERE dayDate = :date
                  AND deletedAtEpochMs IS NULL
                  AND feedingType IN ('BREAST', 'MIXED')
            ),
            supplementMl = COALESCE(
                (SELECT SUM(CASE WHEN feedingType != 'BREAST' AND amountMl > 0 THEN amountMl ELSE 0 END)
                 FROM feeding_slots
                 WHERE dayDate = :date AND deletedAtEpochMs IS NULL),
                0
            ),
            supplementPerFeedingMl = (
                SELECT CASE
                    WHEN COUNT(*) > 0
                     AND COALESCE(SUM(CASE WHEN feedingType != 'BREAST' AND amountMl > 0 THEN amountMl ELSE 0 END), 0) > 0
                    THEN CAST(COALESCE(SUM(CASE WHEN feedingType != 'BREAST' AND amountMl > 0 THEN amountMl ELSE 0 END), 0) AS REAL) / COUNT(*)
                    ELSE NULL
                END
                FROM feeding_slots
                WHERE dayDate = :date AND deletedAtEpochMs IS NULL
            )
        WHERE date = :date
        """,
    )
    suspend fun syncDaySupplementMl(date: String)

    @Query("SELECT dayDate FROM feeding_slots WHERE id = :slotId LIMIT 1")
    suspend fun getSlotDateById(slotId: Long): String?

    @Transaction
    suspend fun upsertDayRecordAndSyncSupplement(record: DayRecordEntity) {
        upsertDayRecord(record)
        syncDaySupplementMl(record.date)
    }

    @Transaction
    suspend fun ensureDayAndInsertSlot(slot: FeedingSlotEntity): Long {
        val candidateDate = LocalDate.parse(slot.dayDate)
        // Atomic HH:mm uniqueness check inside the transaction guards against concurrent races;
        // getActiveFeedingSlotsForDay excludes soft-deleted tombstones so deleted/undone slots
        // never cause false duplicate collisions.
        val activeSlots = getActiveFeedingSlotsForDay(slot.dayDate).map { it.toDomain() }
        if (
            DayOneValidator.hasDuplicateSlotTime(
                candidateDayDate = candidateDate,
                candidateTimeMinutes = slot.timeMinutesOfDay,
                existingSlots = activeSlots,
                excludingSlotId = null,
            )
        ) {
            throw DuplicateFeedingSlotTimeException(candidateDate, slot.timeMinutesOfDay)
        }
        insertDayIfAbsent(DayRecordEntity(date = slot.dayDate))
        val id = insertFeedingSlot(slot)
        syncDaySupplementMl(slot.dayDate)
        return id
    }

    @Update
    suspend fun updateFeedingSlot(slot: FeedingSlotEntity)

    @Transaction
    suspend fun updateSlotAndSyncTotal(slot: FeedingSlotEntity) {
        val candidateDate = LocalDate.parse(slot.dayDate)
        // Self-exclude slot.id so edits changing only type/ml/note at the same HH:mm succeed.
        val activeSlots = getActiveFeedingSlotsForDay(slot.dayDate).map { it.toDomain() }
        if (
            DayOneValidator.hasDuplicateSlotTime(
                candidateDayDate = candidateDate,
                candidateTimeMinutes = slot.timeMinutesOfDay,
                existingSlots = activeSlots,
                excludingSlotId = slot.id,
            )
        ) {
            throw DuplicateFeedingSlotTimeException(candidateDate, slot.timeMinutesOfDay)
        }
        updateFeedingSlot(slot)
        syncDaySupplementMl(slot.dayDate)
    }

    @Query("DELETE FROM feeding_slots WHERE dayDate = :date")
    suspend fun deleteFeedingSlotsForDay(date: String)

    @Query("DELETE FROM feeding_slots")
    suspend fun deleteAllFeedingSlots()

    @Query("DELETE FROM day_records")
    suspend fun deleteAllDayRecords()

    @Query("DELETE FROM baby_profile")
    suspend fun deleteBabyProfile()

    @Transaction
    suspend fun clearAllData() {
        deleteAllFeedingSlots()
        deleteAllDayRecords()
        deleteBabyProfile()
    }

    @Transaction
    suspend fun importDayRecordsMerge(records: List<Pair<DayRecordEntity, List<FeedingSlotEntity>>>) {
        for ((dayEntity, slots) in records) {
            upsertDayRecord(dayEntity)
            deleteFeedingSlotsForDay(dayEntity.date)
            for (slot in slots) {
                insertFeedingSlot(slot)
            }
            syncDaySupplementMl(dayEntity.date)
        }
    }

    @Transaction
    suspend fun importDayRecordsReplaceAll(records: List<Pair<DayRecordEntity, List<FeedingSlotEntity>>>) {
        deleteAllFeedingSlots()
        deleteAllDayRecords()
        for ((dayEntity, slots) in records) {
            upsertDayRecord(dayEntity)
            for (slot in slots) {
                insertFeedingSlot(slot)
            }
            syncDaySupplementMl(dayEntity.date)
        }
    }

    @Transaction
    suspend fun restoreBackupMerge(
        records: List<Pair<DayRecordEntity, List<FeedingSlotEntity>>>,
        profile: BabyProfileEntity?,
    ) {
        importDayRecordsMerge(records)
        if (profile != null) {
            upsertBabyProfile(profile)
        }
    }

    @Transaction
    suspend fun restoreBackupReplaceAll(
        records: List<Pair<DayRecordEntity, List<FeedingSlotEntity>>>,
        profile: BabyProfileEntity?,
        clearProfile: Boolean = false,
    ) {
        importDayRecordsReplaceAll(records)
        if (profile != null) {
            upsertBabyProfile(profile)
        } else if (clearProfile) {
            deleteBabyProfile()
        }
    }

    @Transaction
    suspend fun restoreExactSnapshot(
        records: List<Pair<DayRecordEntity, List<FeedingSlotEntity>>>,
        profile: BabyProfileEntity?,
    ) {
        importDayRecordsReplaceAll(records)
        if (profile != null) {
            upsertBabyProfile(profile)
        } else {
            deleteBabyProfile()
        }
    }

    @Query(
        """
        UPDATE feeding_slots
        SET deletedAtEpochMs = :deletedAtEpochMs,
            syncRevision = syncRevision + 1,
            syncDeviceId = :deviceId
        WHERE id = :slotId
        """,
    )
    suspend fun softDeleteFeedingSlot(slotId: Long, deletedAtEpochMs: Long, deviceId: String)

    @Query("DELETE FROM feeding_slots WHERE deletedAtEpochMs IS NOT NULL AND deletedAtEpochMs <= :cutoffEpochMs")
    suspend fun purgeExpiredFeedingTombstones(cutoffEpochMs: Long)

    @Transaction
    suspend fun softDeleteSlotAndSyncTotal(slotId: Long, deletedAtEpochMs: Long, deviceId: String) {
        val dayDate = getSlotDateById(slotId)
        softDeleteFeedingSlot(slotId, deletedAtEpochMs, deviceId)
        if (dayDate != null) {
            syncDaySupplementMl(dayDate)
        }
    }

    /**
     * Atomically applies a merged sync snapshot inside a single SQLite transaction, preserving
     * local profile photos and purging tombstones older than [tombstoneCutoffEpochMs].
     */
    @Transaction
    suspend fun applyMergedSyncSnapshot(
        profile: BabyProfileEntity?,
        dayRecords: List<DayRecordEntity>,
        feedingSlots: List<FeedingSlotEntity>,
        tombstoneCutoffEpochMs: Long,
    ) {
        if (profile != null) {
            val existingPhotoPath = getBabyProfileRaw()?.photoPath
            upsertBabyProfile(profile.copy(id = BabyProfileEntity.SINGLETON_ID, photoPath = existingPhotoPath))
        }

        val affectedDates = LinkedHashSet<String>()
        for (day in dayRecords) {
            upsertDayRecord(day)
            affectedDates.add(day.date)
        }

        for (slot in feedingSlots) {
            if (slot.deletedAtEpochMs != null && slot.deletedAtEpochMs <= tombstoneCutoffEpochMs) {
                continue
            }
            insertDayIfAbsent(DayRecordEntity(date = slot.dayDate))
            val existing = if (slot.syncUuid.isNotBlank()) getFeedingSlotBySyncUuid(slot.syncUuid) else null
            if (existing != null) {
                updateFeedingSlot(slot.copy(id = existing.id))
            } else {
                insertFeedingSlot(slot.copy(id = 0L))
            }
            affectedDates.add(slot.dayDate)
        }

        purgeExpiredFeedingTombstones(tombstoneCutoffEpochMs)

        for (date in affectedDates) {
            syncDaySupplementMl(date)
        }
    }
}
