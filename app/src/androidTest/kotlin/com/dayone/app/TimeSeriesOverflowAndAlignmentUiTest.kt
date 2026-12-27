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
    ): TimeSeriesUiState {
        val startDate = LocalDate.of(2026, 12, 1)
        val endDate = LocalDate.of(2026, 12, 31)
        val selectedDate = LocalDate.of(2026, 12, 27)
        val points = listOf(
            TimeSeriesPoint(
                date = LocalDate.of(2026, 12, 3),
                value = minGrams,
                isCarriedForward = false,
                sourceDate = LocalDate.of(2026, 12, 3),
                hasRecord = true,
            ),
            TimeSeriesPoint(
                date = LocalDate.of(2026, 12, 15),
                value = avgGrams,
                isCarriedForward = false,
                sourceDate = LocalDate.of(2026, 12, 15),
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
            selectedRange = TimeSeriesRange.SELECTED_MONTH,
            referenceMonth = YearMonth.of(2026, 12),
            startDate = startDate,
            endDate = endDate,
            babyBirthDate = LocalDate.of(2026, 10, 15),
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

        // 1. Top bar subtitle must not clip before share button
        val subtitleNode = composeRule.onNodeWithTag("chart_top_bar_subtitle")
        subtitleNode.assertIsDisplayed()
        val subtitleLayout = getTextLayoutResult(subtitleNode, "$ctx subtitle")
        assertTrue("$ctx subtitle lineCount=${subtitleLayout.lineCount}", subtitleLayout.lineCount <= 2)
        assertFalse("$ctx subtitle visual overflow", subtitleLayout.hasVisualOverflow)

        val subtitleBounds = subtitleNode.getUnclippedBoundsInRoot()
        val shareBounds = composeRule.onNodeWithTag("chart_top_bar_share_button").getUnclippedBoundsInRoot()
        assertTrue(
            "$ctx subtitle right (${subtitleBounds.right}) must not overlap share left (${shareBounds.left})",
            subtitleBounds.right <= shareBounds.left + 1.dp,
        )

        // 2. Selected day detail card: date & value must not overflow; edit button clickable
        val dateNode = composeRule.onNodeWithTag("chart_selected_day_date")
        dateNode.performScrollTo().assertIsDisplayed()
        val dateLayout = getTextLayoutResult(dateNode, "$ctx selected date")
        assertTrue("$ctx selected date lineCount=${dateLayout.lineCount}", dateLayout.lineCount <= 2)
        assertFalse("$ctx selected date visual overflow", dateLayout.hasVisualOverflow)
        val renderedDateText = dateLayout.layoutInput.text.text
        assertTrue(
            "$ctx selected date missing full date text: $renderedDateText",
            renderedDateText.contains("27 Δεκεμβρίου 2026"),
        )
        assertFalse("$ctx selected date must not ellipsize", renderedDateText.contains("…"))

        val valueNode = composeRule.onNodeWithTag("chart_selected_day_value")
        valueNode.performScrollTo().assertIsDisplayed()
        val valueLayout = getTextLayoutResult(valueNode, "$ctx selected value")
        assertEquals("$ctx selected value must stay single line", 1, valueLayout.lineCount)
        assertFalse("$ctx selected value visual overflow", valueLayout.hasVisualOverflow)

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
}
