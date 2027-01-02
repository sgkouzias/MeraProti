package com.dayone.app

import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import com.dayone.app.ui.dayentry.DAY_ENTRY_SAVE_BUTTON_TAG
import com.dayone.app.ui.dayentry.DAY_ENTRY_VIEW_ONLY_BANNER_TAG
import com.dayone.app.ui.dayentry.DAY_ENTRY_VIEW_ONLY_BUTTON_TAG
import com.dayone.app.ui.dayentry.DayEntryScreen
import com.dayone.app.ui.dayentry.DayEntryViewModel
import com.dayone.app.ui.theme.DayOneTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * Instrumented Compose UI tests for v1.2.12:
 * - Renamed feeding section header «Έναρξη ταΐσματος» with count badge intact.
 * - Top-bar `view_only` toggle button (`>= 48dp × 48dp`, TalkBack `contentDescription` /
 *   `stateDescription`, zero toggleable checkboxes).
 * - Full read-only guard across feeding slots, diapers, weight, height, and top-bar checkmark
 *   while preserving navigation, summary/share, and read-only feeding notes.
 * - Re-enabling editing restores all controls and Room persistence.
 */
@RunWith(AndroidJUnit4::class)
class V1212ViewOnlyModeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var database: DayOneDatabase
    private lateinit var repository: DayOneRepositoryImpl
    private lateinit var viewModelStore: ViewModelStore

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        viewModelStore = ViewModelStore()
        // Use Room's default process-lifetime ArchTaskExecutor to avoid executor shutdown crashes.
        database = Room.inMemoryDatabaseBuilder(context, DayOneDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = DayOneRepositoryImpl(database.dayOneDao())
    }

    @After
    fun tearDown() {
        composeRule.runOnIdle { viewModelStore.clear() }
        database.close()
    }

    @Test
    fun viewOnlyMode_hasAccessible48dpToggle_renamesHeader_blocksEdits_andRestoresEditing() {
        val testDate = LocalDate.of(2026, 12, 20)
        val slotId = runBlocking {
            repository.saveDayRecord(
                DayRecord(
                    date = testDate,
                    urineCount = 2,
                    stoolCount = 1,
                    weightGrams = 3450f,
                    isActualWeightMeasurement = true,
                    heightMm = 520,
                    isActualHeightMeasurement = true,
                ),
            )
            repository.addFeedingSlot(
                FeedingSlot(
                    dayDate = testDate,
                    timeMinutesOfDay = 9 * 60 + 30,
                    feedingType = FeedingType.SUPPLEMENT,
                    amountMl = 90,
                    note = "ήρεμη έναρξη",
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

        var backClicks = 0
        composeRule.setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            DayOneTheme {
                DayEntryScreen(
                    uiState = uiState,
                    onBack = { backClicks++ },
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

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.feedingSlots.size == 1 &&
                viewModel.uiState.value.isActualWeightSavedToday &&
                viewModel.uiState.value.isActualHeightSavedToday
        }
        composeRule.waitForIdle()

        // Renamed feeding section header present; old wording absent
        composeRule.onNodeWithText("Έναρξη ταΐσματος").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Χρονικά διαστήματα ταΐσματος").assertDoesNotExist()

        // Zero toggleable checkboxes invariant holds
        composeRule.onAllNodes(isToggleable()).assertCountEquals(0)

        // Touch target >= 48dp × 48dp + TalkBack semantics on view_only button
        val toggleNode = composeRule.onNodeWithTag(DAY_ENTRY_VIEW_ONLY_BUTTON_TAG)
            .assertIsDisplayed()
            .assert(hasStateDescription("Προβολή μόνο: Ανενεργή"))
        val toggleBounds = toggleNode.getUnclippedBoundsInRoot()
        assertTrue(
            "Expected view_only touch target >= 48dp, got ${toggleBounds.right - toggleBounds.left} x ${toggleBounds.bottom - toggleBounds.top}",
            (toggleBounds.right - toggleBounds.left) >= 47.5.dp &&
                (toggleBounds.bottom - toggleBounds.top) >= 47.5.dp,
        )
        assertTrue(
            composeRule.onNodeWithContentDescription("Ενεργοποίηση προβολής μόνο", useUnmergedTree = true)
                .fetchSemanticsNode().config[SemanticsProperties.ContentDescription]
                .contains("Ενεργοποίηση προβολής μόνο"),
        )

        // Toggle ON -> read-only banner appears, edits hidden/disabled, notes visible read-only
        toggleNode.performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(DAY_ENTRY_VIEW_ONLY_BUTTON_TAG)
            .assert(hasStateDescription("Προβολή μόνο: Ενεργή"))
        composeRule.onNodeWithContentDescription("Απενεργοποίηση προβολής μόνο", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag(DAY_ENTRY_VIEW_ONLY_BANNER_TAG)
            .performScrollTo()
            .assertIsDisplayed()

        // Feeding slot controls hidden; saved note visible read-only
        composeRule.onNodeWithTag("feeding_slot_edit_$slotId").assertDoesNotExist()
        composeRule.onNodeWithTag("feeding_slot_delete_$slotId").assertDoesNotExist()
        composeRule.onNodeWithText("Προσθήκη ταΐσματος").assertDoesNotExist()
        composeRule.onNodeWithText("ήρεμη έναρξη").performScrollTo().assertIsDisplayed()

        // Diaper counters disabled
        composeRule.onNodeWithContentDescription("Μείωση Ούρηση").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Αύξηση Ούρηση").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Μείωση Κένωση").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Αύξηση Κένωση").performScrollTo().assertIsNotEnabled()

        // Weight/height fields disabled and clear buttons hidden
        composeRule.onNodeWithText("Νέα σημερινή ζύγιση (γραμμάρια)").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText("Καθαρισμός ζύγισης").assertDoesNotExist()
        composeRule.onNodeWithText("Νέα σημερινή μέτρηση ύψους (cm)").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText("Καθαρισμός ύψους").assertDoesNotExist()

        // Top-bar Save checkmark disabled; navigation and summary stay enabled
        composeRule.onNode(
            hasContentDescription("Αποθήκευση") and hasAnyAncestor(hasTestTag(DAY_ENTRY_SAVE_BUTTON_TAG)),
        ).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Σύνοψη ημέρας").assertIsEnabled()
        composeRule.onNodeWithContentDescription("Προηγούμενη ημέρα").assertIsEnabled()
        composeRule.onNodeWithContentDescription("Πίσω στο ημερολόγιο").assertIsEnabled().performClick()
        assertEquals(1, backClicks)

        // Toggle OFF -> editing controls restored and diaper save persists to Room
        composeRule.onNodeWithTag(DAY_ENTRY_VIEW_ONLY_BUTTON_TAG).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(DAY_ENTRY_VIEW_ONLY_BANNER_TAG).assertDoesNotExist()
        composeRule.onNodeWithTag("feeding_slot_edit_$slotId").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("feeding_slot_delete_$slotId").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Προσθήκη ταΐσματος").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Νέα σημερινή ζύγιση (γραμμάρια)").performScrollTo().assertIsEnabled()
        composeRule.onNodeWithText("Καθαρισμός ζύγισης").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Νέα σημερινή μέτρηση ύψους (cm)").performScrollTo().assertIsEnabled()
        composeRule.onNodeWithText("Καθαρισμός ύψους").performScrollTo().assertIsDisplayed()
        composeRule.onNode(
            hasContentDescription("Αποθήκευση") and hasAnyAncestor(hasTestTag(DAY_ENTRY_SAVE_BUTTON_TAG)),
        ).assertIsEnabled()

        composeRule.onNodeWithContentDescription("Αύξηση Ούρηση").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.urineCount == 3
        }
        composeRule.waitForIdle()
        assertEquals(3, runBlocking { repository.observeDayRecord(testDate).first()?.urineCount })
    }
}
