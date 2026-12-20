package com.dayone.app

import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.usecase.ManageFeedingSlotUseCase
import com.dayone.app.domain.usecase.SlotResult
import com.dayone.app.domain.validation.ValidationError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ManageFeedingSlotUseCaseTest {

    private val day = LocalDate.of(2026, 12, 11)

    @Test
    fun `allows adding more than 10 feeding slots on the same day while preserving sorting and ml totals`() = runTest {
        val repo = FakeDayOneRepository()
        val useCase = ManageFeedingSlotUseCase(repo)

        val times = listOf(1300, 60, 900, 120, 720, 180, 1100, 240, 600, 300, 1400, 420, 840, 480, 540)
        times.forEachIndexed { idx, minutes ->
            val result = useCase.addSlot(
                FeedingSlot(
                    dayDate = day,
                    timeMinutesOfDay = minutes,
                    feedingType = if (idx % 2 == 0) FeedingType.BREAST else FeedingType.MIXED,
                    amountMl = if (idx % 2 == 0) null else 20 + idx,
                ),
            )
            assertEquals(SlotResult.Success, result)
        }

        assertEquals(15, repo.getSlotCountForDay(day))
        val record = repo.observeDayRecord(day).first()!!
        assertEquals(times.sorted(), record.feedingSlots.map { it.timeMinutesOfDay })
        val expectedMl = times.indices.filter { it % 2 != 0 }.sumOf { 20 + it }
        assertEquals(expectedMl, record.supplementMl)
    }

    @Test
    fun `allows adding slots across multiple days without any per-day cap`() = runTest {
        val repo = FakeDayOneRepository()
        val useCase = ManageFeedingSlotUseCase(repo)

        repeat(12) { idx ->
            val result = useCase.addSlot(
                FeedingSlot(
                    dayDate = day,
                    timeMinutesOfDay = 60 + idx * 60,
                    feedingType = FeedingType.BREAST,
                ),
            )
            assertEquals(SlotResult.Success, result)
        }

        val nextDay = day.plusDays(1)
        val result = useCase.addSlot(
            FeedingSlot(
                dayDate = nextDay,
                timeMinutesOfDay = 480,
                feedingType = FeedingType.MIXED,
                amountMl = 40,
            ),
        )
        assertEquals(SlotResult.Success, result)
        assertEquals(12, repo.getSlotCountForDay(day))
        assertEquals(1, repo.getSlotCountForDay(nextDay))
    }

    @Test
    fun `allows updating and deleting slots when day has more than 10 slots`() = runTest {
        val repo = FakeDayOneRepository()
        val useCase = ManageFeedingSlotUseCase(repo)

        repeat(12) { idx ->
            useCase.addSlot(
                FeedingSlot(
                    dayDate = day,
                    timeMinutesOfDay = 60 + idx * 60,
                    feedingType = FeedingType.BREAST,
                ),
            )
        }

        val result = useCase.updateSlot(
            FeedingSlot(
                id = 1L,
                dayDate = day,
                timeMinutesOfDay = 90,
                feedingType = FeedingType.MIXED,
                amountMl = 25,
                note = "Διορθωμένο",
            ),
        )
        assertEquals(SlotResult.Success, result)
        assertEquals(12, repo.getSlotCountForDay(day))
        val updatedRecord = repo.observeDayRecord(day).first()!!
        assertEquals(25, updatedRecord.supplementMl)
        assertEquals("Διορθωμένο", updatedRecord.feedingSlots.first { it.id == 1L }.note)

        useCase.deleteSlot(1L)
        assertEquals(11, repo.getSlotCountForDay(day))
        assertEquals(0, repo.observeDayRecord(day).first()!!.supplementMl)
    }

    @Test
    fun `rejects negative slot amountMl and invalid timeMinutesOfDay`() = runTest {
        val repo = FakeDayOneRepository()
        val useCase = ManageFeedingSlotUseCase(repo)

        val negativeAmount = useCase.addSlot(
            FeedingSlot(
                dayDate = day,
                timeMinutesOfDay = 500,
                feedingType = FeedingType.SUPPLEMENT,
                amountMl = -10,
            ),
        )
        assertEquals(SlotResult.Error(ValidationError.NEGATIVE_SLOT_AMOUNT_ML), negativeAmount)

        val invalidTimeLow = useCase.addSlot(
            FeedingSlot(
                dayDate = day,
                timeMinutesOfDay = -1,
                feedingType = FeedingType.BREAST,
            ),
        )
        assertEquals(SlotResult.Error(ValidationError.INVALID_TIME_MINUTES), invalidTimeLow)

        val invalidTimeHigh = useCase.addSlot(
            FeedingSlot(
                dayDate = day,
                timeMinutesOfDay = 1440,
                feedingType = FeedingType.BREAST,
            ),
        )
        assertEquals(SlotResult.Error(ValidationError.INVALID_TIME_MINUTES), invalidTimeHigh)
        assertTrue(repo.getSlotCountForDay(day) == 0)
    }

    @Test
    fun `rejects slot amount over 500 ml and daily total over 2000 ml on add and update`() = runTest {
        val repo = FakeDayOneRepository()
        val useCase = ManageFeedingSlotUseCase(repo)

        // Single slot > 500 ml rejected
        val tooHighSingle = useCase.addSlot(
            FeedingSlot(
                dayDate = day,
                timeMinutesOfDay = 120,
                feedingType = FeedingType.SUPPLEMENT,
                amountMl = 501,
            ),
        )
        assertEquals(SlotResult.Error(ValidationError.SLOT_AMOUNT_ML_TOO_HIGH), tooHighSingle)
        assertEquals(0, repo.getSlotCountForDay(day))

        // 4 x 500 ml = 2000 ml succeeds
        repeat(4) { idx ->
            val res = useCase.addSlot(
                FeedingSlot(
                    dayDate = day,
                    timeMinutesOfDay = 120 + idx * 240,
                    feedingType = FeedingType.SUPPLEMENT,
                    amountMl = 500,
                ),
            )
            assertEquals(SlotResult.Success, res)
        }
        assertEquals(2000, repo.observeDayRecord(day).first()!!.supplementMl)

        // Adding 1 ml pushes total to 2001 ml -> rejected
        val overDailyCap = useCase.addSlot(
            FeedingSlot(
                dayDate = day,
                timeMinutesOfDay = 1200,
                feedingType = FeedingType.MIXED,
                amountMl = 1,
            ),
        )
        assertEquals(SlotResult.Error(ValidationError.DAILY_SUPPLEMENT_ML_TOO_HIGH), overDailyCap)
        assertEquals(4, repo.getSlotCountForDay(day))

        // Adding a breast-only slot (null ml) still succeeds
        val breastOnly = useCase.addSlot(
            FeedingSlot(
                dayDate = day,
                timeMinutesOfDay = 1200,
                feedingType = FeedingType.BREAST,
                amountMl = null,
            ),
        )
        assertEquals(SlotResult.Success, breastOnly)

        // Updating a slot to 501 ml fails
        val existingSlot = repo.observeDayRecord(day).first()!!.feedingSlots.first { it.amountMl == 500 }
        assertEquals(
            SlotResult.Error(ValidationError.SLOT_AMOUNT_ML_TOO_HIGH),
            useCase.updateSlot(existingSlot.copy(amountMl = 501)),
        )

        // Updating the breast-only slot to 1 ml pushes total to 2001 ml -> fails
        val breastSlot = repo.observeDayRecord(day).first()!!.feedingSlots.first { it.feedingType == FeedingType.BREAST }
        assertEquals(
            SlotResult.Error(ValidationError.DAILY_SUPPLEMENT_ML_TOO_HIGH),
            useCase.updateSlot(breastSlot.copy(feedingType = FeedingType.MIXED, amountMl = 1)),
        )

        // Updating an existing 500 ml slot to 500 ml (same) or 450 ml (lower) succeeds
        assertEquals(SlotResult.Success, useCase.updateSlot(existingSlot.copy(amountMl = 500)))
        assertEquals(SlotResult.Success, useCase.updateSlot(existingSlot.copy(amountMl = 450)))
        assertEquals(1950, repo.observeDayRecord(day).first()!!.supplementMl)
    }

    @Test
    fun `enforces max slot note length 500 and max 48 slots per day`() = runTest {
        val repo = FakeDayOneRepository()
        val useCase = ManageFeedingSlotUseCase(repo)

        // Note length 500 succeeds; 501 fails
        assertEquals(
            SlotResult.Success,
            useCase.addSlot(
                FeedingSlot(
                    dayDate = day,
                    timeMinutesOfDay = 10,
                    feedingType = FeedingType.BREAST,
                    note = "α".repeat(500),
                ),
            ),
        )
        assertEquals(
            SlotResult.Error(ValidationError.SLOT_NOTE_TOO_LONG),
            useCase.addSlot(
                FeedingSlot(
                    dayDate = day,
                    timeMinutesOfDay = 20,
                    feedingType = FeedingType.BREAST,
                    note = "α".repeat(501),
                ),
            ),
        )

        // Fill up to 48 slots total
        for (i in 1 until 48) {
            assertEquals(
                SlotResult.Success,
                useCase.addSlot(
                    FeedingSlot(
                        dayDate = day,
                        timeMinutesOfDay = (i * 25) % 1440,
                        feedingType = FeedingType.BREAST,
                    ),
                ),
            )
        }
        assertEquals(48, repo.getSlotCountForDay(day))

        // 49th slot is rejected
        assertEquals(
            SlotResult.Error(ValidationError.TOO_MANY_SLOTS_PER_DAY),
            useCase.addSlot(
                FeedingSlot(
                    dayDate = day,
                    timeMinutesOfDay = 1430,
                    feedingType = FeedingType.BREAST,
                ),
            ),
        )
        assertEquals(48, repo.getSlotCountForDay(day))
    }
}
