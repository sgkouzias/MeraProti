package com.dayone.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dayone.app.domain.model.HeightDisplay
import com.dayone.app.domain.model.WeightDeltaSummary
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.ui.calendar.CalendarScreen
import com.dayone.app.ui.calendar.CalendarUiState
import com.dayone.app.ui.calendar.MONTHLY_SUMMARY_HEIGHT_TAG
import com.dayone.app.ui.calendar.MONTHLY_SUMMARY_WEIGHT_TAG
import com.dayone.app.ui.theme.DayOneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.YearMonth

/**
 * Instrumented Compose UI tests verifying v1.2.8 visual cohesion on [CalendarScreen]'s
 * «Σύνοψη μήνα» carried-forward weight & height cards across light/dark themes and font scales.
 */
@RunWith(AndroidJUnit4::class)
class V128MonthlySummaryCohesionUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun monthlySummaryCarriedForwardWeightAndHeight_renderCleanlyAcrossThemesAndFontScales() {
        val measuredDate = LocalDate.of(2026, 12, 10)
        val today = LocalDate.of(2026, 12, 20)
        val scenarios = listOf(
            Triple(false, 1.0f, "light_1_0"),
            Triple(true, 1.0f, "dark_1_0"),
            Triple(false, 1.5f, "light_1_5"),
            Triple(true, 1.5f, "dark_1_5"),
        )
        var currentDark by mutableStateOf(scenarios.first().first)
        var currentFontScale by mutableStateOf(scenarios.first().second)

        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(currentFontScale)) {
                DayOneTheme(darkTheme = currentDark) {
                    CalendarScreen(
                        uiState = CalendarUiState(
                            displayedMonth = YearMonth.of(2026, 12),
                            today = today,
                            calendarSubtitle = "Ημερολόγιο νεογνού",
                            latestDisplayWeight = WeightDisplay(
                                grams = 3450f,
                                isActual = false,
                                measuredOnDate = measuredDate,
                            ),
                            latestWeightDelta = WeightDeltaSummary(
                                currentWeightGrams = 3450f,
                                currentDate = measuredDate,
                                previousActualWeightGrams = 3300f,
                                previousActualDate = measuredDate.minusDays(5),
                                deltaFromPreviousGrams = 150,
                            ),
                            latestDisplayHeight = HeightDisplay(
                                heightMm = 520,
                                isActual = false,
                                measuredOnDate = measuredDate,
                            ),
                        ),
                        isDarkTheme = currentDark,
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

        val expectedTexts = listOf(
            "Από προηγούμενη ζύγιση (10/12/2026)",
            "3.450 g (3,45 kg)",
            "Ύψος από προηγούμενη μέτρηση (10/12/2026)",
            "52 cm",
        )

        for ((dark, scale, label) in scenarios) {
            composeRule.runOnIdle {
                currentDark = dark
                currentFontScale = scale
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag(MONTHLY_SUMMARY_WEIGHT_TAG)
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag(MONTHLY_SUMMARY_HEIGHT_TAG)
                .performScrollTo()
                .assertIsDisplayed()

            for (text in expectedTexts) {
                val node = composeRule.onNodeWithText(text, useUnmergedTree = true)
                    .performScrollTo()
                    .assertIsDisplayed()
                assertSingleLineNoOverflow(node, "$text ($label)")
            }
        }
    }

    private fun assertSingleLineNoOverflow(
        node: androidx.compose.ui.test.SemanticsNodeInteraction,
        label: String,
    ) {
        val layouts = mutableListOf<TextLayoutResult>()
        val ok = node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
            .action?.invoke(layouts) == true
        assertTrue("Expected TextLayoutResult for $label", ok && layouts.isNotEmpty())
        val layout = layouts.first()
        assertEquals("Expected single line for $label", 1, layout.lineCount)
        assertTrue("Expected no ellipsis for $label", !layout.isLineEllipsized(0))
        assertTrue("Expected no visual overflow for $label", !layout.hasVisualOverflow)
    }
}
