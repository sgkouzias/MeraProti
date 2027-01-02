package com.dayone.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dayone.app.data.local.DayOneDatabase
import com.dayone.app.data.repository.DayOneRepositoryImpl
import com.dayone.app.domain.formatter.DayShareSummaryInput
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.usecase.ManageFeedingSlotUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.usecase.SaveDayRecordUseCase
import com.dayone.app.domain.validation.ValidationError
import com.dayone.app.ui.calendar.CALENDAR_MONTH_CARD_TAG
import com.dayone.app.ui.calendar.CalendarScreen
import com.dayone.app.ui.calendar.CalendarViewModel
import com.dayone.app.ui.components.SUMMARY_SHARE_DIALOG_TAG
import com.dayone.app.ui.components.SUMMARY_SHARE_PREVIEW_DIALOG_TAG
import com.dayone.app.ui.components.SummaryShareDialog
import com.dayone.app.ui.components.SummarySharePreviewDialog
import com.dayone.app.ui.dayentry.DAY_ENTRY_CONTENT_TAG
import com.dayone.app.ui.dayentry.DAY_ENTRY_VIEW_ONLY_BUTTON_TAG
import com.dayone.app.ui.dayentry.DayEntryScreen
import com.dayone.app.ui.dayentry.DayEntryViewModel
import com.dayone.app.ui.dayentry.FEEDING_SLOT_HOUR_INPUT_TAG
import com.dayone.app.ui.dayentry.FEEDING_SLOT_MINUTE_INPUT_TAG
import com.dayone.app.ui.dayentry.FEEDING_SLOT_TIME_ERROR_TAG
import com.dayone.app.ui.share.DaySummaryShareManager
import com.dayone.app.ui.share.SummarySharePayload
import com.dayone.app.ui.theme.DayOneTheme
import com.dayone.app.ui.util.GreekFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger

/**
 * Instrumented Compose UI tests for v1.2.13 safe sweep/swipe navigation:
 * - Horizontal day sweep on [DayEntryScreen] at `fontScale = 1.5f` (including `view_only` mode,
 *   dead-zone rejection, system edge-back protection, future-day guard, and visible `<`/`>`/`←`).
 * - Horizontal month sweep on [CalendarScreen] strictly clamped to birth month, disabled in
 *   multi-day selection mode, and never toggling theme.
 * - Zero swipe-to-delete on feeding slots and non-dismissal of [FeedingSlotDialog] with inline
 *   validation errors (`ml > 500` and duplicate `HH:mm`).
 * - Vertical swipe-down dismissal on non-destructive share preview dialogs without leaving temp
 *   PNG files in cache.
 */
@RunWith(AndroidJUnit4::class)
class V1213SweepNavigationUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var database: DayOneDatabase
    private lateinit var repository: DayOneRepositoryImpl
    private lateinit var viewModelStore: ViewModelStore

    private val athensZone = ZoneId.of("Europe/Athens")
    private val fixedToday = LocalDate.of(2026, 12, 20)
    private val fixedClock = Clock.fixed(Instant.parse("2026-12-20T09:00:00Z"), athensZone)

    private val shareDir
        get() = File(
            InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            DaySummaryShareManager.SHARE_CACHE_SUBDIR,
        )

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        viewModelStore = ViewModelStore()
        // Use Room's default process-lifetime ArchTaskExecutor to avoid executor shutdown crashes.
        database = Room.inMemoryDatabaseBuilder(context, DayOneDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = DayOneRepositoryImpl(database.dayOneDao())
        DaySummaryShareManager.cleanAllSharePngs(shareDir)
    }

    @After
    fun tearDown() {
        composeRule.runOnIdle { viewModelStore.clear() }
        database.close()
        DaySummaryShareManager.cleanAllSharePngs(shareDir)
    }

    private fun createDayEntryViewModel(initialDate: LocalDate = fixedToday): DayEntryViewModel =
        ViewModelProvider(
            viewModelStore,
            DayEntryViewModel.factory(
                initialDate = initialDate,
                repository = repository,
                manageFeedingSlot = ManageFeedingSlotUseCase(repository),
                saveDayRecord = SaveDayRecordUseCase(repository),
                resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
                computationDispatcher = Dispatchers.Main.immediate,
                clock = fixedClock,
            ),
        )[DayEntryViewModel::class.java]

    private fun setDayEntryContent(
        viewModel: DayEntryViewModel,
        fontScale: Float = 1.0f,
    ) {
        composeRule.setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = fontScale),
            ) {
                DayOneTheme {
                    DayEntryScreen(
                        uiState = uiState,
                        onBack = {},
                        onSelectDate = viewModel::onSelectDate,
                        onOpenAddSlot = viewModel::onOpenAddSlotDialog,
                        onOpenEditSlot = viewModel::onOpenEditSlotDialog,
                        onDismissSlotDialog = viewModel::onDismissSlotDialog,
                        onSaveSlot = viewModel::onSaveSlot,
                        onDeleteSlot = viewModel::onDeleteSlot,
                        onUrineCountChange = viewModel::onUrineCountChange,
                        onStoolCountChange = viewModel::onStoolCountChange,
                        onWeightGramsChange = viewModel::onWeightGramsChange,
                        onClearTodayWeight = viewModel::onClearTodayWeight,
                        onHeightCmChange = viewModel::onHeightCmChange,
                        onClearTodayHeight = viewModel::onClearTodayHeight,
                        onSaveRecord = viewModel::onSaveRecord,
                        onDismissFeedback = viewModel::onDismissFeedback,
                        onDismissRecordAlerts = viewModel::onDismissRecordAlerts,
                        onUndoDeleteSlot = viewModel::onUndoDeleteSlot,
                        onDismissUndoDeleteSlot = viewModel::onDismissUndoDeleteSlot,
                        onClearSlotDialogError = viewModel::onClearSlotDialogError,
                        onToggleViewOnly = viewModel::onToggleViewOnly,
                    )
                }
            }
        }
    }

    @Test
    fun dayEntryScreen_horizontalSweepSwitchesDays_worksInViewOnly_ignoresMicroMovesAndEdge_andKeepsButtonsVisible() {
        val viewModel = createDayEntryViewModel(fixedToday)
        setDayEntryContent(viewModel, fontScale = 1.5f)
        composeRule.waitForIdle()

        // Explicit navigation buttons remain visible
        composeRule.onNodeWithContentDescription("Πίσω στο ημερολόγιο").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Προηγούμενη ημέρα").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Επόμενη ημέρα").assertIsDisplayed()

        val microMovePx = with(composeRule.density) { 16.dp.toPx() }
        val edgeStartPx = with(composeRule.density) { 6.dp.toPx() }

        // Micro-move (< 40dp dead zone) must NOT change day
        composeRule.onNodeWithTag(DAY_ENTRY_CONTENT_TAG).performTouchInput {
            swipeRight(
                startX = centerX,
                endX = centerX + microMovePx,
                durationMillis = 60L,
            )
        }
        composeRule.waitForIdle()
        assertEquals(fixedToday, viewModel.uiState.value.date)

        // Drag starting inside system edge-back zone (6dp < 24dp) must NOT change day
        composeRule.onNodeWithTag(DAY_ENTRY_CONTENT_TAG).performTouchInput {
            swipeRight(
                startX = edgeStartPx,
                endX = width * 0.85f,
                durationMillis = 200L,
            )
        }
        composeRule.waitForIdle()
        assertEquals(fixedToday, viewModel.uiState.value.date)

        // Swipe-left at today (future guard) must NOT advance past today
        composeRule.onNodeWithTag(DAY_ENTRY_CONTENT_TAG).performTouchInput {
            swipeLeft(
                startX = width * 0.8f,
                endX = width * 0.2f,
                durationMillis = 200L,
            )
        }
        composeRule.waitForIdle()
        assertEquals(fixedToday, viewModel.uiState.value.date)

        // Deliberate swipe-right navigates to previous day and keeps < / > / ← visible
        composeRule.onNodeWithTag(DAY_ENTRY_CONTENT_TAG).performTouchInput {
            swipeRight(
                startX = width * 0.2f,
                endX = width * 0.8f,
                durationMillis = 220L,
            )
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.date == fixedToday.minusDays(1)
        }
        composeRule.onNodeWithContentDescription("Πίσω στο ημερολόγιο").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Προηγούμενη ημέρα").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Επόμενη ημέρα").assertIsDisplayed()

        // Enable view_only -> horizontal sweep still browses days without toggling view_only off
        composeRule.onNodeWithTag(DAY_ENTRY_VIEW_ONLY_BUTTON_TAG).performClick()
        composeRule.waitForIdle()
        assertTrue(viewModel.uiState.value.isViewOnly)

        composeRule.onNodeWithTag(DAY_ENTRY_CONTENT_TAG).performTouchInput {
            swipeRight(
                startX = width * 0.2f,
                endX = width * 0.8f,
                durationMillis = 220L,
            )
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.date == fixedToday.minusDays(2)
        }
        assertTrue(viewModel.uiState.value.isViewOnly)

        composeRule.onNodeWithTag(DAY_ENTRY_CONTENT_TAG).performTouchInput {
            swipeLeft(
                startX = width * 0.8f,
                endX = width * 0.2f,
                durationMillis = 220L,
            )
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.date == fixedToday.minusDays(1)
        }
        assertTrue(viewModel.uiState.value.isViewOnly)
    }

    @Test
    fun calendarScreen_horizontalSweepSwitchesMonths_respectsBirthMonthClamp_andDoesNotToggleTheme() {
        runBlocking {
            repository.saveBabyProfile(
                BabyProfile(
                    birthDate = LocalDate.of(2026, 11, 14),
                    isOnboardingCompleted = true,
                ),
            )
        }
        val viewModel = ViewModelProvider(
            viewModelStore,
            CalendarViewModel.factory(
                repository = repository,
                resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
                todayProvider = { fixedToday },
                computationDispatcher = Dispatchers.Main.immediate,
            ),
        )[CalendarViewModel::class.java]
        val themeToggleCount = AtomicInteger(0)

        composeRule.setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            DayOneTheme {
                CalendarScreen(
                    uiState = uiState,
                    isDarkTheme = false,
                    onToggleTheme = { themeToggleCount.incrementAndGet() },
                    onPreviousMonth = viewModel::onPreviousMonth,
                    onNextMonth = viewModel::onNextMonth,
                    onGoToToday = viewModel::onGoToToday,
                    onDayClick = {},
                    onToggleSelectionMode = viewModel::onToggleSelectionMode,
                    onStartSelectionWithDate = viewModel::onStartSelectionWithDate,
                    onToggleDateSelection = viewModel::onToggleDateSelection,
                    onSetDateSelected = viewModel::onSetDateSelected,
                    onClearSelection = viewModel::onClearSelection,
                    onOpenTimeSeries = {},
                    onOpenBabyProfile = {},
                    onOpenDataManagement = {},
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.displayedMonth == YearMonth.of(2026, 12) &&
                viewModel.uiState.value.minNavigableMonth == YearMonth.of(2026, 11)
        }
        composeRule.waitForIdle()

        // Swipe-right moves 2026-12 -> 2026-11 (birth month)
        composeRule.onNodeWithTag(CALENDAR_MONTH_CARD_TAG).performTouchInput {
            swipeRight(
                startX = width * 0.2f,
                endX = width * 0.8f,
                durationMillis = 220L,
            )
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.displayedMonth == YearMonth.of(2026, 11)
        }
        assertFalse(viewModel.uiState.value.canNavigatePreviousMonth)

        // Second swipe-right is strictly clamped at birth month (2026-11)
        composeRule.onNodeWithTag(CALENDAR_MONTH_CARD_TAG).performTouchInput {
            swipeRight(
                startX = width * 0.2f,
                endX = width * 0.8f,
                durationMillis = 220L,
            )
        }
        composeRule.waitForIdle()
        assertEquals(YearMonth.of(2026, 11), viewModel.uiState.value.displayedMonth)

        // Swipe-left returns to 2026-12
        composeRule.onNodeWithTag(CALENDAR_MONTH_CARD_TAG).performTouchInput {
            swipeLeft(
                startX = width * 0.8f,
                endX = width * 0.2f,
                durationMillis = 220L,
            )
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.displayedMonth == YearMonth.of(2026, 12)
        }

        // Visible navigation buttons remain intact and theme was never toggled by sweep
        composeRule.onNodeWithTag("calendar_previous_month_button").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_next_month_button").assertIsDisplayed()
        assertEquals(0, themeToggleCount.get())

        // Selection mode disables month sweep so drag selection is never interrupted
        composeRule.runOnIdle { viewModel.onToggleSelectionMode() }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.isSelectionMode
        }
        composeRule.onNodeWithTag(CALENDAR_MONTH_CARD_TAG).performTouchInput {
            swipeRight(
                startX = width * 0.2f,
                endX = width * 0.8f,
                durationMillis = 220L,
            )
        }
        composeRule.waitForIdle()
        assertEquals(YearMonth.of(2026, 12), viewModel.uiState.value.displayedMonth)
        assertEquals(0, themeToggleCount.get())
    }

    @Test
    fun feedingSlotDialog_inlineValidationErrors_doNotDismissOnSwipeDown_andSlotsHaveNoSwipeToDelete() {
        runBlocking {
            repository.addFeedingSlot(
                FeedingSlot(
                    dayDate = fixedToday,
                    timeMinutesOfDay = 9 * 60 + 30,
                    feedingType = FeedingType.SUPPLEMENT,
                    amountMl = 90,
                ),
            )
        }
        val viewModel = createDayEntryViewModel(fixedToday)
        setDayEntryContent(viewModel)
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.feedingSlots.size == 1
        }
        composeRule.waitForIdle()

        // Swiping left/right across a feeding slot row does NOT delete it
        composeRule.onNodeWithText("09:30").performScrollTo().performTouchInput {
            swipeLeft(durationMillis = 180L)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("09:30").performScrollTo().performTouchInput {
            swipeRight(durationMillis = 180L)
        }
        composeRule.waitForIdle()
        assertEquals(1, runBlocking { repository.getSlotCountForDay(fixedToday) })
        assertTrue(composeRule.onAllNodesWithText("Διαγράφηκε τάισμα 09:30").fetchSemanticsNodes().isEmpty())

        // Open add dialog and trigger ml > 500 inline validation error
        composeRule.onNodeWithText("Προσθήκη ταΐσματος").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("feeding_type_chip_supplement").performScrollTo().performClick()
        composeRule.onNodeWithTag("feeding_slot_amount_ml_field").performScrollTo().performTextReplacement("600")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("feeding_slot_amount_ml_error", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()

        // Downward swipe on validation dialog must NOT dismiss or lose draft "600"
        composeRule.onNode(isDialog()).performTouchInput {
            swipeDown(
                startY = height * 0.25f,
                endY = height * 0.85f,
                durationMillis = 200L,
            )
        }
        composeRule.waitForIdle()
        assertTrue(viewModel.uiState.value.isSlotDialogOpen)
        composeRule.onNodeWithTag("feeding_slot_amount_ml_error", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("feeding_slot_amount_ml_field")
            .performScrollTo()
            .assert(hasText("600"))

        // Switch to valid ml = 90 and trigger duplicate HH:mm error
        composeRule.onNodeWithTag("feeding_slot_amount_ml_field").performScrollTo().performTextReplacement("90")
        composeRule.onNodeWithTag(FEEDING_SLOT_HOUR_INPUT_TAG).performScrollTo().performTextReplacement("09")
        composeRule.onNodeWithTag(FEEDING_SLOT_MINUTE_INPUT_TAG).performScrollTo().performTextReplacement("30")
        composeRule.waitForIdle()

        val expectedDuplicateError = GreekFormatters.validationErrorMessage(ValidationError.DUPLICATE_SLOT_TIME)
        composeRule.onNodeWithTag(FEEDING_SLOT_TIME_ERROR_TAG, useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .assert(hasText(expectedDuplicateError))

        // Downward swipe on duplicate-time error dialog must NOT dismiss or lose draft "90"
        composeRule.onNode(isDialog()).performTouchInput {
            swipeDown(
                startY = height * 0.25f,
                endY = height * 0.85f,
                durationMillis = 200L,
            )
        }
        composeRule.waitForIdle()
        assertTrue(viewModel.uiState.value.isSlotDialogOpen)
        composeRule.onNodeWithTag(FEEDING_SLOT_TIME_ERROR_TAG, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("feeding_slot_amount_ml_field")
            .performScrollTo()
            .assert(hasText("90"))
    }

    @Test
    fun sharePreviewOverlays_dismissOnSwipeDown_withoutLeavingTempFiles() {
        val summaryDismisses = AtomicInteger(0)
        val previewDismisses = AtomicInteger(0)
        var showPreview by mutableStateOf(false)
        val payload = SummarySharePayload.Day(
            DayShareSummaryInput(
                babyName = null,
                babyGender = null,
                date = fixedToday,
                feedingCount = 5,
                hasBreastMilk = true,
                totalSupplementMl = 120,
                urineCount = 4,
                stoolCount = 2,
                weightDisplay = null,
                weightDelta = null,
                notes = emptyList(),
            ),
        )

        composeRule.setContent {
            var includeName by remember { mutableStateOf(true) }
            var includeNotes by remember { mutableStateOf(true) }
            DayOneTheme {
                if (!showPreview) {
                    SummaryShareDialog(
                        title = "Σύνοψη ημέρας",
                        shareSubject = "Μέρα Πρώτη • Σύνοψη",
                        summaryText = "Σύνοψη ημέρας\n5 ταΐσματα • 120 ml συμπλήρωμα",
                        boldLineCount = 1,
                        onDismiss = { summaryDismisses.incrementAndGet() },
                    )
                } else {
                    SummarySharePreviewDialog(
                        payload = payload,
                        hasBabyName = false,
                        hasNotes = false,
                        includeBabyName = includeName,
                        includeNotes = includeNotes,
                        onToggleBabyName = { includeName = !includeName },
                        onToggleNotes = { includeNotes = !includeNotes },
                        onDismiss = { previewDismisses.incrementAndGet() },
                    )
                }
            }
        }

        composeRule.onNodeWithTag(SUMMARY_SHARE_DIALOG_TAG).performTouchInput {
            swipeDown(
                startY = height * 0.20f,
                endY = height * 0.85f,
                durationMillis = 200L,
            )
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            summaryDismisses.get() == 1
        }

        composeRule.runOnIdle { showPreview = true }
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithContentDescription("Προεπισκόπηση κάρτας σύνοψης PNG")
                .fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag(SUMMARY_SHARE_PREVIEW_DIALOG_TAG).performTouchInput {
            swipeDown(
                startY = height * 0.20f,
                endY = height * 0.85f,
                durationMillis = 200L,
            )
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            previewDismisses.get() == 1
        }
        val remainingPngs = shareDir.listFiles()?.filter { it.isFile && it.name.endsWith(".png", ignoreCase = true) }.orEmpty()
        assertTrue("Expected zero temp PNG files after swipe-down dismiss", remainingPngs.isEmpty())
    }
}
