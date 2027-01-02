package com.dayone.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dayone.app.data.local.DayOneDatabase
import com.dayone.app.data.local.entity.DayRecordEntity
import com.dayone.app.data.local.entity.FeedingSlotEntity
import com.dayone.app.data.repository.DayOneRepositoryImpl
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.spreadsheet.ImportStrategy
import com.dayone.app.domain.validation.DuplicateFeedingSlotTimeException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * Instrumented Room DAO and [DayOneRepositoryImpl] verification covering profile persistence,
 * derived feeding aggregates, weight lookups, import strategies, and full data reset.
 */
@RunWith(AndroidJUnit4::class)
class DayOneDaoRepositoryTest {

    private lateinit var database: DayOneDatabase
    private lateinit var repository: DayOneRepositoryImpl

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, DayOneDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = DayOneRepositoryImpl(database.dayOneDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun feedingSlotCrud_updatesDerivedBreastMilkSupplementAndKpi() = runTest {
        val date = LocalDate.of(2026, 12, 15)

        val breastId = repository.addFeedingSlot(
            FeedingSlot(
                id = 0L,
                dayDate = date,
                timeMinutesOfDay = 8 * 60,
                feedingType = FeedingType.BREAST,
                note = "αριστερό",
            ),
        )
        val suppId = repository.addFeedingSlot(
            FeedingSlot(
                id = 0L,
                dayDate = date,
                timeMinutesOfDay = 11 * 60,
                feedingType = FeedingType.SUPPLEMENT,
                amountMl = 60,
            ),
        )

        var record = repository.observeDayRecord(date).first()
        assertNotNull(record)
        assertTrue(record!!.hasBreastMilk)
        assertEquals(60, record.supplementMl)
        assertEquals(30f, record.supplementPerFeedingMl!!, 0.01f)

        repository.updateFeedingSlot(
            FeedingSlot(
                id = suppId,
                dayDate = date,
                timeMinutesOfDay = 11 * 60,
                feedingType = FeedingType.SUPPLEMENT,
                amountMl = 100,
            ),
        )
        record = repository.observeDayRecord(date).first()!!
        assertEquals(100, record.supplementMl)
        assertEquals(50f, record.supplementPerFeedingMl!!, 0.01f)

        repository.deleteFeedingSlot(breastId)
        record = repository.observeDayRecord(date).first()!!
        assertFalse(record.hasBreastMilk)
        assertEquals(100, record.supplementMl)
        assertEquals(100f, record.supplementPerFeedingMl!!, 0.01f)
    }

    @Test
    fun latestActualWeightBefore_importStrategies_andClearAllData() = runTest {
        val d1 = LocalDate.of(2026, 12, 10)
        val d2 = LocalDate.of(2026, 12, 11)
        val d3 = LocalDate.of(2026, 12, 12)

        repository.saveBabyProfile(
            BabyProfile(
                name = "Ελένη",
                gender = BabyGender.GIRL,
                birthDate = d1,
                isOnboardingCompleted = true,
            ),
        )
        repository.importDayRecords(
            records = listOf(
                DayRecord(date = d1, urineCount = 4, stoolCount = 1, weightGrams = 3200f, isActualWeightMeasurement = true),
                DayRecord(date = d2, urineCount = 5, stoolCount = 2),
            ),
            strategy = ImportStrategy.REPLACE_ALL,
        )

        val priorWeight = repository.getLatestActualWeightBefore(d3)
        assertNotNull(priorWeight)
        assertEquals(3200f, priorWeight!!.grams, 0.01f)
        assertEquals(d1, priorWeight.measuredOnDate)

        // MERGE_UPSERT updates d2 and adds d3 while keeping d1 intact
        repository.importDayRecords(
            records = listOf(
                DayRecord(date = d2, urineCount = 8, stoolCount = 3),
                DayRecord(date = d3, urineCount = 6, stoolCount = 2),
            ),
            strategy = ImportStrategy.MERGE_UPSERT,
        )
        val merged = repository.getAllDayRecords()
        assertEquals(listOf(d1, d2, d3), merged.map { it.date })
        assertEquals(8, merged[1].urineCount)

        // REPLACE_ALL keeps only incoming rows
        repository.importDayRecords(
            records = listOf(DayRecord(date = d3, urineCount = 7, stoolCount = 2)),
            strategy = ImportStrategy.REPLACE_ALL,
        )
        assertEquals(listOf(d3), repository.getAllDayRecords().map { it.date })

        // clearAllData wipes records, slots, and profile
        repository.clearAllData()
        assertTrue(repository.getAllDayRecords().isEmpty())
        assertNull(repository.getBabyProfile())
    }

    @Test
    fun repository_rejectsFutureWrites_andCompletingMissingDobPreservesHistory() = runTest {
        val zone = java.time.ZoneId.of("Europe/Athens")
        val fixedClock = java.time.Clock.fixed(java.time.Instant.parse("2026-12-26T09:30:00Z"), zone)
        val today = LocalDate.of(2026, 12, 26)
        val guardedRepo = DayOneRepositoryImpl(database.dayOneDao(), clock = fixedClock)

        var futureBirthFailed = false
        try {
            guardedRepo.saveBabyProfile(BabyProfile(birthDate = today.plusDays(1), isOnboardingCompleted = true))
        } catch (_: IllegalArgumentException) {
            futureBirthFailed = true
        }
        assertTrue(futureBirthFailed)

        var futureRecordFailed = false
        try {
            guardedRepo.saveDayRecord(DayRecord(date = today.plusDays(1), urineCount = 1))
        } catch (_: IllegalArgumentException) {
            futureRecordFailed = true
        }
        assertTrue(futureRecordFailed)

        var futureSlotFailed = false
        try {
            guardedRepo.addFeedingSlot(
                FeedingSlot(dayDate = today, timeMinutesOfDay = 11 * 60 + 31, feedingType = FeedingType.BREAST),
            )
        } catch (_: IllegalArgumentException) {
            futureSlotFailed = true
        }
        assertTrue(futureSlotFailed)

        // Upgrade scenario: existing profile without DOB + historical records
        val historicalDate = LocalDate.of(2026, 12, 15)
        guardedRepo.saveBabyProfile(BabyProfile(name = "Μαρία", gender = BabyGender.GIRL, birthDate = null, isOnboardingCompleted = true))
        guardedRepo.addFeedingSlot(FeedingSlot(dayDate = historicalDate, timeMinutesOfDay = 9 * 60, feedingType = FeedingType.BREAST))

        // Completing DOB must preserve all historical records intact
        guardedRepo.saveBabyProfile(
            BabyProfile(name = "Μαρία", gender = BabyGender.GIRL, birthDate = LocalDate.of(2026, 12, 1), isOnboardingCompleted = true),
        )
        assertEquals(LocalDate.of(2026, 12, 1), guardedRepo.getBabyProfile()?.birthDate)
        assertEquals(1, guardedRepo.getAllDayRecords().size)
        assertEquals(1, guardedRepo.getSlotCountForDay(historicalDate))
    }

    @Test
    fun repository_persistsHeightMm_looksUpLatestActual_andRejectsInvalidOrFutureHeight() = runTest {
        val zone = java.time.ZoneId.of("Europe/Athens")
        val fixedClock = java.time.Clock.fixed(java.time.Instant.parse("2026-12-26T09:30:00Z"), zone)
        val today = LocalDate.of(2026, 12, 26)
        val d1 = today.minusDays(10)
        val d2 = today.minusDays(5)
        val guardedRepo = DayOneRepositoryImpl(database.dayOneDao(), clock = fixedClock)

        guardedRepo.saveDayRecord(DayRecord(date = d1, heightMm = 520, isActualHeightMeasurement = true))
        guardedRepo.saveDayRecord(DayRecord(date = d2, heightMm = 1050, isActualHeightMeasurement = true))

        val priorBeforeToday = guardedRepo.getLatestActualHeightBefore(today)
        assertNotNull(priorBeforeToday)
        assertEquals(1050, priorBeforeToday!!.heightMm)
        assertEquals(d2, priorBeforeToday.measuredOnDate)

        val priorBeforeD2 = guardedRepo.getLatestActualHeightBefore(d2)
        assertNotNull(priorBeforeD2)
        assertEquals(520, priorBeforeD2!!.heightMm)
        assertEquals(d1, priorBeforeD2.measuredOnDate)

        var tooLowFailed = false
        try {
            guardedRepo.saveDayRecord(DayRecord(date = today, heightMm = 50, isActualHeightMeasurement = true))
        } catch (_: IllegalArgumentException) {
            tooLowFailed = true
        }
        assertTrue(tooLowFailed)

        var tooHighFailed = false
        try {
            guardedRepo.saveDayRecord(DayRecord(date = today, heightMm = 2500, isActualHeightMeasurement = true))
        } catch (_: IllegalArgumentException) {
            tooHighFailed = true
        }
        assertTrue(tooHighFailed)

        var futureHeightFailed = false
        try {
            guardedRepo.saveDayRecord(DayRecord(date = today.plusDays(1), heightMm = 530, isActualHeightMeasurement = true))
        } catch (_: IllegalArgumentException) {
            futureHeightFailed = true
        }
        assertTrue(futureHeightFailed)
    }

    @Test
    fun repository_rejectsBreastMlWrites_andSafelyReadsLegacyBreastMlRow() = runTest {
        val date = LocalDate.of(2026, 12, 18)

        var addFailed = false
        try {
            repository.addFeedingSlot(
                FeedingSlot(
                    dayDate = date,
                    timeMinutesOfDay = 8 * 60,
                    feedingType = FeedingType.BREAST,
                    amountMl = 30,
                ),
            )
        } catch (_: IllegalArgumentException) {
            addFailed = true
        }
        assertTrue(addFailed)

        val validId = repository.addFeedingSlot(
            FeedingSlot(
                dayDate = date,
                timeMinutesOfDay = 9 * 60,
                feedingType = FeedingType.SUPPLEMENT,
                amountMl = 40,
            ),
        )
        var updateFailed = false
        try {
            repository.updateFeedingSlot(
                FeedingSlot(
                    id = validId,
                    dayDate = date,
                    timeMinutesOfDay = 9 * 60,
                    feedingType = FeedingType.BREAST,
                    amountMl = 40,
                ),
            )
        } catch (_: IllegalArgumentException) {
            updateFailed = true
        }
        assertTrue(updateFailed)

        // Simulate legacy DB row stored with BREAST + non-null amountMl = 45
        val dao = database.dayOneDao()
        val legacyDate = LocalDate.of(2026, 12, 17)
        dao.insertDayIfAbsent(DayRecordEntity(date = legacyDate.toString(), supplementMl = 45))
        dao.insertFeedingSlot(
            FeedingSlotEntity(
                dayDate = legacyDate.toString(),
                timeMinutesOfDay = 10 * 60,
                feedingType = FeedingType.BREAST.name,
                amountMl = 45,
            ),
        )
        dao.syncDaySupplementMl(legacyDate.toString())

        val loaded = repository.observeDayRecord(legacyDate).first()
        assertNotNull(loaded)
        assertNull(loaded!!.feedingSlots.single().amountMl)
        assertEquals(0, loaded.supplementMl)
        val rawEntity = dao.observeDayWithSlots(legacyDate.toString()).first()!!.dayRecord
        assertEquals(0, rawEntity.supplementMl)
    }

    @Test
    fun observeLatestStoolDateBefore_returnsLatestPositiveStoolStrictlyBeforeTargetDate() = runTest {
        val d1 = LocalDate.of(2026, 12, 10)
        val d2 = LocalDate.of(2026, 12, 12)
        val d3 = LocalDate.of(2026, 12, 14)
        val d4 = LocalDate.of(2026, 12, 15)
        val d5 = LocalDate.of(2026, 12, 17)

        repository.saveDayRecord(DayRecord(date = d1, stoolCount = 1))
        repository.saveDayRecord(DayRecord(date = d2, stoolCount = 0))
        repository.saveDayRecord(DayRecord(date = d3, stoolCount = 2))
        repository.saveDayRecord(DayRecord(date = d4, stoolCount = 0))
        repository.saveDayRecord(DayRecord(date = d5, stoolCount = 3))

        assertNull(repository.observeLatestStoolDateBefore(d1).first())
        assertEquals(d1, repository.observeLatestStoolDateBefore(d2).first())
        assertEquals(d1, repository.observeLatestStoolDateBefore(d3).first())
        assertEquals(d3, repository.observeLatestStoolDateBefore(d4).first())
        assertEquals(d3, repository.observeLatestStoolDateBefore(d5).first())
        assertEquals(d5, repository.observeLatestStoolDateBefore(d5.plusDays(1)).first())
    }

    @Test
    fun repository_rejectsDuplicateActiveSlotTime_allowsEditSelfAndPostSoftDeleteReuse() = runTest {
        val date = LocalDate.of(2026, 12, 19)
        val nextDate = date.plusDays(1)

        val slotA = repository.addFeedingSlot(
            FeedingSlot(
                dayDate = date,
                timeMinutesOfDay = 9 * 60 + 30,
                feedingType = FeedingType.BREAST,
                note = "α",
            ),
        )
        val slotB = repository.addFeedingSlot(
            FeedingSlot(
                dayDate = date,
                timeMinutesOfDay = 11 * 60,
                feedingType = FeedingType.SUPPLEMENT,
                amountMl = 60,
            ),
        )

        // Duplicate active add at 09:30 throws DuplicateFeedingSlotTimeException
        var duplicateAddThrew = false
        try {
            repository.addFeedingSlot(
                FeedingSlot(
                    dayDate = date,
                    timeMinutesOfDay = 9 * 60 + 30,
                    feedingType = FeedingType.MIXED,
                    amountMl = 30,
                ),
            )
        } catch (_: DuplicateFeedingSlotTimeException) {
            duplicateAddThrew = true
        }
        assertTrue(duplicateAddThrew)
        assertEquals(2, repository.getSlotCountForDay(date))

        // Self-update at 09:30 changing type/ml/note succeeds
        repository.updateFeedingSlot(
            FeedingSlot(
                id = slotA,
                dayDate = date,
                timeMinutesOfDay = 9 * 60 + 30,
                feedingType = FeedingType.MIXED,
                amountMl = 45,
                note = "ενημερωμένο",
            ),
        )

        // Moving slotA onto slotB's exact minute (11:00) throws
        var duplicateUpdateThrew = false
        try {
            repository.updateFeedingSlot(
                FeedingSlot(
                    id = slotA,
                    dayDate = date,
                    timeMinutesOfDay = 11 * 60,
                    feedingType = FeedingType.MIXED,
                    amountMl = 45,
                ),
            )
        } catch (_: DuplicateFeedingSlotTimeException) {
            duplicateUpdateThrew = true
        }
        assertTrue(duplicateUpdateThrew)

        // Same minute on a different calendar date succeeds
        val otherDayId = repository.addFeedingSlot(
            FeedingSlot(
                dayDate = nextDate,
                timeMinutesOfDay = 9 * 60 + 30,
                feedingType = FeedingType.BREAST,
            ),
        )
        assertTrue(otherDayId > 0L)

        // Soft-deleting slotA preserves the tombstone yet allows reusing 09:30 (Undo / re-add)
        repository.deleteFeedingSlot(slotA)
        val syncSnapshot = repository.getSyncDatabaseSnapshot("device-test")
        assertTrue(syncSnapshot.feedings.any { it.meta.isDeleted && it.timeMinutesOfDay == 9 * 60 + 30 })

        val reAddedId = repository.addFeedingSlot(
            FeedingSlot(
                dayDate = date,
                timeMinutesOfDay = 9 * 60 + 30,
                feedingType = FeedingType.SUPPLEMENT,
                amountMl = 90,
            ),
        )
        assertTrue(reAddedId > 0L)
        assertEquals(2, repository.getSlotCountForDay(date))
        assertEquals(150, repository.observeDayRecord(date).first()!!.supplementMl)
        assertTrue(repository.observeDayRecord(date).first()!!.feedingSlots.any { it.id == slotB })
    }
}
