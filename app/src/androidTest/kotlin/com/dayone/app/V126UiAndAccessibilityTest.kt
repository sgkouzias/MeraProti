package com.dayone.app

import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dayone.app.data.local.DayOneDatabase
import com.dayone.app.data.repository.DayOneRepositoryImpl
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.usecase.ManageFeedingSlotUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.usecase.SaveDayRecordUseCase
import com.dayone.app.ui.calendar.CalendarScreen
import com.dayone.app.ui.calendar.buildCalendarUiState
import com.dayone.app.ui.dayentry.DayEntryScreen
import com.dayone.app.ui.dayentry.DayEntryUiState
import com.dayone.app.ui.dayentry.DayEntryViewModel
import com.dayone.app.ui.theme.DayOneTheme
import com.dayone.app.ui.welcome.WELCOME_LAST_FEEDING_TEXT_TAG
import com.dayone.app.ui.welcome.WELCOME_QUICK_FEEDING_BUTTON_TAG
import com.dayone.app.ui.welcome.WelcomeScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Instrumented Compose UI & accessibility tests for v1.2.6 features:
 * - Diaper rows without checkboxes & independent persistence despite invalid weight draft.
 * - Delete feeding slot -> Undo Snackbar restoration & 48dp edit/delete touch targets.
 * - Preset ml chips (30/60/90/120), hidden on BREAST, and inline validation (ml > 500) keeping
 *   dialog open with user input intact.
 * - TalkBack click action (`Role.Button` + label) on Calendar day cells.
 * - Welcome screen last-feeding label and quick-add feeding shortcut.
 */
@RunWith(AndroidJUnit4::class)
class V126UiAndAccessibilityTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var database: DayOneDatabase
    private lateinit var repository: DayOneRepositoryImpl
    private lateinit var dbExecutor: ExecutorService
    private lateinit var viewModelStore: ViewModelStore

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        dbExecutor = Executors.newSingleThreadExecutor()
        viewModelStore = ViewModelStore()
        database = Room.inMemoryDatabaseBuilder(context, DayOneDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor(dbExecutor)
            .setTransactionExecutor(dbExecutor)
            .build()
        repository = DayOneRepositoryImpl(database.dayOneDao())
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        dbExecutor.shutdown()
        dbExecutor.awaitTermination(5, TimeUnit.SECONDS)
        database.close()
    }

    @Test
    fun diaperSaveWithInvalidWeightDraft_hasNoCheckboxes_andPersistsToRoom() {
        val testDate = LocalDate.of(2026, 12, 20)
        val viewModel = ViewModelProvider(
            viewModelStore,
            DayEntryViewModel.factory(
                initialDate = testDate,
                repository = repository,
                manageFeedingSlot = ManageFeedingSlotUseCase(repository),
                saveDayRecord = SaveDayRecordUseCase(repository),
                resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
                computationDispatcher = Dispatchers.Main.immediate,
            ),
        )[DayEntryViewModel::class.java]

        composeRule.setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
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
                    onSaveRecord = viewModel::onSaveRecord,
                    onDismissFeedback = viewModel::onDismissFeedback,
                    onDismissRecordAlerts = viewModel::onDismissRecordAlerts,
                    onUndoDeleteSlot = viewModel::onUndoDeleteSlot,
                    onDismissUndoDeleteSlot = viewModel::onDismissUndoDeleteSlot,
                    onClearSlotDialogError = viewModel::onClearSlotDialogError,
                )
            }
        }

        composeRule.onAllNodes(isToggleable()).assertCountEquals(0)

        composeRule.onNodeWithText("Νέα σημερινή ζύγιση (γραμμάρια)")
            .performScrollTo()
            .performTextReplacement("99999")
        composeRule.onNodeWithContentDescription("Αύξηση Ούρηση")
            .performScrollTo()
            .performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            runBlocking { repository.observeDayRecord(testDate).first()?.urineCount == 1 }
        }
        assertEquals("99999", viewModel.uiState.value.weightGramsText)
        assertTrue(viewModel.uiState.value.hasUnsavedChanges)
    }

    @Test
    fun deleteFeedingSlot_showsUndoSnackbar_meets48dpTouchTargets_andRestoresSlot() {
        val testDate = LocalDate.of(2026, 12, 20)
        val insertedId = runBlocking {
            repository.addFeedingSlot(
                FeedingSlot(
                    dayDate = testDate,
                    timeMinutesOfDay = 9 * 60 + 30,
                    feedingType = FeedingType.SUPPLEMENT,
                    amountMl = 90,
                    note = "πρωινό",
                    orderIndex = 0,
                ),
            )
        }
        val viewModel = ViewModelProvider(
            viewModelStore,
            DayEntryViewModel.factory(
                initialDate = testDate,
                repository = repository,
                manageFeedingSlot = ManageFeedingSlotUseCase(repository),
                saveDayRecord = SaveDayRecordUseCase(repository),
                resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
                computationDispatcher = Dispatchers.Main.immediate,
            ),
        )[DayEntryViewModel::class.java]

        composeRule.setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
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
                    onSaveRecord = viewModel::onSaveRecord,
                    onDismissFeedback = viewModel::onDismissFeedback,
                    onDismissRecordAlerts = viewModel::onDismissRecordAlerts,
                    onUndoDeleteSlot = viewModel::onUndoDeleteSlot,
                    onDismissUndoDeleteSlot = viewModel::onDismissUndoDeleteSlot,
                    onClearSlotDialogError = viewModel::onClearSlotDialogError,
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.feedingSlots.isNotEmpty()
        }

        val editBounds = composeRule.onNodeWithTag("feeding_slot_edit_$insertedId")
            .performScrollTo()
            .getUnclippedBoundsInRoot()
        val deleteBounds = composeRule.onNodeWithTag("feeding_slot_delete_$insertedId")
            .performScrollTo()
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Edit target must be >= 48dp, got ${editBounds.right - editBounds.left} x ${editBounds.bottom - editBounds.top}",
            (editBounds.right - editBounds.left) >= 47.5.dp &&
                (editBounds.bottom - editBounds.top) >= 47.5.dp,
        )
        assertTrue(
            "Delete target must be >= 48dp, got ${deleteBounds.right - deleteBounds.left} x ${deleteBounds.bottom - deleteBounds.top}",
            (deleteBounds.right - deleteBounds.left) >= 47.5.dp &&
                (deleteBounds.bottom - deleteBounds.top) >= 47.5.dp,
        )

        composeRule.onNodeWithTag("feeding_slot_delete_$insertedId").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("Διαγράφηκε τάισμα 09:30").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Διαγράφηκε τάισμα 09:30").assertIsDisplayed()
        composeRule.onNodeWithText("Αναίρεση").assertIsDisplayed().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            runBlocking { repository.observeDayRecord(testDate).first()?.feedingSlots?.size == 1 }
        }
        val restored = runBlocking { repository.observeDayRecord(testDate).first()!!.feedingSlots.single() }
        assertEquals(9 * 60 + 30, restored.timeMinutesOfDay)
        assertEquals(FeedingType.SUPPLEMENT, restored.feedingType)
        assertEquals(90, restored.amountMl)
        assertEquals("πρωινό", restored.note)
    }

    @Test
    fun feedingSlotDialog_presetChipsWork_hiddenOnBreast_andInlineErrorKeepsInput() {
        val testDate = LocalDate.of(2026, 12, 20)
        var confirmCalls = 0
        var lastAmount = ""

        composeRule.setContent {
            DayOneTheme {
                DayEntryScreen(
                    uiState = DayEntryUiState(
                        date = testDate,
                        isSlotDialogOpen = true,
                        editingSlot = FeedingSlot(
                            id = 0L,
                            dayDate = testDate,
                            timeMinutesOfDay = 10 * 60,
                            feedingType = FeedingType.SUPPLEMENT,
                            amountMl = null,
                        ),
                    ),
                    onBack = {},
                    onSelectDate = {},
                    onOpenAddSlot = {},
                    onOpenEditSlot = {},
                    onDismissSlotDialog = {},
                    onSaveSlot = { _, _, amount, _ ->
                        confirmCalls++
                        lastAmount = amount
                    },
                    onDeleteSlot = {},
                    onUrineCountChange = {},
                    onStoolCountChange = {},
                    onWeightGramsChange = {},
                    onClearTodayWeight = {},
                    onSaveRecord = {},
                    onDismissFeedback = {},
                )
            }
        }

        // Preset chips 30/60/90/120 visible for SUPPLEMENT
        listOf(30, 60, 90, 120).forEach { preset ->
            composeRule.onNodeWithTag("feeding_ml_preset_$preset")
                .performScrollTo()
                .assertIsDisplayed()
        }
        composeRule.onNodeWithTag("feeding_ml_preset_90").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("feeding_slot_amount_ml_field")
            .performScrollTo()
            .assert(androidx.compose.ui.test.hasText("90"))

        // Enter invalid > 500 ml -> shows inline error, does NOT close dialog or lose input
        composeRule.onNodeWithTag("feeding_slot_amount_ml_field")
            .performScrollTo()
            .performTextReplacement("600")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("feeding_slot_amount_ml_error", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNode(
            hasContentDescription("Αποθήκευση") and hasAnyAncestor(isDialog()),
        ).performClick()
        composeRule.waitForIdle()

        assertEquals(0, confirmCalls)
        composeRule.onNodeWithTag("feeding_slot_amount_ml_field")
            .performScrollTo()
            .assertIsDisplayed()
            .assert(androidx.compose.ui.test.hasText("600"))

        // Switching to BREAST hides both ml field and all preset chips
        composeRule.onNodeWithTag("feeding_type_chip_breast")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("feeding_slot_amount_ml_field").assertDoesNotExist()
        listOf(30, 60, 90, 120).forEach { preset ->
            composeRule.onNodeWithTag("feeding_ml_preset_$preset").assertDoesNotExist()
        }

        // Switch to MIXED -> preset chips return without resurrecting 600
        composeRule.onNodeWithTag("feeding_type_chip_mixed")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("feeding_ml_preset_60").performScrollTo().performClick()
        composeRule.onNode(
            hasContentDescription("Αποθήκευση") and hasAnyAncestor(isDialog()),
        ).performClick()
        composeRule.waitForIdle()
        assertEquals(1, confirmCalls)
        assertEquals("60", lastAmount)
    }

    @Test
    fun calendarDayCell_exposesTalkBackRoleButtonAndClickAction() {
        val month = YearMonth.of(2026, 12)
        val targetDate = LocalDate.of(2026, 12, 15)
        var openedDate: LocalDate? = null

        val uiState = buildCalendarUiState(
            month = month,
            today = LocalDate.of(2026, 12, 20),
            records = listOf(DayRecord(date = targetDate, urineCount = 3)),
            priorWeight = null,
            babyProfile = null,
            resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
        )

        composeRule.setContent {
            DayOneTheme {
                CalendarScreen(
                    uiState = uiState,
                    isDarkTheme = false,
                    onToggleTheme = {},
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onGoToToday = {},
                    onDayClick = { openedDate = it },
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

        val cellNode = composeRule.onNodeWithTag("calendar_cell_$targetDate", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .fetchSemanticsNode()

        assertEquals(Role.Button, cellNode.config[SemanticsProperties.Role])
        val clickAction = cellNode.config[SemanticsActions.OnClick]
        assertNotNull("Expected TalkBack OnClick semantics action", clickAction)
        assertEquals("Άνοιγμα ημέρας", clickAction.label)

        composeRule.runOnIdle {
            assertTrue(clickAction.action?.invoke() == true)
        }
        assertEquals(targetDate, openedDate)
    }

    @Test
    fun welcomeScreen_showsLastFeedingLabelAndQuickAddShortcut() {
        var quickClicks = 0
        composeRule.setContent {
            DayOneTheme(darkTheme = true) {
                WelcomeScreen(
                    isDarkTheme = true,
                    calendarSubtitle = "Ημερολόγιο νεογνού",
                    lastFeedingLabel = "Τελευταίο τάισμα πριν από 45 λεπτά",
                    onQuickAddFeedingNow = { quickClicks++ },
                    onOpenCalendar = {},
                    onOpenTodayEntry = {},
                    onOpenBabyProfile = {},
                )
            }
        }

        composeRule.onNodeWithTag(WELCOME_LAST_FEEDING_TEXT_TAG)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Τελευταίο τάισμα πριν από 45 λεπτά").assertIsDisplayed()

        val quickBounds = composeRule.onNodeWithTag(WELCOME_QUICK_FEEDING_BUTTON_TAG)
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Expected quick-add height >= 48dp, got ${quickBounds.bottom - quickBounds.top}",
            quickBounds.bottom - quickBounds.top >= 47.5.dp,
        )
        composeRule.onNodeWithTag(WELCOME_QUICK_FEEDING_BUTTON_TAG).performClick()
        assertEquals(1, quickClicks)
    }
}
