package com.dayone.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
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
    fun babyProfileScreen_showsHistoryExportActionInDataSection_andInvokesCallback() {
        val clicks = AtomicInteger(0)

        composeRule.setContent {
            DayOneTheme {
                BabyProfileScreen(
                    uiState = BabyProfileUiState(
                        isOnboarding = false,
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

        val cardNode = composeRule.onNodeWithText("Εξαγωγή & Ενημέρωση ιστορικού")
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
            "Εξαγωγή & Ενημέρωση ιστορικού",
            useUnmergedTree = true,
        ).assertIsDisplayed()
        val titleLayouts = mutableListOf<TextLayoutResult>()
        val titleActionInvoked = titleNode.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
            .action?.invoke(titleLayouts) == true
        assertTrue("Expected title GetTextLayoutResult action to succeed", titleActionInvoked)
        assertTrue("Expected title TextLayoutResult", titleLayouts.isNotEmpty())
        val titleLayout = titleLayouts.first()
        assertEquals("Εξαγωγή & Ενημέρωση ιστορικού", titleLayout.layoutInput.text.text)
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

        composeRule.onNodeWithText("Εξαγωγή & Ενημέρωση ιστορικού")
            .performScrollTo()
            .assertIsDisplayed()

        val titleNode = composeRule.onNodeWithText(
            "Εξαγωγή & Ενημέρωση ιστορικού",
            useUnmergedTree = true,
        ).assertIsDisplayed()
        val titleLayouts = mutableListOf<TextLayoutResult>()
        val titleActionInvoked = titleNode.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
            .action?.invoke(titleLayouts) == true
        assertTrue("Expected title GetTextLayoutResult action to succeed", titleActionInvoked)
        assertTrue("Expected title TextLayoutResult", titleLayouts.isNotEmpty())
        val titleLayout = titleLayouts.first()
        assertEquals("Εξαγωγή & Ενημέρωση ιστορικού", titleLayout.layoutInput.text.text)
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

        composeRule.onNodeWithText("Εξαγωγή & Ενημέρωση ιστορικού").assertDoesNotExist()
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
