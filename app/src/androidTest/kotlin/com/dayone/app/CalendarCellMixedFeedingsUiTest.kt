package com.dayone.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.ui.calendar.CalendarScreen
import com.dayone.app.ui.calendar.CalendarUiState
import com.dayone.app.ui.calendar.buildCalendarUiState
import com.dayone.app.ui.theme.DayOneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.YearMonth

@RunWith(AndroidJUnit4::class)
class CalendarCellMixedFeedingsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val resolveWeight = ResolveWeightCarryForwardUseCase()

    private fun renderCalendar(
        uiState: CalendarUiState,
        widthDp: Int? = null,
        fontScale: Float? = null,
    ) {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            val effectiveDensity = if (fontScale != null) {
                Density(density = baseDensity.density, fontScale = fontScale)
            } else {
                baseDensity
            }
            CompositionLocalProvider(LocalDensity provides effectiveDensity) {
                DayOneTheme {
                    val modifier = if (widthDp != null) Modifier.width(widthDp.dp) else Modifier
                    Box(modifier = modifier) {
                        CalendarScreen(
                            uiState = uiState,
                            isDarkTheme = false,
                            onToggleTheme = {},
                            onPreviousMonth = {},
                            onNextMonth = {},
                            onGoToToday = {},
                            onDayClick = {},
                            onToggleSelectionMode = {},
                            onStartSelectionWithDate = {},
                            onToggleDateSelection = {},
                            onSetDateSelected = { _, _ -> },
                            onClearSelection = {},
                            onOpenTimeSeries = {},
                            onOpenBabyProfile = {},
                            onOpenGoogleSheetsSync = {},
                        )
                    }
                }
            }
        }
    }

    private fun twoDigitMixedUiState(): CalendarUiState {
        val month = YearMonth.of(2026, 12)
        val date = LocalDate.of(2026, 12, 18)
        val slots = List(10) { idx ->
            FeedingSlot(
                id = idx + 1L,
                dayDate = date,
                timeMinutesOfDay = idx * 60,
                feedingType = FeedingType.MIXED,
                amountMl = if (idx == 0) 285 else 0,
            )
        } + listOf(
            FeedingSlot(id = 11L, dayDate = date, timeMinutesOfDay = 700, feedingType = FeedingType.BREAST),
            FeedingSlot(id = 12L, dayDate = date, timeMinutesOfDay = 800, feedingType = FeedingType.BREAST),
        )
        return buildCalendarUiState(
            month = month,
            today = date,
            records = listOf(
                DayRecord(
                    date = date,
                    weightGrams = 3450f,
                    isActualWeightMeasurement = true,
                    feedingSlots = slots,
                ),
            ),
            priorWeight = null,
            babyProfile = null,
            resolveWeightCarryForward = resolveWeight,
        )
    }

    private fun assertSingleLineNoHeightOverflow(label: String): TextLayoutResult {
        val node = composeRule.onNodeWithText(label, useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        val actionInvoked = node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
            .action?.invoke(layouts) == true
        assertTrue("Expected GetTextLayoutResult action to succeed for '$label'", actionInvoked)
        assertTrue("Expected non-empty TextLayoutResult for '$label'", layouts.isNotEmpty())
        val layout = layouts.first()
        assertEquals(label, layout.layoutInput.text.text)
        assertEquals("Expected '$label' to stay strictly on 1 line", 1, layout.lineCount)
        assertTrue(
            "Expected '$label' without vertical overflow (didOverflowHeight=${layout.didOverflowHeight})",
            !layout.didOverflowHeight,
        )
        return layout
    }

    @Test
    fun calendarScreen_displaysTwoLineFeedingBreakdownAndAccessibleDescription() {
        val month = YearMonth.of(2026, 12)
        val mixedDate = LocalDate.of(2026, 12, 14)
        val breastOnlyDate = LocalDate.of(2026, 12, 15)

        val mixedSlots = listOf(
            FeedingSlot(1L, mixedDate, 60, FeedingType.BREAST),
            FeedingSlot(2L, mixedDate, 120, FeedingType.BREAST),
            FeedingSlot(3L, mixedDate, 180, FeedingType.SUPPLEMENT, amountMl = 90),
            FeedingSlot(4L, mixedDate, 240, FeedingType.SUPPLEMENT, amountMl = 95),
            FeedingSlot(5L, mixedDate, 300, FeedingType.MIXED, amountMl = 30),
            FeedingSlot(6L, mixedDate, 360, FeedingType.MIXED, amountMl = 30),
            FeedingSlot(7L, mixedDate, 420, FeedingType.MIXED, amountMl = 30),
            FeedingSlot(8L, mixedDate, 480, FeedingType.MIXED, amountMl = 30),
        )
        val breastOnlySlots = List(4) { idx ->
            FeedingSlot(20L + idx, breastOnlyDate, idx * 180, FeedingType.BREAST)
        }

        val uiState = buildCalendarUiState(
            month = month,
            today = mixedDate,
            records = listOf(
                DayRecord(
                    date = mixedDate,
                    weightGrams = 3450f,
                    isActualWeightMeasurement = true,
                    feedingSlots = mixedSlots,
                ),
                DayRecord(
                    date = breastOnlyDate,
                    feedingSlots = breastOnlySlots,
                ),
            ),
            priorWeight = null,
            babyProfile = null,
            resolveWeightCarryForward = resolveWeight,
        )

        renderCalendar(uiState = uiState)

        val feedingsNode = composeRule.onNodeWithText("8 θηλ.", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        val breakdownNode = composeRule.onNodeWithText("(2Μ · 2Σ · 4Mix)", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        val supplementNode = composeRule.onNodeWithText("305ml", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()

        val feedingsBounds = feedingsNode.getUnclippedBoundsInRoot()
        val breakdownBounds = breakdownNode.getUnclippedBoundsInRoot()
        val supplementBounds = supplementNode.getUnclippedBoundsInRoot()

        assertTrue(
            "Expected '(2Μ · 2Σ · 4Mix)' (top=${breakdownBounds.top}) below '8 θηλ.' (bottom=${feedingsBounds.bottom})",
            breakdownBounds.top >= feedingsBounds.bottom,
        )
        assertTrue(
            "Expected '(2Μ · 2Σ · 4Mix)' (bottom=${breakdownBounds.bottom}) above '305ml' (top=${supplementBounds.top})",
            breakdownBounds.bottom <= supplementBounds.top,
        )

        val cellNode = composeRule.onNodeWithContentDescription(
            "Θηλασμοί: 8 (2 μητρικά, 2 συμπλήρωμα, 4 μικτοί)",
            substring = true,
        ).assertIsDisplayed()
        val cellBounds = cellNode.getUnclippedBoundsInRoot()
        assertTrue(
            "Expected cell height >= 56.dp, got ${cellBounds.bottom - cellBounds.top}",
            (cellBounds.bottom - cellBounds.top) >= 56.dp,
        )

        composeRule.onNodeWithText("4 θηλ.", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("(4Μ)", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("0 μικτ.", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun calendarScreen_narrowWidthAndTwoDigitBreakdown_singleLineNoHeightOverflow_normalFontScale() {
        renderCalendar(uiState = twoDigitMixedUiState(), widthDp = 320, fontScale = 1.0f)
        verifyNarrowTwoDigitCellLayout()
    }

    @Test
    fun calendarScreen_narrowWidthAndTwoDigitBreakdown_singleLineNoHeightOverflow_largeFontScale() {
        renderCalendar(uiState = twoDigitMixedUiState(), widthDp = 320, fontScale = 1.35f)
        verifyNarrowTwoDigitCellLayout()
    }

    private fun verifyNarrowTwoDigitCellLayout() {
        assertSingleLineNoHeightOverflow("12 θηλ.")
        val feedingsBounds = composeRule.onNodeWithText("12 θηλ.", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        assertSingleLineNoHeightOverflow("(2Μ · 10Mix)")
        val breakdownBounds = composeRule.onNodeWithText("(2Μ · 10Mix)", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val supplementBounds = composeRule.onNodeWithText("285ml", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected '(2Μ · 10Mix)' (top=${breakdownBounds.top}) below '12 θηλ.' (bottom=${feedingsBounds.bottom})",
            breakdownBounds.top >= feedingsBounds.bottom,
        )
        assertTrue(
            "Expected '(2Μ · 10Mix)' (bottom=${breakdownBounds.bottom}) above '285ml' (top=${supplementBounds.top})",
            breakdownBounds.bottom <= supplementBounds.top,
        )
    }
}
