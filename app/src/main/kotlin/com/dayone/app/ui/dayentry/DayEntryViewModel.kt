package com.dayone.app.ui.dayentry

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dayone.app.domain.formatter.BabyAgeFormatter
import com.dayone.app.domain.formatter.DayShareSummaryInput
import com.dayone.app.domain.formatter.HeightFormatter
import com.dayone.app.domain.formatter.HeightInputParseResult
import com.dayone.app.domain.formatter.StoolGapFormatter
import com.dayone.app.domain.formatter.SummaryShareFormatter
import com.dayone.app.domain.formatter.WeightDeltaFormatter
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingBreakdown
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.HeightDeltaSummary
import com.dayone.app.domain.model.HeightDisplay
import com.dayone.app.domain.model.TimeSeriesMetric
import com.dayone.app.domain.model.WeightDeltaSummary
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.domain.model.allowsSupplementMl
import com.dayone.app.domain.model.collectSummaryNotesFromSlots
import com.dayone.app.domain.model.computeSupplementPerFeedingMl
import com.dayone.app.domain.model.hasBreastMilkInSlots
import com.dayone.app.domain.model.sumSupplementMlInSlots
import com.dayone.app.domain.repository.DayOneRepository
import com.dayone.app.domain.repository.observeBabyProfileWithBirthMeasurements
import com.dayone.app.domain.usecase.ComputeHeightDeltaUseCase
import com.dayone.app.domain.usecase.ComputeStoolGapUseCase
import com.dayone.app.domain.usecase.ComputeWeightDeltaUseCase
import com.dayone.app.domain.usecase.DetectHistoricalRecordsUseCase
import com.dayone.app.domain.usecase.HistoricalRecordAlert
import com.dayone.app.domain.usecase.ManageFeedingSlotUseCase
import com.dayone.app.domain.usecase.ResolveHeightCarryForwardUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.usecase.SaveDayRecordUseCase
import com.dayone.app.domain.usecase.SaveRecordResult
import com.dayone.app.domain.usecase.SlotResult
import com.dayone.app.domain.usecase.StoolGapStatus
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.domain.validation.ValidationError
import com.dayone.app.domain.validation.ValidationResult
import com.dayone.app.ui.util.GreekFormatters
import com.dayone.app.ui.util.savedStateViewModelFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Represents a recently deleted [FeedingSlot] eligible for Snackbar Undo restoration.
 */
data class PendingDeletedFeedingSlot(
    val eventId: Long,
    val slot: FeedingSlot,
)

/**
 * Immutable UI state for [DayEntryScreen].
 *
 * [hasUnsavedChanges] reflects pending weight/height draft edits (and validation states);
 * feeding-slot mutations and diaper counters persist immediately on interaction.
 */
data class DayEntryUiState(
    val date: LocalDate,
    val babyName: String? = null,
    val babyGender: BabyGender? = null,
    val babyBirthDate: LocalDate? = null,
    val today: LocalDate = LocalDate.now(),
    val isBirthDate: Boolean = false,
    val feedingSlots: List<FeedingSlot> = emptyList(),
    val urineCount: Int = 0,
    val stoolCount: Int = 0,
    val stoolGapStatus: StoolGapStatus? = null,
    val weightGramsText: String = "",
    val isActualWeightSavedToday: Boolean = false,
    val effectiveWeight: WeightDisplay? = null,
    val weightDelta: WeightDeltaSummary? = null,
    val heightCmText: String = "",
    val isActualHeightSavedToday: Boolean = false,
    val effectiveHeight: HeightDisplay? = null,
    val heightDelta: HeightDeltaSummary? = null,
    val heightValidationError: String? = null,
    val heightJumpWarningMessage: String? = null,
    val hasUnsavedChanges: Boolean = false,
    val validationMessage: String? = null,
    val saveFeedbackMessage: String? = null,
    val recordAlertLines: List<String> = emptyList(),
    val isSlotDialogOpen: Boolean = false,
    val editingSlot: FeedingSlot? = null,
    val slotDialogError: String? = null,
    val pendingUndoDeletedSlot: PendingDeletedFeedingSlot? = null,
    val isViewOnly: Boolean = false,
) {
    val hasBreastMilk: Boolean
        get() = hasBreastMilkInSlots(feedingSlots)

    val totalSupplementMl: Int
        get() = sumSupplementMlInSlots(feedingSlots)

    val feedingCount: Int
        get() = feedingSlots.size

    val feedingBreakdown: FeedingBreakdown
        get() = FeedingBreakdown.fromSlots(feedingSlots)

    val mixedFeedingCount: Int
        get() = feedingBreakdown.mixed

    val supplementPerFeedingMl: Float?
        get() = computeSupplementPerFeedingMl(totalSupplementMl, feedingSlots.size)

    val supplementPerFeedingLabel: String?
        get() = supplementPerFeedingMl?.let(GreekFormatters::formatSupplementPerFeeding)

    val supplementPerFeedingInlineSummary: String?
        get() = supplementPerFeedingMl?.let(GreekFormatters::formatSupplementPerFeedingInlineSummary)

    val shouldShowSupplementPerFeedingKpi: Boolean
        get() = supplementPerFeedingMl != null

    val weightDeltaLabel: String?
        get() = weightDelta?.let(WeightDeltaFormatter::formatCompact)

    val heightDeltaLabel: String?
        get() = heightDelta?.let(HeightFormatter::formatDeltaCompact)

    val stoolGapWarningMessage: String?
        get() = StoolGapFormatter.formatWarningBanner(
            stoolGapStatus?.takeIf { stoolCount == 0 },
        )

    val isBeforeBirthDate: Boolean
        get() = babyBirthDate != null && date.isBefore(babyBirthDate)

    val dayAgeLabel: String?
        get() = BabyAgeFormatter.formatSummaryAge(babyBirthDate, date)

    val isFutureDate: Boolean
        get() = date.isAfter(today)

    val dayShareSummaryInput: DayShareSummaryInput
        get() = DayShareSummaryInput(
            babyName = babyName,
            babyGender = babyGender,
            date = date,
            feedingCount = feedingCount,
            mixedFeedingCount = mixedFeedingCount,
            feedingBreakdown = feedingBreakdown,
            hasBreastMilk = hasBreastMilk,
            totalSupplementMl = totalSupplementMl,
            urineCount = urineCount,
            stoolCount = stoolCount,
            weightDisplay = effectiveWeight,
            weightDelta = weightDelta,
            notes = collectSummaryNotesFromSlots(feedingSlots),
            ageLabel = dayAgeLabel,
            isBeforeBirthDate = isBeforeBirthDate,
            heightDisplay = effectiveHeight,
            heightDelta = heightDelta,
        )

    val shareSummaryText: String
        get() = SummaryShareFormatter.formatDaySummary(dayShareSummaryInput)

    val compactChatShareSummaryText: String
        get() = SummaryShareFormatter.formatDaySummaryCompactChat(dayShareSummaryInput)

    val previewWeightGrams: Float?
        get() = weightGramsText.trim().replace(',', '.').toFloatOrNull()
            ?.takeIf { it.isFinite() && it > 0f }

    val previewWeightKgLabel: String?
        get() = previewWeightGrams?.let(GreekFormatters::formatWeightKg)

    val previewHeightMm: Int?
        get() = (HeightFormatter.parseInputCm(heightCmText) as? HeightInputParseResult.Parsed)?.heightMm

    val previewHeightLabel: String?
        get() = previewHeightMm?.let(GreekFormatters::formatHeight)
}

/**
 * Manages daily feeding slots, care toggles, weight/height entry, stool-gap warnings, and record
 * alerts for a single day.
 *
 * Reused across visits via [openSession] so Room observers stay active without leaking per-date
 * ViewModels, while offloading weight/height carry-forward and delta calculations to
 * [computationDispatcher]. Persists `KEY_DATE` and `KEY_SESSION_ID` in [savedStateHandle] to survive
 * configuration changes (clamping future restored dates to `today`), and evaluates non-blocking
 * calendar-day stool-gap warnings via [computeStoolGap] strictly using `LocalDate`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DayEntryViewModel(
    initialDate: LocalDate,
    private val repository: DayOneRepository,
    private val manageFeedingSlot: ManageFeedingSlotUseCase,
    private val saveDayRecord: SaveDayRecordUseCase,
    private val resolveWeightCarryForward: ResolveWeightCarryForwardUseCase,
    private val detectHistoricalRecords: DetectHistoricalRecordsUseCase = DetectHistoricalRecordsUseCase(),
    private val computeWeightDelta: ComputeWeightDeltaUseCase = ComputeWeightDeltaUseCase(),
    private val computationDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val resolveHeightCarryForward: ResolveHeightCarryForwardUseCase = ResolveHeightCarryForwardUseCase(),
    private val computeHeightDelta: ComputeHeightDeltaUseCase = ComputeHeightDeltaUseCase(),
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    private val computeStoolGap: ComputeStoolGapUseCase = ComputeStoolGapUseCase(),
) : ViewModel() {

    private val validator = DayOneValidator(clock)

    private data class SelectedDayRequest(
        val date: LocalDate,
        val requestId: Long = 0L,
    )

    private val restoredInitialDate: LocalDate = run {
        val today = LocalDate.now(clock)
        val parsed = savedStateHandle.get<String>(KEY_DATE)
            ?.let { raw -> runCatching { LocalDate.parse(raw) }.getOrNull() }
        val candidate = parsed ?: initialDate
        if (candidate.isAfter(today)) today else candidate
    }

    private val selectedDayRequest = MutableStateFlow(SelectedDayRequest(restoredInitialDate))
    private val _uiState = MutableStateFlow(
        DayEntryUiState(
            date = restoredInitialDate,
            today = LocalDate.now(clock),
            isViewOnly = savedStateHandle.get<Boolean>(KEY_VIEW_ONLY) == true,
        ),
    )
    val uiState: StateFlow<DayEntryUiState> = _uiState.asStateFlow()

    private var activeSessionId: Long? = savedStateHandle.get<Long>(KEY_SESSION_ID)
    private var hasUnsavedWeightEdit = false
    private var hasUnsavedHeightEdit = false
    private var isSavingRecord = false
    private var isSavingSlot = false
    private val diaperSaveMutex = Mutex()
    private var latestPersistedRecord: DayRecord? = null
    private var latestPriorActualHeight: HeightDisplay? = null
    private var latestPriorStoolDate: LocalDate? = null
    private var latestRecordedFeedingType: FeedingType? = null
    private var undoEventCounter = 0L
    private var hasLoadedStoolHistoryForDate = false
    private val notifiedKeysByDate = mutableMapOf<LocalDate, MutableSet<String>>()

    private data class DayEntryMeasurementsPayload(
        val date: LocalDate,
        val record: DayRecord?,
        val priorWeight: WeightDisplay?,
        val priorHeight: HeightDisplay?,
        val latestPriorStoolDate: LocalDate?,
    )

    private data class DayEntryResolvedSnapshot(
        val date: LocalDate,
        val today: LocalDate,
        val record: DayRecord?,
        val babyName: String?,
        val babyGender: BabyGender?,
        val babyBirthDate: LocalDate?,
        val isBirthDate: Boolean,
        val isActualWeight: Boolean,
        val resolvedWeight: WeightDisplay?,
        val weightDelta: WeightDeltaSummary?,
        val isActualHeight: Boolean,
        val resolvedHeight: HeightDisplay?,
        val heightDelta: HeightDeltaSummary?,
        val priorHeight: HeightDisplay?,
        val latestPriorStoolDate: LocalDate?,
        val stoolGapStatus: StoolGapStatus?,
    )

    init {
        val profileWithBirthMeasurementsFlow = repository.observeBabyProfileWithBirthMeasurements()

        viewModelScope.launch {
            repository.observeLatestFeedingSlot()
                .collect { latestSlot ->
                    latestRecordedFeedingType = latestSlot?.feedingType
                }
        }

        val dayDataFlow = selectedDayRequest.flatMapLatest { (date, _) ->
            combine(
                repository.observeDayRecord(date),
                repository.observeLatestActualWeightBefore(date),
                repository.observeLatestActualHeightBefore(date),
                repository.observeLatestStoolDateBefore(date),
            ) { record, priorWeight, priorHeight, priorStoolDate ->
                DayEntryMeasurementsPayload(
                    date = date,
                    record = record,
                    priorWeight = priorWeight,
                    priorHeight = priorHeight,
                    latestPriorStoolDate = priorStoolDate,
                )
            }
        }

        viewModelScope.launch {
            combine(
                dayDataFlow,
                profileWithBirthMeasurementsFlow,
            ) { payload, (babyProfile, birthMeasurements) ->
                val date = payload.date
                val record = payload.record
                val resolvedWeight = resolveWeightCarryForward.resolveForDay(record, payload.priorWeight)
                val isActual = record?.isActualWeightMeasurement == true && record.weightGrams != null
                val weightDelta = computeWeightDelta.computeForActualDay(
                    record = record,
                    priorActualWeight = payload.priorWeight,
                    birthActualWeight = birthMeasurements.birthWeight,
                )
                val resolvedHeight = resolveHeightCarryForward.resolveForDay(record, payload.priorHeight)
                val isActualHeight = record?.isActualHeightMeasurement == true && record.heightMm != null
                val heightDelta = computeHeightDelta.computeForActualDay(
                    record = record,
                    priorActualHeight = payload.priorHeight,
                    birthActualHeight = birthMeasurements.birthHeight,
                )
                val stoolGapStatus = computeStoolGap.compute(
                    targetDate = date,
                    currentDayStoolCount = record?.stoolCount ?: 0,
                    latestPriorStoolDate = payload.latestPriorStoolDate,
                    birthDate = babyProfile?.birthDate,
                )
                DayEntryResolvedSnapshot(
                    date = date,
                    today = LocalDate.now(clock),
                    record = record,
                    babyName = babyProfile?.name,
                    babyGender = babyProfile?.gender,
                    babyBirthDate = babyProfile?.birthDate,
                    isBirthDate = babyProfile?.birthDate == date,
                    isActualWeight = isActual,
                    resolvedWeight = resolvedWeight,
                    weightDelta = weightDelta,
                    isActualHeight = isActualHeight,
                    resolvedHeight = resolvedHeight,
                    heightDelta = heightDelta,
                    priorHeight = payload.priorHeight,
                    latestPriorStoolDate = payload.latestPriorStoolDate,
                    stoolGapStatus = stoolGapStatus,
                )
            }
                .flowOn(computationDispatcher)
                .collect { resolved ->
                    val date = resolved.date
                    val record = resolved.record
                    val isActual = resolved.isActualWeight
                    val isActualHeight = resolved.isActualHeight

                    latestPersistedRecord = record
                    latestPriorActualHeight = resolved.priorHeight
                    latestPriorStoolDate = resolved.latestPriorStoolDate
                    hasLoadedStoolHistoryForDate = true
                    _uiState.update { prev ->
                        val dateChanged = prev.date != date
                        val nextWeightText = if (dateChanged || !hasUnsavedWeightEdit) {
                            record?.weightGrams?.takeIf { isActual }?.roundToInt()?.toString().orEmpty()
                        } else {
                            prev.weightGramsText
                        }
                        val nextHeightText = if (dateChanged || !hasUnsavedHeightEdit) {
                            record?.heightMm?.takeIf { isActualHeight }?.let(HeightFormatter::formatInputCm).orEmpty()
                        } else {
                            prev.heightCmText
                        }
                        val (heightErr, heightWarn) = evaluateHeightFeedback(
                            rawText = nextHeightText,
                            date = date,
                            priorActualHeight = resolved.priorHeight,
                        )

                        val next = prev.copy(
                            date = date,
                            today = resolved.today,
                            babyName = resolved.babyName,
                            babyGender = resolved.babyGender,
                            babyBirthDate = resolved.babyBirthDate,
                            isBirthDate = resolved.isBirthDate,
                            feedingSlots = record?.feedingSlots ?: emptyList(),
                            urineCount = record?.urineCount ?: 0,
                            stoolCount = record?.stoolCount ?: 0,
                            stoolGapStatus = resolved.stoolGapStatus,
                            weightGramsText = nextWeightText,
                            isActualWeightSavedToday = isActual,
                            effectiveWeight = resolved.resolvedWeight,
                            weightDelta = resolved.weightDelta,
                            heightCmText = nextHeightText,
                            isActualHeightSavedToday = isActualHeight,
                            effectiveHeight = resolved.resolvedHeight,
                            heightDelta = resolved.heightDelta,
                            heightValidationError = heightErr,
                            heightJumpWarningMessage = heightWarn,
                        )
                        next.copy(
                            hasUnsavedChanges = computeDayEntryHasUnsavedChanges(next, record),
                        )
                    }
                }
        }
    }

    /**
     * Activates a navigation session for [date], resetting draft state only when [sessionId]
     * differs from the currently active session.
     *
     * When [openAddSlotDialog] is `true`, resolves the latest recorded feeding type and opens
     * the new feeding-slot dialog for rapid entry (e.g. from the Welcome shortcut).
     */
    fun openSession(
        sessionId: Long,
        date: LocalDate,
        openAddSlotDialog: Boolean = false,
    ) {
        if (activeSessionId == sessionId) return
        activeSessionId = sessionId
        savedStateHandle[KEY_SESSION_ID] = sessionId
        onSelectDate(date)
        if (openAddSlotDialog) {
            // Explicit quick-add entry (e.g. Welcome shortcut) leaves view-only mode so logging works.
            onSetViewOnly(false)
            viewModelScope.launch {
                val resolvedLatest = latestRecordedFeedingType
                    ?: runCatching { repository.observeLatestFeedingSlot().first()?.feedingType }
                        .getOrNull()
                if (resolvedLatest != null) {
                    latestRecordedFeedingType = resolvedLatest
                }
                if (activeSessionId == sessionId) {
                    onOpenAddSlotDialog()
                }
            }
        }
    }

    /** Toggles read-only inspection mode (`view_only`), persisted across recreation via [savedStateHandle]. */
    fun onToggleViewOnly() {
        onSetViewOnly(!_uiState.value.isViewOnly)
    }

    /**
     * Enables or disables read-only mode (`view_only`) without mutating persisted database rows.
     *
     * When enabled, dismisses any open feeding-slot dialog and clears pending Undo Snackbar state
     * so no accidental mutations can be triggered while inspecting an entry.
     */
    fun onSetViewOnly(enabled: Boolean) {
        savedStateHandle[KEY_VIEW_ONLY] = enabled
        _uiState.update { current ->
            if (enabled) {
                current.copy(
                    isViewOnly = true,
                    isSlotDialogOpen = false,
                    editingSlot = null,
                    slotDialogError = null,
                    pendingUndoDeletedSlot = null,
                )
            } else {
                current.copy(isViewOnly = false)
            }
        }
    }

    fun onSelectDate(newDate: LocalDate) {
        val today = LocalDate.now(clock)
        if (newDate.isAfter(today)) {
            _uiState.update {
                it.copy(
                    today = today,
                    validationMessage = GreekFormatters.validationErrorMessage(
                        ValidationError.FUTURE_DATE_NOT_ALLOWED,
                    ),
                    saveFeedbackMessage = null,
                )
            }
            return
        }
        savedStateHandle[KEY_DATE] = newDate.toString()
        hasUnsavedWeightEdit = false
        hasUnsavedHeightEdit = false
        val sameDate = _uiState.value.date == newDate
        val persistedForSameDate = if (sameDate) latestPersistedRecord else null
        if (!sameDate) {
            latestPersistedRecord = null
            latestPriorActualHeight = null
            latestPriorStoolDate = null
            hasLoadedStoolHistoryForDate = false
        }
        _uiState.update { prev ->
            if (!sameDate) {
                prev.copy(
                    date = newDate,
                    today = today,
                    isBirthDate = false,
                    feedingSlots = emptyList(),
                    urineCount = 0,
                    stoolCount = 0,
                    stoolGapStatus = null,
                    weightGramsText = "",
                    isActualWeightSavedToday = false,
                    effectiveWeight = null,
                    weightDelta = null,
                    heightCmText = "",
                    isActualHeightSavedToday = false,
                    effectiveHeight = null,
                    heightDelta = null,
                    heightValidationError = null,
                    heightJumpWarningMessage = null,
                    hasUnsavedChanges = false,
                    validationMessage = null,
                    saveFeedbackMessage = null,
                    recordAlertLines = emptyList(),
                    isSlotDialogOpen = false,
                    editingSlot = null,
                    slotDialogError = null,
                    pendingUndoDeletedSlot = null,
                )
            } else {
                val isActual = persistedForSameDate?.isActualWeightMeasurement == true &&
                    persistedForSameDate.weightGrams != null
                val isActualHeight = persistedForSameDate?.isActualHeightMeasurement == true &&
                    persistedForSameDate.heightMm != null
                val nextHeightText = persistedForSameDate?.heightMm
                    ?.takeIf { isActualHeight }
                    ?.let(HeightFormatter::formatInputCm)
                    .orEmpty()
                val (heightErr, heightWarn) = evaluateHeightFeedback(
                    rawText = nextHeightText,
                    date = newDate,
                    priorActualHeight = latestPriorActualHeight,
                )
                val nextStoolCount = persistedForSameDate?.stoolCount ?: 0
                val nextStoolGapStatus = if (hasLoadedStoolHistoryForDate) {
                    computeStoolGap.compute(
                        targetDate = newDate,
                        currentDayStoolCount = nextStoolCount,
                        latestPriorStoolDate = latestPriorStoolDate,
                        birthDate = prev.babyBirthDate,
                    )
                } else {
                    null
                }
                prev.copy(
                    date = newDate,
                    today = today,
                    stoolGapStatus = nextStoolGapStatus,
                    weightGramsText = persistedForSameDate?.weightGrams
                        ?.takeIf { isActual }
                        ?.roundToInt()
                        ?.toString()
                        .orEmpty(),
                    isActualWeightSavedToday = isActual,
                    heightCmText = nextHeightText,
                    isActualHeightSavedToday = isActualHeight,
                    heightValidationError = heightErr,
                    heightJumpWarningMessage = heightWarn,
                    hasUnsavedChanges = false,
                    validationMessage = null,
                    saveFeedbackMessage = null,
                    recordAlertLines = emptyList(),
                    isSlotDialogOpen = false,
                    editingSlot = null,
                    slotDialogError = null,
                    pendingUndoDeletedSlot = null,
                )
            }
        }
        selectedDayRequest.update { SelectedDayRequest(newDate, it.requestId + 1L) }
    }

    fun onUrineCountChange(newCount: Int) {
        if (_uiState.value.isViewOnly) return
        val clamped = newCount.coerceIn(DayOneValidator.MIN_DIAPER_COUNT, DayOneValidator.MAX_DIAPER_COUNT)
        persistDiaperCount(targetUrine = clamped)
    }

    fun onStoolCountChange(newCount: Int) {
        if (_uiState.value.isViewOnly) return
        val clamped = newCount.coerceIn(DayOneValidator.MIN_DIAPER_COUNT, DayOneValidator.MAX_DIAPER_COUNT)
        persistDiaperCount(targetStool = clamped)
    }

    /**
     * Persists diaper counts strictly using the **persisted** weight, height, and feeding slots
     * (never reading unsaved text drafts), serializing concurrent taps via [diaperSaveMutex].
     *
     * On error or thrown exception, the UI retains the persisted count and surfaces a clear
     * error message in [DayEntryUiState.validationMessage] without clearing unsaved drafts.
     */
    private fun persistDiaperCount(
        targetUrine: Int? = null,
        targetStool: Int? = null,
    ) {
        viewModelScope.launch {
            diaperSaveMutex.withLock {
                val date = _uiState.value.date
                val previous = try {
                    repository.observeDayRecord(date).first()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    latestPersistedRecord?.takeIf { it.date == date }
                }
                val persistedForDate = previous ?: latestPersistedRecord?.takeIf { it.date == date }
                val preservedWeight = persistedForDate?.weightGrams
                    ?.takeIf { persistedForDate.isActualWeightMeasurement }
                val preservedHeight = persistedForDate?.heightMm
                    ?.takeIf { persistedForDate.isActualHeightMeasurement }
                val preservedSlots = persistedForDate?.feedingSlots ?: _uiState.value.feedingSlots
                val nextUrine = targetUrine ?: (persistedForDate?.urineCount ?: _uiState.value.urineCount)
                val nextStool = targetStool ?: (persistedForDate?.stoolCount ?: _uiState.value.stoolCount)

                val record = DayRecord(
                    date = date,
                    urineCount = nextUrine,
                    stoolCount = nextStool,
                    weightGrams = preservedWeight,
                    isActualWeightMeasurement = preservedWeight != null,
                    feedingSlots = preservedSlots,
                    heightMm = preservedHeight,
                    isActualHeightMeasurement = preservedHeight != null,
                )

                val saveResult = try {
                    saveDayRecord(record)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }

                when (saveResult) {
                    is SaveRecordResult.Success -> {
                        val saved = record.copy(
                            isActualWeightMeasurement = record.weightGrams != null,
                            isActualHeightMeasurement = record.heightMm != null,
                        )
                        latestPersistedRecord = saved
                        _uiState.update { current ->
                            if (current.date != date) return@update current
                            val updated = current.copy(
                                urineCount = saved.urineCount,
                                stoolCount = saved.stoolCount,
                                validationMessage = null,
                            )
                            val nextStoolGapStatus = if (hasLoadedStoolHistoryForDate) {
                                computeStoolGap.compute(
                                    targetDate = updated.date,
                                    currentDayStoolCount = updated.stoolCount,
                                    latestPriorStoolDate = latestPriorStoolDate,
                                    birthDate = updated.babyBirthDate,
                                )
                            } else {
                                null
                            }
                            updated.copy(
                                stoolGapStatus = nextStoolGapStatus,
                                hasUnsavedChanges = computeDayEntryHasUnsavedChanges(updated, latestPersistedRecord),
                            )
                        }
                        evaluateAndEmitRecordAlerts(
                            savedRecord = saved,
                            previousRecordForDate = previous,
                        )
                    }

                    is SaveRecordResult.Error, null -> {
                        val errorMessage = if (saveResult is SaveRecordResult.Error) {
                            GreekFormatters.validationErrorMessage(saveResult.error)
                        } else {
                            DIAPER_SAVE_FAILED_MESSAGE
                        }
                        val persistedUrine = persistedForDate?.urineCount ?: 0
                        val persistedStool = persistedForDate?.stoolCount ?: 0
                        _uiState.update { current ->
                            if (current.date != date) return@update current
                            val updated = current.copy(
                                urineCount = persistedUrine,
                                stoolCount = persistedStool,
                                validationMessage = errorMessage,
                                saveFeedbackMessage = null,
                            )
                            val nextStoolGapStatus = if (hasLoadedStoolHistoryForDate) {
                                computeStoolGap.compute(
                                    targetDate = updated.date,
                                    currentDayStoolCount = persistedStool,
                                    latestPriorStoolDate = latestPriorStoolDate,
                                    birthDate = updated.babyBirthDate,
                                )
                            } else {
                                null
                            }
                            updated.copy(
                                stoolGapStatus = nextStoolGapStatus,
                                hasUnsavedChanges = computeDayEntryHasUnsavedChanges(updated, latestPersistedRecord),
                            )
                        }
                    }
                }
            }
        }
    }

    fun onWeightGramsChange(raw: String) {
        if (_uiState.value.isViewOnly) return
        val filtered = raw.filter { it.isDigit() || it == '.' || it == ',' }
        hasUnsavedWeightEdit = true
        _uiState.update { current ->
            val updated = current.copy(
                weightGramsText = filtered,
                validationMessage = null,
                saveFeedbackMessage = null,
            )
            updated.copy(
                hasUnsavedChanges = computeDayEntryHasUnsavedChanges(updated, latestPersistedRecord),
            )
        }
    }

    fun onClearTodayWeight() {
        if (_uiState.value.isViewOnly) return
        viewModelScope.launch {
            val state = _uiState.value
            val preservedHeightMm = latestPersistedRecord?.heightMm
                ?.takeIf { latestPersistedRecord?.isActualHeightMeasurement == true }
            val record = DayRecord(
                date = state.date,
                urineCount = state.urineCount,
                stoolCount = state.stoolCount,
                weightGrams = null,
                isActualWeightMeasurement = false,
                feedingSlots = state.feedingSlots,
                heightMm = preservedHeightMm,
                isActualHeightMeasurement = preservedHeightMm != null,
            )
            val result = try {
                saveDayRecord(record)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            when (result) {
                is SaveRecordResult.Success -> {
                    hasUnsavedWeightEdit = false
                    latestPersistedRecord = record
                    _uiState.update { current ->
                        val updated = current.copy(
                            weightGramsText = "",
                            isActualWeightSavedToday = false,
                            validationMessage = null,
                            saveFeedbackMessage = "Η σημερινή ζύγιση καθαρίστηκε. Εμφανίζεται η μεταφορά προηγούμενης ζύγισης.",
                        )
                        updated.copy(
                            hasUnsavedChanges = computeDayEntryHasUnsavedChanges(updated, record),
                        )
                    }
                }
                is SaveRecordResult.Error, null -> {
                    val message = if (result is SaveRecordResult.Error) {
                        GreekFormatters.validationErrorMessage(result.error)
                    } else {
                        RECORD_SAVE_FAILED_MESSAGE
                    }
                    _uiState.update { current ->
                        current.copy(
                            validationMessage = message,
                            saveFeedbackMessage = null,
                            hasUnsavedChanges = computeDayEntryHasUnsavedChanges(current, latestPersistedRecord),
                        )
                    }
                }
            }
        }
    }

    fun onHeightCmChange(raw: String) {
        if (_uiState.value.isViewOnly) return
        val filtered = raw.filter { it.isDigit() || it == '.' || it == ',' }
        hasUnsavedHeightEdit = true
        _uiState.update { current ->
            val (heightErr, heightWarn) = evaluateHeightFeedback(
                rawText = filtered,
                date = current.date,
                priorActualHeight = latestPriorActualHeight,
            )
            val updated = current.copy(
                heightCmText = filtered,
                heightValidationError = heightErr,
                heightJumpWarningMessage = heightWarn,
                validationMessage = null,
                saveFeedbackMessage = null,
            )
            updated.copy(
                hasUnsavedChanges = computeDayEntryHasUnsavedChanges(updated, latestPersistedRecord),
            )
        }
    }

    fun onClearTodayHeight() {
        if (_uiState.value.isViewOnly) return
        viewModelScope.launch {
            val state = _uiState.value
            val preservedWeight = latestPersistedRecord?.weightGrams
                ?.takeIf { latestPersistedRecord?.isActualWeightMeasurement == true }
            val record = DayRecord(
                date = state.date,
                urineCount = state.urineCount,
                stoolCount = state.stoolCount,
                weightGrams = preservedWeight,
                isActualWeightMeasurement = preservedWeight != null,
                feedingSlots = state.feedingSlots,
                heightMm = null,
                isActualHeightMeasurement = false,
            )
            val result = try {
                saveDayRecord(record)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            when (result) {
                is SaveRecordResult.Success -> {
                    hasUnsavedHeightEdit = false
                    latestPersistedRecord = record
                    _uiState.update { current ->
                        val updated = current.copy(
                            heightCmText = "",
                            isActualHeightSavedToday = false,
                            heightValidationError = null,
                            heightJumpWarningMessage = null,
                            validationMessage = null,
                            saveFeedbackMessage = "Η σημερινή μέτρηση ύψους καθαρίστηκε. Εμφανίζεται η μεταφορά προηγούμενης μέτρησης.",
                        )
                        updated.copy(
                            hasUnsavedChanges = computeDayEntryHasUnsavedChanges(updated, record),
                        )
                    }
                }
                is SaveRecordResult.Error, null -> {
                    val message = if (result is SaveRecordResult.Error) {
                        GreekFormatters.validationErrorMessage(result.error)
                    } else {
                        RECORD_SAVE_FAILED_MESSAGE
                    }
                    _uiState.update { current ->
                        current.copy(
                            validationMessage = message,
                            saveFeedbackMessage = null,
                            hasUnsavedChanges = computeDayEntryHasUnsavedChanges(current, latestPersistedRecord),
                        )
                    }
                }
            }
        }
    }

    fun onSaveRecord() {
        if (_uiState.value.isViewOnly || isSavingRecord) return
        isSavingRecord = true
        viewModelScope.launch {
            try {
                val state = _uiState.value
                val (heightErr, heightWarn) = evaluateHeightFeedback(
                    rawText = state.heightCmText,
                    date = state.date,
                    priorActualHeight = latestPriorActualHeight,
                )
                if (heightErr != null) {
                    _uiState.update { current ->
                        current.copy(
                            heightValidationError = heightErr,
                            validationMessage = heightErr,
                            saveFeedbackMessage = null,
                            hasUnsavedChanges = computeDayEntryHasUnsavedChanges(current, latestPersistedRecord),
                        )
                    }
                    return@launch
                }

                val record = buildRecordFromState(state)
                if (record == null) {
                    _uiState.update { current ->
                        current.copy(
                            validationMessage = "Ελέγξτε την τιμή βάρους (250 – 25.000 g).",
                            saveFeedbackMessage = null,
                            hasUnsavedChanges = computeDayEntryHasUnsavedChanges(current, latestPersistedRecord),
                        )
                    }
                    return@launch
                }

                val previous = try {
                    repository.observeDayRecord(state.date).first()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    latestPersistedRecord?.takeIf { it.date == state.date }
                }
                val result = try {
                    saveDayRecord(record)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                when (result) {
                    is SaveRecordResult.Success -> {
                        hasUnsavedWeightEdit = false
                        hasUnsavedHeightEdit = false
                        val saved = record.copy(
                            isActualWeightMeasurement = record.weightGrams != null,
                            isActualHeightMeasurement = record.heightMm != null,
                        )
                        latestPersistedRecord = saved
                        val savedFeedback = if (heightWarn != null) {
                            "Οι καταχωρήσεις για ${GreekFormatters.formatShortDate(state.date)} αποθηκεύτηκαν. $heightWarn"
                        } else {
                            "Οι καταχωρήσεις για ${GreekFormatters.formatShortDate(state.date)} αποθηκεύτηκαν."
                        }
                        _uiState.update {
                            it.copy(
                                weightGramsText = saved.weightGrams?.roundToInt()?.toString().orEmpty(),
                                heightCmText = saved.heightMm?.let(HeightFormatter::formatInputCm).orEmpty(),
                                heightValidationError = null,
                                heightJumpWarningMessage = heightWarn,
                                hasUnsavedChanges = false,
                                validationMessage = null,
                                saveFeedbackMessage = savedFeedback,
                            )
                        }
                        evaluateAndEmitRecordAlerts(
                            savedRecord = saved,
                            previousRecordForDate = previous,
                        )
                    }

                    is SaveRecordResult.Error -> {
                        val message = GreekFormatters.validationErrorMessage(result.error)
                        _uiState.update { current ->
                            current.copy(
                                heightValidationError = if (
                                    result.error == ValidationError.INVALID_HEIGHT_CM ||
                                    result.error == ValidationError.HEIGHT_OUT_OF_RANGE
                                ) {
                                    message
                                } else {
                                    current.heightValidationError
                                },
                                validationMessage = message,
                                saveFeedbackMessage = null,
                                hasUnsavedChanges = computeDayEntryHasUnsavedChanges(current, latestPersistedRecord),
                            )
                        }
                    }

                    null -> {
                        _uiState.update { current ->
                            current.copy(
                                validationMessage = RECORD_SAVE_FAILED_MESSAGE,
                                saveFeedbackMessage = null,
                                hasUnsavedChanges = computeDayEntryHasUnsavedChanges(current, latestPersistedRecord),
                            )
                        }
                    }
                }
            } finally {
                isSavingRecord = false
            }
        }
    }

    fun onOpenAddSlotDialog() {
        val state = _uiState.value
        if (state.isViewOnly) return
        val now = LocalTime.now(clock)
        val defaultType = latestRecordedFeedingType
            ?: state.feedingSlots.lastOrNull()?.feedingType
            ?: FeedingType.BREAST
        _uiState.update {
            it.copy(
                isSlotDialogOpen = true,
                editingSlot = FeedingSlot(
                    id = 0L,
                    dayDate = state.date,
                    timeMinutesOfDay = DayOneValidator.toCanonicalMinuteOfDay(now),
                    feedingType = defaultType,
                    amountMl = null,
                    note = "",
                ),
                slotDialogError = null,
                validationMessage = null,
            )
        }
    }

    fun onOpenEditSlotDialog(slot: FeedingSlot) {
        if (_uiState.value.isViewOnly) return
        _uiState.update {
            it.copy(
                isSlotDialogOpen = true,
                editingSlot = slot,
                slotDialogError = null,
                validationMessage = null,
            )
        }
    }

    fun onDismissSlotDialog() {
        _uiState.update {
            it.copy(
                isSlotDialogOpen = false,
                editingSlot = null,
                slotDialogError = null,
            )
        }
    }

    fun onClearSlotDialogError() {
        _uiState.update { it.copy(slotDialogError = null) }
    }

    fun onSaveSlot(
        timeMinutesOfDay: Int,
        feedingType: FeedingType,
        amountMlRaw: String,
        note: String,
    ) {
        if (_uiState.value.isViewOnly || isSavingSlot) return
        val stateSnapshot = _uiState.value
        val editing = stateSnapshot.editingSlot ?: return
        isSavingSlot = true
        viewModelScope.launch {
            try {
                val parsedAmount = if (!feedingType.allowsSupplementMl) {
                    null
                } else {
                    val trimmedAmount = amountMlRaw.trim()
                    if (trimmedAmount.isEmpty()) {
                        null
                    } else {
                        trimmedAmount.toIntOrNull() ?: run {
                            val message = "Τα ml του διαστήματος πρέπει να είναι ακέραιος αριθμός (0 – ${DayOneValidator.MAX_SLOT_AMOUNT_ML} ml)."
                            _uiState.update {
                                it.copy(
                                    slotDialogError = message,
                                    validationMessage = message,
                                )
                            }
                            return@launch
                        }
                    }
                }

                val slot = editing.copy(
                    dayDate = stateSnapshot.date,
                    timeMinutesOfDay = timeMinutesOfDay,
                    feedingType = feedingType,
                    amountMl = parsedAmount,
                    note = note,
                )

                val previous = try {
                    repository.observeDayRecord(stateSnapshot.date).first()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    latestPersistedRecord?.takeIf { it.date == stateSnapshot.date }
                }
                val result = try {
                    if (editing.id == 0L) {
                        manageFeedingSlot.addSlot(slot)
                    } else {
                        manageFeedingSlot.updateSlot(slot)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }

                when (result) {
                    is SlotResult.Success -> {
                        latestRecordedFeedingType = feedingType
                        _uiState.update {
                            it.copy(
                                isSlotDialogOpen = false,
                                editingSlot = null,
                                slotDialogError = null,
                                validationMessage = null,
                                saveFeedbackMessage = null,
                            )
                        }
                        val updated = try {
                            repository.observeDayRecord(stateSnapshot.date).first()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                        if (updated != null) {
                            evaluateAndEmitRecordAlerts(
                                savedRecord = updated,
                                previousRecordForDate = previous,
                            )
                        }
                    }

                    is SlotResult.Error -> {
                        val message = GreekFormatters.validationErrorMessage(result.error)
                        _uiState.update {
                            it.copy(
                                slotDialogError = message,
                                validationMessage = message,
                            )
                        }
                    }

                    null -> {
                        _uiState.update {
                            it.copy(
                                slotDialogError = SLOT_SAVE_FAILED_MESSAGE,
                                validationMessage = SLOT_SAVE_FAILED_MESSAGE,
                            )
                        }
                    }
                }
            } finally {
                isSavingSlot = false
            }
        }
    }

    fun onDeleteSlot(slotId: Long) {
        if (_uiState.value.isViewOnly) return
        viewModelScope.launch {
            val state = _uiState.value
            val deletedSlot = state.feedingSlots.firstOrNull { it.id == slotId }
                ?: runCatching {
                    repository.observeDayRecord(state.date).first()?.feedingSlots?.firstOrNull { it.id == slotId }
                }.getOrNull()
            try {
                manageFeedingSlot.deleteSlot(slotId)
                _uiState.update { current ->
                    current.copy(
                        validationMessage = null,
                        pendingUndoDeletedSlot = deletedSlot?.let { slot ->
                            PendingDeletedFeedingSlot(
                                eventId = ++undoEventCounter,
                                slot = slot,
                            )
                        },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        validationMessage = SLOT_DELETE_FAILED_MESSAGE,
                        saveFeedbackMessage = null,
                    )
                }
            }
        }
    }

    fun onUndoDeleteSlot(slot: FeedingSlot) {
        if (_uiState.value.isViewOnly) return
        viewModelScope.launch {
            _uiState.update { it.copy(pendingUndoDeletedSlot = null) }
            val result = try {
                manageFeedingSlot.restoreSlot(slot)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            when (result) {
                is SlotResult.Success -> {
                    _uiState.update { it.copy(validationMessage = null) }
                }
                is SlotResult.Error -> {
                    _uiState.update {
                        it.copy(
                            validationMessage = GreekFormatters.validationErrorMessage(result.error),
                            saveFeedbackMessage = null,
                        )
                    }
                }
                null -> {
                    _uiState.update {
                        it.copy(
                            validationMessage = SLOT_RESTORE_FAILED_MESSAGE,
                            saveFeedbackMessage = null,
                        )
                    }
                }
            }
        }
    }

    fun onDismissUndoDeleteSlot(eventId: Long) {
        _uiState.update { current ->
            if (current.pendingUndoDeletedSlot?.eventId == eventId) {
                current.copy(pendingUndoDeletedSlot = null)
            } else {
                current
            }
        }
    }

    fun onDismissFeedback() {
        _uiState.update {
            it.copy(
                validationMessage = null,
                saveFeedbackMessage = null,
                recordAlertLines = emptyList(),
            )
        }
    }

    fun onDismissRecordAlerts() {
        _uiState.update { it.copy(recordAlertLines = emptyList()) }
    }

    private suspend fun evaluateAndEmitRecordAlerts(
        savedRecord: DayRecord,
        previousRecordForDate: DayRecord?,
    ) {
        val alertsEnabled = repository.getBabyProfile()?.recordAlertsEnabled ?: true
        if (!alertsEnabled) return

        val allRecords = repository.getAllDayRecords()
        val alerts = detectHistoricalRecords.detect(
            candidateRecord = savedRecord,
            allHistoricalRecords = allRecords,
            previousRecordForDate = previousRecordForDate,
        )
        if (alerts.isEmpty()) return

        val notifiedForDate = notifiedKeysByDate.getOrPut(savedRecord.date) { mutableSetOf() }
        val freshAlerts = alerts.filter { alert ->
            val key = alertKey(alert)
            notifiedForDate.add(key)
        }
        if (freshAlerts.isNotEmpty()) {
            val lines = freshAlerts.map(detectHistoricalRecords::formatAlertLine)
            _uiState.update { it.copy(recordAlertLines = lines) }
        }
    }

    private fun alertKey(alert: HistoricalRecordAlert): String {
        val quantized = when (alert.metric) {
            TimeSeriesMetric.SUPPLEMENT_PER_FEEDING -> (alert.newValue * 10f).roundToInt()
            else -> alert.newValue.roundToInt()
        }
        return "${alert.metric.name}:${alert.type.name}:$quantized"
    }

    private fun evaluateHeightFeedback(
        rawText: String,
        date: LocalDate,
        priorActualHeight: HeightDisplay?,
    ): Pair<String?, String?> = when (val parsed = HeightFormatter.parseInputCm(rawText)) {
        HeightInputParseResult.Empty -> null to null
        HeightInputParseResult.InvalidFormat,
        HeightInputParseResult.NonPositive ->
            GreekFormatters.validationErrorMessage(ValidationError.INVALID_HEIGHT_CM) to null
        is HeightInputParseResult.Parsed -> when (val validation = validator.validateHeightMm(parsed.heightMm)) {
            is ValidationResult.Invalid ->
                GreekFormatters.validationErrorMessage(validation.reason) to null
            ValidationResult.Valid -> {
                val warning = validator.detectHeightJumpWarning(
                    newHeightMm = parsed.heightMm,
                    newDate = date,
                    previousActualHeight = priorActualHeight,
                )?.let(GreekFormatters::formatHeightJumpWarning)
                null to warning
            }
        }
    }

    private fun buildRecordFromState(state: DayEntryUiState): DayRecord? {
        val weightTrimmed = state.weightGramsText.trim().replace(',', '.')
        val weightGrams = if (weightTrimmed.isEmpty()) {
            null
        } else {
            weightTrimmed.toFloatOrNull() ?: return null
        }

        val heightMm = when (val parsedHeight = HeightFormatter.parseInputCm(state.heightCmText)) {
            HeightInputParseResult.Empty -> null
            is HeightInputParseResult.Parsed -> parsedHeight.heightMm
            HeightInputParseResult.InvalidFormat,
            HeightInputParseResult.NonPositive -> return null
        }

        return DayRecord(
            date = state.date,
            urineCount = state.urineCount,
            stoolCount = state.stoolCount,
            weightGrams = weightGrams,
            isActualWeightMeasurement = weightGrams != null,
            feedingSlots = state.feedingSlots,
            heightMm = heightMm,
            isActualHeightMeasurement = heightMm != null,
        )
    }

    companion object {
        internal const val KEY_DATE = "day_entry_date"
        internal const val KEY_SESSION_ID = "day_entry_session_id"
        internal const val KEY_VIEW_ONLY = "day_entry_view_only"
        internal const val DIAPER_SAVE_FAILED_MESSAGE =
            "Δεν ήταν δυνατή η αποθήκευση. Δοκιμάστε ξανά."
        internal const val RECORD_SAVE_FAILED_MESSAGE =
            "Δεν ήταν δυνατή η αποθήκευση των καταχωρήσεων. Δοκιμάστε ξανά."
        internal const val SLOT_SAVE_FAILED_MESSAGE =
            "Δεν ήταν δυνατή η αποθήκευση του ταΐσματος. Δοκιμάστε ξανά."
        internal const val SLOT_DELETE_FAILED_MESSAGE =
            "Δεν ήταν δυνατή η διαγραφή του ταΐσματος. Δοκιμάστε ξανά."
        internal const val SLOT_RESTORE_FAILED_MESSAGE =
            "Δεν ήταν δυνατή η επαναφορά του ταΐσματος. Δοκιμάστε ξανά."

        fun factory(
            initialDate: LocalDate,
            repository: DayOneRepository,
            manageFeedingSlot: ManageFeedingSlotUseCase,
            saveDayRecord: SaveDayRecordUseCase,
            resolveWeightCarryForward: ResolveWeightCarryForwardUseCase,
            detectHistoricalRecords: DetectHistoricalRecordsUseCase = DetectHistoricalRecordsUseCase(),
            computeWeightDelta: ComputeWeightDeltaUseCase = ComputeWeightDeltaUseCase(),
            computationDispatcher: CoroutineDispatcher = Dispatchers.Default,
            clock: Clock = Clock.systemDefaultZone(),
            resolveHeightCarryForward: ResolveHeightCarryForwardUseCase = ResolveHeightCarryForwardUseCase(),
            computeHeightDelta: ComputeHeightDeltaUseCase = ComputeHeightDeltaUseCase(),
            computeStoolGap: ComputeStoolGapUseCase = ComputeStoolGapUseCase(),
        ): ViewModelProvider.Factory = savedStateViewModelFactory { savedStateHandle ->
            DayEntryViewModel(
                initialDate = initialDate,
                repository = repository,
                manageFeedingSlot = manageFeedingSlot,
                saveDayRecord = saveDayRecord,
                resolveWeightCarryForward = resolveWeightCarryForward,
                detectHistoricalRecords = detectHistoricalRecords,
                computeWeightDelta = computeWeightDelta,
                computationDispatcher = computationDispatcher,
                clock = clock,
                resolveHeightCarryForward = resolveHeightCarryForward,
                computeHeightDelta = computeHeightDelta,
                savedStateHandle = savedStateHandle,
                computeStoolGap = computeStoolGap,
            )
        }
    }
}

/**
 * Computes whether [state] differs from [persistedRecord] for Check-button unsaved-state feedback.
 */
internal fun computeDayEntryHasUnsavedChanges(
    state: DayEntryUiState,
    persistedRecord: DayRecord?,
): Boolean {
    if (state.urineCount != (persistedRecord?.urineCount ?: 0)) return true
    if (state.stoolCount != (persistedRecord?.stoolCount ?: 0)) return true

    val persistedWeight = persistedRecord?.weightGrams?.takeIf { persistedRecord.isActualWeightMeasurement }
    val persistedCanonicalText = persistedWeight?.roundToInt()?.toString().orEmpty()
    val trimmedDraft = state.weightGramsText.trim()
    val weightChanged = when {
        trimmedDraft == persistedCanonicalText -> false
        trimmedDraft.isEmpty() -> persistedWeight != null
        else -> {
            val draftWeight = trimmedDraft.replace(',', '.').toFloatOrNull()
            draftWeight == null || persistedWeight == null || abs(draftWeight - persistedWeight) > 0.01f
        }
    }
    if (weightChanged) return true

    val persistedHeightMm = persistedRecord?.heightMm?.takeIf { persistedRecord.isActualHeightMeasurement }
    val persistedHeightText = persistedHeightMm?.let(HeightFormatter::formatInputCm).orEmpty()
    val trimmedHeightDraft = state.heightCmText.trim()
    return when {
        trimmedHeightDraft == persistedHeightText -> false
        trimmedHeightDraft.isEmpty() -> persistedHeightMm != null
        else -> {
            val parsed = HeightFormatter.parseInputCm(trimmedHeightDraft) as? HeightInputParseResult.Parsed
            parsed == null || persistedHeightMm == null || parsed.heightMm != persistedHeightMm
        }
    }
}
