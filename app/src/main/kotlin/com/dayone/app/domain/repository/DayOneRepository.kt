package com.dayone.app.domain.repository

import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.HeightDisplay
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.domain.sheets.ImportStrategy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/**
 * Primary persistence contract for baby profile, daily care records, and feeding slots.
 */
interface DayOneRepository {
    fun observeBabyProfile(): Flow<BabyProfile?>
    suspend fun getBabyProfile(): BabyProfile?
    suspend fun saveBabyProfile(profile: BabyProfile)
    fun observeRecordsInRange(startDate: LocalDate, endDate: LocalDate): Flow<List<DayRecord>>
    fun observeDayRecord(date: LocalDate): Flow<DayRecord?>
    fun observeLatestActualWeightBefore(date: LocalDate): Flow<WeightDisplay?>
    fun observeLatestActualHeightBefore(date: LocalDate): Flow<HeightDisplay?>
    fun observeLatestStoolDateBefore(date: LocalDate): Flow<LocalDate?>
    suspend fun getAllDayRecords(): List<DayRecord>
    /** Reads all day records and the baby profile inside a single consistent snapshot. */
    suspend fun getBackupDatabaseSnapshot(): Pair<List<DayRecord>, BabyProfile?> =
        getAllDayRecords() to getBabyProfile()
    suspend fun importDayRecords(records: List<DayRecord>, strategy: ImportStrategy)
    /**
     * Atomically commits restored records and optional baby profile in a single transaction.
     * When [profile] is `null` and [clearProfile] is `true` under [ImportStrategy.REPLACE_ALL],
     * the existing baby profile row is deleted inside the same transaction.
     * Callers (`BackupZipUseCase`) are responsible for recording `lastDataChangeEpochMs`
     * atomically alongside restored settings.
     */
    suspend fun restoreBackupSnapshot(
        records: List<DayRecord>,
        strategy: ImportStrategy,
        profile: BabyProfile?,
        clearProfile: Boolean = false,
    )
    /** Atomically rolls back records and baby profile to an exact pre-restore snapshot. */
    suspend fun restoreExactSnapshot(
        records: List<DayRecord>,
        profile: BabyProfile?,
    )
    suspend fun getLatestActualWeightBefore(date: LocalDate): WeightDisplay?
    suspend fun getLatestActualHeightBefore(date: LocalDate): HeightDisplay?
    suspend fun getSlotCountForDay(date: LocalDate): Int
    suspend fun saveDayRecord(record: DayRecord)
    suspend fun addFeedingSlot(slot: FeedingSlot): Long
    suspend fun updateFeedingSlot(slot: FeedingSlot)
    suspend fun deleteFeedingSlot(slotId: Long)
    /** Permanently deletes all daily records, feeding slots, and the stored baby profile. */
    suspend fun clearAllData()
}

/** Birth-date baseline measurements paired with the baby's profile. */
data class BirthMeasurements(
    val birthWeight: WeightDisplay? = null,
    val birthHeight: HeightDisplay? = null,
)

/**
 * Observes the baby's profile paired with the actual weight and height recorded on the baby's birth date.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun DayOneRepository.observeBabyProfileWithBirthMeasurements(): Flow<Pair<BabyProfile?, BirthMeasurements>> =
    observeBabyProfile()
        .distinctUntilChanged()
        .flatMapLatest { profile ->
            val birthDate = profile?.birthDate
            if (birthDate == null) {
                flowOf(profile to BirthMeasurements())
            } else {
                observeDayRecord(birthDate)
                    .map { record ->
                        BirthMeasurements(
                            birthWeight = record?.actualWeightDisplay,
                            birthHeight = record?.actualHeightDisplay,
                        )
                    }
                    .distinctUntilChanged()
                    .map { measurements -> profile to measurements }
            }
        }
        .distinctUntilChanged()

/**
 * Observes the baby's profile paired with the actual weight recorded on the baby's birth date.
 *
 * Subscribes to [DayOneRepository.observeBabyProfile] once and only re-queries the birth-date
 * record when [BabyProfile.birthDate] changes, preventing duplicate upstream subscriptions across
 * ViewModels.
 *
 * @return A [Flow] emitting the latest `(BabyProfile?, WeightDisplay?)` pair.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun DayOneRepository.observeBabyProfileWithBirthWeight(): Flow<Pair<BabyProfile?, WeightDisplay?>> =
    observeBabyProfile()
        .distinctUntilChanged()
        .flatMapLatest { profile ->
            val birthDate = profile?.birthDate
            if (birthDate == null) {
                flowOf(profile to null)
            } else {
                observeDayRecord(birthDate)
                    .map { it?.actualWeightDisplay }
                    .distinctUntilChanged()
                    .map { birthWeight -> profile to birthWeight }
            }
        }
        .distinctUntilChanged()
