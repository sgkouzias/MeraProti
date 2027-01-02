package com.dayone.app

import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dayone.app.data.local.DayOneDatabase
import com.dayone.app.data.repository.DayOneRepositoryImpl
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.usecase.ManageFeedingSlotUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.usecase.SaveDayRecordUseCase
import com.dayone.app.domain.validation.ValidationError
import com.dayone.app.ui.dayentry.DayEntryScreen
import com.dayone.app.ui.dayentry.DayEntryViewModel
import com.dayone.app.ui.dayentry.FEEDING_SLOT_HOUR_INPUT_TAG
import com.dayone.app.ui.dayentry.FEEDING_SLOT_MINUTE_INPUT_TAG
import com.dayone.app.ui.dayentry.FEEDING_SLOT_TIME_ERROR_TAG
import com.dayone.app.ui.theme.DayOneTheme
import com.dayone.app.ui.util.GreekFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * Instrumented Compose UI tests verifying v1.2.10 exact-minute (`HH:mm`) duplicate feeding slot
 * prevention end-to-end against an in-memory Room database:
 * - Inline error with TalkBack semantics while keeping dialog open and input/type/preset ml intact.
 * - Successful edit of an existing slot at its own exact `HH:mm` (self-exclusion), and rejection
 *   when changed to another active slot's minute.
 * - Successful save after changing time to a free minute.
 * - Seamless delete + Undo Snackbar restoration and independent diaper persistence.
 */
@RunWith(AndroidJUnit4::class)
class V1210DuplicateFeedingTimeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var database: DayOneDatabase
    private lateinit var repository: DayOneRepositoryImpl
    private lateinit var viewModelStore: ViewModelStore

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        viewModelStore = ViewModelStore()
        // Use Room's default process-lifetime ArchTaskExecutor so TransactionExecutor.scheduleNext()
        // never hits a RejectedExecutionException from shutting down a disposable per-test pool.
        database = Room.inMemoryDatabaseBuilder(context, DayOneDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = DayOneRepositoryImpl(database.dayOneDao())
    }

    @After
    fun tearDown() {
        // Wait for Compose idle and cancel ViewModel Room collectors on the main thread before
        // closing Room (whose write lock waits for any in-flight transaction to finish cleanly).
        composeRule.runOnIdle { viewModelStore.clear() }
        database.close()
    }

    private fun setUpDayEntry(testDate: LocalDate): DayEntryViewModel {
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
        return viewModel
    }

    @Test
    fun newSlot_atDuplicateMinute_showsInlineTalkBackError_keepsDialogInput_andSavesOnFreeMinute() {
        val testDate = LocalDate.of(2026, 12, 20)
        runBlocking {
            repository.addFeedingSlot(
                FeedingSlot(
                    dayDate = testDate,
                    timeMinutesOfDay = 9 * 60 + 30,
                    feedingType = FeedingType.BREAST,
                ),
            )
        }
        val viewModel = setUpDayEntry(testDate)
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.feedingSlots.size == 1
        }

        composeRule.onNodeWithText("Προσθήκη ταΐσματος").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Choose SUPPLEMENT + preset 90 ml before hitting duplicate 09:30
        composeRule.onNodeWithTag("feeding_type_chip_supplement").performScrollTo().performClick()
        composeRule.onNodeWithTag("feeding_ml_preset_90").performScrollTo().performClick()
        composeRule.onNodeWithTag(FEEDING_SLOT_HOUR_INPUT_TAG).performScrollTo().performTextReplacement("09")
        composeRule.onNodeWithTag(FEEDING_SLOT_MINUTE_INPUT_TAG).performScrollTo().performTextReplacement("30")
        composeRule.waitForIdle()

        val expectedError = GreekFormatters.validationErrorMessage(ValidationError.DUPLICATE_SLOT_TIME)
        val errorNode = composeRule.onNodeWithTag(FEEDING_SLOT_TIME_ERROR_TAG, useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .assert(hasText(expectedError))
            .fetchSemanticsNode()

        assertEquals(LiveRegionMode.Polite, errorNode.config[SemanticsProperties.LiveRegion])
        assertEquals(expectedError, errorNode.config[SemanticsProperties.Error])
        assertTrue(
            errorNode.config[SemanticsProperties.ContentDescription]
                .any { it.contains("Σφάλμα ώρας") && it.contains(expectedError) },
        )

        // Confirm button disabled while duplicate; dialog remains open with 90 ml intact
        val dialogSave = composeRule.onNode(
            hasContentDescription("Αποθήκευση") and hasAnyAncestor(isDialog()),
        )
        dialogSave.assertIsNotEnabled()
        composeRule.onNodeWithTag("feeding_slot_amount_ml_field")
            .performScrollTo()
            .assertIsDisplayed()
            .assert(hasText("90"))
        assertTrue(viewModel.uiState.value.isSlotDialogOpen)

        // Step to free minute 09:31 -> error clears, input 90 ml preserved, save persists to Room
        composeRule.onNodeWithContentDescription("Αύξηση Λεπτά").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(FEEDING_SLOT_TIME_ERROR_TAG, useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("feeding_slot_amount_ml_field")
            .performScrollTo()
            .assert(hasText("90"))
        dialogSave.assertIsEnabled().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            !viewModel.uiState.value.isSlotDialogOpen &&
                viewModel.uiState.value.feedingSlots.size == 2
        }
        composeRule.waitForIdle()
        assertEquals(2, runBlocking { repository.getSlotCountForDay(testDate) })
        assertFalse(viewModel.uiState.value.isSlotDialogOpen)
        val added = runBlocking {
            repository.observeDayRecord(testDate).first()!!.feedingSlots.first { it.timeMinutesOfDay == 9 * 60 + 31 }
        }
        assertEquals(FeedingType.SUPPLEMENT, added.feedingType)
        assertEquals(90, added.amountMl)
    }

    @Test
    fun editExistingSlot_allowsSameTimeSelfExclusion_andRejectsOtherSlotTime() {
        val testDate = LocalDate.of(2026, 12, 20)
        val slotAId = runBlocking {
            repository.addFeedingSlot(
                FeedingSlot(
                    dayDate = testDate,
                    timeMinutesOfDay = 9 * 60 + 30,
                    feedingType = FeedingType.BREAST,
                ),
            )
        }
        runBlocking {
            repository.addFeedingSlot(
                FeedingSlot(
                    dayDate = testDate,
                    timeMinutesOfDay = 11 * 60,
                    feedingType = FeedingType.SUPPLEMENT,
                    amountMl = 60,
                ),
            )
        }
        val viewModel = setUpDayEntry(testDate)
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.feedingSlots.size == 2
        }

        // Edit slotA: moving to slotB's 11:00 shows inline error and disables save
        composeRule.onNodeWithTag("feeding_slot_edit_$slotAId").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(FEEDING_SLOT_TIME_ERROR_TAG, useUnmergedTree = true).assertDoesNotExist()

        composeRule.onNodeWithTag(FEEDING_SLOT_HOUR_INPUT_TAG).performScrollTo().performTextReplacement("11")
        composeRule.onNodeWithTag(FEEDING_SLOT_MINUTE_INPUT_TAG).performScrollTo().performTextReplacement("00")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(FEEDING_SLOT_TIME_ERROR_TAG, useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        val dialogSave = composeRule.onNode(
            hasContentDescription("Αποθήκευση") and hasAnyAncestor(isDialog()),
        )
        dialogSave.assertIsNotEnabled()

        // Return to slotA's own time 09:30 and change type/ml -> self-exclusion allows saving
        composeRule.onNodeWithTag(FEEDING_SLOT_HOUR_INPUT_TAG).performScrollTo().performTextReplacement("09")
        composeRule.onNodeWithTag(FEEDING_SLOT_MINUTE_INPUT_TAG).performScrollTo().performTextReplacement("30")
        composeRule.onNodeWithTag("feeding_type_chip_mixed").performScrollTo().performClick()
        composeRule.onNodeWithTag("feeding_ml_preset_60").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(FEEDING_SLOT_TIME_ERROR_TAG, useUnmergedTree = true).assertDoesNotExist()
        dialogSave.assertIsEnabled().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            !viewModel.uiState.value.isSlotDialogOpen &&
                viewModel.uiState.value.feedingSlots.any {
                    it.id == slotAId &&
                        it.feedingType == FeedingType.MIXED &&
                        it.amountMl == 60
                }
        }
        composeRule.waitForIdle()
        val updated = runBlocking {
            repository.observeDayRecord(testDate).first()!!.feedingSlots.first { it.id == slotAId }
        }
        assertEquals(FeedingType.MIXED, updated.feedingType)
        assertEquals(60, updated.amountMl)
        assertFalse(viewModel.uiState.value.isSlotDialogOpen)
    }

    @Test
    fun deleteAndUndoSnackbar_restoresWithoutFalseConflict_andDiaperSaveRemainsIndependent() {
        val testDate = LocalDate.of(2026, 12, 20)
        val slotId = runBlocking {
            repository.addFeedingSlot(
                FeedingSlot(
                    dayDate = testDate,
                    timeMinutesOfDay = 9 * 60 + 30,
                    feedingType = FeedingType.SUPPLEMENT,
                    amountMl = 90,
                    note = "αποκατάσταση",
                ),
            )
        }
        val viewModel = setUpDayEntry(testDate)
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.feedingSlots.size == 1
        }

        // Delete -> Undo Snackbar restores cleanly
        composeRule.onNodeWithTag("feeding_slot_delete_$slotId").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("Διαγράφηκε τάισμα 09:30").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Αναίρεση").assertIsDisplayed().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.feedingSlots.size == 1 &&
                viewModel.uiState.value.pendingUndoDeletedSlot == null
        }
        composeRule.waitForIdle()
        assertEquals(1, runBlocking { repository.getSlotCountForDay(testDate) })
        val restored = runBlocking { repository.observeDayRecord(testDate).first()!!.feedingSlots.single() }
        assertEquals(9 * 60 + 30, restored.timeMinutesOfDay)
        assertEquals(90, restored.amountMl)
        assertEquals("αποκατάσταση", restored.note)

        // Independent diaper save succeeds even with invalid weight draft
        composeRule.onNodeWithText("Νέα σημερινή ζύγιση (γραμμάρια)")
            .performScrollTo()
            .performTextReplacement("99999")
        composeRule.onNodeWithContentDescription("Αύξηση Ούρηση")
            .performScrollTo()
            .performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.urineCount == 1
        }
        composeRule.waitForIdle()
        assertEquals(1, runBlocking { repository.observeDayRecord(testDate).first()?.urineCount })
        assertEquals("99999", viewModel.uiState.value.weightGramsText)
        assertEquals(1, runBlocking { repository.getSlotCountForDay(testDate) })
    }
}
