package com.dayone.app

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.ui.calendar.CALENDAR_BRAND_HOME_TAG
import com.dayone.app.ui.calendar.CALENDAR_BRAND_TITLE_TAG
import com.dayone.app.ui.calendar.CALENDAR_TOP_BAR_CHARTS_TAG
import com.dayone.app.ui.calendar.CALENDAR_TOP_BAR_DATA_MANAGEMENT_TAG
import com.dayone.app.ui.calendar.CALENDAR_TOP_BAR_PROFILE_TAG
import com.dayone.app.ui.calendar.CALENDAR_TOP_BAR_THEME_TAG
import com.dayone.app.ui.dayentry.DAY_ENTRY_VIEW_ONLY_BANNER_TAG
import com.dayone.app.ui.dayentry.DAY_ENTRY_VIEW_ONLY_BUTTON_TAG
import com.dayone.app.ui.dayentry.STOOL_GAP_WARNING_BANNER_TAG
import com.dayone.app.ui.dayentry.STOOL_GAP_WARNING_TEXT_TAG
import com.dayone.app.ui.datamanagement.DRIVE_SYNC_CREATE_BUTTON_TEXT_TAG
import com.dayone.app.ui.datamanagement.DRIVE_SYNC_OPT_IN_DIALOG_TAG
import com.dayone.app.ui.datamanagement.DRIVE_SYNC_PICK_BUTTON_TEXT_TAG
import com.dayone.app.ui.util.GreekFormatters
import com.dayone.app.ui.welcome.WELCOME_BABY_PROFILE_BUTTON_TAG
import com.dayone.app.ui.welcome.WELCOME_CALENDAR_BUTTON_TAG
import com.dayone.app.ui.welcome.WELCOME_DATA_MANAGEMENT_BUTTON_TAG
import com.dayone.app.ui.welcome.WELCOME_LOGO_CARD_TAG
import com.dayone.app.ui.welcome.WELCOME_TODAY_ENTRY_BUTTON_TAG
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.YearMonth

/**
 * Verifies that [MainActivity] preserves the active route, displayed month, and pre-birth month
 * guard across configuration-change activity recreation (`ActivityScenario.recreate()`).
 */
@RunWith(AndroidJUnit4::class)
class RotationStateRetentionInstrumentedTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var app: DayOneApplication
    private var originalProfile: BabyProfile? = null
    private var originalDarkThemeOverride: Boolean? = null
    private lateinit var birthDate: LocalDate
    private lateinit var birthMonth: YearMonth

    @Before
    fun setUp() {
        app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as DayOneApplication
        val today = LocalDate.now(app.container.clock)
        birthDate = today.minusMonths(1).withDayOfMonth(10)
        birthMonth = YearMonth.from(birthDate)
        runBlocking {
            originalProfile = app.container.repository.getBabyProfile()
            originalDarkThemeOverride = app.container.themePreferenceStore.getDarkThemeOverride()
            app.container.repository.saveBabyProfile(
                BabyProfile(
                    name = "Νίκος",
                    gender = BabyGender.BOY,
                    birthDate = birthDate,
                    isOnboardingCompleted = true,
                ),
            )
        }
    }

    @After
    fun tearDown() {
        runBlocking {
            app.container.themePreferenceStore.setDarkThemeOverride(originalDarkThemeOverride)
            val prev = originalProfile
            if (prev != null) {
                app.container.repository.saveBabyProfile(prev)
            } else {
                app.container.repository.clearAllData()
            }
        }
    }

    @Test
    fun calendarBirthMonthAndDisabledPreviousButtonSurviveActivityRecreate() {
        val expectedMonthLabel = GreekFormatters.formatMonthYear(birthMonth)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithText("Μηνιαίο ημερολόγιο").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Μηνιαίο ημερολόγιο").performClick()

            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithText("Σύνοψη μήνα", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("calendar_previous_month_button").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithText(expectedMonthLabel).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("calendar_previous_month_button").assertIsNotEnabled()

            scenario.recreate()

            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithText(expectedMonthLabel).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Μηνιαίο ημερολόγιο").assertDoesNotExist()
            composeRule.onNodeWithTag("calendar_previous_month_button").assertIsNotEnabled()
        }
    }

    @Test
    fun dayEntryAndTimeSeriesRoutesSurviveActivityRecreate() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithText("Σημερινή καταγραφή").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Σημερινή καταγραφή").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithText("Μητρικός θηλασμός & Συμπλήρωμα").fetchSemanticsNodes().isNotEmpty()
            }

            scenario.recreate()

            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithText("Μητρικός θηλασμός & Συμπλήρωμα").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Μηνιαίο ημερολόγιο").assertDoesNotExist()

            // Navigate back to Calendar, then open Charts (TimeSeries) and recreate again
            composeRule.onNodeWithContentDescription("Πίσω στο ημερολόγιο").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithText("Σύνοψη μήνα", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithContentDescription("Γράφημα").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithText("Γράφημα").fetchSemanticsNodes().isNotEmpty()
            }

            scenario.recreate()

            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithText("Γράφημα").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Γράφημα").assertIsDisplayed()
            composeRule.onNodeWithText("Μηνιαίο ημερολόγιο").assertDoesNotExist()
        }
    }

    @Test
    fun stoolGapWarningBannerSurvivesActivityRecreateOnSingleLine() {
        val today = LocalDate.now(app.container.clock)
        runBlocking {
            app.container.repository.saveDayRecord(DayRecord(date = today.minusDays(3), stoolCount = 1))
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithText("Σημερινή καταγραφή").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Σημερινή καταγραφή").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithTag(STOOL_GAP_WARNING_BANNER_TAG).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag(STOOL_GAP_WARNING_BANNER_TAG)
                .performScrollTo()
                .assertIsDisplayed()

            scenario.recreate()

            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithTag(STOOL_GAP_WARNING_BANNER_TAG).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag(STOOL_GAP_WARNING_BANNER_TAG)
                .performScrollTo()
                .assertIsDisplayed()
            val textNode = composeRule.onNodeWithTag(STOOL_GAP_WARNING_TEXT_TAG, useUnmergedTree = true)
                .assertIsDisplayed()
            val layouts = mutableListOf<TextLayoutResult>()
            assertTrue(
                textNode.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
                    .action?.invoke(layouts) == true,
            )
            assertTrue(layouts.isNotEmpty())
            assertEquals(1, layouts.first().lineCount)
            assertTrue(!layouts.first().hasVisualOverflow)
        }
    }

    @Test
    fun driveSyncOptInDialogSurvivesActivityRecreateWithoutOverflow() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithText("Διαχείριση Δεδομένων").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Διαχείριση Δεδομένων")
                .performScrollTo()
                .performClick()

            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithTag(DRIVE_SYNC_PICK_BUTTON_TEXT_TAG, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag(DRIVE_SYNC_PICK_BUTTON_TEXT_TAG, useUnmergedTree = true)
                .performScrollTo()
                .performClick()

            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithTag(DRIVE_SYNC_OPT_IN_DIALOG_TAG).fetchSemanticsNodes().isNotEmpty()
            }

            scenario.recreate()

            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithTag(DRIVE_SYNC_OPT_IN_DIALOG_TAG).fetchSemanticsNodes().isNotEmpty()
            }
            val createNode = composeRule.onNodeWithTag(DRIVE_SYNC_CREATE_BUTTON_TEXT_TAG, useUnmergedTree = true)
                .assertIsDisplayed()
            val layouts = mutableListOf<TextLayoutResult>()
            assertTrue(
                createNode.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
                    .action?.invoke(layouts) == true,
            )
            assertTrue(layouts.isNotEmpty())
            assertTrue(!layouts.first().hasVisualOverflow)
        }
    }

    @Test
    fun calendarTopBarDataManagementNavigationSurvivesActivityRecreate() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithText("Μηνιαίο ημερολόγιο").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Μηνιαίο ημερολόγιο").performClick()

            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithText("Σύνοψη μήνα", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithContentDescription("Διαχείριση δεδομένων").performClick()

            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithText("Διαχείριση Δεδομένων").fetchSemanticsNodes().isNotEmpty()
            }

            scenario.recreate()

            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithText("Διαχείριση Δεδομένων").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Διαχείριση Δεδομένων").assertIsDisplayed()
            composeRule.onNodeWithText("Μηνιαίο ημερολόγιο").assertDoesNotExist()
        }
    }

    @Test
    fun welcomeScreenLogoAndOutlinedActionsSurviveActivityRecreate() {
        val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            repeat(2) { iteration ->
                val phase = if (iteration == 0) "initial" else "recreated"
                composeRule.waitUntil(timeoutMillis = 10_000L) {
                    composeRule.onAllNodesWithTag(WELCOME_LOGO_CARD_TAG).fetchSemanticsNodes().isNotEmpty()
                }
                val logoBounds = composeRule.onNodeWithTag(WELCOME_LOGO_CARD_TAG)
                    .performScrollTo()
                    .assertIsDisplayed()
                    .getUnclippedBoundsInRoot()
                assertTrue(
                    "Expected visible logo card ($phase): $logoBounds",
                    logoBounds.bottom - logoBounds.top >= 95.5.dp,
                )

                listOf(
                    WELCOME_CALENDAR_BUTTON_TAG to "Μηνιαίο ημερολόγιο",
                    WELCOME_TODAY_ENTRY_BUTTON_TAG to "Σημερινή καταγραφή",
                    WELCOME_BABY_PROFILE_BUTTON_TAG to "Στοιχεία νεογνού",
                    WELCOME_DATA_MANAGEMENT_BUTTON_TAG to "Διαχείριση Δεδομένων",
                ).forEach { (tag, label) ->
                    val buttonBounds = composeRule.onNodeWithTag(tag)
                        .performScrollTo()
                        .assertIsDisplayed()
                        .assert(isButton)
                        .getUnclippedBoundsInRoot()
                    assertTrue(
                        "Expected '$label' height >= 48.dp ($phase), got ${buttonBounds.bottom - buttonBounds.top}",
                        buttonBounds.bottom - buttonBounds.top >= 48.dp,
                    )
                    val textNode = composeRule.onNodeWithText(label, useUnmergedTree = true)
                        .performScrollTo()
                        .assertIsDisplayed()
                    val layouts = mutableListOf<TextLayoutResult>()
                    assertTrue(
                        textNode.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
                            .action?.invoke(layouts) == true,
                    )
                    val layout = layouts.first()
                    assertEquals("Expected single line '$label' ($phase)", 1, layout.lineCount)
                    assertTrue("Expected no ellipsis '$label' ($phase)", !layout.isLineEllipsized(0))
                    assertTrue("Expected no visual overflow '$label' ($phase)", !layout.hasVisualOverflow)
                }

                if (iteration == 0) {
                    scenario.recreate()
                }
            }
        }
    }

    @Test
    fun mainActivity_edgeToEdgeWelcomeAndCalendarTopBarSurviveRecreate() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            repeat(2) { iteration ->
                composeRule.waitUntil(timeoutMillis = 10_000L) {
                    composeRule.onAllNodesWithTag(WELCOME_LOGO_CARD_TAG).fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag(WELCOME_LOGO_CARD_TAG).performScrollTo().assertIsDisplayed()
                composeRule.onNodeWithTag(WELCOME_CALENDAR_BUTTON_TAG).performScrollTo().assertIsDisplayed()
                composeRule.onNodeWithTag(WELCOME_TODAY_ENTRY_BUTTON_TAG).performScrollTo().assertIsDisplayed()
                composeRule.onNodeWithTag(WELCOME_BABY_PROFILE_BUTTON_TAG).performScrollTo().assertIsDisplayed()
                composeRule.onNodeWithTag(WELCOME_DATA_MANAGEMENT_BUTTON_TAG).performScrollTo().assertIsDisplayed()
                if (iteration == 0) {
                    scenario.recreate()
                }
            }

            composeRule.onNodeWithTag(WELCOME_CALENDAR_BUTTON_TAG).performScrollTo().performClick()
            repeat(2) { iteration ->
                composeRule.waitUntil(timeoutMillis = 10_000L) {
                    composeRule.onAllNodesWithTag(CALENDAR_TOP_BAR_DATA_MANAGEMENT_TAG)
                        .fetchSemanticsNodes()
                        .isNotEmpty()
                }
                composeRule.onNodeWithTag(CALENDAR_TOP_BAR_PROFILE_TAG).assertIsDisplayed()
                composeRule.onNodeWithTag(CALENDAR_TOP_BAR_DATA_MANAGEMENT_TAG).assertIsDisplayed()
                composeRule.onNodeWithTag(CALENDAR_TOP_BAR_THEME_TAG).assertIsDisplayed()
                composeRule.onNodeWithTag(CALENDAR_TOP_BAR_CHARTS_TAG).assertIsDisplayed()
                if (iteration == 0) {
                    scenario.recreate()
                }
            }
        }
    }

    @Test
    fun calendarBrandLogoRoutesToWelcomeNotBabyProfile_andProfileIconKeepsProfileRoute() {
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithTag(WELCOME_CALENDAR_BUTTON_TAG).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag(WELCOME_CALENDAR_BUTTON_TAG).performScrollTo().performClick()

            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithTag(CALENDAR_BRAND_TITLE_TAG, useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            composeRule.onNodeWithTag(CALENDAR_BRAND_TITLE_TAG, useUnmergedTree = true)
                .assertIsDisplayed()
            composeRule.onNodeWithTag(CALENDAR_BRAND_HOME_TAG)
                .assertIsDisplayed()
                .performClick()

            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithTag(WELCOME_LOGO_CARD_TAG).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag(WELCOME_LOGO_CARD_TAG).assertIsDisplayed()
            composeRule.onNodeWithText("Στοιχεία νεογνού").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("Αποθήκευση").assertDoesNotExist()

            // Return to Calendar and verify top-bar profile icon still opens Baby Profile
            composeRule.onNodeWithTag(WELCOME_CALENDAR_BUTTON_TAG).performScrollTo().performClick()
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithTag(CALENDAR_TOP_BAR_PROFILE_TAG).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag(CALENDAR_TOP_BAR_PROFILE_TAG).performClick()
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithText("Στοιχεία νεογνού").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Ημερομηνία γέννησης (Μέρα Πρώτη)")
                .performScrollTo()
                .assertIsDisplayed()
        }
    }

    @Test
    fun themeTogglePersistsAcrossColdStartActivityLaunch() {
        runBlocking {
            app.container.themePreferenceStore.setDarkThemeOverride(false)
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithTag(WELCOME_CALENDAR_BUTTON_TAG).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag(WELCOME_CALENDAR_BUTTON_TAG).performScrollTo().performClick()
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithTag(CALENDAR_TOP_BAR_THEME_TAG).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag(CALENDAR_TOP_BAR_THEME_TAG).performClick()
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                runBlocking { app.container.themePreferenceStore.getDarkThemeOverride() == true }
            }
        }

        // Fresh cold-start Activity launch must retain dark override
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithTag(WELCOME_LOGO_CARD_TAG).fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(true, runBlocking { app.container.themePreferenceStore.getDarkThemeOverride() })
        }
    }

    @Test
    fun dayEntryViewOnlyModeSurvivesActivityRecreate() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithText("Σημερινή καταγραφή").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Σημερινή καταγραφή").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithTag(DAY_ENTRY_VIEW_ONLY_BUTTON_TAG).fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNodeWithTag(DAY_ENTRY_VIEW_ONLY_BUTTON_TAG).performClick()
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                composeRule.onAllNodesWithTag(DAY_ENTRY_VIEW_ONLY_BANNER_TAG).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag(DAY_ENTRY_VIEW_ONLY_BANNER_TAG).assertIsDisplayed()

            scenario.recreate()

            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithTag(DAY_ENTRY_VIEW_ONLY_BANNER_TAG).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag(DAY_ENTRY_VIEW_ONLY_BANNER_TAG).assertIsDisplayed()
            composeRule.onNodeWithTag(DAY_ENTRY_VIEW_ONLY_BUTTON_TAG)
                .assert(androidx.compose.ui.test.hasStateDescription("Προβολή μόνο: Ενεργή"))
        }
    }
}
