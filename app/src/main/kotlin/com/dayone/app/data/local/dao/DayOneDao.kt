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
import kotlinx.coroutines.flow.Flow

@Dao
interface DayOneDao {

    @Query("SELECT * FROM baby_profile WHERE id = 1 LIMIT 1")
    fun observeBabyProfile(): Flow<BabyProfileEntity?>

    @Query("SELECT * FROM baby_profile WHERE id = 1 LIMIT 1")
    suspend fun getBabyProfile(): BabyProfileEntity?

    @Upsert
    suspend fun upsertBabyProfile(profile: BabyProfileEntity)

    @Transaction
    @Query("SELECT * FROM day_records ORDER BY date ASC")
    suspend fun getAllRecordsWithSlots(): List<DayRecordWithSlots>

    @Transaction
    suspend fun readBackupDatabaseSnapshot(): Pair<List<DayRecordWithSlots>, BabyProfileEntity?> =
        getAllRecordsWithSlots() to getBabyProfile()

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
        ORDER BY date DESC
        LIMIT 1
        """,
    )
    fun observeLatestStoolDateBefore(date: String): Flow<String?>

    @Query("SELECT COUNT(*) FROM feeding_slots WHERE dayDate = :date")
    suspend fun getSlotCountForDay(date: String): Int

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
                  AND feedingType IN ('BREAST', 'MIXED')
            ),
            supplementMl = COALESCE(
                (SELECT SUM(CASE WHEN feedingType != 'BREAST' AND amountMl > 0 THEN amountMl ELSE 0 END) FROM feeding_slots WHERE dayDate = :date),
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
                WHERE dayDate = :date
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
        insertDayIfAbsent(DayRecordEntity(date = slot.dayDate))
        val id = insertFeedingSlot(slot)
        syncDaySupplementMl(slot.dayDate)
        return id
    }

    @Update
    suspend fun updateFeedingSlot(slot: FeedingSlotEntity)

    @Transaction
    suspend fun updateSlotAndSyncTotal(slot: FeedingSlotEntity) {
        updateFeedingSlot(slot)
        syncDaySupplementMl(slot.dayDate)
    }

    @Query("DELETE FROM feeding_slots WHERE id = :slotId")
    suspend fun deleteFeedingSlot(slotId: Long)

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

    @Transaction
    suspend fun deleteSlotAndSyncTotal(slotId: Long) {
        val dayDate = getSlotDateById(slotId)
        deleteFeedingSlot(slotId)
        if (dayDate != null) {
            syncDaySupplementMl(dayDate)
        }
    }
}
