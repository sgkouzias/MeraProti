package com.dayone.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.then
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.ui.calendar.CALENDAR_BRAND_SUBTITLE_TAG
import com.dayone.app.ui.calendar.CALENDAR_BRAND_TITLE_TAG
import com.dayone.app.ui.calendar.CALENDAR_TOP_BAR_CHARTS_TAG
import com.dayone.app.ui.calendar.CALENDAR_TOP_BAR_DATA_MANAGEMENT_TAG
import com.dayone.app.ui.calendar.CALENDAR_TOP_BAR_PROFILE_TAG
import com.dayone.app.ui.calendar.CALENDAR_TOP_BAR_THEME_TAG
import com.dayone.app.ui.calendar.CalendarAdaptiveBounds
import com.dayone.app.ui.calendar.CalendarScreen
import com.dayone.app.ui.calendar.CalendarUiState
import com.dayone.app.ui.calendar.buildCalendarUiState
import com.dayone.app.ui.calendar.resolveCalendarAdaptiveMetrics
import com.dayone.app.ui.theme.DayOneDarkExtendedColors
import com.dayone.app.ui.theme.DayOneLightExtendedColors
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

    private fun worstCase12EachUiState(
        includeBirthDateInMonth: Boolean = true,
        heightMm: Int? = 1050,
    ): CalendarUiState {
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
                    heightMm = heightMm,
                    isActualHeightMeasurement = heightMm != null,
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
        val cellNode = composeRule.onNodeWithContentDescription(
            "Θηλασμοί: 36 (12 μητρικά, 12 συμπλήρωμα, 12 μικτοί)",
            substring = true,
        ).performScrollTo().assertIsDisplayed()
        val cellBounds = cellNode.getUnclippedBoundsInRoot()

        val ageNode = composeRule.onNodeWithTag("calendar_cell_age_$date", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        val ageLayout = getTextLayoutResult(ageNode, "ημ. 9")
        assertEquals("ημ. 9", ageLayout.layoutInput.text.text)
        assertEquals("Expected 'ημ. 9' strictly on 1 line", 1, ageLayout.lineCount)
        assertTrue("Expected 'ημ. 9' without width overflow", !ageLayout.didOverflowWidth)
        assertTrue("Expected 'ημ. 9' without height overflow", !ageLayout.didOverflowHeight)

        val feedingsLayout = assertSingleLineNoHeightOverflow("36 θηλ.")
        assertTrue("Expected '36 θηλ.' without width overflow", !feedingsLayout.didOverflowWidth)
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
        val supplementLayout = assertSingleLineNoHeightOverflow("310ml")
        assertTrue("Expected '310ml' without width overflow", !supplementLayout.didOverflowWidth)
        val supplementBounds = composeRule.onNodeWithText("310ml", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val kpiLayout = assertSingleLineNoHeightOverflow("8,6ml/θηλ.")
        assertTrue("Expected '8,6ml/θηλ.' without width overflow", !kpiLayout.didOverflowWidth)
        val kpiBounds = composeRule.onNodeWithText("8,6ml/θηλ.", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val weightLayout = assertSingleLineNoHeightOverflow("3,54kg")
        assertTrue("Expected '3,54kg' without width overflow", !weightLayout.didOverflowWidth)
        val weightBounds = composeRule.onNodeWithText("3,54kg", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val heightNode = composeRule.onNodeWithTag("calendar_cell_height_$date", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        val heightLayout = getTextLayoutResult(heightNode, "1,05 m")
        assertEquals("1,05 m", heightLayout.layoutInput.text.text)
        assertEquals("Expected '1,05 m' strictly on 1 line", 1, heightLayout.lineCount)
        assertTrue("Expected '1,05 m' without width overflow", !heightLayout.didOverflowWidth)
        assertTrue("Expected '1,05 m' without height overflow", !heightLayout.didOverflowHeight)
        val heightBounds = heightNode.getUnclippedBoundsInRoot()

        assertTrue(
            "Expected breakdown row (bottom=${breakdownBounds.bottom}) above '310ml' (top=${supplementBounds.top})",
            breakdownBounds.bottom <= supplementBounds.top + 0.5.dp,
        )
        assertTrue(
            "Expected '8,6ml/θηλ.' (top=${kpiBounds.top}) below '310ml' (bottom=${supplementBounds.bottom})",
            kpiBounds.top >= supplementBounds.bottom - 0.5.dp,
        )
        assertTrue(
            "Expected '3,54kg' (top=${weightBounds.top}) below '8,6ml/θηλ.' (bottom=${kpiBounds.bottom})",
            weightBounds.top >= kpiBounds.bottom - 0.5.dp,
        )
        assertTrue(
            "Expected '310ml' (bottom=${supplementBounds.bottom}) inside cell (bottom=${cellBounds.bottom})",
            supplementBounds.bottom <= cellBounds.bottom + 0.5.dp,
        )
        assertTrue(
            "Expected '3,54kg' (bottom=${weightBounds.bottom}) inside cell (bottom=${cellBounds.bottom})",
            weightBounds.bottom <= cellBounds.bottom + 0.5.dp,
        )
        assertTrue(
            "Expected '1,05 m' (top=${heightBounds.top}) below '3,54kg' (bottom=${weightBounds.bottom})",
            heightBounds.top >= weightBounds.bottom - 0.5.dp,
        )
        assertTrue(
            "Expected '1,05 m' (bottom=${heightBounds.bottom}) inside cell (bottom=${cellBounds.bottom})",
            heightBounds.bottom <= cellBounds.bottom + 0.5.dp,
        )
        val bottomTail = cellBounds.bottom - heightBounds.bottom
        assertTrue(
            "Expected compact bottom tail <= 16.dp, got $bottomTail",
            bottomTail <= 16.dp,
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

    private fun renderCalendarWithOverride(
        uiState: CalendarUiState,
        widthDp: Int,
        heightDp: Int,
        fontScale: Float = 1.0f,
        isDarkTheme: Boolean = false,
    ) {
        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(widthDp.dp, heightDp.dp)) then
                    DeviceConfigurationOverride.FontScale(fontScale),
            ) {
                DayOneTheme(darkTheme = isDarkTheme) {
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

    private fun virtualBoundsInDp(interaction: SemanticsNodeInteraction): DpRect {
        val node = interaction.fetchSemanticsNode()
        val rect = node.boundsInRoot
        return with(node.layoutInfo.density) {
            DpRect(
                left = rect.left.toDp(),
                top = rect.top.toDp(),
                right = rect.right.toDp(),
                bottom = rect.bottom.toDp(),
            )
        }
    }

    @Test
    fun calendarScreen_narrowWidthAndWorstCase12Each_noClipping_fontScale1_5() {
        renderCalendar(uiState = worstCase12EachUiState(includeBirthDateInMonth = true), widthDp = 320, fontScale = 1.5f)
        verifyNarrowWorstCase12EachLayout()
    }

    @Test
    fun calendarScreen_denseVsEmptyWeekAndSelectedEmptyDay_remainCompactWithoutEmptyTail() {
        val month = YearMonth.of(2026, 12)
        val birthDate = LocalDate.of(2026, 12, 10)
        val denseDate = LocalDate.of(2026, 12, 18)
        val emptyDate = LocalDate.of(2026, 12, 2)
        val emptySelectedDate = LocalDate.of(2026, 12, 3)

        val baseState = worstCase12EachUiState(includeBirthDateInMonth = true, heightMm = 1050)
        val denseRecord = baseState.cells.single { it.date == denseDate }
        val slots = buildList {
            repeat(12) { idx ->
                add(FeedingSlot(id = idx + 1L, dayDate = denseDate, timeMinutesOfDay = idx * 30, feedingType = FeedingType.BREAST))
            }
            repeat(12) { idx ->
                add(
                    FeedingSlot(
                        id = idx + 13L,
                        dayDate = denseDate,
                        timeMinutesOfDay = 360 + idx * 30,
                        feedingType = FeedingType.SUPPLEMENT,
                        amountMl = if (idx == 0) 310 else 0,
                    ),
                )
            }
            repeat(12) { idx ->
                add(FeedingSlot(id = idx + 25L, dayDate = denseDate, timeMinutesOfDay = 720 + idx * 30, feedingType = FeedingType.MIXED))
            }
        }
        val uiState = buildCalendarUiState(
            month = month,
            today = denseDate,
            records = listOf(
                DayRecord(
                    date = denseDate,
                    weightGrams = 3540f,
                    isActualWeightMeasurement = true,
                    heightMm = 1050,
                    isActualHeightMeasurement = true,
                    feedingSlots = slots,
                ),
            ),
            priorWeight = null,
            babyProfile = BabyProfile(
                name = "Νίκος",
                gender = BabyGender.BOY,
                birthDate = birthDate,
                isOnboardingCompleted = true,
            ),
            resolveWeightCarryForward = resolveWeight,
            isSelectionMode = true,
            selectedDates = setOf(emptySelectedDate, denseDate),
        )
        assertTrue(denseRecord.summary != null)

        renderCalendarWithOverride(
            uiState = uiState,
            widthDp = 360,
            heightDp = 780,
            fontScale = 1.0f,
        )

        val denseBounds = virtualBoundsInDp(
            composeRule.onNodeWithTag("calendar_cell_$denseDate", useUnmergedTree = true)
                .performScrollTo()
                .assertIsDisplayed(),
        )
        val heightBounds = virtualBoundsInDp(
            composeRule.onNodeWithTag("calendar_cell_height_$denseDate", useUnmergedTree = true)
                .performScrollTo()
                .assertIsDisplayed(),
        )
        val emptyBounds = virtualBoundsInDp(
            composeRule.onNodeWithTag("calendar_cell_$emptyDate", useUnmergedTree = true)
                .performScrollTo()
                .assertIsDisplayed(),
        )
        val emptySelectedBounds = virtualBoundsInDp(
            composeRule.onNodeWithTag("calendar_cell_$emptySelectedDate", useUnmergedTree = true)
                .performScrollTo()
                .assertIsDisplayed(),
        )

        val denseHeight = denseBounds.bottom - denseBounds.top
        val emptyHeight = emptyBounds.bottom - emptyBounds.top
        val emptySelectedHeight = emptySelectedBounds.bottom - emptySelectedBounds.top
        val bottomTail = denseBounds.bottom - heightBounds.bottom

        assertTrue("Expected dense cell height ($denseHeight) < 124.dp", denseHeight < 124.dp)
        assertTrue("Expected compact bottom tail ($bottomTail) <= 14.dp", bottomTail <= 14.dp)
        assertTrue("Expected empty cell height ($emptyHeight) in 47.5..64.5.dp", emptyHeight in 47.5.dp..64.5.dp)
        assertTrue(
            "Expected selected empty cell height ($emptySelectedHeight) in 47.5..64.5.dp",
            emptySelectedHeight in 47.5.dp..64.5.dp,
        )
        assertTrue(
            "Expected dense week ($denseHeight) to be taller than empty week ($emptyHeight) by >= 25.dp",
            (denseHeight - emptyHeight) >= 25.dp,
        )
    }

    @Test
    fun calendarScreen_compactMediumLandscape_scalesIconsNumbersAndLegendWithoutOverflow() {
        renderCalendarWithOverride(
            uiState = worstCase12EachUiState(includeBirthDateInMonth = true),
            widthDp = 780,
            heightDp = 380,
            fontScale = 1.0f,
        )
        verifyAdaptiveScaledLayout(widthDp = 780, heightDp = 380, fontScale = 1.0f)
    }

    @Test
    fun calendarScreen_compactMediumLandscape_fontScale1_35_noOverflowAndCompactHeight() {
        renderCalendarWithOverride(
            uiState = worstCase12EachUiState(includeBirthDateInMonth = true),
            widthDp = 780,
            heightDp = 380,
            fontScale = 1.35f,
        )
        verifyAdaptiveScaledLayout(widthDp = 780, heightDp = 380, fontScale = 1.35f)
    }

    @Test
    fun calendarScreen_compactMediumLandscape_fontScale1_5_noOverflowAndCompactHeight() {
        renderCalendarWithOverride(
            uiState = worstCase12EachUiState(includeBirthDateInMonth = true),
            widthDp = 780,
            heightDp = 380,
            fontScale = 1.5f,
        )
        verifyAdaptiveScaledLayout(widthDp = 780, heightDp = 380, fontScale = 1.5f)
    }

    @Test
    fun calendarScreen_landscapeDenseDayWithCmHeight_fontScale1_5_noClippingOrOverflowWithinCellBounds() {
        val date = LocalDate.of(2026, 12, 18)
        renderCalendarWithOverride(
            uiState = worstCase12EachUiState(includeBirthDateInMonth = true, heightMm = 540),
            widthDp = 640,
            heightDp = 360,
            fontScale = 1.5f,
        )

        val cellNode = composeRule.onNodeWithTag("calendar_cell_$date", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        val cellBounds = virtualBoundsInDp(cellNode)

        fun assertInsideCellBounds(label: String, bounds: DpRect) {
            assertTrue(
                "Expected '$label' left (${bounds.left}) >= cell left (${cellBounds.left})",
                bounds.left >= cellBounds.left - 0.5.dp,
            )
            assertTrue(
                "Expected '$label' right (${bounds.right}) <= cell right (${cellBounds.right})",
                bounds.right <= cellBounds.right + 0.5.dp,
            )
            assertTrue(
                "Expected '$label' top (${bounds.top}) >= cell top (${cellBounds.top})",
                bounds.top >= cellBounds.top - 0.5.dp,
            )
            assertTrue(
                "Expected '$label' bottom (${bounds.bottom}) <= cell bottom (${cellBounds.bottom})",
                bounds.bottom <= cellBounds.bottom + 0.5.dp,
            )
        }

        fun assertSingleLineNoOverflow(node: SemanticsNodeInteraction, expectedText: String): DpRect {
            node.performScrollTo().assertIsDisplayed()
            val layout = getTextLayoutResult(node, expectedText)
            assertEquals(expectedText, layout.layoutInput.text.text)
            assertEquals("Expected '$expectedText' strictly on 1 line", 1, layout.lineCount)
            assertTrue("Expected '$expectedText' without width overflow", !layout.didOverflowWidth)
            assertTrue("Expected '$expectedText' without height overflow", !layout.didOverflowHeight)
            assertTrue("Expected '$expectedText' without visual overflow", !layout.hasVisualOverflow)
            val bounds = virtualBoundsInDp(node)
            assertInsideCellBounds(expectedText, bounds)
            return bounds
        }

        val ageBounds = assertSingleLineNoOverflow(
            composeRule.onNodeWithTag("calendar_cell_age_$date", useUnmergedTree = true),
            "ημ. 9",
        )
        val feedingsBounds = assertSingleLineNoOverflow(
            composeRule.onNodeWithText("36 θηλ.", useUnmergedTree = true),
            "36 θηλ.",
        )

        val breakdownNode = composeRule.onNodeWithTag("calendar_cell_breakdown_$date", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        val breakdownBounds = virtualBoundsInDp(breakdownNode)
        assertInsideCellBounds("breakdown", breakdownBounds)

        listOf("breast", "supplement", "mixed").forEach { type ->
            val itemNode = composeRule.onNodeWithTag(
                "calendar_cell_breakdown_item_${date}_$type",
                useUnmergedTree = true,
            ).performScrollTo().assertIsDisplayed()
            assertInsideCellBounds("breakdown_item_$type", virtualBoundsInDp(itemNode))

            val countNode = composeRule.onNode(
                hasText("12") and hasParent(hasTestTag("calendar_cell_breakdown_item_${date}_$type")),
                useUnmergedTree = true,
            )
            assertSingleLineNoOverflow(countNode, "12")
        }

        val supplementBounds = assertSingleLineNoOverflow(
            composeRule.onNodeWithText("310ml", useUnmergedTree = true),
            "310ml",
        )
        val kpiBounds = assertSingleLineNoOverflow(
            composeRule.onNodeWithText("8,6ml/θηλ.", useUnmergedTree = true),
            "8,6ml/θηλ.",
        )
        val weightBounds = assertSingleLineNoOverflow(
            composeRule.onNodeWithText("3,54kg", useUnmergedTree = true),
            "3,54kg",
        )
        val heightBounds = assertSingleLineNoOverflow(
            composeRule.onNodeWithTag("calendar_cell_height_$date", useUnmergedTree = true),
            "54 cm",
        )

        assertTrue(
            "Expected '36 θηλ.' top (${feedingsBounds.top}) >= 'ημ. 9' bottom (${ageBounds.bottom})",
            feedingsBounds.top >= ageBounds.bottom - 0.5.dp,
        )
        assertTrue(
            "Expected breakdown top (${breakdownBounds.top}) >= '36 θηλ.' bottom (${feedingsBounds.bottom})",
            breakdownBounds.top >= feedingsBounds.bottom - 0.5.dp,
        )
        assertTrue(
            "Expected '310ml' top (${supplementBounds.top}) >= breakdown bottom (${breakdownBounds.bottom})",
            supplementBounds.top >= breakdownBounds.bottom - 0.5.dp,
        )
        assertTrue(
            "Expected '8,6ml/θηλ.' top (${kpiBounds.top}) >= '310ml' bottom (${supplementBounds.bottom})",
            kpiBounds.top >= supplementBounds.bottom - 0.5.dp,
        )
        assertTrue(
            "Expected '3,54kg' top (${weightBounds.top}) >= '8,6ml/θηλ.' bottom (${kpiBounds.bottom})",
            weightBounds.top >= kpiBounds.bottom - 0.5.dp,
        )
        assertTrue(
            "Expected '54 cm' top (${heightBounds.top}) >= '3,54kg' bottom (${weightBounds.bottom})",
            heightBounds.top >= weightBounds.bottom - 0.5.dp,
        )

        val bottomTail = cellBounds.bottom - heightBounds.bottom
        assertTrue(
            "Expected compact bottom tail ($bottomTail) <= 18.dp",
            bottomTail <= 18.dp,
        )
    }

    @Test
    fun calendarScreen_expandedTabletPortrait_scalesIconsNumbersAndLegendWithHighFontScale() {
        renderCalendarWithOverride(
            uiState = worstCase12EachUiState(includeBirthDateInMonth = true),
            widthDp = 768,
            heightDp = 1024,
            fontScale = 1.35f,
        )
        verifyAdaptiveScaledLayout(widthDp = 768, heightDp = 1024, fontScale = 1.35f)
    }

    @Test
    fun calendarScreen_expandedTabletLandscape_scalesIconsNumbersAndLegendWithHighFontScale() {
        renderCalendarWithOverride(
            uiState = worstCase12EachUiState(includeBirthDateInMonth = true),
            widthDp = 1024,
            heightDp = 700,
            fontScale = 1.35f,
        )
        verifyAdaptiveScaledLayout(widthDp = 1024, heightDp = 700, fontScale = 1.35f)
    }

    private fun verifyAdaptiveScaledLayout(
        widthDp: Int,
        heightDp: Int,
        fontScale: Float,
    ) {
        val date = LocalDate.of(2026, 12, 18)
        val cellNode = composeRule.onNodeWithContentDescription(
            "Θηλασμοί: 36 (12 μητρικά, 12 συμπλήρωμα, 12 μικτοί)",
            substring = true,
        ).performScrollTo().assertIsDisplayed()
        val cellBounds = virtualBoundsInDp(cellNode)
        val cellHeight = cellBounds.bottom - cellBounds.top
        val metrics = resolveCalendarAdaptiveMetrics(widthDp.dp, heightDp.dp)
        val scaleFraction = (
            (metrics.scaleFactor - CalendarAdaptiveBounds.MIN_SCALE) /
                (CalendarAdaptiveBounds.MAX_SCALE - CalendarAdaptiveBounds.MIN_SCALE)
            ).coerceIn(0f, 1f)
        val oldBaseCellHeight = 136f + (176f - 136f) * scaleFraction
        val oldBloatedHeight = (oldBaseCellHeight * fontScale.coerceIn(1f, 1.5f)).dp
        assertTrue(
            "Expected compact cell height ($cellHeight) >= 56.dp",
            cellHeight >= 56.dp,
        )
        assertTrue(
            "Expected compact cell height ($cellHeight) strictly below old v1.1.8 baseline ($oldBloatedHeight)",
            cellHeight < oldBloatedHeight,
        )

        val ageNode = composeRule.onNodeWithTag("calendar_cell_age_$date", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        val ageLayout = getTextLayoutResult(ageNode, "ημ. 9")
        assertEquals("ημ. 9", ageLayout.layoutInput.text.text)
        assertEquals("Expected 'ημ. 9' strictly on 1 line", 1, ageLayout.lineCount)
        assertTrue("Expected 'ημ. 9' without width overflow", !ageLayout.didOverflowWidth)
        assertTrue("Expected 'ημ. 9' without height overflow", !ageLayout.didOverflowHeight)

        val feedingsLayout = assertSingleLineNoHeightOverflow("36 θηλ.")
        assertTrue(
            "Expected '36 θηλ.' without horizontal overflow (didOverflowWidth=${feedingsLayout.didOverflowWidth})",
            !feedingsLayout.didOverflowWidth,
        )

        val breakdownIconNode = composeRule.onNodeWithTag(
            "calendar_cell_breakdown_icon_${date}_breast",
            useUnmergedTree = true,
        ).performScrollTo().assertIsDisplayed()
        val breakdownIconWidth = virtualBoundsInDp(breakdownIconNode).let { it.right - it.left }
        assertTrue(
            "Expected scaled breakdown icon ($breakdownIconWidth) > 10.dp",
            breakdownIconWidth > 10.dp,
        )
        assertTrue(
            "Expected scaled breakdown icon ($breakdownIconWidth) <= 16.dp",
            breakdownIconWidth <= 16.5.dp,
        )

        listOf("breast", "supplement", "mixed").forEach { type ->
            val countNode = composeRule.onNode(
                hasText("12") and hasParent(hasTestTag("calendar_cell_breakdown_item_${date}_$type")),
                useUnmergedTree = true,
            ).performScrollTo().assertIsDisplayed()
            val countLayout = getTextLayoutResult(countNode, "12 ($type)")
            assertEquals("Expected '12' ($type) strictly on 1 line", 1, countLayout.lineCount)
            assertTrue("Expected '12' ($type) without width overflow", !countLayout.didOverflowWidth)
            assertTrue("Expected '12' ($type) without height overflow", !countLayout.didOverflowHeight)

            val itemBounds = virtualBoundsInDp(
                composeRule.onNodeWithTag(
                    "calendar_cell_breakdown_item_${date}_$type",
                    useUnmergedTree = true,
                ),
            )
            assertTrue(
                "Expected breakdown item '$type' left (${itemBounds.left}) >= cell left (${cellBounds.left})",
                itemBounds.left >= cellBounds.left - 0.5.dp,
            )
            assertTrue(
                "Expected breakdown item '$type' right (${itemBounds.right}) <= cell right (${cellBounds.right})",
                itemBounds.right <= cellBounds.right + 0.5.dp,
            )
        }

        val supplementLayout = assertSingleLineNoHeightOverflow("310ml")
        assertTrue("Expected '310ml' without width overflow", !supplementLayout.didOverflowWidth)
        val kpiLayout = assertSingleLineNoHeightOverflow("8,6ml/θηλ.")
        assertTrue("Expected '8,6ml/θηλ.' without width overflow", !kpiLayout.didOverflowWidth)
        val weightLayout = assertSingleLineNoHeightOverflow("3,54kg")
        assertTrue("Expected '3,54kg' without width overflow", !weightLayout.didOverflowWidth)
        val heightNode = composeRule.onNodeWithTag("calendar_cell_height_$date", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        val heightLayout = getTextLayoutResult(heightNode, "1,05 m")
        assertEquals("1,05 m", heightLayout.layoutInput.text.text)
        assertEquals("Expected '1,05 m' strictly on 1 line", 1, heightLayout.lineCount)
        assertTrue("Expected '1,05 m' without width overflow", !heightLayout.didOverflowWidth)
        assertTrue("Expected '1,05 m' without height overflow", !heightLayout.didOverflowHeight)

        val ageBounds = virtualBoundsInDp(ageNode)
        val supplementBounds = virtualBoundsInDp(
            composeRule.onNodeWithText("310ml", useUnmergedTree = true),
        )
        val kpiBounds = virtualBoundsInDp(
            composeRule.onNodeWithText("8,6ml/θηλ.", useUnmergedTree = true),
        )
        val weightBounds = virtualBoundsInDp(
            composeRule.onNodeWithText("3,54kg", useUnmergedTree = true),
        )
        val heightBounds = virtualBoundsInDp(heightNode)
        assertTrue(
            "Expected 'ημ. 9' top (${ageBounds.top}) inside cell (top=${cellBounds.top})",
            ageBounds.top >= cellBounds.top - 0.5.dp,
        )
        assertTrue(
            "Expected '310ml' bottom (${supplementBounds.bottom}) <= cell bottom (${cellBounds.bottom})",
            supplementBounds.bottom <= cellBounds.bottom + 0.5.dp,
        )
        assertTrue(
            "Expected '8,6ml/θηλ.' top (${kpiBounds.top}) >= '310ml' bottom (${supplementBounds.bottom})",
            kpiBounds.top >= supplementBounds.bottom - 0.5.dp,
        )
        assertTrue(
            "Expected '3,54kg' top (${weightBounds.top}) >= '8,6ml/θηλ.' bottom (${kpiBounds.bottom})",
            weightBounds.top >= kpiBounds.bottom - 0.5.dp,
        )
        assertTrue(
            "Expected '3,54kg' bottom (${weightBounds.bottom}) <= cell bottom (${cellBounds.bottom})",
            weightBounds.bottom <= cellBounds.bottom + 0.5.dp,
        )
        assertTrue(
            "Expected '1,05 m' top (${heightBounds.top}) >= '3,54kg' bottom (${weightBounds.bottom})",
            heightBounds.top >= weightBounds.bottom - 0.5.dp,
        )
        assertTrue(
            "Expected '1,05 m' bottom (${heightBounds.bottom}) <= cell bottom (${cellBounds.bottom})",
            heightBounds.bottom <= cellBounds.bottom + 0.5.dp,
        )
        val bottomTail = cellBounds.bottom - heightBounds.bottom
        assertTrue(
            "Expected compact bottom tail ($bottomTail) <= 18.dp",
            bottomTail <= 18.dp,
        )

        composeRule.onNodeWithTag("calendar_legend", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        val legendIconNode = composeRule.onNodeWithTag("calendar_legend_breast_icon", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        val legendIconWidth = virtualBoundsInDp(legendIconNode).let { it.right - it.left }
        assertTrue(
            "Expected scaled legend icon ($legendIconWidth) > 12.dp",
            legendIconWidth > 12.dp,
        )
        assertTrue(
            "Expected scaled legend icon ($legendIconWidth) <= 18.dp",
            legendIconWidth <= 18.5.dp,
        )

        listOf(
            "calendar_legend_day_one" to "Ημέρα γέννησης",
            "calendar_legend_breast" to "Μητρικός",
            "calendar_legend_supplement" to "Συμπλήρωμα",
            "calendar_legend_mixed" to "Μικτός",
        ).forEach { (tag, label) ->
            val legendItemNode = composeRule.onNodeWithTag(tag, useUnmergedTree = true)
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNode(
                hasText(label) and hasParent(hasTestTag(tag)),
                useUnmergedTree = true,
            ).assertIsDisplayed()
            val legendItemBounds = virtualBoundsInDp(legendItemNode)
            assertTrue(
                "Expected legend item '$tag' right (${legendItemBounds.right}) <= ${widthDp}.dp",
                legendItemBounds.right <= (widthDp + 0.5f).dp,
            )
        }
    }

    @Test
    fun calendarScreen_monthlySummaryShowsTodayAgeFirstOnlyInCurrentMonth_andCellAgeSkipsPreBirth() {
        val dob = LocalDate.of(2026, 12, 10)
        val today = LocalDate.of(2026, 12, 18)
        val profile = BabyProfile(
            name = "Νίκος",
            gender = BabyGender.BOY,
            birthDate = dob,
            isOnboardingCompleted = true,
        )

        val currentMonthState = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = today,
            records = emptyList(),
            priorWeight = null,
            babyProfile = profile,
            resolveWeightCarryForward = resolveWeight,
        )
        renderCalendar(uiState = currentMonthState)

        // Pre-birth cell must NOT render an age label; DOB renders ημ. 1; DOB+8 renders ημ. 9
        composeRule.onNodeWithTag("calendar_cell_age_${dob.minusDays(1)}", useUnmergedTree = true)
            .assertDoesNotExist()
        composeRule.onNodeWithTag("calendar_cell_age_$dob", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_cell_age_$today", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()

        // Monthly summary in current month: Ηλικία σήμερα is first on the left, Ημέρες removed
        val ageNode = composeRule.onNodeWithTag("monthly_summary_age_today", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        val feedingsNode = composeRule.onNodeWithTag("monthly_summary_feedings", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        val supplementNode = composeRule.onNodeWithTag("monthly_summary_supplement", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Ημέρες", useUnmergedTree = true).assertDoesNotExist()

        val ageBounds = ageNode.getUnclippedBoundsInRoot()
        val feedingsBounds = feedingsNode.getUnclippedBoundsInRoot()
        val supplementBounds = supplementNode.getUnclippedBoundsInRoot()
        assertTrue(ageBounds.left < feedingsBounds.left)
        assertTrue(feedingsBounds.left < supplementBounds.left)
    }

    @Test
    fun calendarScreen_monthlySummaryHidesAgeCardAndDashInPreviousMonth() {
        val dob = LocalDate.of(2026, 11, 10)
        val today = LocalDate.of(2026, 12, 18)
        val profile = BabyProfile(
            name = "Νίκος",
            gender = BabyGender.BOY,
            birthDate = dob,
            isOnboardingCompleted = true,
        )

        val previousMonthState = buildCalendarUiState(
            month = YearMonth.of(2026, 11),
            today = today,
            records = emptyList(),
            priorWeight = null,
            babyProfile = profile,
            resolveWeightCarryForward = resolveWeight,
        )
        renderCalendar(uiState = previousMonthState)

        composeRule.onNodeWithTag("monthly_summary_age_today", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("Ηλικία σήμερα", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("—", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("Ημέρες", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("monthly_summary_feedings", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("monthly_summary_supplement", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun calendarScreen_rendersRecordedHeightInCmAndMeters_withSemanticLightToken_andOmitsMissingOrCarriedForward() {
        verifyCalendarCellHeightRendering(isDarkTheme = false)
    }

    @Test
    fun calendarScreen_rendersRecordedHeightInCmAndMeters_withSemanticDarkToken_andOmitsMissingOrCarriedForward() {
        verifyCalendarCellHeightRendering(isDarkTheme = true)
    }

    private fun verifyCalendarCellHeightRendering(isDarkTheme: Boolean) {
        val month = YearMonth.of(2026, 12)
        val emptyDate = LocalDate.of(2026, 12, 12)
        val cmDate = LocalDate.of(2026, 12, 14)
        val carriedForwardDate = LocalDate.of(2026, 12, 15)
        val meterDate = LocalDate.of(2026, 12, 16)
        val expectedColor = if (isDarkTheme) {
            DayOneDarkExtendedColors.height
        } else {
            DayOneLightExtendedColors.height
        }

        val uiState = buildCalendarUiState(
            month = month,
            today = meterDate,
            records = listOf(
                DayRecord(date = emptyDate, urineCount = 1),
                DayRecord(date = cmDate, heightMm = 520, isActualHeightMeasurement = true),
                DayRecord(date = carriedForwardDate, urineCount = 2),
                DayRecord(date = meterDate, heightMm = 1050, isActualHeightMeasurement = true),
            ),
            priorWeight = null,
            babyProfile = BabyProfile(
                name = "Νίκος",
                gender = BabyGender.BOY,
                birthDate = cmDate,
                isOnboardingCompleted = true,
            ),
            resolveWeightCarryForward = resolveWeight,
        )

        renderCalendar(uiState = uiState, isDarkTheme = isDarkTheme)

        val cmNode = composeRule.onNodeWithTag("calendar_cell_height_$cmDate", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        val cmLayout = getTextLayoutResult(cmNode, "52 cm")
        assertEquals("52 cm", cmLayout.layoutInput.text.text)
        assertEquals(1, cmLayout.lineCount)
        assertTrue(!cmLayout.didOverflowWidth)
        assertTrue(!cmLayout.didOverflowHeight)
        assertEquals(expectedColor, cmLayout.layoutInput.style.color)

        val meterNode = composeRule.onNodeWithTag("calendar_cell_height_$meterDate", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        val meterLayout = getTextLayoutResult(meterNode, "1,05 m")
        assertEquals("1,05 m", meterLayout.layoutInput.text.text)
        assertEquals(1, meterLayout.lineCount)
        assertTrue(!meterLayout.didOverflowWidth)
        assertTrue(!meterLayout.didOverflowHeight)
        assertEquals(expectedColor, meterLayout.layoutInput.style.color)

        composeRule.onNodeWithTag("calendar_cell_height_$carriedForwardDate", useUnmergedTree = true)
            .assertDoesNotExist()
        composeRule.onNodeWithTag("calendar_cell_height_$emptyDate", useUnmergedTree = true)
            .assertDoesNotExist()
        composeRule.onNodeWithText("—", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun calendarScreen_rendersSupplementPerFeedingKpiWithHighContrastLightToken_noOverflow() {
        verifyCalendarCellKpiToken(isDarkTheme = false)
    }

    @Test
    fun calendarScreen_rendersSupplementPerFeedingKpiWithHighContrastDarkToken_noOverflow() {
        verifyCalendarCellKpiToken(isDarkTheme = true)
    }

    private fun verifyCalendarCellKpiToken(isDarkTheme: Boolean) {
        val month = YearMonth.of(2026, 12)
        val date = LocalDate.of(2026, 12, 18)
        val uiState = worstCase12EachUiState(includeBirthDateInMonth = true, heightMm = 1050)
        val ext = if (isDarkTheme) DayOneDarkExtendedColors else DayOneLightExtendedColors

        renderCalendar(uiState = uiState, isDarkTheme = isDarkTheme)

        val kpiNode = composeRule.onNodeWithTag("calendar_cell_kpi_$date", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        val kpiLayout = getTextLayoutResult(kpiNode, "ml/θηλ.")
        assertEquals(1, kpiLayout.lineCount)
        assertTrue(!kpiLayout.didOverflowWidth)
        assertTrue(!kpiLayout.didOverflowHeight)
        assertEquals(ext.supplementPerFeeding, kpiLayout.layoutInput.style.color)
        assertTrue(ext.supplementPerFeeding != ext.height)
        assertTrue(ext.supplementPerFeeding != ext.weight)
        assertTrue(ext.supplementPerFeeding != ext.supplement)
    }

    @Test
    fun calendarScreen_previousMonthButtonDisabledOnBirthMonth_andEnabledAfterBirthMonth() {
        val dob = LocalDate.of(2026, 11, 10)
        val today = LocalDate.of(2026, 12, 18)
        val profile = BabyProfile(
            name = "Νίκος",
            gender = BabyGender.BOY,
            birthDate = dob,
            isOnboardingCompleted = true,
        )

        val afterBirthState = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = today,
            records = emptyList(),
            priorWeight = null,
            babyProfile = profile,
            resolveWeightCarryForward = resolveWeight,
        )
        renderCalendar(uiState = afterBirthState)
        composeRule.onNodeWithTag("calendar_previous_month_button").assertIsEnabled()
        composeRule.onNodeWithTag("calendar_next_month_button").assertIsEnabled()
    }

    @Test
    fun calendarScreen_previousMonthButtonDisabledWhenDisplayedMonthEqualsBirthMonth() {
        val dob = LocalDate.of(2026, 11, 10)
        val today = LocalDate.of(2026, 12, 18)
        val profile = BabyProfile(
            name = "Νίκος",
            gender = BabyGender.BOY,
            birthDate = dob,
            isOnboardingCompleted = true,
        )

        val birthMonthState = buildCalendarUiState(
            month = YearMonth.of(2026, 11),
            today = today,
            records = emptyList(),
            priorWeight = null,
            babyProfile = profile,
            resolveWeightCarryForward = resolveWeight,
        )
        renderCalendar(uiState = birthMonthState)
        composeRule.onNodeWithTag("calendar_previous_month_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("calendar_next_month_button").assertIsEnabled()
    }

    @Test
    fun calendarTopBar_fourIconsAndTitleSubtitle_noTruncationAtFontScale15fAndLandscape() {
        val profile = BabyProfile(
            name = "Ιωάννα",
            gender = BabyGender.GIRL,
            birthDate = LocalDate.of(2026, 12, 1),
            isOnboardingCompleted = true,
        )
        val uiState = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = LocalDate.of(2026, 12, 31),
            records = emptyList(),
            priorWeight = null,
            babyProfile = profile,
            resolveWeightCarryForward = resolveWeight,
        )
        var dataClicks = 0
        var activeSize by mutableStateOf(DpSize(320.dp, 720.dp))
        var activeDarkTheme by mutableStateOf(false)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 1.5f),
            ) {
                DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(activeSize)) {
                    DayOneTheme(darkTheme = activeDarkTheme) {
                        CalendarScreen(
                            uiState = uiState,
                            isDarkTheme = activeDarkTheme,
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
                            onOpenGoogleSheetsSync = { dataClicks++ },
                        )
                    }
                }
            }
        }

        val scenarios = listOf(
            DpSize(320.dp, 720.dp) to false,
            DpSize(320.dp, 720.dp) to true,
            DpSize(360.dp, 780.dp) to false,
            DpSize(720.dp, 360.dp) to false,
        )
        for ((size, dark) in scenarios) {
            composeRule.runOnIdle {
                activeSize = size
                activeDarkTheme = dark
            }
            composeRule.waitForIdle()
            val ctx = "size=$size, dark=$dark"

            val profileBtn = composeRule.onNodeWithContentDescription("Στοιχεία νεογνού").assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Διαχείριση δεδομένων").assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Εναλλαγή φωτεινού/νυχτερινού θέματος").assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Γράφημα").assertIsDisplayed()

            composeRule.onNodeWithTag(CALENDAR_TOP_BAR_PROFILE_TAG).assertIsDisplayed()
            composeRule.onNodeWithTag(CALENDAR_TOP_BAR_DATA_MANAGEMENT_TAG).assertIsDisplayed()
            composeRule.onNodeWithTag(CALENDAR_TOP_BAR_THEME_TAG).assertIsDisplayed()
            composeRule.onNodeWithTag(CALENDAR_TOP_BAR_CHARTS_TAG).assertIsDisplayed()

            val titleNode = composeRule.onNodeWithTag(CALENDAR_BRAND_TITLE_TAG, useUnmergedTree = true).assertIsDisplayed()
            val subtitleNode = composeRule.onNodeWithTag(CALENDAR_BRAND_SUBTITLE_TAG, useUnmergedTree = true).assertIsDisplayed()

            val titleLayout = getTextLayoutResult(titleNode, "Μέρα Πρώτη ($ctx)")
            assertEquals("Μέρα Πρώτη", titleLayout.layoutInput.text.text)
            assertEquals("Expected single line title ($ctx)", 1, titleLayout.lineCount)
            assertTrue("Expected title not ellipsized ($ctx)", !titleLayout.isLineEllipsized(0))
            assertTrue("Expected title no width overflow ($ctx)", !titleLayout.didOverflowWidth)
            assertTrue("Expected title no height overflow ($ctx)", !titleLayout.didOverflowHeight)
            assertTrue("Expected title no visual overflow ($ctx)", !titleLayout.hasVisualOverflow)
            assertTrue(
                "Expected title within maxWidth ($ctx)",
                titleLayout.getLineRight(0) <= titleLayout.layoutInput.constraints.maxWidth + 1f,
            )

            val subtitleLayout = getTextLayoutResult(subtitleNode, "Ημερολόγιο της Ιωάννας ($ctx)")
            assertEquals("Ημερολόγιο της Ιωάννας", subtitleLayout.layoutInput.text.text)
            assertEquals("Expected single line subtitle ($ctx)", 1, subtitleLayout.lineCount)
            assertTrue("Expected subtitle not ellipsized ($ctx)", !subtitleLayout.isLineEllipsized(0))
            assertTrue("Expected subtitle no width overflow ($ctx)", !subtitleLayout.didOverflowWidth)
            assertTrue("Expected subtitle no height overflow ($ctx)", !subtitleLayout.didOverflowHeight)
            assertTrue("Expected subtitle no visual overflow ($ctx)", !subtitleLayout.hasVisualOverflow)
            assertTrue(
                "Expected subtitle within maxWidth ($ctx)",
                subtitleLayout.getLineRight(0) <= subtitleLayout.layoutInput.constraints.maxWidth + 1f,
            )

            val firstIconBounds = profileBtn.getUnclippedBoundsInRoot()
            val titleBounds = titleNode.getUnclippedBoundsInRoot()
            val subtitleBounds = subtitleNode.getUnclippedBoundsInRoot()
            assertTrue(
                "Expected title not overlapping first icon ($ctx): title=$titleBounds, icon=$firstIconBounds",
                titleBounds.right <= firstIconBounds.left + 0.5.dp,
            )
            assertTrue(
                "Expected subtitle not overlapping first icon ($ctx): subtitle=$subtitleBounds, icon=$firstIconBounds",
                subtitleBounds.right <= firstIconBounds.left + 0.5.dp,
            )
        }

        composeRule.onNodeWithContentDescription("Διαχείριση δεδομένων").performClick()
        assertEquals(1, dataClicks)
    }
}
