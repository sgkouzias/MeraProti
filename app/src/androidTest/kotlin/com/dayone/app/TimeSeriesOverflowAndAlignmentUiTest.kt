package com.dayone.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dayone.app.domain.model.TimeSeriesMetric
import com.dayone.app.domain.model.TimeSeriesPoint
import com.dayone.app.domain.model.TimeSeriesRange
import com.dayone.app.ui.theme.DayOneTheme
import com.dayone.app.ui.timeseries.MetricSummaryStats
import com.dayone.app.ui.timeseries.TimeSeriesScreen
import com.dayone.app.ui.timeseries.TimeSeriesUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class TimeSeriesOverflowAndAlignmentUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun weightUiState(
        minGrams: Float = 3120f,
        avgGrams: Float = 3340f,
        maxGrams: Float = 3540f,
        selectedGrams: Float = maxGrams,
        startDate: LocalDate = LocalDate.of(2026, 12, 1),
        endDate: LocalDate = LocalDate.of(2026, 12, 31),
        babyBirthDate: LocalDate = LocalDate.of(2026, 10, 15),
        range: TimeSeriesRange = TimeSeriesRange.SELECTED_MONTH,
    ): TimeSeriesUiState {
        val selectedDate = LocalDate.of(2026, 12, 27)
        val firstDate = if (startDate.plusDays(2) <= selectedDate) startDate.plusDays(2) else startDate
        val midDate = LocalDate.ofEpochDay((firstDate.toEpochDay() + selectedDate.toEpochDay()) / 2)
        val points = listOf(
            TimeSeriesPoint(
                date = firstDate,
                value = minGrams,
                isCarriedForward = false,
                sourceDate = firstDate,
                hasRecord = true,
            ),
            TimeSeriesPoint(
                date = midDate,
                value = avgGrams,
                isCarriedForward = false,
                sourceDate = midDate,
                hasRecord = true,
            ),
            TimeSeriesPoint(
                date = selectedDate,
                value = selectedGrams,
                isCarriedForward = false,
                sourceDate = selectedDate,
                hasRecord = true,
            ),
        )
        return TimeSeriesUiState(
            selectedMetric = TimeSeriesMetric.WEIGHT,
            selectedRange = range,
            referenceMonth = YearMonth.of(2026, 12),
            startDate = startDate,
            endDate = endDate,
            babyBirthDate = babyBirthDate,
            today = endDate,
            points = points,
            selectedPointIndex = points.lastIndex,
            summaryStats = MetricSummaryStats(
                minValue = minGrams,
                maxValue = maxGrams,
                averageValue = avgGrams,
                actualMeasurementsCount = points.size,
            ),
        )
    }

    private fun getTextLayoutResult(
        node: SemanticsNodeInteraction,
        label: String,
    ): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        val fetched = node.fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(layouts)
        assertTrue("Expected GetTextLayoutResult to succeed for $label", fetched == true)
        assertTrue("Expected TextLayoutResult for $label", layouts.isNotEmpty())
        return layouts.first()
    }

    private fun renderAndAssertNoOverflow(
        viewportSize: DpSize,
        fontScale: Float,
        uiState: TimeSeriesUiState,
    ) {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            val effectiveDensity = Density(density = baseDensity.density, fontScale = fontScale)
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(viewportSize)) {
                CompositionLocalProvider(LocalDensity provides effectiveDensity) {
                    DayOneTheme {
                        TimeSeriesScreen(
                            uiState = uiState,
                            onBack = {},
                            onSelectMetric = {},
                            onSelectRange = {},
                            onShiftMonth = {},
                            onSelectPointIndex = {},
                            onOpenDayEntry = {},
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val ctx = "${viewportSize.width}x${viewportSize.height}@${fontScale}x"

        // 1. 3-line top bar hierarchy: title, period, age (each single line, no overflow, clear icon spacing)
        val backBounds = composeRule.onNodeWithTag("chart_top_bar_back_button").getUnclippedBoundsInRoot()
        val shareBounds = composeRule.onNodeWithTag("chart_top_bar_share_button").getUnclippedBoundsInRoot()

        val titleNode = composeRule.onNodeWithTag("chart_top_bar_title")
        val periodNode = composeRule.onNodeWithTag("chart_top_bar_period")
        val ageNode = composeRule.onNodeWithTag("chart_top_bar_age")

        titleNode.assertIsDisplayed()
        periodNode.assertIsDisplayed()
        ageNode.assertIsDisplayed()

        val titleLayout = getTextLayoutResult(titleNode, "$ctx header title")
        val periodLayout = getTextLayoutResult(periodNode, "$ctx header period")
        val ageLayout = getTextLayoutResult(ageNode, "$ctx header age")

        listOf(
            "title" to titleLayout,
            "period" to periodLayout,
            "age" to ageLayout,
        ).forEach { (name, layout) ->
            assertEquals("$ctx header $name must stay single line", 1, layout.lineCount)
            assertFalse("$ctx header $name visual overflow", layout.hasVisualOverflow)
        }
        assertEquals("Γράφημα", titleLayout.layoutInput.text.text)

        val titleBounds = titleNode.getUnclippedBoundsInRoot()
        val periodBounds = periodNode.getUnclippedBoundsInRoot()
        val ageBounds = ageNode.getUnclippedBoundsInRoot()

        assertTrue(
            "$ctx title bottom (${titleBounds.bottom}) must be above period top (${periodBounds.top})",
            titleBounds.bottom <= periodBounds.top + 1.dp,
        )
        assertTrue(
            "$ctx period bottom (${periodBounds.bottom}) must be above age top (${ageBounds.top})",
            periodBounds.bottom <= ageBounds.top + 1.dp,
        )
        listOf(
            "title" to titleBounds,
            "period" to periodBounds,
            "age" to ageBounds,
        ).forEach { (name, bounds) ->
            assertTrue(
                "$ctx $name left (${bounds.left}) must clear back icon right (${backBounds.right})",
                backBounds.right + 4.dp <= bounds.left,
            )
            assertTrue(
                "$ctx $name right (${bounds.right}) must clear share icon left (${shareBounds.left})",
                bounds.right + 4.dp <= shareBounds.left,
            )
        }

        // 2. Selected day detail card: date, dedicated age line, and value on separate single lines
        val dateNode = composeRule.onNodeWithTag("chart_selected_day_date")
        dateNode.performScrollTo().assertIsDisplayed()
        val dateLayout = getTextLayoutResult(dateNode, "$ctx selected date")
        assertEquals("$ctx selected date must stay single line", 1, dateLayout.lineCount)
        assertFalse("$ctx selected date visual overflow", dateLayout.hasVisualOverflow)
        val renderedDateText = dateLayout.layoutInput.text.text
        assertEquals("27 Δεκεμβρίου 2026", renderedDateText)

        val ageDetailNode = composeRule.onNodeWithTag("chart_selected_day_age")
        ageDetailNode.performScrollTo().assertIsDisplayed()
        val ageDetailLayout = getTextLayoutResult(ageDetailNode, "$ctx selected age")
        assertEquals("$ctx selected age must stay single line", 1, ageDetailLayout.lineCount)
        assertFalse("$ctx selected age visual overflow", ageDetailLayout.hasVisualOverflow)

        val valueNode = composeRule.onNodeWithTag("chart_selected_day_value")
        valueNode.performScrollTo().assertIsDisplayed()
        val valueLayout = getTextLayoutResult(valueNode, "$ctx selected value")
        assertEquals("$ctx selected value must stay single line", 1, valueLayout.lineCount)
        assertFalse("$ctx selected value visual overflow", valueLayout.hasVisualOverflow)

        val dateDetailBounds = dateNode.getUnclippedBoundsInRoot()
        val ageDetailBounds = ageDetailNode.getUnclippedBoundsInRoot()
        val valueDetailBounds = valueNode.getUnclippedBoundsInRoot()
        assertTrue(
            "$ctx selected date bottom (${dateDetailBounds.bottom}) must be above age top (${ageDetailBounds.top})",
            dateDetailBounds.bottom <= ageDetailBounds.top + 1.dp,
        )
        assertTrue(
            "$ctx selected age bottom (${ageDetailBounds.bottom}) must be above value top (${valueDetailBounds.top})",
            ageDetailBounds.bottom <= valueDetailBounds.top + 1.dp,
        )

        composeRule.onNodeWithTag("chart_selected_day_edit_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assert(hasClickAction())

        // 3. Bottom 3-column stat cards: single-line values & labels, no overflow, equal heights
        val cardTags = listOf("chart_stat_min_card", "chart_stat_avg_card", "chart_stat_max_card")
        val valueTags = listOf("chart_stat_min_value", "chart_stat_avg_value", "chart_stat_max_value")
        val labelTags = listOf("chart_stat_min_label", "chart_stat_avg_label", "chart_stat_max_label")

        valueTags.forEach { tag ->
            val node = composeRule.onNodeWithTag(tag, useUnmergedTree = true)
            node.performScrollTo().assertIsDisplayed()
            val layout = getTextLayoutResult(node, "$ctx $tag")
            assertEquals("$ctx $tag lineCount", 1, layout.lineCount)
            assertFalse(
                "$ctx $tag visual overflow (w=${layout.didOverflowWidth}, h=${layout.didOverflowHeight}, " +
                    "size=${layout.size}, lineW=${layout.getLineRight(0) - layout.getLineLeft(0)}, " +
                    "lineH=${layout.getLineBottom(0) - layout.getLineTop(0)}, " +
                    "fontSize=${layout.layoutInput.style.fontSize}, " +
                    "lineHeight=${layout.layoutInput.style.lineHeight}, " +
                    "constraints=${layout.layoutInput.constraints})",
                layout.hasVisualOverflow,
            )
        }

        labelTags.forEach { tag ->
            val node = composeRule.onNodeWithTag(tag, useUnmergedTree = true)
            node.performScrollTo().assertIsDisplayed()
            val layout = getTextLayoutResult(node, "$ctx $tag")
            assertEquals("$ctx $tag lineCount", 1, layout.lineCount)
            assertFalse(
                "$ctx $tag visual overflow (w=${layout.didOverflowWidth}, h=${layout.didOverflowHeight}, " +
                    "size=${layout.size}, lineW=${layout.getLineRight(0) - layout.getLineLeft(0)}, " +
                    "lineH=${layout.getLineBottom(0) - layout.getLineTop(0)}, " +
                    "fontSize=${layout.layoutInput.style.fontSize}, " +
                    "lineHeight=${layout.layoutInput.style.lineHeight}, " +
                    "constraints=${layout.layoutInput.constraints})",
                layout.hasVisualOverflow,
            )
        }

        val heights = cardTags.map { tag ->
            composeRule.onNodeWithTag(tag).performScrollTo().getUnclippedBoundsInRoot().height.value
        }
        val minH = heights.minOrNull() ?: 0f
        val maxH = heights.maxOrNull() ?: 0f
        assertTrue(
            "$ctx stat cards must share equal height, got $heights",
            abs(maxH - minH) <= 1f,
        )
    }

    @Test
    fun weightChart_portraitNormalFont_hasNoOverflowOrClipping() {
        renderAndAssertNoOverflow(
            viewportSize = DpSize(360.dp, 780.dp),
            fontScale = 1.0f,
            uiState = weightUiState(),
        )
    }

    @Test
    fun weightChart_portraitFontScale15_hasNoOverflowOrClipping() {
        renderAndAssertNoOverflow(
            viewportSize = DpSize(360.dp, 780.dp),
            fontScale = 1.5f,
            uiState = weightUiState(),
        )
    }

    @Test
    fun weightChart_narrowPortraitFontScale15_withFiveDigitGrams_hasNoOverflowOrClipping() {
        renderAndAssertNoOverflow(
            viewportSize = DpSize(320.dp, 720.dp),
            fontScale = 1.5f,
            uiState = weightUiState(
                minGrams = 9850f,
                avgGrams = 10150f,
                maxGrams = 10450f,
                selectedGrams = 10450f,
            ),
        )
    }

    @Test
    fun weightChart_landscapeNormalFont_hasNoOverflowOrClipping() {
        renderAndAssertNoOverflow(
            viewportSize = DpSize(780.dp, 360.dp),
            fontScale = 1.0f,
            uiState = weightUiState(),
        )
    }

    @Test
    fun weightChart_landscapeFontScale15_hasNoOverflowOrClipping() {
        renderAndAssertNoOverflow(
            viewportSize = DpSize(780.dp, 360.dp),
            fontScale = 1.5f,
            uiState = weightUiState(),
        )
    }

    @Test
    fun weightChart_compactLandscapeFontScale15_hasNoOverflowOrClipping() {
        renderAndAssertNoOverflow(
            viewportSize = DpSize(720.dp, 360.dp),
            fontScale = 1.5f,
            uiState = weightUiState(),
        )
    }

    @Test
    fun weightChart_sevenDayAgeRange_keepsExactThreeLineHierarchyAtFontScale15() {
        val state = weightUiState(
            startDate = LocalDate.of(2026, 12, 21),
            endDate = LocalDate.of(2026, 12, 27),
            babyBirthDate = LocalDate.of(2026, 12, 3),
            range = TimeSeriesRange.DAYS_7,
        )
        renderAndAssertNoOverflow(
            viewportSize = DpSize(360.dp, 780.dp),
            fontScale = 1.5f,
            uiState = state,
        )
        val periodText = getTextLayoutResult(
            composeRule.onNodeWithTag("chart_top_bar_period"),
            "7d period",
        ).layoutInput.text.text
        val ageText = getTextLayoutResult(
            composeRule.onNodeWithTag("chart_top_bar_age"),
            "7d age",
        ).layoutInput.text.text
        assertEquals("21/12–27/12/2026", periodText)
        assertEquals("2 εβδ. 4 ημ. – 3 εβδ. 3 ημ.", ageText)
        val selectedDateText = getTextLayoutResult(
            composeRule.onNodeWithTag("chart_selected_day_date"),
            "7d selected date",
        ).layoutInput.text.text
        val selectedAgeText = getTextLayoutResult(
            composeRule.onNodeWithTag("chart_selected_day_age"),
            "7d selected age",
        ).layoutInput.text.text
        assertEquals("27 Δεκεμβρίου 2026", selectedDateText)
        assertEquals("3 εβδ. 3 ημ.", selectedAgeText)
    }

    @Test
    fun weightChart_sevenDayAgeRange_narrowPortraitFontScale15_hasNoOverflowOrWrap() {
        val state = weightUiState(
            startDate = LocalDate.of(2026, 12, 21),
            endDate = LocalDate.of(2026, 12, 27),
            babyBirthDate = LocalDate.of(2026, 12, 3),
            range = TimeSeriesRange.DAYS_7,
        )
        renderAndAssertNoOverflow(
            viewportSize = DpSize(320.dp, 720.dp),
            fontScale = 1.5f,
            uiState = state,
        )
    }

    private fun supplementPerFeedingUiState(): TimeSeriesUiState {
        val start = LocalDate.of(2026, 12, 21)
        val end = LocalDate.of(2026, 12, 27)
        val points = listOf(
            TimeSeriesPoint(date = start, value = 95.5f, hasRecord = true),
            TimeSeriesPoint(date = start.plusDays(3), value = 110.5f, hasRecord = true),
            TimeSeriesPoint(date = end, value = 125.5f, hasRecord = true),
        )
        return TimeSeriesUiState(
            selectedMetric = TimeSeriesMetric.SUPPLEMENT_PER_FEEDING,
            selectedRange = TimeSeriesRange.DAYS_7,
            referenceMonth = YearMonth.of(2026, 12),
            startDate = start,
            endDate = end,
            babyBirthDate = LocalDate.of(2026, 12, 3),
            today = end,
            points = points,
            selectedPointIndex = points.lastIndex,
            summaryStats = MetricSummaryStats(
                minValue = 95.5f,
                maxValue = 125.5f,
                averageValue = 110.5f,
                actualMeasurementsCount = points.size,
            ),
        )
    }

    @Test
    fun supplementPerFeedingChart_narrowPortraitFontScale15_hasNoOverflow() {
        renderAndAssertNoOverflow(
            viewportSize = DpSize(320.dp, 720.dp),
            fontScale = 1.5f,
            uiState = supplementPerFeedingUiState(),
        )
    }

    @Test
    fun supplementPerFeedingChart_compactLandscapeFontScale15_hasNoOverflow() {
        renderAndAssertNoOverflow(
            viewportSize = DpSize(720.dp, 360.dp),
            fontScale = 1.5f,
            uiState = supplementPerFeedingUiState(),
        )
    }
}
