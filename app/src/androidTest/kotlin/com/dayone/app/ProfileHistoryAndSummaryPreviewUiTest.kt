package com.dayone.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dayone.app.domain.formatter.DayShareSummaryInput
import com.dayone.app.domain.formatter.SummaryShareFormatter
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.SummaryNoteEntry
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.ui.calendar.CalendarScreen
import com.dayone.app.ui.calendar.CalendarUiState
import com.dayone.app.ui.components.SummaryShareDialog
import com.dayone.app.ui.components.SummarySharePreviewDialog
import com.dayone.app.ui.profile.BabyProfileScreen
import com.dayone.app.ui.profile.BabyProfileUiState
import com.dayone.app.ui.share.DaySummaryShareManager
import com.dayone.app.ui.share.SummarySharePayload
import com.dayone.app.ui.theme.DayOneTheme
import com.dayone.app.ui.welcome.WELCOME_BABY_PROFILE_BUTTON_TAG
import com.dayone.app.ui.welcome.WELCOME_CALENDAR_BUTTON_TAG
import com.dayone.app.ui.welcome.WELCOME_DATA_MANAGEMENT_BUTTON_TAG
import com.dayone.app.ui.welcome.WELCOME_LOGO_CARD_TAG
import com.dayone.app.ui.welcome.WELCOME_QUICK_FEEDING_BUTTON_TAG
import com.dayone.app.ui.welcome.WELCOME_TODAY_ENTRY_BUTTON_TAG
import com.dayone.app.ui.welcome.WelcomeScreen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class ProfileHistoryAndSummaryPreviewUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val shareDir
        get() = File(context.cacheDir, DaySummaryShareManager.SHARE_CACHE_SUBDIR)

    @Before
    fun setUp() {
        DaySummaryShareManager.cleanAllSharePngs(shareDir)
    }

    @After
    fun tearDown() {
        DaySummaryShareManager.cleanAllSharePngs(shareDir)
    }

    private fun sampleDayPayload(): SummarySharePayload.Day {
        val date = LocalDate.of(2026, 12, 16)
        return SummarySharePayload.Day(
            DayShareSummaryInput(
                babyName = "Μαρία",
                babyGender = BabyGender.GIRL,
                date = date,
                feedingCount = 7,
                hasBreastMilk = true,
                totalSupplementMl = 210,
                urineCount = 5,
                stoolCount = 2,
                weightDisplay = WeightDisplay(3450f, isActual = true, measuredOnDate = date),
                weightDelta = null,
                notes = listOf(SummaryNoteEntry(date, 9 * 60 + 15, "Ιδιωτική σημείωση")),
            ),
        )
    }

    private fun pngFilesInShareDir(): List<File> =
        shareDir.listFiles()?.filter { it.isFile && it.name.endsWith(".png", ignoreCase = true) }.orEmpty()

    @Test
    fun calendarScreen_doesNotShowHistoryExportEntryCard() {
        composeRule.setContent {
            DayOneTheme {
                CalendarScreen(
                    uiState = CalendarUiState(
                        displayedMonth = YearMonth.of(2026, 12),
                        today = LocalDate.of(2026, 12, 16),
                        showBackupReminder = false,
                    ),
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

        composeRule.onNodeWithText("Εξαγωγή & Ενημέρωση ιστορικού").assertDoesNotExist()
    }

    @Test
    fun babyProfileScreen_editMode_hidesDataManagementSectionMovedToHomeAndTopBar() {
        composeRule.setContent {
            DayOneTheme {
                BabyProfileScreen(
                    uiState = BabyProfileUiState(
                        isOnboarding = false,
                        requiresBirthDateCompletion = false,
                        isLoading = false,
                    ),
                    isDarkTheme = false,
                    onBack = {},
                    onNameChange = {},
                    onGenderSelect = {},
                    onBirthDateSelect = {},
                    onClearBirthDate = {},
                    onPhotoPicked = {},
                    onRemovePhoto = {},
                    onToggleRecordAlerts = {},
                    onSave = {},
                    onSkipOnboarding = {},
                    onOpenGoogleSheetsSync = {},
                )
            }
        }

        composeRule.onNodeWithText("Διαχείριση δεδομένων & ιστορικού").assertDoesNotExist()
        composeRule.onNodeWithText("Διαχείριση Δεδομένων").assertDoesNotExist()
    }

    @Test
    fun babyProfileScreen_missingDobGate_showsDataManagementSafetyHatch_andInvokesCallback() {
        val clicks = AtomicInteger(0)

        composeRule.setContent {
            DayOneTheme {
                BabyProfileScreen(
                    uiState = BabyProfileUiState(
                        isOnboarding = false,
                        requiresBirthDateCompletion = true,
                        birthDate = null,
                        isLoading = false,
                    ),
                    isDarkTheme = false,
                    onBack = {},
                    onNameChange = {},
                    onGenderSelect = {},
                    onBirthDateSelect = {},
                    onClearBirthDate = {},
                    onPhotoPicked = {},
                    onRemovePhoto = {},
                    onToggleRecordAlerts = {},
                    onSave = {},
                    onSkipOnboarding = {},
                    onOpenGoogleSheetsSync = { clicks.incrementAndGet() },
                )
            }
        }

        composeRule.onNodeWithText("Διαχείριση δεδομένων & ιστορικού")
            .performScrollTo()
            .assertIsDisplayed()

        val cardNode = composeRule.onNodeWithText("Διαχείριση Δεδομένων")
            .performScrollTo()
            .assertIsDisplayed()

        val subtitleNode = composeRule.onNodeWithText(
            "Αντίγραφα, επαναφορά & διαγραφή",
            useUnmergedTree = true,
        ).assertIsDisplayed()
        val subtitleLayouts = mutableListOf<TextLayoutResult>()
        val subtitleActionInvoked = subtitleNode.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
            .action?.invoke(subtitleLayouts) == true
        assertTrue("Expected subtitle GetTextLayoutResult action to succeed", subtitleActionInvoked)
        assertTrue("Expected subtitle TextLayoutResult", subtitleLayouts.isNotEmpty())
        val subtitleLayout = subtitleLayouts.first()
        assertEquals("Αντίγραφα, επαναφορά & διαγραφή", subtitleLayout.layoutInput.text.text)
        assertTrue("Expected subtitle <= 2 lines, got ${subtitleLayout.lineCount}", subtitleLayout.lineCount in 1..2)
        assertTrue(
            "Expected subtitle without visual overflow (didOverflowWidth=${subtitleLayout.didOverflowWidth}, didOverflowHeight=${subtitleLayout.didOverflowHeight})",
            !subtitleLayout.hasVisualOverflow,
        )

        val titleNode = composeRule.onNodeWithText(
            "Διαχείριση Δεδομένων",
            useUnmergedTree = true,
        ).assertIsDisplayed()
        val titleLayouts = mutableListOf<TextLayoutResult>()
        val titleActionInvoked = titleNode.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
            .action?.invoke(titleLayouts) == true
        assertTrue("Expected title GetTextLayoutResult action to succeed", titleActionInvoked)
        assertTrue("Expected title TextLayoutResult", titleLayouts.isNotEmpty())
        val titleLayout = titleLayouts.first()
        assertEquals("Διαχείριση Δεδομένων", titleLayout.layoutInput.text.text)
        assertTrue("Expected title <= 2 lines, got ${titleLayout.lineCount}", titleLayout.lineCount in 1..2)
        assertTrue(
            "Expected title without visual overflow (didOverflowWidth=${titleLayout.didOverflowWidth}, didOverflowHeight=${titleLayout.didOverflowHeight})",
            !titleLayout.hasVisualOverflow,
        )

        cardNode.performClick()

        assertEquals(1, clicks.get())
    }

    @Test
    fun babyProfileScreen_dataManagementCard_noOverflowOnNarrowScreenWithLargeFontScale() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density,
                    fontScale = 1.25f,
                ),
            ) {
                DayOneTheme {
                    Box(modifier = Modifier.width(340.dp)) {
                        BabyProfileScreen(
                            uiState = BabyProfileUiState(
                                isOnboarding = false,
                                requiresBirthDateCompletion = true,
                                birthDate = null,
                                isLoading = false,
                            ),
                            isDarkTheme = false,
                            onBack = {},
                            onNameChange = {},
                            onGenderSelect = {},
                            onBirthDateSelect = {},
                            onClearBirthDate = {},
                            onPhotoPicked = {},
                            onRemovePhoto = {},
                            onToggleRecordAlerts = {},
                            onSave = {},
                            onSkipOnboarding = {},
                            onOpenGoogleSheetsSync = {},
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("Διαχείριση δεδομένων & ιστορικού")
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithText("Διαχείριση Δεδομένων")
            .performScrollTo()
            .assertIsDisplayed()

        val titleNode = composeRule.onNodeWithText(
            "Διαχείριση Δεδομένων",
            useUnmergedTree = true,
        ).assertIsDisplayed()
        val titleLayouts = mutableListOf<TextLayoutResult>()
        val titleActionInvoked = titleNode.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
            .action?.invoke(titleLayouts) == true
        assertTrue("Expected title GetTextLayoutResult action to succeed", titleActionInvoked)
        assertTrue("Expected title TextLayoutResult", titleLayouts.isNotEmpty())
        val titleLayout = titleLayouts.first()
        assertEquals("Διαχείριση Δεδομένων", titleLayout.layoutInput.text.text)
        assertTrue("Expected title <= 2 lines, got ${titleLayout.lineCount}", titleLayout.lineCount in 1..2)
        assertTrue(
            "Expected title without visual overflow on narrow/large font (didOverflowWidth=${titleLayout.didOverflowWidth}, didOverflowHeight=${titleLayout.didOverflowHeight})",
            !titleLayout.hasVisualOverflow,
        )

        val subtitleNode = composeRule.onNodeWithText(
            "Αντίγραφα, επαναφορά & διαγραφή",
            useUnmergedTree = true,
        ).assertIsDisplayed()
        val subtitleLayouts = mutableListOf<TextLayoutResult>()
        val subtitleActionInvoked = subtitleNode.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
            .action?.invoke(subtitleLayouts) == true
        assertTrue("Expected subtitle GetTextLayoutResult action to succeed", subtitleActionInvoked)
        assertTrue("Expected subtitle TextLayoutResult", subtitleLayouts.isNotEmpty())
        val subtitleLayout = subtitleLayouts.first()
        assertEquals("Αντίγραφα, επαναφορά & διαγραφή", subtitleLayout.layoutInput.text.text)
        assertTrue("Expected subtitle <= 2 lines, got ${subtitleLayout.lineCount}", subtitleLayout.lineCount in 1..2)
        assertTrue(
            "Expected subtitle without visual overflow on narrow/large font (didOverflowWidth=${subtitleLayout.didOverflowWidth}, didOverflowHeight=${subtitleLayout.didOverflowHeight})",
            !subtitleLayout.hasVisualOverflow,
        )
    }

    @Test
    fun welcomeScreen_showsDataManagementDirectlyBelowBabyProfile_andNavigatesWithoutOverflow() {
        val clicks = AtomicInteger(0)
        var useLandscape by mutableStateOf(false)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density,
                    fontScale = 1.5f,
                ),
            ) {
                DayOneTheme {
                    val modifier = if (useLandscape) {
                        Modifier.width(720.dp).height(360.dp)
                    } else {
                        Modifier.width(320.dp)
                    }
                    Box(modifier = modifier) {
                        WelcomeScreen(
                            isDarkTheme = false,
                            calendarSubtitle = "Ημερολόγιο νεογνού",
                            onOpenCalendar = {},
                            onOpenTodayEntry = {},
                            onOpenBabyProfile = {},
                            onOpenDataManagement = { clicks.incrementAndGet() },
                        )
                    }
                }
            }
        }

        for (landscape in listOf(false, true)) {
            composeRule.runOnIdle { useLandscape = landscape }
            composeRule.waitForIdle()
            val profileButton = composeRule.onNodeWithTag(WELCOME_BABY_PROFILE_BUTTON_TAG)
                .performScrollTo()
                .assertIsDisplayed()
            val dataButton = composeRule.onNodeWithTag(WELCOME_DATA_MANAGEMENT_BUTTON_TAG)
                .performScrollTo()
                .assertIsDisplayed()

            val profileBounds = profileButton.getUnclippedBoundsInRoot()
            val dataBounds = dataButton.getUnclippedBoundsInRoot()
            assertTrue(
                "Expected 'Διαχείριση Δεδομένων' below 'Στοιχεία νεογνού' (landscape=$landscape): profile=$profileBounds, data=$dataBounds",
                dataBounds.top >= profileBounds.bottom,
            )

            val dataTextNode = composeRule.onNodeWithText("Διαχείριση Δεδομένων", useUnmergedTree = true)
                .assertIsDisplayed()
            val layouts = mutableListOf<TextLayoutResult>()
            assertTrue(
                dataTextNode.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
                    .action?.invoke(layouts) == true,
            )
            val layout = layouts.first()
            assertEquals(1, layout.lineCount)
            assertTrue("Expected no ellipsis on 'Διαχείριση Δεδομένων' (landscape=$landscape)", !layout.isLineEllipsized(0))
            assertTrue("Expected no overflow on 'Διαχείριση Δεδομένων' (landscape=$landscape)", !layout.hasVisualOverflow)
        }

        composeRule.onNodeWithTag(WELCOME_DATA_MANAGEMENT_BUTTON_TAG)
            .performScrollTo()
            .performClick()
        assertEquals(1, clicks.get())
    }

    @Test
    fun welcomeScreen_responsiveLogoAndOutlinedActions_noClippingAtFontScale15fAndCompactHeight() {
        val scenarios = listOf(
            Triple(DpSize(320.dp, 540.dp), false, "compact_light"),
            Triple(DpSize(320.dp, 540.dp), true, "compact_dark"),
            Triple(DpSize(360.dp, 760.dp), false, "normal_light"),
            Triple(DpSize(720.dp, 360.dp), false, "landscape_light"),
            Triple(DpSize(720.dp, 360.dp), true, "landscape_dark"),
        )
        var currentSize by mutableStateOf(scenarios.first().first)
        var currentDark by mutableStateOf(scenarios.first().second)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density,
                    fontScale = 1.5f,
                ),
            ) {
                DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(currentSize)) {
                    DayOneTheme(darkTheme = currentDark) {
                        WelcomeScreen(
                            isDarkTheme = currentDark,
                            calendarSubtitle = "Ημερολόγιο νεογνού",
                            onOpenCalendar = {},
                            onOpenTodayEntry = {},
                            onOpenBabyProfile = {},
                            onOpenDataManagement = {},
                        )
                    }
                }
            }
        }

        val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        val actionLabels = listOf(
            "Τάισμα τώρα",
            "Μηνιαίο ημερολόγιο",
            "Σημερινή καταγραφή",
            "Στοιχεία νεογνού",
            "Διαχείριση Δεδομένων",
        )

        for ((size, dark, label) in scenarios) {
            composeRule.runOnIdle {
                currentSize = size
                currentDark = dark
            }
            composeRule.waitForIdle()

            val logoCard = composeRule.onNodeWithTag(WELCOME_LOGO_CARD_TAG)
                .performScrollTo()
                .assertIsDisplayed()
            val logoBounds = logoCard.getUnclippedBoundsInRoot()
            val logoWidth = logoBounds.right - logoBounds.left
            val logoHeight = logoBounds.bottom - logoBounds.top
            assertTrue(
                "Expected square logo card ($label): width=$logoWidth, height=$logoHeight",
                kotlin.math.abs((logoWidth - logoHeight).value) <= 1f,
            )
            assertTrue(
                "Expected logo height in 96..180.dp ($label), got $logoHeight",
                logoHeight >= 95.5.dp && logoHeight <= 180.5.dp,
            )
            assertTrue(
                "Expected logo inside viewport width ($label): right=${logoBounds.right}, max=${size.width}",
                logoBounds.right <= size.width + 1.dp,
            )

            val quickButton = composeRule.onNodeWithTag(WELCOME_QUICK_FEEDING_BUTTON_TAG)
                .performScrollTo()
                .assertIsDisplayed()
                .assert(isButton)
            val calendarButton = composeRule.onNodeWithTag(WELCOME_CALENDAR_BUTTON_TAG)
                .performScrollTo()
                .assertIsDisplayed()
                .assert(isButton)
            val todayButton = composeRule.onNodeWithTag(WELCOME_TODAY_ENTRY_BUTTON_TAG)
                .performScrollTo()
                .assertIsDisplayed()
                .assert(isButton)
            val profileButton = composeRule.onNodeWithTag(WELCOME_BABY_PROFILE_BUTTON_TAG)
                .performScrollTo()
                .assertIsDisplayed()
                .assert(isButton)
            val dataButton = composeRule.onNodeWithTag(WELCOME_DATA_MANAGEMENT_BUTTON_TAG)
                .performScrollTo()
                .assertIsDisplayed()
                .assert(isButton)

            val quickBounds = quickButton.getUnclippedBoundsInRoot()
            val calendarBounds = calendarButton.getUnclippedBoundsInRoot()
            val todayBounds = todayButton.getUnclippedBoundsInRoot()
            val profileBounds = profileButton.getUnclippedBoundsInRoot()
            val dataBounds = dataButton.getUnclippedBoundsInRoot()

            assertTrue("Expected quick-add min height >= 47.5.dp ($label)", quickBounds.bottom - quickBounds.top >= 47.5.dp)
            assertTrue("Expected calendar min height >= 47.5.dp ($label)", calendarBounds.bottom - calendarBounds.top >= 47.5.dp)
            assertTrue("Expected today min height >= 47.5.dp ($label)", todayBounds.bottom - todayBounds.top >= 47.5.dp)
            assertTrue("Expected profile min height >= 47.5.dp ($label)", profileBounds.bottom - profileBounds.top >= 47.5.dp)
            assertTrue("Expected data min height >= 47.5.dp ($label)", dataBounds.bottom - dataBounds.top >= 47.5.dp)
            assertTrue("Expected calendar below quick-add ($label)", calendarBounds.top >= quickBounds.bottom)
            assertTrue("Expected today below calendar ($label)", todayBounds.top >= calendarBounds.bottom)
            assertTrue("Expected profile below today ($label)", profileBounds.top >= todayBounds.bottom)
            assertTrue("Expected data below profile ($label)", dataBounds.top >= profileBounds.bottom)

            for (text in actionLabels) {
                val node = composeRule.onNodeWithText(text, useUnmergedTree = true)
                    .performScrollTo()
                    .assertIsDisplayed()
                val layouts = mutableListOf<TextLayoutResult>()
                assertTrue(
                    "Expected GetTextLayoutResult for '$text' ($label)",
                    node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
                        .action?.invoke(layouts) == true,
                )
                val layout = layouts.first()
                assertEquals("Expected single line for '$text' ($label)", 1, layout.lineCount)
                assertTrue("Expected no ellipsis for '$text' ($label)", !layout.isLineEllipsized(0))
                assertTrue("Expected no visual overflow for '$text' ($label)", !layout.hasVisualOverflow)
            }
        }
    }

    @Test
    fun babyProfileScreen_hidesHistoryExportActionDuringOnboarding() {
        composeRule.setContent {
            DayOneTheme {
                BabyProfileScreen(
                    uiState = BabyProfileUiState(
                        isOnboarding = true,
                        isLoading = false,
                    ),
                    isDarkTheme = false,
                    onBack = {},
                    onNameChange = {},
                    onGenderSelect = {},
                    onBirthDateSelect = {},
                    onClearBirthDate = {},
                    onPhotoPicked = {},
                    onRemovePhoto = {},
                    onToggleRecordAlerts = {},
                    onSave = {},
                    onSkipOnboarding = {},
                )
            }
        }

        composeRule.onNodeWithText("Διαχείριση Δεδομένων").assertDoesNotExist()
        composeRule.onNodeWithText("Διαχείριση δεδομένων & ιστορικού").assertDoesNotExist()
    }

    @Test
    fun babyProfileScreen_upgradeMissingDobGate_showsBannerAndHidesBackButton() {
        composeRule.setContent {
            DayOneTheme {
                BabyProfileScreen(
                    uiState = BabyProfileUiState(
                        isOnboarding = false,
                        requiresBirthDateCompletion = true,
                        birthDate = null,
                        isLoading = false,
                    ),
                    isDarkTheme = false,
                    onBack = {},
                    onNameChange = {},
                    onGenderSelect = {},
                    onBirthDateSelect = {},
                    onClearBirthDate = {},
                    onPhotoPicked = {},
                    onRemovePhoto = {},
                    onToggleRecordAlerts = {},
                    onSave = {},
                    onSkipOnboarding = {},
                    onOpenGoogleSheetsSync = {},
                )
            }
        }

        composeRule.onNodeWithTag("missing_dob_gate_banner")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Απαιτείται ημερομηνία γέννησης").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Πίσω").assertDoesNotExist()
        composeRule.onNodeWithText("Διαχείριση δεδομένων & ιστορικού")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun summaryShareDialog_previewUpdatesOnPrivacyToggle_andLeavesNoFilesOnCancel() {
        val payload = sampleDayPayload()
        val fullText = SummaryShareFormatter.formatDaySummary(payload.input)
        val compactText = SummaryShareFormatter.formatDaySummaryCompactChat(payload.input)

        composeRule.setContent {
            DayOneTheme {
                SummaryShareDialog(
                    title = "Σύνοψη ημέρας",
                    shareSubject = "Μέρα Πρώτη • Σύνοψη 16/12",
                    summaryText = fullText,
                    boldLineCount = 2,
                    compactShareText = compactText,
                    imageSharePayload = payload,
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithText("Κοινοποίηση").performClick()
        composeRule.onNodeWithText("Εικόνα").performClick()

        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithContentDescription("Προεπισκόπηση κάρτας σύνοψης PNG")
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue("Expected zero PNG files before confirm", pngFilesInShareDir().isEmpty())

        composeRule.onNodeWithTag("summary_preview_privacy_name").performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithText("χωρίς όνομα", substring = true)
                .fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithContentDescription("Προεπισκόπηση κάρτας σύνοψης PNG")
                    .fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue("Expected zero PNG files after privacy toggle", pngFilesInShareDir().isEmpty())

        composeRule.onNodeWithTag("summary_preview_cancel").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Προεπισκόπηση σύνοψης").assertDoesNotExist()
        assertTrue("Expected zero PNG files after cancel", pngFilesInShareDir().isEmpty())
    }

    @Test
    fun summarySharePreviewDialog_confirmWritesExactPreviewBytes_andPreservesChartPngs() {
        shareDir.mkdirs()
        val existingChartPng = File(shareDir, "chart_weight_2026-12-16_keep.png").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        val payload = sampleDayPayload()
        val renderedBytesRef = AtomicReference<ByteArray?>(null)
        val confirmedFileRef = AtomicReference<File?>(null)

        composeRule.setContent {
            var includeName by remember { mutableStateOf(true) }
            var includeNotes by remember { mutableStateOf(true) }
            DayOneTheme {
                SummarySharePreviewDialog(
                    payload = payload,
                    hasBabyName = true,
                    hasNotes = true,
                    includeBabyName = includeName,
                    includeNotes = includeNotes,
                    onToggleBabyName = { includeName = !includeName },
                    onToggleNotes = { includeNotes = !includeNotes },
                    onDismiss = {},
                    onShareConfirmed = { file -> confirmedFileRef.set(file) },
                    renderPreview = { ctx, inputPayload, options ->
                        DaySummaryShareManager.renderSummarySharePreview(ctx, inputPayload, options).also { res ->
                            res.onSuccess { renderedBytesRef.set(it.pngBytes.copyOf()) }
                        }
                    },
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithContentDescription("Προεπισκόπηση κάρτας σύνοψης PNG")
                .fetchSemanticsNodes().isNotEmpty()
        }

        val summaryBeforeConfirm = pngFilesInShareDir().filter { it.name.startsWith("summary_") }
        assertTrue("Expected no summary PNG before confirmation", summaryBeforeConfirm.isEmpty())

        composeRule.onNodeWithTag("summary_preview_confirm").performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            confirmedFileRef.get() != null
        }

        val confirmedFile = confirmedFileRef.get()
        val renderedBytes = renderedBytesRef.get()
        assertNotNull(confirmedFile)
        assertNotNull(renderedBytes)
        assertTrue(confirmedFile!!.exists())
        assertTrue(confirmedFile.name.startsWith("summary_day_"))
        assertTrue(confirmedFile.readBytes().contentEquals(renderedBytes!!))
        assertTrue("Expected chart PNG to remain untouched", existingChartPng.exists())
    }
}
