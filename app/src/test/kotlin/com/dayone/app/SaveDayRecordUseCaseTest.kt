package com.dayone.app

import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.usecase.ManageFeedingSlotUseCase
import com.dayone.app.domain.usecase.SaveDayRecordUseCase
import com.dayone.app.domain.usecase.SaveRecordResult
import com.dayone.app.domain.validation.ValidationError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SaveDayRecordUseCaseTest {

    private val day = LocalDate.of(2026, 12, 11)

    @Test
    fun `rejects negative urine stool and non-positive weight`() = runTest {
        val repo = FakeDayOneRepository()
        val useCase = SaveDayRecordUseCase(repo)

        assertEquals(
            SaveRecordResult.Error(ValidationError.NEGATIVE_URINE_COUNT),
            useCase(DayRecord(date = day, urineCount = -1)),
        )
        assertEquals(
            SaveRecordResult.Error(ValidationError.NEGATIVE_STOOL_COUNT),
            useCase(DayRecord(date = day, stoolCount = -1)),
        )
        assertEquals(
            SaveRecordResult.Error(ValidationError.INVALID_WEIGHT_GRAMS),
            useCase(DayRecord(date = day, weightGrams = 0f)),
        )
        assertEquals(
            SaveRecordResult.Error(ValidationError.INVALID_WEIGHT_GRAMS),
            useCase(DayRecord(date = day, weightGrams = -3200f)),
        )
    }

    @Test
    fun `rejects out-of-bounds urine stool weight and daily supplement while accepting boundaries`() = runTest {
        val repo = FakeDayOneRepository()
        val useCase = SaveDayRecordUseCase(repo)

        // Upper bounds rejections
        assertEquals(
            SaveRecordResult.Error(ValidationError.URINE_COUNT_TOO_HIGH),
            useCase(DayRecord(date = day, urineCount = 41)),
        )
        assertEquals(
            SaveRecordResult.Error(ValidationError.STOOL_COUNT_TOO_HIGH),
            useCase(DayRecord(date = day, stoolCount = 41)),
        )
        assertEquals(
            SaveRecordResult.Error(ValidationError.INVALID_WEIGHT_GRAMS),
            useCase(DayRecord(date = day, weightGrams = 249f)),
        )
        assertEquals(
            SaveRecordResult.Error(ValidationError.INVALID_WEIGHT_GRAMS),
            useCase(DayRecord(date = day, weightGrams = 25001f)),
        )
        assertEquals(
            SaveRecordResult.Error(ValidationError.INVALID_WEIGHT_GRAMS),
            useCase(DayRecord(date = day, weightGrams = Float.NaN)),
        )
        assertEquals(
            SaveRecordResult.Error(ValidationError.SLOT_AMOUNT_ML_TOO_HIGH),
            useCase(
                DayRecord(
                    date = day,
                    feedingSlots = listOf(
                        FeedingSlot(dayDate = day, timeMinutesOfDay = 120, feedingType = FeedingType.SUPPLEMENT, amountMl = 501),
                    ),
                ),
            ),
        )
        assertEquals(
            SaveRecordResult.Error(ValidationError.DAILY_SUPPLEMENT_ML_TOO_HIGH),
            useCase(
                DayRecord(
                    date = day,
                    feedingSlots = (0 until 5).map { idx ->
                        FeedingSlot(
                            id = idx + 1L,
                            dayDate = day,
                            timeMinutesOfDay = 60 + idx * 120,
                            feedingType = FeedingType.SUPPLEMENT,
                            amountMl = 450,
                        )
                    },
                ),
            ),
        )

        // Exact boundary values succeed
        assertEquals(
            SaveRecordResult.Success,
            useCase(
                DayRecord(
                    date = day,
                    urineCount = 40,
                    stoolCount = 40,
                    weightGrams = 250f,
                    feedingSlots = (0 until 4).map { idx ->
                        FeedingSlot(
                            id = idx + 1L,
                            dayDate = day,
                            timeMinutesOfDay = 60 + idx * 180,
                            feedingType = FeedingType.SUPPLEMENT,
                            amountMl = 500,
                        )
                    },
                ),
            ),
        )
        assertEquals(
            SaveRecordResult.Success,
            useCase(DayRecord(date = day.plusDays(1), weightGrams = 25000f)),
        )
        // Extremely premature infant weight (e.g. 420 g) is accepted
        assertEquals(
            SaveRecordResult.Success,
            useCase(DayRecord(date = day.plusDays(2), weightGrams = 420f)),
        )
        // Too many slots (> 48) rejected
        assertEquals(
            SaveRecordResult.Error(ValidationError.TOO_MANY_SLOTS_PER_DAY),
            useCase(
                DayRecord(
                    date = day.plusDays(3),
                    feedingSlots = (0 until 49).map { idx ->
                        FeedingSlot(
                            id = idx + 1L,
                            dayDate = day.plusDays(3),
                            timeMinutesOfDay = (idx * 20) % 1440,
                            feedingType = FeedingType.BREAST,
                        )
                    },
                ),
            ),
        )
    }

    @Test
    fun `sets isActualWeightMeasurement true only when positive weightGrams is provided`() = runTest {
        val repo = FakeDayOneRepository()
        val useCase = SaveDayRecordUseCase(repo)

        val resWithWeight = useCase(
            DayRecord(
                date = day,
                urineCount = 6,
                stoolCount = 2,
                weightGrams = 3420f,
                isActualWeightMeasurement = false, // sanitized by use case
            ),
        )
        assertEquals(SaveRecordResult.Success, resWithWeight)
        val saved = repo.observeDayRecord(day).first()!!
        assertTrue(saved.isActualWeightMeasurement)
        assertEquals(3420f, saved.weightGrams)

        val nextDay = day.plusDays(1)
        val resWithoutWeight = useCase(
            DayRecord(
                date = nextDay,
                urineCount = 4,
                weightGrams = null,
                isActualWeightMeasurement = true, // sanitized by use case
            ),
        )
        assertEquals(SaveRecordResult.Success, resWithoutWeight)
        val savedNext = repo.observeDayRecord(nextDay).first()!!
        assertFalse(savedNext.isActualWeightMeasurement)
    }

    @Test
    fun `saving day record preserves derived supplementMl from existing feeding slots`() = runTest {
        val repo = FakeDayOneRepository()
        val manageSlot = ManageFeedingSlotUseCase(repo)
        val saveRecord = SaveDayRecordUseCase(repo)

        manageSlot.addSlot(
            FeedingSlot(
                dayDate = day,
                timeMinutesOfDay = 137,
                feedingType = FeedingType.SUPPLEMENT,
                amountMl = 60,
            ),
        )
        manageSlot.addSlot(
            FeedingSlot(
                dayDate = day,
                timeMinutesOfDay = 403,
                feedingType = FeedingType.MIXED,
                amountMl = 30,
            ),
        )

        val res = saveRecord(
            DayRecord(
                date = day,
                urineCount = 4,
            ),
        )
        assertEquals(SaveRecordResult.Success, res)
        val saved = repo.observeDayRecord(day).first()!!
        assertEquals(90, saved.supplementMl)
    }
}
