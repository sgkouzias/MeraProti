package com.dayone.app.ui.dayentry

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dayone.app.domain.formatter.BabyAgeFormatter
import com.dayone.app.domain.formatter.DayShareSummaryInput
import com.dayone.app.domain.formatter.SummaryShareFormatter
import com.dayone.app.domain.formatter.WeightDeltaFormatter
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingBreakdown
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.TimeSeriesMetric
import com.dayone.app.domain.model.WeightDeltaSummary
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.domain.model.collectSummaryNotesFromSlots
import com.dayone.app.domain.model.computeSupplementPerFeedingMl
import com.dayone.app.domain.model.hasBreastMilkInSlots
import com.dayone.app.domain.repository.DayOneRepository
import com.dayone.app.domain.repository.observeBabyProfileWithBirthWeight
import com.dayone.app.domain.usecase.ComputeWeightDeltaUseCase
import com.dayone.app.domain.usecase.DetectHistoricalRecordsUseCase
import com.dayone.app.domain.usecase.HistoricalRecordAlert
import com.dayone.app.domain.usecase.ManageFeedingSlotUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.usecase.SaveDayRecordUseCase
import com.dayone.app.domain.usecase.SaveRecordResult
import com.dayone.app.domain.usecase.SlotResult
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.domain.validation.ValidationError
import com.dayone.app.ui.util.GreekFormatters
import com.dayone.app.ui.util.singleViewModelFactory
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
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Immutable UI state for [DayEntryScreen].
 *
 * [hasUnsavedChanges] reflects pending weight draft edits (and validation states); feeding-slot
 * mutations and diaper counters persist immediately on interaction.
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
    val weightGramsText: String = "",
    val isActualWeightSavedToday: Boolean = false,
    val effectiveWeight: WeightDisplay? = null,
    val weightDelta: WeightDeltaSummary? = null,
    val hasUnsavedChanges: Boolean = false,
    val validationMessage: String? = null,
    val saveFeedbackMessage: String? = null,
    val recordAlertLines: List<String> = emptyList(),
    val isSlotDialogOpen: Boolean = false,
    val editingSlot: FeedingSlot? = null,
) {
    val hasBreastMilk: Boolean
        get() = hasBreastMilkInSlots(feedingSlots)

    val totalSupplementMl: Int
        get() = feedingSlots.sumOf { (it.amountMl ?: 0).coerceAtLeast(0) }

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

    val previewWeightKg: Float?
        get() = previewWeightGrams?.let { it / 1000f }
}

/**
 * Manages daily feeding slots, care toggles, weight entry, and record alerts for a single day.
 *
 * Reused across visits via [openSession] so Room observers stay active without leaking per-date
 * ViewModels, while offloading weight carry-forward and delta calculations to [computationDispatcher].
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
) : ViewModel() {

    private data class SelectedDayRequest(
        val date: LocalDate,
        val requestId: Long = 0L,
    )

    private val selectedDayRequest = MutableStateFlow(SelectedDayRequest(initialDate))
    private val _uiState = MutableStateFlow(
        DayEntryUiState(
            date = initialDate,
            today = LocalDate.now(clock),
        ),
    )
    val uiState: StateFlow<DayEntryUiState> = _uiState.asStateFlow()

    private var activeSessionId: Long? = null
    private var hasUnsavedWeightEdit = false
    private var isSavingRecord = false
    private var isSavingSlot = false
    private var latestPersistedRecord: DayRecord? = null
    private val notifiedKeysByDate = mutableMapOf<LocalDate, MutableSet<String>>()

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
    )

    init {
        val profileWithBirthWeightFlow = repository.observeBabyProfileWithBirthWeight()

        val dayDataFlow = selectedDayRequest.flatMapLatest { (date, _) ->
            combine(
                repository.observeDayRecord(date),
                repository.observeLatestActualWeightBefore(date),
            ) { record, priorWeight ->
                Triple(date, record, priorWeight)
            }
        }

        viewModelScope.launch {
            combine(
                dayDataFlow,
                profileWithBirthWeightFlow,
            ) { (date, record, priorWeight), (babyProfile, birthActualWeight) ->
                val resolvedWeight = resolveWeightCarryForward.resolveForDay(record, priorWeight)
                val isActual = record?.isActualWeightMeasurement == true && record.weightGrams != null
                val weightDelta = computeWeightDelta.computeForActualDay(
                    record = record,
                    priorActualWeight = priorWeight,
                    birthActualWeight = birthActualWeight,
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
                )
            }
                .flowOn(computationDispatcher)
                .collect { resolved ->
                    val date = resolved.date
                    val record = resolved.record
                    val isActual = resolved.isActualWeight

                    latestPersistedRecord = record
                    _uiState.update { prev ->
                        val dateChanged = prev.date != date
                        val nextWeightText = if (dateChanged || !hasUnsavedWeightEdit) {
                            record?.weightGrams?.takeIf { isActual }?.roundToInt()?.toString().orEmpty()
                        } else {
                            prev.weightGramsText
                        }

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
                            weightGramsText = nextWeightText,
                            isActualWeightSavedToday = isActual,
                            effectiveWeight = resolved.resolvedWeight,
                            weightDelta = resolved.weightDelta,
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
     */
    fun openSession(sessionId: Long, date: LocalDate) {
        if (activeSessionId == sessionId) return
        activeSessionId = sessionId
        onSelectDate(date)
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
        hasUnsavedWeightEdit = false
        val sameDate = _uiState.value.date == newDate
        val persistedForSameDate = if (sameDate) latestPersistedRecord else null
        if (!sameDate) {
            latestPersistedRecord = null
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
                    weightGramsText = "",
                    isActualWeightSavedToday = false,
                    effectiveWeight = null,
                    weightDelta = null,
                    hasUnsavedChanges = false,
                    validationMessage = null,
                    saveFeedbackMessage = null,
                    recordAlertLines = emptyList(),
                    isSlotDialogOpen = false,
                    editingSlot = null,
                )
            } else {
                val isActual = persistedForSameDate?.isActualWeightMeasurement == true &&
                    persistedForSameDate.weightGrams != null
                prev.copy(
                    date = newDate,
                    today = today,
                    weightGramsText = persistedForSameDate?.weightGrams
                        ?.takeIf { isActual }
                        ?.roundToInt()
                        ?.toString()
                        .orEmpty(),
                    isActualWeightSavedToday = isActual,
                    hasUnsavedChanges = false,
                    validationMessage = null,
                    saveFeedbackMessage = null,
                    recordAlertLines = emptyList(),
                    isSlotDialogOpen = false,
                    editingSlot = null,
                )
            }
        }
        selectedDayRequest.update { SelectedDayRequest(newDate, it.requestId + 1L) }
    }

    fun onToggleUrineChecked(checked: Boolean) {
        val targetCount = if (checked) {
            _uiState.value.urineCount.coerceAtLeast(1)
        } else {
            0
        }
        onUrineCountChange(targetCount)
    }

    fun onUrineCountChange(newCount: Int) {
        val clamped = newCount.coerceIn(DayOneValidator.MIN_DIAPER_COUNT, DayOneValidator.MAX_DIAPER_COUNT)
        updateDiaperCount { it.copy(urineCount = clamped) }
    }

    fun onToggleStoolChecked(checked: Boolean) {
        val targetCount = if (checked) {
            _uiState.value.stoolCount.coerceAtLeast(1)
        } else {
            0
        }
        onStoolCountChange(targetCount)
    }

    fun onStoolCountChange(newCount: Int) {
        val clamped = newCount.coerceIn(DayOneValidator.MIN_DIAPER_COUNT, DayOneValidator.MAX_DIAPER_COUNT)
        updateDiaperCount { it.copy(stoolCount = clamped) }
    }

    private fun updateDiaperCount(updateState: (DayEntryUiState) -> DayEntryUiState) {
        viewModelScope.launch {
            val state = _uiState.value
            val nextState = updateState(state)
            val record = buildRecordFromState(nextState)
            if (record != null) {
                val previous = repository.observeDayRecord(state.date).first()
                if (saveDayRecord(record) is SaveRecordResult.Success) {
                    hasUnsavedWeightEdit = false
                    val saved = record.copy(isActualWeightMeasurement = record.weightGrams != null)
                    latestPersistedRecord = saved
                    _uiState.update { current ->
                        val updated = updateState(current).copy(validationMessage = null)
                        updated.copy(
                            hasUnsavedChanges = computeDayEntryHasUnsavedChanges(updated, latestPersistedRecord),
                        )
                    }
                    evaluateAndEmitRecordAlerts(
                        savedRecord = saved,
                        previousRecordForDate = previous,
                    )
                } else {
                    _uiState.update { current ->
                        val updated = updateState(current)
                        updated.copy(
                            hasUnsavedChanges = computeDayEntryHasUnsavedChanges(updated, latestPersistedRecord),
                        )
                    }
                }
            } else {
                _uiState.update { current ->
                    val updated = updateState(current)
                    updated.copy(
                        hasUnsavedChanges = computeDayEntryHasUnsavedChanges(updated, latestPersistedRecord),
                    )
                }
            }
        }
    }

    fun onWeightGramsChange(raw: String) {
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
        viewModelScope.launch {
            hasUnsavedWeightEdit = false
            val state = _uiState.value
            val record = DayRecord(
                date = state.date,
                urineCount = state.urineCount,
                stoolCount = state.stoolCount,
                weightGrams = null,
                isActualWeightMeasurement = false,
                feedingSlots = state.feedingSlots,
            )
            if (saveDayRecord(record) is SaveRecordResult.Success) {
                latestPersistedRecord = record
                _uiState.update {
                    it.copy(
                        weightGramsText = "",
                        isActualWeightSavedToday = false,
                        hasUnsavedChanges = false,
                        validationMessage = null,
                        saveFeedbackMessage = "Η σημερινή ζύγιση καθαρίστηκε. Εμφανίζεται η μεταφορά προηγούμενης ζύγισης.",
                    )
                }
            }
        }
    }

    fun onSaveRecord() {
        if (isSavingRecord) return
        isSavingRecord = true
        viewModelScope.launch {
            try {
                val state = _uiState.value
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

                val previous = repository.observeDayRecord(state.date).first()
                when (val result = saveDayRecord(record)) {
                    is SaveRecordResult.Success -> {
                        hasUnsavedWeightEdit = false
                        val saved = record.copy(isActualWeightMeasurement = record.weightGrams != null)
                        latestPersistedRecord = saved
                        _uiState.update {
                            it.copy(
                                weightGramsText = saved.weightGrams?.roundToInt()?.toString().orEmpty(),
                                hasUnsavedChanges = false,
                                validationMessage = null,
                                saveFeedbackMessage = "Οι καταχωρήσεις για ${GreekFormatters.formatShortDate(state.date)} αποθηκεύτηκαν.",
                            )
                        }
                        evaluateAndEmitRecordAlerts(
                            savedRecord = saved,
                            previousRecordForDate = previous,
                        )
                    }

                    is SaveRecordResult.Error -> {
                        _uiState.update { current ->
                            current.copy(
                                validationMessage = GreekFormatters.validationErrorMessage(result.error),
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
        val now = LocalTime.now(clock)
        _uiState.update {
            it.copy(
                isSlotDialogOpen = true,
                editingSlot = FeedingSlot(
                    id = 0L,
                    dayDate = state.date,
                    timeMinutesOfDay = now.hour * 60 + now.minute,
                    feedingType = if (state.hasBreastMilk) FeedingType.BREAST else FeedingType.SUPPLEMENT,
                    amountMl = null,
                    note = "",
                ),
                validationMessage = null,
            )
        }
    }

    fun onOpenEditSlotDialog(slot: FeedingSlot) {
        _uiState.update {
            it.copy(
                isSlotDialogOpen = true,
                editingSlot = slot,
                validationMessage = null,
            )
        }
    }

    fun onDismissSlotDialog() {
        _uiState.update {
            it.copy(
                isSlotDialogOpen = false,
                editingSlot = null,
            )
        }
    }

    fun onSaveSlot(
        timeMinutesOfDay: Int,
        feedingType: FeedingType,
        amountMlRaw: String,
        note: String,
    ) {
        if (isSavingSlot) return
        val stateSnapshot = _uiState.value
        val editing = stateSnapshot.editingSlot ?: return
        isSavingSlot = true
        viewModelScope.launch {
            try {
                val trimmedAmount = amountMlRaw.trim()
                val parsedAmount = if (trimmedAmount.isEmpty()) {
                    null
                } else {
                    trimmedAmount.toIntOrNull() ?: run {
                        _uiState.update {
                            it.copy(validationMessage = "Τα ml του διαστήματος πρέπει να είναι ακέραιος αριθμός (0 – ${DayOneValidator.MAX_SLOT_AMOUNT_ML} ml).")
                        }
                        return@launch
                    }
                }

                val slot = editing.copy(
                    dayDate = stateSnapshot.date,
                    timeMinutesOfDay = timeMinutesOfDay,
                    feedingType = feedingType,
                    amountMl = parsedAmount,
                    note = note,
                )

                val previous = repository.observeDayRecord(stateSnapshot.date).first()
                val result = if (editing.id == 0L) {
                    manageFeedingSlot.addSlot(slot)
                } else {
                    manageFeedingSlot.updateSlot(slot)
                }

                when (result) {
                    is SlotResult.Success -> {
                        _uiState.update {
                            it.copy(
                                isSlotDialogOpen = false,
                                editingSlot = null,
                                validationMessage = null,
                                saveFeedbackMessage = null,
                            )
                        }
                        val updated = repository.observeDayRecord(stateSnapshot.date).first()
                        if (updated != null) {
                            evaluateAndEmitRecordAlerts(
                                savedRecord = updated,
                                previousRecordForDate = previous,
                            )
                        }
                    }

                    is SlotResult.Error -> {
                        _uiState.update {
                            it.copy(
                                isSlotDialogOpen = false,
                                editingSlot = null,
                                validationMessage = GreekFormatters.validationErrorMessage(result.error),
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
        viewModelScope.launch {
            manageFeedingSlot.deleteSlot(slotId)
            _uiState.update { it.copy(validationMessage = null) }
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

    private fun buildRecordFromState(state: DayEntryUiState): DayRecord? {
        val weightTrimmed = state.weightGramsText.trim().replace(',', '.')
        val weightGrams = if (weightTrimmed.isEmpty()) {
            null
        } else {
            weightTrimmed.toFloatOrNull() ?: return null
        }

        return DayRecord(
            date = state.date,
            urineCount = state.urineCount,
            stoolCount = state.stoolCount,
            weightGrams = weightGrams,
            isActualWeightMeasurement = weightGrams != null,
            feedingSlots = state.feedingSlots,
        )
    }

    companion object {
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
        ): ViewModelProvider.Factory = singleViewModelFactory {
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
    if (trimmedDraft == persistedCanonicalText) return false
    if (trimmedDraft.isEmpty()) return persistedWeight != null
    val draftWeight = trimmedDraft.replace(',', '.').toFloatOrNull() ?: return true
    return persistedWeight == null || abs(draftWeight - persistedWeight) > 0.01f
}
