package com.dayone.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.then
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dayone.app.domain.model.HeightDisplay
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.ui.dayentry.DAY_ENTRY_FEEDBACK_BANNER_TAG
import com.dayone.app.ui.dayentry.DAY_ENTRY_SAVE_BUTTON_TAG
import com.dayone.app.ui.dayentry.DayEntryScreen
import com.dayone.app.ui.dayentry.DayEntryUiState
import com.dayone.app.ui.dayentry.HEIGHT_PREVIOUS_INFO_BANNER_TAG
import com.dayone.app.ui.dayentry.WEIGHT_PREVIOUS_INFO_BANNER_TAG
import com.dayone.app.ui.theme.DayOneTheme
import com.dayone.app.ui.welcome.WELCOME_BABY_PROFILE_BUTTON_TAG
import com.dayone.app.ui.welcome.WELCOME_CALENDAR_BUTTON_TAG
import com.dayone.app.ui.welcome.WELCOME_DATA_MANAGEMENT_BUTTON_TAG
import com.dayone.app.ui.welcome.WELCOME_LAST_FEEDING_TEXT_TAG
import com.dayone.app.ui.welcome.WELCOME_LOGO_CARD_TAG
import com.dayone.app.ui.welcome.WELCOME_QUICK_FEEDING_BUTTON_TAG
import com.dayone.app.ui.welcome.WELCOME_ROOT_TAG
import com.dayone.app.ui.welcome.WELCOME_TODAY_ENTRY_BUTTON_TAG
import com.dayone.app.ui.welcome.WelcomeScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * Instrumented Compose UI tests for v1.2.7:
 * - Compact [WelcomeScreen] keeps «Διαχείριση Δεδομένων» visible without scrolling on portrait
 *   `fontScale 1.0f` while remaining scrollable and unclipped at `fontScale 1.5f` and landscape.
 * - [DayEntryScreen] renders neutral carried-forward measurement banners, saved checkmark button,
 *   and confirmation feedback banner cleanly in both light and dark themes.
 */
@RunWith(AndroidJUnit4::class)
class V127UiAndVisualCohesionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun welcomeScreen_portraitFontScale1_0_showsDataManagementWithoutScrolling() {
        val scenarios = listOf(
            Triple(DpSize(360.dp, 680.dp), false, "portrait_680_light"),
            Triple(DpSize(360.dp, 680.dp), true, "portrait_680_dark"),
            Triple(DpSize(360.dp, 760.dp), false, "portrait_760_light"),
            Triple(DpSize(360.dp, 760.dp), true, "portrait_760_dark"),
        )
        var currentSize by mutableStateOf(scenarios.first().first)
        var currentDark by mutableStateOf(scenarios.first().second)

        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(currentSize) then
                    DeviceConfigurationOverride.FontScale(1.0f),
            ) {
                DayOneTheme(darkTheme = currentDark) {
                    WelcomeScreen(
                        isDarkTheme = currentDark,
                        calendarSubtitle = "Ημερολόγιο νεογνού",
                        lastFeedingLabel = "Τελευταίο τάισμα πριν από 45 λεπτά",
                        onOpenCalendar = {},
                        onOpenTodayEntry = {},
                        onOpenBabyProfile = {},
                        onOpenDataManagement = {},
                        onQuickAddFeedingNow = {},
                    )
                }
            }
        }

        for ((size, dark, label) in scenarios) {
            composeRule.runOnIdle {
                currentSize = size
                currentDark = dark
            }
            composeRule.waitForIdle()

            // No performScrollTo() — everything including «Διαχείριση Δεδομένων» must be visible directly
            val rootBounds = composeRule.onNodeWithTag(WELCOME_ROOT_TAG).getUnclippedBoundsInRoot()
            composeRule.onNodeWithTag(WELCOME_LOGO_CARD_TAG).assertIsDisplayed()
            composeRule.onNodeWithTag(WELCOME_LAST_FEEDING_TEXT_TAG).assertIsDisplayed()
            val quickBounds = composeRule.onNodeWithTag(WELCOME_QUICK_FEEDING_BUTTON_TAG)
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            val dataBounds = composeRule.onNodeWithTag(WELCOME_DATA_MANAGEMENT_BUTTON_TAG)
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()

            assertTrue(
                "Expected 'Διαχείριση Δεδομένων' bottom (${dataBounds.bottom}) <= root bottom (${rootBounds.bottom}) ($label)",
                dataBounds.bottom <= rootBounds.bottom + 1.dp,
            )
            val quickHeight = quickBounds.bottom - quickBounds.top
            val dataHeight = dataBounds.bottom - dataBounds.top
            assertTrue("Expected quick-add height in 47.5..54.dp ($label), got $quickHeight", quickHeight in 47.5.dp..54.dp)
            assertTrue("Expected data button height in 47.5..54.dp ($label), got $dataHeight", dataHeight in 47.5.dp..54.dp)
        }
    }

    @Test
    fun welcomeScreen_fontScale1_5AndLandscape_remainsScrollableWithoutClipping() {
        val scenarios = listOf(
            DpSize(360.dp, 680.dp) to "portrait_1_5",
            DpSize(780.dp, 360.dp) to "landscape_1_5",
        )
        var currentSize by mutableStateOf(scenarios.first().first)

        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(currentSize) then
                    DeviceConfigurationOverride.FontScale(1.5f),
            ) {
                DayOneTheme(darkTheme = true) {
                    WelcomeScreen(
                        isDarkTheme = true,
                        calendarSubtitle = "Ημερολόγιο νεογνού",
                        lastFeedingLabel = "Τελευταίο τάισμα πριν από 45 λεπτά",
                        onOpenCalendar = {},
                        onOpenTodayEntry = {},
                        onOpenBabyProfile = {},
                        onOpenDataManagement = {},
                        onQuickAddFeedingNow = {},
                    )
                }
            }
        }

        val buttonSpecs = listOf(
            WELCOME_QUICK_FEEDING_BUTTON_TAG to "Τάισμα τώρα",
            WELCOME_CALENDAR_BUTTON_TAG to "Μηνιαίο ημερολόγιο",
            WELCOME_TODAY_ENTRY_BUTTON_TAG to "Σημερινή καταγραφή",
            WELCOME_BABY_PROFILE_BUTTON_TAG to "Στοιχεία νεογνού",
            WELCOME_DATA_MANAGEMENT_BUTTON_TAG to "Διαχείριση Δεδομένων",
        )

        for ((size, label) in scenarios) {
            composeRule.runOnIdle { currentSize = size }
            composeRule.waitForIdle()

            val lastFeedNode = composeRule.onNodeWithTag(WELCOME_LAST_FEEDING_TEXT_TAG)
                .performScrollTo()
                .assertIsDisplayed()
            assertSingleLineNoOverflow(lastFeedNode, "last_feeding ($label)")

            for ((tag, text) in buttonSpecs) {
                composeRule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
                val textNode = composeRule.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
                assertSingleLineNoOverflow(textNode, "$text ($label)")
            }
        }
    }

    @Test
    fun dayEntryScreen_previousBannersSavedCheckmarkAndFeedbackBanner_renderCleanlyInDarkAndLight() {
        val today = LocalDate.of(2027, 1, 2)
        val prevDate = today.minusDays(2)
        var useDark by mutableStateOf(true)

        composeRule.setContent {
            DayOneTheme(darkTheme = useDark) {
                DayEntryScreen(
                    uiState = DayEntryUiState(
                        date = today,
                        today = today,
                        isActualWeightSavedToday = false,
                        effectiveWeight = WeightDisplay(grams = 3450f, isActual = false, measuredOnDate = prevDate),
                        isActualHeightSavedToday = false,
                        effectiveHeight = HeightDisplay(heightMm = 520, isActual = false, measuredOnDate = prevDate),
                        hasUnsavedChanges = false,
                        saveFeedbackMessage = "Οι καταχωρήσεις για 02/01/2027 αποθηκεύτηκαν.",
                    ),
                    onBack = {},
                    onSelectDate = {},
                    onOpenAddSlot = {},
                    onOpenEditSlot = {},
                    onDismissSlotDialog = {},
                    onSaveSlot = { _, _, _, _ -> },
                    onDeleteSlot = {},
                    onUrineCountChange = {},
                    onStoolCountChange = {},
                    onWeightGramsChange = {},
                    onClearTodayWeight = {},
                    onHeightCmChange = {},
                    onClearTodayHeight = {},
                    onSaveRecord = {},
                    onDismissFeedback = {},
                )
            }
        }

        for (dark in listOf(true, false)) {
            composeRule.runOnIdle { useDark = dark }
            composeRule.waitForIdle()

            val saveBounds = composeRule.onNodeWithTag(DAY_ENTRY_SAVE_BUTTON_TAG)
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            assertTrue(
                "Expected save checkmark touch target >= 48dp (dark=$dark), got ${saveBounds.right - saveBounds.left} x ${saveBounds.bottom - saveBounds.top}",
                (saveBounds.right - saveBounds.left) >= 47.5.dp &&
                    (saveBounds.bottom - saveBounds.top) >= 47.5.dp,
            )

            composeRule.onNodeWithTag(DAY_ENTRY_FEEDBACK_BANNER_TAG)
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithText("Οι καταχωρήσεις για 02/01/2027 αποθηκεύτηκαν.")
                .assertIsDisplayed()

            composeRule.onNodeWithTag(WEIGHT_PREVIOUS_INFO_BANNER_TAG)
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag(HEIGHT_PREVIOUS_INFO_BANNER_TAG)
                .performScrollTo()
                .assertIsDisplayed()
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
