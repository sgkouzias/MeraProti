package com.dayone.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasParent
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.ui.calendar.CalendarScreen
import com.dayone.app.ui.calendar.CalendarUiState
import com.dayone.app.ui.calendar.buildCalendarUiState
import com.dayone.app.ui.theme.DayOneTheme
import com.dayone.app.ui.theme.calendarBrandTitleColors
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
        isDarkTheme: Boolean = false,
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
                DayOneTheme(darkTheme = isDarkTheme) {
                    val modifier = if (widthDp != null) Modifier.width(widthDp.dp) else Modifier
                    Box(modifier = modifier) {
                        CalendarScreen(
                            uiState = uiState,
                            isDarkTheme = isDarkTheme,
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

    private fun worstCase12EachUiState(includeBirthDateInMonth: Boolean = true): CalendarUiState {
        val month = YearMonth.of(2026, 12)
        val date = LocalDate.of(2026, 12, 18)
        val slots = buildList {
            repeat(12) { idx ->
                add(FeedingSlot(id = idx + 1L, dayDate = date, timeMinutesOfDay = idx * 30, feedingType = FeedingType.BREAST))
            }
            repeat(12) { idx ->
                add(
                    FeedingSlot(
                        id = idx + 13L,
                        dayDate = date,
                        timeMinutesOfDay = 360 + idx * 30,
                        feedingType = FeedingType.SUPPLEMENT,
                        amountMl = if (idx == 0) 310 else 0,
                    ),
                )
            }
            repeat(12) { idx ->
                add(FeedingSlot(id = idx + 25L, dayDate = date, timeMinutesOfDay = 720 + idx * 30, feedingType = FeedingType.MIXED))
            }
        }
        val profile = if (includeBirthDateInMonth) {
            BabyProfile(
                name = "Νίκος",
                gender = BabyGender.BOY,
                birthDate = LocalDate.of(2026, 12, 10),
                isOnboardingCompleted = true,
            )
        } else {
            null
        }
        return buildCalendarUiState(
            month = month,
            today = date,
            records = listOf(
                DayRecord(
                    date = date,
                    weightGrams = 3540f,
                    isActualWeightMeasurement = true,
                    feedingSlots = slots,
                ),
            ),
            priorWeight = null,
            babyProfile = profile,
            resolveWeightCarryForward = resolveWeight,
        )
    }

    private fun getTextLayoutResult(node: androidx.compose.ui.test.SemanticsNodeInteraction, label: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        val actionInvoked = node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
            .action?.invoke(layouts) == true
        assertTrue("Expected GetTextLayoutResult action to succeed for '$label'", actionInvoked)
        assertTrue("Expected non-empty TextLayoutResult for '$label'", layouts.isNotEmpty())
        return layouts.first()
    }

    private fun assertSingleLineNoHeightOverflow(label: String): TextLayoutResult {
        val node = composeRule.onNodeWithText(label, useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        val layout = getTextLayoutResult(node, label)
        assertEquals(label, layout.layoutInput.text.text)
        assertEquals("Expected '$label' to stay strictly on 1 line", 1, layout.lineCount)
        assertTrue(
            "Expected '$label' without vertical overflow (didOverflowHeight=${layout.didOverflowHeight})",
            !layout.didOverflowHeight,
        )
        return layout
    }

    @Test
    fun calendarScreen_displaysAlwaysVisibleIconBreakdownForOneTwoAndThreeTypesWithoutParentheses() {
        val month = YearMonth.of(2026, 12)
        val threeTypeDate = LocalDate.of(2026, 12, 14)
        val twoTypeDate = LocalDate.of(2026, 12, 15)
        val breastOnlyDate = LocalDate.of(2026, 12, 16)
        val supplementOnlyDate = LocalDate.of(2026, 12, 17)
        val mixedOnlyDate = LocalDate.of(2026, 12, 18)

        val threeTypeSlots = listOf(
            FeedingSlot(1L, threeTypeDate, 60, FeedingType.BREAST),
            FeedingSlot(2L, threeTypeDate, 120, FeedingType.BREAST),
            FeedingSlot(3L, threeTypeDate, 180, FeedingType.SUPPLEMENT, amountMl = 90),
            FeedingSlot(4L, threeTypeDate, 240, FeedingType.SUPPLEMENT, amountMl = 95),
            FeedingSlot(5L, threeTypeDate, 300, FeedingType.MIXED, amountMl = 30),
            FeedingSlot(6L, threeTypeDate, 360, FeedingType.MIXED, amountMl = 30),
            FeedingSlot(7L, threeTypeDate, 420, FeedingType.MIXED, amountMl = 30),
            FeedingSlot(8L, threeTypeDate, 480, FeedingType.MIXED, amountMl = 30),
        )
        val twoTypeSlots = List(6) { idx ->
            FeedingSlot(20L + idx, twoTypeDate, idx * 60, FeedingType.BREAST)
        } + List(2) { idx ->
            FeedingSlot(30L + idx, twoTypeDate, 400 + idx * 60, FeedingType.MIXED)
        }
        val breastOnlySlots = List(8) { idx ->
            FeedingSlot(40L + idx, breastOnlyDate, idx * 90, FeedingType.BREAST)
        }
        val supplementOnlySlots = List(5) { idx ->
            FeedingSlot(60L + idx, supplementOnlyDate, idx * 90, FeedingType.SUPPLEMENT, amountMl = 50)
        }
        val mixedOnlySlots = List(4) { idx ->
            FeedingSlot(80L + idx, mixedOnlyDate, idx * 90, FeedingType.MIXED, amountMl = 40)
        }

        val uiState = buildCalendarUiState(
            month = month,
            today = threeTypeDate,
            records = listOf(
                DayRecord(
                    date = threeTypeDate,
                    weightGrams = 3450f,
                    isActualWeightMeasurement = true,
                    feedingSlots = threeTypeSlots,
                ),
                DayRecord(date = twoTypeDate, feedingSlots = twoTypeSlots),
                DayRecord(date = breastOnlyDate, feedingSlots = breastOnlySlots),
                DayRecord(date = supplementOnlyDate, feedingSlots = supplementOnlySlots),
                DayRecord(date = mixedOnlyDate, feedingSlots = mixedOnlySlots),
            ),
            priorWeight = null,
            babyProfile = null,
            resolveWeightCarryForward = resolveWeight,
        )

        renderCalendar(uiState = uiState)

        // 3-type day: 8 θηλ. + breast, supplement, mixed icons (NO parentheses text)
        val threeTypeDescription = "Θηλασμοί: 8 (2 μητρικά, 2 συμπλήρωμα, 4 μικτοί)"
        val feedingsNode = composeRule.onNode(
            hasText("8 θηλ.") and hasAnyAncestor(
                hasContentDescription(threeTypeDescription, substring = true),
            ),
            useUnmergedTree = true,
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("(2Μ · 2Σ · 4Mix)", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("(8Μ)", useUnmergedTree = true).assertDoesNotExist()

        val threeBreakdownNode = composeRule.onNodeWithTag("calendar_cell_breakdown_$threeTypeDate", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_cell_breakdown_item_${threeTypeDate}_breast", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_cell_breakdown_item_${threeTypeDate}_supplement", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_cell_breakdown_item_${threeTypeDate}_mixed", useUnmergedTree = true)
            .assertIsDisplayed()

        val supplementNode = composeRule.onNodeWithText("305ml", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()

        val cellNode = composeRule.onNodeWithContentDescription(
            threeTypeDescription,
            substring = true,
        ).assertIsDisplayed()
        val cellBounds = cellNode.getUnclippedBoundsInRoot()
        assertTrue(
            "Expected cell height >= 56.dp, got ${cellBounds.bottom - cellBounds.top}",
            (cellBounds.bottom - cellBounds.top) >= 56.dp,
        )

        val feedingsBounds = feedingsNode.getUnclippedBoundsInRoot()
        val breakdownBounds = threeBreakdownNode.getUnclippedBoundsInRoot()
        val supplementBounds = supplementNode.getUnclippedBoundsInRoot()
        assertTrue(
            "Expected breakdown row (top=${breakdownBounds.top}) below '8 θηλ.' (bottom=${feedingsBounds.bottom})",
            breakdownBounds.top >= feedingsBounds.bottom,
        )
        assertTrue(
            "Expected breakdown row (bottom=${breakdownBounds.bottom}) above '305ml' (top=${supplementBounds.top})",
            breakdownBounds.bottom <= supplementBounds.top,
        )
        assertTrue(
            "Expected breakdown row (top=${breakdownBounds.top}) inside cell (top=${cellBounds.top})",
            breakdownBounds.top >= cellBounds.top,
        )

        // 2-type day: breast + mixed only (supplement omitted)
        composeRule.onNodeWithTag("calendar_cell_breakdown_$twoTypeDate", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_cell_breakdown_item_${twoTypeDate}_breast", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_cell_breakdown_item_${twoTypeDate}_mixed", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_cell_breakdown_item_${twoTypeDate}_supplement", useUnmergedTree = true)
            .assertDoesNotExist()

        // 1-type breast-only day: ALWAYS visible 2nd line with breast icon only
        composeRule.onNodeWithTag("calendar_cell_breakdown_$breastOnlyDate", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_cell_breakdown_item_${breastOnlyDate}_breast", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_cell_breakdown_item_${breastOnlyDate}_supplement", useUnmergedTree = true)
            .assertDoesNotExist()
        composeRule.onNodeWithTag("calendar_cell_breakdown_item_${breastOnlyDate}_mixed", useUnmergedTree = true)
            .assertDoesNotExist()

        // 1-type supplement-only day: ALWAYS visible 2nd line with supplement icon only
        composeRule.onNodeWithTag("calendar_cell_breakdown_$supplementOnlyDate", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_cell_breakdown_item_${supplementOnlyDate}_supplement", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_cell_breakdown_item_${supplementOnlyDate}_breast", useUnmergedTree = true)
            .assertDoesNotExist()
        composeRule.onNodeWithTag("calendar_cell_breakdown_item_${supplementOnlyDate}_mixed", useUnmergedTree = true)
            .assertDoesNotExist()

        // 1-type mixed-only day: ALWAYS visible 2nd line with mixed icon only
        composeRule.onNodeWithTag("calendar_cell_breakdown_$mixedOnlyDate", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_cell_breakdown_item_${mixedOnlyDate}_mixed", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_cell_breakdown_item_${mixedOnlyDate}_breast", useUnmergedTree = true)
            .assertDoesNotExist()
        composeRule.onNodeWithTag("calendar_cell_breakdown_item_${mixedOnlyDate}_supplement", useUnmergedTree = true)
            .assertDoesNotExist()
    }

    @Test
    fun calendarScreen_brandTitleUsesLogoColors_andLegendShowsInLightThemeWithDayOne() {
        verifyBrandTitleAndLegend(isDarkTheme = false, includeBirthDateInMonth = true)
    }

    @Test
    fun calendarScreen_brandTitleUsesLogoColors_andLegendShowsInDarkThemeWithoutDayOne() {
        verifyBrandTitleAndLegend(isDarkTheme = true, includeBirthDateInMonth = false)
    }

    private fun verifyBrandTitleAndLegend(
        isDarkTheme: Boolean,
        includeBirthDateInMonth: Boolean,
    ) {
        val uiState = worstCase12EachUiState(includeBirthDateInMonth = includeBirthDateInMonth)
        renderCalendar(uiState = uiState, isDarkTheme = isDarkTheme)

        val titleNode = composeRule.onNodeWithTag("calendar_brand_title", useUnmergedTree = true)
            .assertIsDisplayed()
        val titleLayout = getTextLayoutResult(titleNode, "Μέρα Πρώτη")
        assertEquals("Μέρα Πρώτη", titleLayout.layoutInput.text.text)
        val expectedColors = calendarBrandTitleColors(isDarkTheme)
        val spans = titleLayout.layoutInput.text.spanStyles
        assertTrue("Expected at least 2 colored spans in brand title, got ${spans.size}", spans.size >= 2)
        assertEquals(expectedColors.mera, spans[0].item.color)
        assertEquals(expectedColors.proti, spans[1].item.color)

        composeRule.onNodeWithTag("calendar_legend", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_legend_breast", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_legend_supplement", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_legend_mixed", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNode(
            hasText("Μητρικός") and hasParent(hasTestTag("calendar_legend_breast")),
            useUnmergedTree = true,
        ).assertIsDisplayed()
        composeRule.onNode(
            hasText("Συμπλήρωμα") and hasParent(hasTestTag("calendar_legend_supplement")),
            useUnmergedTree = true,
        ).assertIsDisplayed()
        composeRule.onNode(
            hasText("Μικτός") and hasParent(hasTestTag("calendar_legend_mixed")),
            useUnmergedTree = true,
        ).assertIsDisplayed()

        if (includeBirthDateInMonth) {
            composeRule.onNodeWithTag("calendar_legend_day_one", useUnmergedTree = true)
                .assertIsDisplayed()
            composeRule.onNode(
                hasText("Ημέρα γέννησης") and hasParent(hasTestTag("calendar_legend_day_one")),
                useUnmergedTree = true,
            ).assertIsDisplayed()
        } else {
            composeRule.onNodeWithTag("calendar_legend_day_one", useUnmergedTree = true)
                .assertDoesNotExist()
        }
    }

    @Test
    fun calendarScreen_narrowWidthAndWorstCase12Each_noClipping_normalFontScale() {
        renderCalendar(uiState = worstCase12EachUiState(includeBirthDateInMonth = true), widthDp = 320, fontScale = 1.0f)
        verifyNarrowWorstCase12EachLayout()
    }

    @Test
    fun calendarScreen_narrowWidthAndWorstCase12Each_noClipping_largeFontScale() {
        renderCalendar(uiState = worstCase12EachUiState(includeBirthDateInMonth = true), widthDp = 320, fontScale = 1.35f)
        verifyNarrowWorstCase12EachLayout()
    }

    private fun verifyNarrowWorstCase12EachLayout() {
        val date = LocalDate.of(2026, 12, 18)
        assertSingleLineNoHeightOverflow("36 θηλ.")

        val cellNode = composeRule.onNodeWithContentDescription(
            "Θηλασμοί: 36 (12 μητρικά, 12 συμπλήρωμα, 12 μικτοί)",
            substring = true,
        ).assertIsDisplayed()
        val cellBounds = cellNode.getUnclippedBoundsInRoot()

        val feedingsBounds = composeRule.onNodeWithText("36 θηλ.", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        listOf("breast", "supplement", "mixed").forEach { type ->
            val itemNode = composeRule.onNodeWithTag(
                "calendar_cell_breakdown_item_${date}_$type",
                useUnmergedTree = true,
            ).performScrollTo().assertIsDisplayed()
            val itemBounds = itemNode.getUnclippedBoundsInRoot()
            assertTrue(
                "Expected breakdown item '$type' left (${itemBounds.left}) >= cell left (${cellBounds.left})",
                itemBounds.left >= cellBounds.left - 0.5.dp,
            )
            assertTrue(
                "Expected breakdown item '$type' right (${itemBounds.right}) <= cell right (${cellBounds.right})",
                itemBounds.right <= cellBounds.right + 0.5.dp,
            )
            assertTrue(
                "Expected breakdown item '$type' top (${itemBounds.top}) >= feedings bottom (${feedingsBounds.bottom})",
                itemBounds.top >= feedingsBounds.bottom - 0.5.dp,
            )
            val countNode = composeRule.onNode(
                hasText("12") and hasParent(hasTestTag("calendar_cell_breakdown_item_${date}_$type")),
                useUnmergedTree = true,
            ).assertIsDisplayed()
            val countLayout = getTextLayoutResult(countNode, "12 ($type)")
            assertEquals("Expected '12' ($type) strictly on 1 line", 1, countLayout.lineCount)
            assertTrue(
                "Expected '12' ($type) without width overflow (didOverflowWidth=${countLayout.didOverflowWidth})",
                !countLayout.didOverflowWidth,
            )
            assertTrue(
                "Expected '12' ($type) without height overflow (didOverflowHeight=${countLayout.didOverflowHeight})",
                !countLayout.didOverflowHeight,
            )
        }

        val breakdownBounds = composeRule.onNodeWithTag("calendar_cell_breakdown_$date", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val supplementBounds = composeRule.onNodeWithText("310ml", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val weightBounds = composeRule.onNodeWithText("3,54kg", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected breakdown row (bottom=${breakdownBounds.bottom}) above '310ml' (top=${supplementBounds.top})",
            breakdownBounds.bottom <= supplementBounds.top + 0.5.dp,
        )
        assertTrue(
            "Expected '310ml' (bottom=${supplementBounds.bottom}) inside cell (bottom=${cellBounds.bottom})",
            supplementBounds.bottom <= cellBounds.bottom + 0.5.dp,
        )
        assertTrue(
            "Expected '3,54kg' (bottom=${weightBounds.bottom}) inside cell (bottom=${cellBounds.bottom})",
            weightBounds.bottom <= cellBounds.bottom + 0.5.dp,
        )

        // Verify all 4 legend items wrap cleanly within 320.dp root width
        listOf(
            "calendar_legend_day_one",
            "calendar_legend_breast",
            "calendar_legend_supplement",
            "calendar_legend_mixed",
        ).forEach { tag ->
            val legendItemBounds = composeRule.onNodeWithTag(tag, useUnmergedTree = true)
                .performScrollTo()
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            assertTrue(
                "Expected legend item '$tag' right (${legendItemBounds.right}) <= 320.dp",
                legendItemBounds.right <= 320.5.dp,
            )
        }
    }
}
