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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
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
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.domain.usecase.ManageFeedingSlotUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.usecase.SaveDayRecordUseCase
import com.dayone.app.domain.usecase.StoolGapStatus
import com.dayone.app.ui.dayentry.DayEntryScreen
import com.dayone.app.ui.dayentry.DayEntryUiState
import com.dayone.app.ui.dayentry.DayEntryViewModel
import com.dayone.app.ui.dayentry.STOOL_GAP_WARNING_BANNER_TAG
import com.dayone.app.ui.dayentry.STOOL_GAP_WARNING_TEXT_TAG
import com.dayone.app.ui.theme.DayOneTheme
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
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Compose UI smoke test exercising logging diaper counts and weight on [DayEntryScreen] and
 * verifying persistence through [DayEntryViewModel] and an in-memory Room database.
 */
@RunWith(AndroidJUnit4::class)
class DayEntrySmokeTest {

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
    fun logDiaperAndWeight_andSaveRecord_persistsToRoom() {
        val testDate = LocalDate.of(2026, 12, 19)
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
                    onToggleUrineChecked = viewModel::onToggleUrineChecked,
                    onUrineCountChange = viewModel::onUrineCountChange,
                    onToggleStoolChecked = viewModel::onToggleStoolChecked,
                    onStoolCountChange = viewModel::onStoolCountChange,
                    onWeightGramsChange = viewModel::onWeightGramsChange,
                    onClearTodayWeight = viewModel::onClearTodayWeight,
                    onSaveRecord = viewModel::onSaveRecord,
                    onDismissFeedback = viewModel::onDismissFeedback,
                    onDismissRecordAlerts = viewModel::onDismissRecordAlerts,
                )
            }
        }

        composeRule.onNodeWithContentDescription("Αύξηση Ούρηση")
            .performScrollTo()
            .performClick()

        composeRule.onNodeWithText("Νέα σημερινή ζύγιση (γραμμάρια)")
            .performScrollTo()
            .performTextReplacement("3450")

        composeRule.onNodeWithContentDescription("Αποθήκευση").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.saveFeedbackMessage != null
        }
        composeRule.waitForIdle()

        val persisted = runBlocking {
            repository.observeDayRecord(testDate).first()
        }
        assertNotNull(persisted)
        assertEquals(1, persisted!!.urineCount)
        assertEquals(3450f, persisted.weightGrams!!, 0.01f)
        assertTrue(persisted.isActualWeightMeasurement)
    }

    @Test
    fun diapersSection_hidesVerboseSubtitles_andPreservesSemanticsAndInteractions() {
        val testDate = LocalDate.of(2026, 12, 20)

        composeRule.setContent {
            var uiState by remember {
                mutableStateOf(
                    DayEntryUiState(
                        date = testDate,
                        urineCount = 10,
                        stoolCount = 0,
                    ),
                )
            }
            DayOneTheme {
                DayEntryScreen(
                    uiState = uiState,
                    onBack = {},
                    onSelectDate = {},
                    onOpenAddSlot = {},
                    onOpenEditSlot = {},
                    onDismissSlotDialog = {},
                    onSaveSlot = { _, _, _, _ -> },
                    onDeleteSlot = {},
                    onToggleUrineChecked = { checked ->
                        uiState = uiState.copy(
                            urineCount = if (checked) uiState.urineCount.coerceAtLeast(1) else 0,
                        )
                    },
                    onUrineCountChange = { uiState = uiState.copy(urineCount = it) },
                    onToggleStoolChecked = { checked ->
                        uiState = uiState.copy(
                            stoolCount = if (checked) uiState.stoolCount.coerceAtLeast(1) else 0,
                        )
                    },
                    onStoolCountChange = { uiState = uiState.copy(stoolCount = it) },
                    onWeightGramsChange = {},
                    onClearTodayWeight = {},
                    onSaveRecord = {},
                    onDismissFeedback = {},
                    onDismissRecordAlerts = {},
                )
            }
        }

        composeRule.onNodeWithText("Ούρηση")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsOn()
            .assert(hasStateDescription("Έγινε αλλαγή (10)"))

        composeRule.onNodeWithText("Κένωση")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsOff()
            .assert(hasStateDescription("Καμία καταχώρηση"))

        composeRule.onNodeWithText("Έγινε αλλαγή", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Καμία καταχώρηση").assertDoesNotExist()

        composeRule.onNodeWithContentDescription("Πλήθος Ούρηση: 10").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Πλήθος Κένωση: 0").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Αύξηση Κένωση")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Κένωση")
            .assertIsOn()
            .assert(hasStateDescription("Έγινε αλλαγή (1)"))
        composeRule.onNodeWithContentDescription("Πλήθος Κένωση: 1").assertIsDisplayed()

        composeRule.onNodeWithText("Ούρηση")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Ούρηση")
            .assertIsOff()
            .assert(hasStateDescription("Καμία καταχώρηση"))
    }

    @Test
    fun weightSection_formats3675GramsAs368Kg_andClearButtonHasNoVisualOverflowOnNarrowLargeFont() {
        val testDate = LocalDate.of(2026, 12, 20)
        val clearClicks = AtomicInteger(0)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density,
                    fontScale = 1.35f,
                ),
            ) {
                DayOneTheme {
                    Box(modifier = Modifier.width(320.dp)) {
                        DayEntryScreen(
                            uiState = DayEntryUiState(
                                date = testDate,
                                weightGramsText = "3675",
                                isActualWeightSavedToday = true,
                                effectiveWeight = WeightDisplay(3675f, isActual = true, measuredOnDate = testDate),
                            ),
                            onBack = {},
                            onSelectDate = {},
                            onOpenAddSlot = {},
                            onOpenEditSlot = {},
                            onDismissSlotDialog = {},
                            onSaveSlot = { _, _, _, _ -> },
                            onDeleteSlot = {},
                            onToggleUrineChecked = {},
                            onUrineCountChange = {},
                            onToggleStoolChecked = {},
                            onStoolCountChange = {},
                            onWeightGramsChange = {},
                            onClearTodayWeight = { clearClicks.incrementAndGet() },
                            onSaveRecord = {},
                            onDismissFeedback = {},
                            onDismissRecordAlerts = {},
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("Αντιστοιχεί σε 3,68 kg (Πραγματική ζύγιση)")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("3,67 kg", substring = true).assertDoesNotExist()

        val clearButtonNode = composeRule.onNodeWithText("Καθαρισμός ζύγισης")
            .performScrollTo()
            .assertIsDisplayed()

        val textNode = composeRule.onNodeWithText("Καθαρισμός ζύγισης", useUnmergedTree = true)
            .assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        val layoutActionInvoked = textNode.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
            .action?.invoke(layouts) == true
        assertTrue("Expected clear button GetTextLayoutResult action to succeed", layoutActionInvoked)
        assertTrue("Expected clear button TextLayoutResult", layouts.isNotEmpty())
        val layout = layouts.first()
        assertEquals("Καθαρισμός ζύγισης", layout.layoutInput.text.text)
        assertTrue("Expected clear button <= 2 lines, got ${layout.lineCount}", layout.lineCount in 1..2)
        assertTrue(
            "Expected clear button without visual overflow (didOverflowWidth=${layout.didOverflowWidth}, didOverflowHeight=${layout.didOverflowHeight})",
            !layout.hasVisualOverflow,
        )

        clearButtonNode.performClick()
        assertEquals(1, clearClicks.get())
    }

    @Test
    fun logHeight_validatesOutOfRange_andSavesWithJumpWarning_persistsToRoom() {
        val testDate = LocalDate.of(2026, 12, 20)
        val prevDate = testDate.minusDays(5)
        runBlocking {
            repository.saveDayRecord(
                com.dayone.app.domain.model.DayRecord(
                    date = prevDate,
                    heightMm = 520,
                    isActualHeightMeasurement = true,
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
                    onToggleUrineChecked = viewModel::onToggleUrineChecked,
                    onUrineCountChange = viewModel::onUrineCountChange,
                    onToggleStoolChecked = viewModel::onToggleStoolChecked,
                    onStoolCountChange = viewModel::onStoolCountChange,
                    onWeightGramsChange = viewModel::onWeightGramsChange,
                    onClearTodayWeight = viewModel::onClearTodayWeight,
                    onHeightCmChange = viewModel::onHeightCmChange,
                    onClearTodayHeight = viewModel::onClearTodayHeight,
                    onSaveRecord = viewModel::onSaveRecord,
                    onDismissFeedback = viewModel::onDismissFeedback,
                    onDismissRecordAlerts = viewModel::onDismissRecordAlerts,
                )
            }
        }

        // Wait for Room's prior height emission before interacting
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.effectiveHeight != null
        }

        // Below 100 cm preview
        composeRule.onNodeWithText("Νέα σημερινή μέτρηση ύψους (cm)")
            .performScrollTo()
            .performTextReplacement("52")
        composeRule.waitForIdle()
        assertEquals("52 cm", viewModel.uiState.value.previewHeightLabel)

        // Out-of-range blocked
        composeRule.onNodeWithText("Νέα σημερινή μέτρηση ύψους (cm)")
            .performScrollTo()
            .performTextReplacement("250")
        composeRule.waitForIdle()
        assertNotNull(viewModel.uiState.value.heightValidationError)
        composeRule.onNodeWithContentDescription("Αποθήκευση").performClick()
        composeRule.waitForIdle()
        assertTrue(runBlocking { repository.observeDayRecord(testDate).first() == null })

        // >= 100 cm with extreme jump warning still saves
        composeRule.onNodeWithText("Νέα σημερινή μέτρηση ύψους (cm)")
            .performScrollTo()
            .performTextReplacement("105")
        composeRule.waitForIdle()
        assertEquals("1,05 m", viewModel.uiState.value.previewHeightLabel)
        assertNotNull(viewModel.uiState.value.heightJumpWarningMessage)

        composeRule.onNodeWithContentDescription("Αποθήκευση").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.saveFeedbackMessage != null
        }
        composeRule.waitForIdle()

        val persisted = runBlocking { repository.observeDayRecord(testDate).first() }
        assertNotNull(persisted)
        assertEquals(1050, persisted!!.heightMm)
        assertTrue(persisted.isActualHeightMeasurement)
    }

    @Test
    fun heightSection_formats105CmAs105Meters_andClearButtonHasNoVisualOverflowOnNarrowLargeFont() {
        val testDate = LocalDate.of(2026, 12, 20)
        val clearClicks = AtomicInteger(0)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density,
                    fontScale = 1.35f,
                ),
            ) {
                DayOneTheme {
                    Box(modifier = Modifier.width(320.dp)) {
                        DayEntryScreen(
                            uiState = DayEntryUiState(
                                date = testDate,
                                heightCmText = "105",
                                isActualHeightSavedToday = true,
                                effectiveHeight = com.dayone.app.domain.model.HeightDisplay(
                                    heightMm = 1050,
                                    isActual = true,
                                    measuredOnDate = testDate,
                                ),
                            ),
                            onBack = {},
                            onSelectDate = {},
                            onOpenAddSlot = {},
                            onOpenEditSlot = {},
                            onDismissSlotDialog = {},
                            onSaveSlot = { _, _, _, _ -> },
                            onDeleteSlot = {},
                            onToggleUrineChecked = {},
                            onUrineCountChange = {},
                            onToggleStoolChecked = {},
                            onStoolCountChange = {},
                            onWeightGramsChange = {},
                            onClearTodayWeight = {},
                            onHeightCmChange = {},
                            onClearTodayHeight = { clearClicks.incrementAndGet() },
                            onSaveRecord = {},
                            onDismissFeedback = {},
                            onDismissRecordAlerts = {},
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("Εμφάνιση: 1,05 m (Πραγματική μέτρηση)")
            .performScrollTo()
            .assertIsDisplayed()

        val clearButtonNode = composeRule.onNodeWithText("Καθαρισμός ύψους")
            .performScrollTo()
            .assertIsDisplayed()

        val textNode = composeRule.onNodeWithText("Καθαρισμός ύψους", useUnmergedTree = true)
            .assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        val layoutActionInvoked = textNode.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
            .action?.invoke(layouts) == true
        assertTrue("Expected clear height button GetTextLayoutResult action to succeed", layoutActionInvoked)
        assertTrue("Expected clear height button TextLayoutResult", layouts.isNotEmpty())
        val layout = layouts.first()
        assertEquals("Καθαρισμός ύψους", layout.layoutInput.text.text)
        assertTrue("Expected clear height button <= 2 lines, got ${layout.lineCount}", layout.lineCount in 1..2)
        assertTrue(
            "Expected clear height button without visual overflow (didOverflowWidth=${layout.didOverflowWidth}, didOverflowHeight=${layout.didOverflowHeight})",
            !layout.hasVisualOverflow,
        )

        clearButtonNode.performClick()
        assertEquals(1, clearClicks.get())
    }

    @Test
    fun feedingSlotDialog_hidesAndClearsMlOnBreast_andSurvivesStateRestoration() {
        val testDate = LocalDate.of(2026, 12, 20)
        val restorationTester = StateRestorationTester(composeRule)
        var capturedType: FeedingType? = null
        var capturedAmountRaw: String? = null

        restorationTester.setContent {
            DayOneTheme {
                DayEntryScreen(
                    uiState = DayEntryUiState(
                        date = testDate,
                        isSlotDialogOpen = true,
                        editingSlot = FeedingSlot(
                            id = 0L,
                            dayDate = testDate,
                            timeMinutesOfDay = 9 * 60,
                            feedingType = FeedingType.SUPPLEMENT,
                            amountMl = null,
                        ),
                    ),
                    onBack = {},
                    onSelectDate = {},
                    onOpenAddSlot = {},
                    onOpenEditSlot = {},
                    onDismissSlotDialog = {},
                    onSaveSlot = { _, type, amountRaw, _ ->
                        capturedType = type
                        capturedAmountRaw = amountRaw
                    },
                    onDeleteSlot = {},
                    onToggleUrineChecked = {},
                    onUrineCountChange = {},
                    onToggleStoolChecked = {},
                    onStoolCountChange = {},
                    onWeightGramsChange = {},
                    onClearTodayWeight = {},
                    onSaveRecord = {},
                    onDismissFeedback = {},
                    onDismissRecordAlerts = {},
                )
            }
        }

        // SUPPLEMENT shows ml field; enter "60"
        composeRule.onNodeWithTag("feeding_slot_amount_ml_field")
            .performScrollTo()
            .assertIsDisplayed()
            .performTextReplacement("60")
        composeRule.waitForIdle()

        // Switch to BREAST -> hides ml field and displays notice
        composeRule.onNodeWithTag("feeding_type_chip_breast")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("feeding_slot_amount_ml_field").assertDoesNotExist()
        composeRule.onNodeWithTag("feeding_slot_breast_ml_notice")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Η ποσότητα σε ml δεν εφαρμόζεται στον μητρικό θηλασμό.")
            .assertIsDisplayed()

        // Simulate orientation/state restoration (rememberSaveable)
        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("feeding_slot_amount_ml_field").assertDoesNotExist()
        composeRule.onNodeWithTag("feeding_slot_breast_ml_notice")
            .performScrollTo()
            .assertIsDisplayed()

        // Switch back to SUPPLEMENT -> old "60" must NOT resurrect
        composeRule.onNodeWithTag("feeding_type_chip_supplement")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("feeding_slot_amount_ml_field")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("60").assertDoesNotExist()

        // Switch back to BREAST and save -> passes empty amountRaw
        composeRule.onNodeWithTag("feeding_type_chip_breast")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNode(
            hasContentDescription("Αποθήκευση") and hasAnyAncestor(isDialog()),
        ).performClick()
        composeRule.waitForIdle()
        assertEquals(FeedingType.BREAST, capturedType)
        assertEquals("", capturedAmountRaw)
    }

    @Test
    fun feedingSlotsSection_rendersLegacyBreastSlotWithMlSafelyWithoutBadge() {
        val testDate = LocalDate.of(2026, 12, 20)

        composeRule.setContent {
            DayOneTheme {
                DayEntryScreen(
                    uiState = DayEntryUiState(
                        date = testDate,
                        feedingSlots = listOf(
                            FeedingSlot(
                                id = 99L,
                                dayDate = testDate,
                                timeMinutesOfDay = 8 * 60 + 30,
                                feedingType = FeedingType.BREAST,
                                amountMl = 45,
                                note = "legacy",
                            ),
                        ),
                    ),
                    onBack = {},
                    onSelectDate = {},
                    onOpenAddSlot = {},
                    onOpenEditSlot = {},
                    onDismissSlotDialog = {},
                    onSaveSlot = { _, _, _, _ -> },
                    onDeleteSlot = {},
                    onToggleUrineChecked = {},
                    onUrineCountChange = {},
                    onToggleStoolChecked = {},
                    onStoolCountChange = {},
                    onWeightGramsChange = {},
                    onClearTodayWeight = {},
                    onSaveRecord = {},
                    onDismissFeedback = {},
                    onDismissRecordAlerts = {},
                )
            }
        }

        composeRule.onNodeWithText("1. Μητρικός")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("45 ml").assertDoesNotExist()
        composeRule.onNodeWithText("45", substring = true).assertDoesNotExist()
    }

    @Test
    fun stoolGapWarningBanner_staysSingleLineWithoutOverflow_onNarrowLargeFontAndLandscape() {
        val testDate = LocalDate.of(2026, 12, 29)
        var useLandscape by mutableStateOf(false)
        var useDarkTheme by mutableStateOf(false)
        var daysSince by mutableStateOf(3)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density,
                    fontScale = 1.5f,
                ),
            ) {
                DayOneTheme(darkTheme = useDarkTheme) {
                    val containerModifier = if (useLandscape) {
                        Modifier.width(720.dp).height(360.dp)
                    } else {
                        Modifier.width(320.dp)
                    }
                    Box(modifier = containerModifier) {
                        DayEntryScreen(
                            uiState = DayEntryUiState(
                                date = testDate,
                                stoolCount = 0,
                                stoolGapStatus = StoolGapStatus(
                                    targetDate = testDate,
                                    referenceDate = testDate.minusDays(daysSince.toLong()),
                                    daysSince = daysSince,
                                    isUsingBirthDateFallback = false,
                                ),
                            ),
                            onBack = {},
                            onSelectDate = {},
                            onOpenAddSlot = {},
                            onOpenEditSlot = {},
                            onDismissSlotDialog = {},
                            onSaveSlot = { _, _, _, _ -> },
                            onDeleteSlot = {},
                            onToggleUrineChecked = {},
                            onUrineCountChange = {},
                            onToggleStoolChecked = {},
                            onStoolCountChange = {},
                            onWeightGramsChange = {},
                            onClearTodayWeight = {},
                            onSaveRecord = {},
                            onDismissFeedback = {},
                            onDismissRecordAlerts = {},
                        )
                    }
                }
            }
        }

        val scenarios = listOf(
            Triple(false, false, 3),
            Triple(false, true, 12),
            Triple(true, false, 3),
            Triple(true, true, 12),
        )
        for ((landscape, dark, days) in scenarios) {
            composeRule.runOnIdle {
                useLandscape = landscape
                useDarkTheme = dark
                daysSince = days
            }
            composeRule.waitForIdle()
            val expectedText = "Χωρίς καταγραφή κένωσης: $days ημέρες"
            composeRule.onNodeWithTag(STOOL_GAP_WARNING_BANNER_TAG)
                .performScrollTo()
                .assertIsDisplayed()
            val textNode = composeRule.onNodeWithTag(STOOL_GAP_WARNING_TEXT_TAG, useUnmergedTree = true)
                .assertIsDisplayed()
            val layouts = mutableListOf<TextLayoutResult>()
            val layoutActionInvoked = textNode.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
                .action?.invoke(layouts) == true
            assertTrue("Expected GetTextLayoutResult to succeed for $expectedText", layoutActionInvoked)
            assertTrue("Expected TextLayoutResult for $expectedText", layouts.isNotEmpty())
            val layout = layouts.first()
            assertEquals(expectedText, layout.layoutInput.text.text)
            assertEquals(
                "Expected single-line banner (landscape=$landscape, dark=$dark, days=$days)",
                1,
                layout.lineCount,
            )
            assertTrue(
                "Expected no visual overflow (landscape=$landscape, dark=$dark, days=$days, didOverflowWidth=${layout.didOverflowWidth}, didOverflowHeight=${layout.didOverflowHeight})",
                !layout.hasVisualOverflow,
            )
        }
    }

    @Test
    fun stoolGapWarningBanner_appearsFromRoom_allowsSave_andDisappearsOnStoolIncrement() {
        val testDate = LocalDate.of(2026, 12, 20)
        runBlocking {
            repository.saveDayRecord(
                com.dayone.app.domain.model.DayRecord(
                    date = testDate.minusDays(3),
                    stoolCount = 1,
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
                    onToggleUrineChecked = viewModel::onToggleUrineChecked,
                    onUrineCountChange = viewModel::onUrineCountChange,
                    onToggleStoolChecked = viewModel::onToggleStoolChecked,
                    onStoolCountChange = viewModel::onStoolCountChange,
                    onWeightGramsChange = viewModel::onWeightGramsChange,
                    onClearTodayWeight = viewModel::onClearTodayWeight,
                    onSaveRecord = viewModel::onSaveRecord,
                    onDismissFeedback = viewModel::onDismissFeedback,
                    onDismissRecordAlerts = viewModel::onDismissRecordAlerts,
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.stoolGapWarningMessage == "Χωρίς καταγραφή κένωσης: 3 ημέρες"
        }
        composeRule.onNodeWithTag(STOOL_GAP_WARNING_BANNER_TAG)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Χωρίς καταγραφή κένωσης: 3 ημέρες").assertIsDisplayed()

        // Saving with stoolCount == 0 must NOT be blocked
        composeRule.onNodeWithText("Νέα σημερινή ζύγιση (γραμμάρια)")
            .performScrollTo()
            .performTextReplacement("3500")
        composeRule.onNodeWithContentDescription("Αποθήκευση").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.saveFeedbackMessage != null
        }

        // Incrementing stool count 0 -> 1 must immediately hide the banner
        composeRule.onNodeWithContentDescription("Αύξηση Κένωση")
            .performScrollTo()
            .performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.stoolGapWarningMessage == null
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(STOOL_GAP_WARNING_BANNER_TAG).assertDoesNotExist()
    }
}
