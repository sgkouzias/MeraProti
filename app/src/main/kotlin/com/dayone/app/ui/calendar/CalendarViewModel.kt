package com.dayone.app.ui.calendar

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dayone.app.domain.backup.BackupReminderPolicy
import com.dayone.app.domain.backup.BackupSettingsStore
import com.dayone.app.domain.backup.DEFAULT_SNOOZE_MILLIS
import com.dayone.app.domain.formatter.BabyAgeFormatter
import com.dayone.app.domain.formatter.BabyTitleFormatter
import com.dayone.app.domain.formatter.HeightFormatter
import com.dayone.app.domain.formatter.PeriodShareSummaryInput
import com.dayone.app.domain.formatter.SelectedDatesShareSummaryInput
import com.dayone.app.domain.formatter.SummaryShareFormatter
import com.dayone.app.domain.formatter.WeightDeltaFormatter
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingBreakdown
import com.dayone.app.domain.model.HeightDeltaSummary
import com.dayone.app.domain.model.HeightDisplay
import com.dayone.app.domain.model.ResolvedDaySummary
import com.dayone.app.domain.model.SelectedDatesSummary
import com.dayone.app.domain.model.SummaryNoteEntry
import com.dayone.app.domain.model.WeightDeltaSummary
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.domain.model.collectSummaryNotesFromRecords
import com.dayone.app.domain.repository.DayOneRepository
import com.dayone.app.domain.repository.observeBabyProfileWithBirthMeasurements
import com.dayone.app.domain.sync.SyncSettingsStore
import com.dayone.app.domain.usecase.BuildSelectedDatesSummaryUseCase
import com.dayone.app.domain.usecase.ComputeHeightDeltaUseCase
import com.dayone.app.domain.usecase.ComputeWeightDeltaUseCase
import com.dayone.app.domain.usecase.ResolveHeightCarryForwardUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.ui.theme.styleLeadingMetric
import com.dayone.app.ui.theme.styleWeightDelta
import com.dayone.app.ui.theme.styleWeightGramsAndKg
import com.dayone.app.ui.util.GreekFormatters
import com.dayone.app.ui.util.savedStateViewModelFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/**
 * Grid cell model for [CalendarMonthGrid]; [displayContent] is precomputed off the UI thread
 * inside [buildCalendarUiState] to avoid formatting work during composition.
 */
@Immutable
data class CalendarDayCell(
    val date: LocalDate?,
    val isToday: Boolean = false,
    val isDayOne: Boolean = false,
    val isWeekend: Boolean = false,
    val isSelected: Boolean = false,
    val isFuture: Boolean = false,
    val summary: ResolvedDaySummary? = null,
    val displayContent: CalendarCellDisplayContent = CalendarCellDisplayContent(),
)

/**
 * Immutable UI state for [CalendarScreen], including precomputed monthly KPIs, carry-forward
 * weights, selection snapshot, and shareable summary builders.
 */
@Immutable
data class CalendarUiState(
    val displayedMonth: YearMonth = YearMonth.now(),
    val today: LocalDate = LocalDate.now(),
    val babyProfile: BabyProfile? = null,
    val calendarSubtitle: String = BabyTitleFormatter.DEFAULT_TITLE,
    val monthYearLabel: String = GreekFormatters.formatMonthYear(displayedMonth),
    val cells: List<CalendarDayCell> = emptyList(),
    val monthTotalFeedings: Int = 0,
    val monthTotalMixedFeedings: Int = 0,
    val monthFeedingBreakdown: FeedingBreakdown = FeedingBreakdown(mixed = monthTotalMixedFeedings),
    val monthTotalSupplementMl: Int = 0,
    val monthTotalUrine: Int = 0,
    val monthTotalStool: Int = 0,
    val loggedDaysCount: Int = 0,
    val latestDisplayWeight: WeightDisplay? = null,
    val latestWeightSubtitle: String? = latestDisplayWeight?.let(::formatLatestWeightSubtitle),
    val latestWeightStyledText: AnnotatedString? = latestDisplayWeight?.let {
        styleWeightGramsAndKg(GreekFormatters.formatWeightGramsAndKg(it.grams))
    },
    val latestWeightDelta: WeightDeltaSummary? = null,
    val latestWeightDeltaLabel: String? = latestWeightDelta?.let(WeightDeltaFormatter::formatCompact),
    val latestWeightDeltaStyledText: AnnotatedString? = latestWeightDeltaLabel?.let(::styleWeightDelta),
    val latestDisplayHeight: HeightDisplay? = null,
    val latestHeightSubtitle: String? = latestDisplayHeight?.let(::formatLatestHeightSubtitle),
    val latestHeightStyledText: AnnotatedString? = latestDisplayHeight?.let {
        styleLeadingMetric(GreekFormatters.formatHeight(it.heightMm))
    },
    val latestHeightDelta: HeightDeltaSummary? = null,
    val latestHeightDeltaLabel: String? = latestHeightDelta?.let(HeightFormatter::formatDeltaCompact),
    val latestHeightDeltaStyledText: AnnotatedString? = latestHeightDeltaLabel?.let(::styleWeightDelta),
    val monthNotes: List<SummaryNoteEntry> = emptyList(),
    val isSelectionMode: Boolean = false,
    val selectedDates: Set<LocalDate> = emptySet(),
    val selectedDatesSummary: SelectedDatesSummary? = null,
    val showBackupReminder: Boolean = false,
    val daysSinceLastBackup: Int? = null,
    val showDriveSyncWarning: Boolean = false,
) {
    val isCurrentMonth: Boolean
        get() = displayedMonth == YearMonth.from(today)

    val minNavigableMonth: YearMonth?
        get() = resolveMinNavigableMonth(babyProfile?.birthDate)

    val canNavigatePreviousMonth: Boolean
        get() = minNavigableMonth?.let { displayedMonth.isAfter(it) } ?: true

    val showTodayAction: Boolean
        get() = !isCurrentMonth

    val hasDayOneInMonth: Boolean
        get() = cells.any { it.isDayOne }

    /**
     * Baby age as of today, strictly shown ONLY in the current month (local `ZoneId`).
     * Returns `null` for previous/future months or when `today < DOB`.
     */
    val todayAgeLabel: String?
        get() = if (isCurrentMonth) {
            BabyAgeFormatter.formatSummaryAge(babyProfile?.birthDate, today)
        } else {
            null
        }

    /** Age summary used inside monthly share text/PNG exports. */
    val monthAgeSummaryLabel: String?
        get() = when {
            isCurrentMonth -> todayAgeLabel
            displayedMonth.isBefore(YearMonth.from(today)) ->
                BabyAgeFormatter.formatPeriodAgeRange(
                    birthDate = babyProfile?.birthDate,
                    startDate = displayedMonth.atDay(1),
                    endDate = displayedMonth.atEndOfMonth(),
                )
            else -> null
        }

    val selectedDatesCount: Int
        get() = selectedDates.size

    val selectedDatesLabel: String
        get() = SummaryShareFormatter.formatSelectedDatesLabel(selectedDates)

    val selectedDatesShareSummaryInput: SelectedDatesShareSummaryInput?
        get() = selectedDatesSummary?.let { summary ->
            SelectedDatesShareSummaryInput(
                babyName = babyProfile?.name,
                babyGender = babyProfile?.gender,
                summary = summary,
            )
        }

    val selectedDatesShareSummaryText: String?
        get() = selectedDatesShareSummaryInput?.let(SummaryShareFormatter::formatSelectedDatesSummary)

    val selectedDatesCompactChatShareSummaryText: String?
        get() = selectedDatesShareSummaryInput?.let(SummaryShareFormatter::formatSelectedDatesSummaryCompactChat)

    val periodShareSummaryInput: PeriodShareSummaryInput
        get() = PeriodShareSummaryInput(
            babyName = babyProfile?.name,
            babyGender = babyProfile?.gender,
            periodLabel = monthYearLabel,
            ageLabel = monthAgeSummaryLabel,
            isCurrentMonthAge = isCurrentMonth && todayAgeLabel != null,
            loggedDaysCount = loggedDaysCount,
            totalFeedings = monthTotalFeedings,
            totalMixedFeedings = monthTotalMixedFeedings,
            feedingBreakdown = monthFeedingBreakdown,
            totalSupplementMl = monthTotalSupplementMl,
            totalUrineCount = monthTotalUrine,
            totalStoolCount = monthTotalStool,
            latestWeight = latestDisplayWeight,
            latestWeightDelta = latestWeightDelta,
            notes = monthNotes,
            latestHeight = latestDisplayHeight,
            latestHeightDelta = latestHeightDelta,
        )

    val periodShareSummaryText: String
        get() = SummaryShareFormatter.formatPeriodSummary(periodShareSummaryInput)

    val periodCompactChatShareSummaryText: String
        get() = SummaryShareFormatter.formatPeriodSummaryCompactChat(periodShareSummaryInput)
}

private fun formatLatestWeightSubtitle(weight: WeightDisplay): String {
    val dateLabel = GreekFormatters.formatShortDate(weight.measuredOnDate)
    return if (weight.isActual) {
        "Τελευταία ζύγιση ($dateLabel)"
    } else {
        "Από προηγούμενη ζύγιση ($dateLabel)"
    }
}

private fun formatLatestHeightSubtitle(height: HeightDisplay): String {
    val dateLabel = GreekFormatters.formatShortDate(height.measuredOnDate)
    return if (height.isActual) {
        "Τελευταία μέτρηση ύψους ($dateLabel)"
    } else {
        "Ύψος από προηγούμενη μέτρηση ($dateLabel)"
    }
}

private data class MonthMeasurementsPayload(
    val month: YearMonth,
    val records: List<DayRecord>,
    val priorWeight: WeightDisplay?,
    val priorHeight: HeightDisplay?,
)

private data class SelectionSnapshot(
    val isSelectionMode: Boolean,
    val selectedDates: Set<LocalDate>,
    val summary: SelectedDatesSummary?,
)

/**
 * Drives the monthly calendar and multi-day selection state.
 *
 * Uses [SharingStarted.Lazily] so returning from [DayEntryScreen] serves live-updated monthly
 * state immediately without waiting for Room re-subscription, and offloads heavy state assembly
 * to [computationDispatcher] (`Dispatchers.Default` in production). Persists
 * `KEY_DISPLAYED_MONTH`, `KEY_SELECTION_MODE`, and `KEY_SELECTED_DATES` in [savedStateHandle] for
 * rotation/process-death survival, and enforces pre-birth month navigation clamping via
 * [resolveMinNavigableMonth] and [clampNavigableMonth].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModel(
    private val repository: DayOneRepository,
    private val resolveWeightCarryForward: ResolveWeightCarryForwardUseCase,
    private val computeWeightDelta: ComputeWeightDeltaUseCase = ComputeWeightDeltaUseCase(),
    private val computeHeightDelta: ComputeHeightDeltaUseCase = ComputeHeightDeltaUseCase(),
    private val buildSelectedDatesSummary: BuildSelectedDatesSummaryUseCase =
        BuildSelectedDatesSummaryUseCase(computeWeightDelta, computeHeightDelta),
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
    private val computationDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val backupSettingsStore: BackupSettingsStore? = null,
    private val nowEpochMsProvider: () -> Long = { System.currentTimeMillis() },
    private val resolveHeightCarryForward: ResolveHeightCarryForwardUseCase = ResolveHeightCarryForwardUseCase(),
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    private val syncSettingsStore: SyncSettingsStore? = null,
) : ViewModel() {

    private val displayedMonth = MutableStateFlow(
        savedStateHandle.get<String>(KEY_DISPLAYED_MONTH)
            ?.let { raw -> runCatching { YearMonth.parse(raw) }.getOrNull() }
            ?: YearMonth.from(todayProvider()),
    )
    private val isSelectionMode = MutableStateFlow(
        savedStateHandle.get<Boolean>(KEY_SELECTION_MODE) ?: false,
    )
    private val selectedDates = MutableStateFlow<Set<LocalDate>>(
        restoreSelectedDates(
            rawDates = savedStateHandle.get<ArrayList<String>>(KEY_SELECTED_DATES),
            today = todayProvider(),
        ),
    )

    @Volatile
    private var latestMinMonth: YearMonth? = null

    private val profileWithBirthMeasurementsFlow = repository.observeBabyProfileWithBirthMeasurements()

    private val birthMonthFlow = profileWithBirthMeasurementsFlow
        .map { (profile, _) -> resolveMinNavigableMonth(profile?.birthDate) }
        .distinctUntilChanged()

    private val effectiveDisplayedMonthFlow = combine(
        displayedMonth,
        birthMonthFlow,
    ) { requested, minMonth ->
        latestMinMonth = minMonth
        val clamped = clampNavigableMonth(requested, minMonth)
        if (clamped != requested) {
            updateDisplayedMonthState(clamped)
        }
        clamped
    }.distinctUntilChanged()

    private val monthRecordsFlow = effectiveDisplayedMonthFlow.flatMapLatest { month ->
        val startDate = month.atDay(1)
        val endDate = month.atEndOfMonth()
        combine(
            repository.observeRecordsInRange(startDate, endDate).distinctUntilChanged(),
            repository.observeLatestActualWeightBefore(startDate).distinctUntilChanged(),
            repository.observeLatestActualHeightBefore(startDate).distinctUntilChanged(),
        ) { records, priorWeight, priorHeight ->
            MonthMeasurementsPayload(
                month = month,
                records = records,
                priorWeight = priorWeight,
                priorHeight = priorHeight,
            )
        }
    }

    private val initialUiState = buildCalendarUiState(
        month = displayedMonth.value,
        today = todayProvider(),
        records = emptyList(),
        priorWeight = null,
        babyProfile = null,
        resolveWeightCarryForward = resolveWeightCarryForward,
        computeWeightDelta = computeWeightDelta,
        priorHeight = null,
        resolveHeightCarryForward = resolveHeightCarryForward,
        computeHeightDelta = computeHeightDelta,
    )

    private val monthUiStateFlow = flow {
        val monthCache = object : LinkedHashMap<YearMonth, CalendarUiState>(8, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<YearMonth, CalendarUiState>?): Boolean =
                size > 6
        }
        monthCache[initialUiState.displayedMonth] = initialUiState
        combine(
            monthRecordsFlow,
            profileWithBirthMeasurementsFlow,
        ) { payload, (babyProfile, birthMeasurements) ->
            val built = buildCalendarUiState(
                month = payload.month,
                today = todayProvider(),
                records = payload.records,
                priorWeight = payload.priorWeight,
                babyProfile = babyProfile,
                resolveWeightCarryForward = resolveWeightCarryForward,
                birthActualWeight = birthMeasurements.birthWeight,
                computeWeightDelta = computeWeightDelta,
                previousState = monthCache[payload.month],
                priorHeight = payload.priorHeight,
                birthActualHeight = birthMeasurements.birthHeight,
                resolveHeightCarryForward = resolveHeightCarryForward,
                computeHeightDelta = computeHeightDelta,
            )
            monthCache[payload.month] = built
            built
        }.collect { emit(it) }
    }
        .distinctUntilChanged()
        .flowOn(computationDispatcher)

    private val selectedDatesSummaryFlow = selectedDates
        .flatMapLatest { dates ->
            if (dates.isEmpty()) {
                flowOf(null)
            } else {
                val minDate = dates.min()
                val maxDate = dates.max()
                combine(
                    repository.observeRecordsInRange(minDate, maxDate).distinctUntilChanged(),
                    repository.observeLatestActualWeightBefore(minDate).distinctUntilChanged(),
                    repository.observeLatestActualHeightBefore(minDate).distinctUntilChanged(),
                    profileWithBirthMeasurementsFlow,
                ) { spanRecords, priorWeightBeforeSpan, priorHeightBeforeSpan, (babyProfile, birthMeasurements) ->
                    buildSelectedDatesSummary(
                        selectedDates = dates,
                        records = spanRecords,
                        priorActualWeightBeforeRange = priorWeightBeforeSpan,
                        birthActualWeight = birthMeasurements.birthWeight,
                        birthDate = babyProfile?.birthDate,
                        priorActualHeightBeforeRange = priorHeightBeforeSpan,
                        birthActualHeight = birthMeasurements.birthHeight,
                    )
                }
            }
        }
        .flowOn(computationDispatcher)

    private val selectionSnapshotFlow = combine(
        isSelectionMode,
        selectedDates,
        selectedDatesSummaryFlow,
    ) { mode, dates, summary ->
        SelectionSnapshot(
            isSelectionMode = mode,
            selectedDates = dates,
            summary = summary,
        )
    }

    private val backupReminderFlow = backupSettingsStore
        ?.observeSettings()
        ?.map { settings ->
            val now = nowEpochMsProvider()
            BackupReminderPolicy.isReminderDue(settings, now) to
                BackupReminderPolicy.daysSinceLastBackup(settings.lastBackupEpochMs, now)
        }
        ?.distinctUntilChanged()
        ?: flowOf(false to null)

    private val driveSyncWarningFlow = syncSettingsStore
        ?.observeSettings()
        ?.map { settings ->
            settings.syncEnabled && (settings.lastSyncError != null || settings.isPermissionRevoked)
        }
        ?.distinctUntilChanged()
        ?: flowOf(false)

    val uiState: StateFlow<CalendarUiState> = combine(
        monthUiStateFlow,
        selectionSnapshotFlow,
        backupReminderFlow,
        driveSyncWarningFlow,
    ) { monthState, snapshot, (showReminder, daysSince), showSyncWarning ->
        val withSelection = if (
            snapshot.selectedDates.isEmpty() &&
            !snapshot.isSelectionMode &&
            snapshot.summary == null &&
            monthState.selectedDates.isEmpty() &&
            !monthState.isSelectionMode &&
            monthState.selectedDatesSummary == null
        ) {
            monthState
        } else {
            val updatedCells = monthState.cells.map { cell ->
                val shouldBeSelected = cell.date != null && cell.date in snapshot.selectedDates
                if (cell.isSelected == shouldBeSelected) cell else cell.copy(isSelected = shouldBeSelected)
            }
            monthState.copy(
                cells = updatedCells,
                isSelectionMode = snapshot.isSelectionMode,
                selectedDates = snapshot.selectedDates,
                selectedDatesSummary = snapshot.summary,
            )
        }
        if (
            withSelection.showBackupReminder == showReminder &&
            withSelection.daysSinceLastBackup == daysSince &&
            withSelection.showDriveSyncWarning == showSyncWarning
        ) {
            withSelection
        } else {
            withSelection.copy(
                showBackupReminder = showReminder,
                daysSinceLastBackup = daysSince,
                showDriveSyncWarning = showSyncWarning,
            )
        }
    }
        .flowOn(computationDispatcher)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Lazily,
            initialValue = initialUiState,
        )

    fun onSnoozeBackupReminder() {
        val store = backupSettingsStore ?: return
        viewModelScope.launch {
            store.snoozeReminderUntil(nowEpochMsProvider() + DEFAULT_SNOOZE_MILLIS)
        }
    }

    private fun updateDisplayedMonthState(month: YearMonth) {
        displayedMonth.value = month
        savedStateHandle[KEY_DISPLAYED_MONTH] = month.toString()
    }

    private fun updateSelectionModeState(enabled: Boolean) {
        isSelectionMode.value = enabled
        savedStateHandle[KEY_SELECTION_MODE] = enabled
    }

    private fun updateSelectedDatesState(transform: (Set<LocalDate>) -> Set<LocalDate>): Set<LocalDate> {
        val updated = selectedDates.updateAndGet(transform)
        savedStateHandle[KEY_SELECTED_DATES] = ArrayList(updated.map(LocalDate::toString))
        return updated
    }

    fun onPreviousMonth() {
        val minMonth = latestMinMonth
        val current = clampNavigableMonth(displayedMonth.value, minMonth)
        val target = clampNavigableMonth(current.minusMonths(1), minMonth)
        if (target != displayedMonth.value) {
            updateDisplayedMonthState(target)
        }
    }

    fun onNextMonth() {
        val current = clampNavigableMonth(displayedMonth.value, latestMinMonth)
        updateDisplayedMonthState(current.plusMonths(1))
    }

    fun onGoToToday() {
        updateDisplayedMonthState(clampNavigableMonth(YearMonth.from(todayProvider()), latestMinMonth))
    }

    fun onSelectMonth(targetMonth: YearMonth) {
        updateDisplayedMonthState(clampNavigableMonth(targetMonth, latestMinMonth))
    }

    fun onToggleSelectionMode() {
        if (isSelectionMode.value) {
            onClearSelection()
        } else {
            updateSelectionModeState(true)
        }
    }

    fun onStartSelectionWithDate(date: LocalDate) {
        if (date.isAfter(todayProvider())) return
        updateSelectionModeState(true)
        val _ = updateSelectedDatesState { it + date }
    }

    fun onToggleDateSelection(date: LocalDate) {
        if (date.isAfter(todayProvider())) return
        val updated = updateSelectedDatesState { current ->
            if (date in current) current - date else current + date
        }
        updateSelectionModeState(updated.isNotEmpty())
    }

    fun onSetDateSelected(date: LocalDate, selected: Boolean) {
        if (selected && date.isAfter(todayProvider())) return
        if (selected) {
            updateSelectionModeState(true)
            val _ = updateSelectedDatesState { it + date }
        } else {
            val _ = updateSelectedDatesState { it - date }
        }
    }

    fun onClearSelection() {
        val _ = updateSelectedDatesState { emptySet() }
        updateSelectionModeState(false)
    }

    companion object {
        internal const val KEY_DISPLAYED_MONTH = "calendar_displayed_month"
        internal const val KEY_SELECTION_MODE = "calendar_selection_mode"
        internal const val KEY_SELECTED_DATES = "calendar_selected_dates"

        fun factory(
            repository: DayOneRepository,
            resolveWeightCarryForward: ResolveWeightCarryForwardUseCase,
            computeWeightDelta: ComputeWeightDeltaUseCase = ComputeWeightDeltaUseCase(),
            buildSelectedDatesSummary: BuildSelectedDatesSummaryUseCase =
                BuildSelectedDatesSummaryUseCase(computeWeightDelta),
            todayProvider: () -> LocalDate = { LocalDate.now() },
            computationDispatcher: CoroutineDispatcher = Dispatchers.Default,
            backupSettingsStore: BackupSettingsStore? = null,
            resolveHeightCarryForward: ResolveHeightCarryForwardUseCase = ResolveHeightCarryForwardUseCase(),
            computeHeightDelta: ComputeHeightDeltaUseCase = ComputeHeightDeltaUseCase(),
            syncSettingsStore: SyncSettingsStore? = null,
        ): ViewModelProvider.Factory = savedStateViewModelFactory { savedStateHandle ->
            CalendarViewModel(
                repository = repository,
                resolveWeightCarryForward = resolveWeightCarryForward,
                computeWeightDelta = computeWeightDelta,
                computeHeightDelta = computeHeightDelta,
                buildSelectedDatesSummary = buildSelectedDatesSummary,
                todayProvider = todayProvider,
                computationDispatcher = computationDispatcher,
                backupSettingsStore = backupSettingsStore,
                resolveHeightCarryForward = resolveHeightCarryForward,
                savedStateHandle = savedStateHandle,
                syncSettingsStore = syncSettingsStore,
            )
        }
    }
}

/**
 * Resolves the earliest month the user is allowed to browse (`YearMonth.from(birthDate)`), or
 * `null` when [birthDate] is not yet recorded. Shared by [CalendarViewModel] and
 * [com.dayone.app.ui.timeseries.TimeSeriesViewModel] to block pre-birth month navigation.
 */
internal fun resolveMinNavigableMonth(birthDate: LocalDate?): YearMonth? =
    birthDate?.let(YearMonth::from)

/**
 * Clamps [candidate] so navigation, state restoration, or DOB changes never land on a month
 * strictly before [minMonth].
 */
internal fun clampNavigableMonth(candidate: YearMonth, minMonth: YearMonth?): YearMonth =
    if (minMonth != null && candidate.isBefore(minMonth)) minMonth else candidate

private fun restoreSelectedDates(
    rawDates: List<String>?,
    today: LocalDate,
): Set<LocalDate> {
    if (rawDates.isNullOrEmpty()) return emptySet()
    return rawDates.mapNotNull { raw ->
        runCatching { LocalDate.parse(raw) }.getOrNull()
    }.filterNot { it.isAfter(today) }.toSet()
}

/**
 * Pure state-builder mapping raw monthly records, carry-forward weights, and profile metadata
 * into a [CalendarUiState] with precomputed cell display strings.
 */
internal fun buildCalendarUiState(
    month: YearMonth,
    today: LocalDate,
    records: List<DayRecord>,
    priorWeight: WeightDisplay?,
    babyProfile: BabyProfile?,
    resolveWeightCarryForward: ResolveWeightCarryForwardUseCase,
    birthActualWeight: WeightDisplay? = null,
    computeWeightDelta: ComputeWeightDeltaUseCase = ComputeWeightDeltaUseCase(),
    isSelectionMode: Boolean = false,
    selectedDates: Set<LocalDate> = emptySet(),
    selectedDatesSummary: SelectedDatesSummary? = null,
    previousState: CalendarUiState? = null,
    priorHeight: HeightDisplay? = null,
    birthActualHeight: HeightDisplay? = null,
    resolveHeightCarryForward: ResolveHeightCarryForwardUseCase = ResolveHeightCarryForwardUseCase(),
    computeHeightDelta: ComputeHeightDeltaUseCase = ComputeHeightDeltaUseCase(),
): CalendarUiState {
    val monthDates = (1..month.lengthOfMonth()).map { month.atDay(it) }
    val recordsByDate = records.associateBy { it.date }
    val resolvedWeights = resolveWeightCarryForward.resolveSeries(
        dates = monthDates,
        recordsByDate = recordsByDate,
        priorActualWeight = priorWeight,
    )
    val resolvedHeights = resolveHeightCarryForward.resolveSeries(
        dates = monthDates,
        recordsByDate = recordsByDate,
        priorActualHeight = priorHeight,
    )

    val firstDayOffset = month.atDay(1).dayOfWeek.value - DayOfWeek.MONDAY.value // 0..6
    val totalSlotsRaw = firstDayOffset + month.lengthOfMonth()
    val totalGridCells = ((totalSlotsRaw + 6) / 7) * 7
    val birthDate = babyProfile?.birthDate
    val reusableCells = previousState
        ?.takeIf { it.displayedMonth == month && it.cells.size == totalGridCells }
        ?.cells

    val cells = List(totalGridCells) { index ->
        val dayNumber = index - firstDayOffset + 1
        val prevCell = reusableCells?.get(index)
        if (dayNumber !in 1..month.lengthOfMonth()) {
            val isWeekend = (index % 7) >= 5
            if (prevCell != null && prevCell.date == null && prevCell.isWeekend == isWeekend) {
                prevCell
            } else {
                CalendarDayCell(
                    date = null,
                    isWeekend = isWeekend,
                )
            }
        } else {
            val date = month.atDay(dayNumber)
            val record = recordsByDate[date]
            val weightDisplay = resolvedWeights[date]
            val heightDisplay = resolvedHeights[date]
            val breakdown = record?.feedingBreakdown ?: FeedingBreakdown.EMPTY
            val summary = ResolvedDaySummary(
                date = date,
                feedingCount = record?.feedingCount ?: 0,
                mixedFeedingCount = breakdown.mixed,
                feedingBreakdown = breakdown,
                hasBreastMilk = record?.hasBreastMilk == true,
                supplementMl = record?.supplementMl ?: 0,
                urineCount = record?.urineCount ?: 0,
                stoolCount = record?.stoolCount ?: 0,
                weightDisplay = weightDisplay,
                hasAnyLoggedData = record?.hasAnyLoggedData == true,
                heightDisplay = heightDisplay,
            )
            val isToday = date == today
            val isDayOne = birthDate != null && date == birthDate
            val isSelected = date in selectedDates
            val isFuture = date.isAfter(today)
            val isWeekend = date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY
            val expectedAgeDayLabel = BabyAgeFormatter.formatCalendarCellDayAge(birthDate, date)
            if (
                prevCell != null &&
                prevCell.date == date &&
                prevCell.isToday == isToday &&
                prevCell.isDayOne == isDayOne &&
                prevCell.isSelected == isSelected &&
                prevCell.isFuture == isFuture &&
                prevCell.displayContent.ageDayLabel == expectedAgeDayLabel &&
                prevCell.summary == summary
            ) {
                prevCell
            } else if (
                prevCell != null &&
                prevCell.date == date &&
                prevCell.isDayOne == isDayOne &&
                prevCell.isFuture == isFuture &&
                prevCell.displayContent.ageDayLabel == expectedAgeDayLabel &&
                prevCell.summary == summary
            ) {
                prevCell.copy(
                    isToday = isToday,
                    isWeekend = isWeekend,
                    isSelected = isSelected,
                )
            } else {
                CalendarDayCell(
                    date = date,
                    isToday = isToday,
                    isDayOne = isDayOne,
                    isWeekend = isWeekend,
                    isSelected = isSelected,
                    isFuture = isFuture,
                    summary = summary,
                    displayContent = buildCalendarCellDisplayContent(
                        isDayOne = isDayOne,
                        summary = summary,
                        birthDate = birthDate,
                    ),
                )
            }
        }
    }

    val latestActualRecordInMonth = records
        .filter { it.actualWeightDisplay != null }
        .maxByOrNull { it.date }
    val latestWeightInMonth = latestActualRecordInMonth?.actualWeightDisplay
        ?: priorWeight?.copy(isActual = false)

    val effectiveBirthWeight = birthActualWeight ?: birthDate?.let { bDate ->
        recordsByDate[bDate]?.actualWeightDisplay
    }
    val latestWeightDelta = computeWeightDelta.computeForLatestActualInPeriod(
        records = records,
        priorActualBeforePeriod = priorWeight,
        birthActualWeight = effectiveBirthWeight,
    )

    val monthYearLabel = if (previousState?.displayedMonth == month) {
        previousState.monthYearLabel
    } else {
        GreekFormatters.formatMonthYear(month)
    }
    val latestWeightSubtitle = if (previousState?.latestDisplayWeight == latestWeightInMonth) {
        previousState?.latestWeightSubtitle
    } else {
        latestWeightInMonth?.let(::formatLatestWeightSubtitle)
    }
    val latestWeightStyledText = if (previousState?.latestDisplayWeight == latestWeightInMonth) {
        previousState?.latestWeightStyledText
    } else {
        latestWeightInMonth?.let {
            styleWeightGramsAndKg(GreekFormatters.formatWeightGramsAndKg(it.grams))
        }
    }
    val latestWeightDeltaLabel = if (previousState?.latestWeightDelta == latestWeightDelta) {
        previousState?.latestWeightDeltaLabel
    } else {
        latestWeightDelta?.let(WeightDeltaFormatter::formatCompact)
    }
    val latestWeightDeltaStyledText = if (previousState?.latestWeightDelta == latestWeightDelta) {
        previousState?.latestWeightDeltaStyledText
    } else {
        latestWeightDeltaLabel?.let(::styleWeightDelta)
    }

    val latestActualHeightRecordInMonth = records
        .filter { it.actualHeightDisplay != null }
        .maxByOrNull { it.date }
    val latestHeightInMonth = latestActualHeightRecordInMonth?.actualHeightDisplay
        ?: priorHeight?.copy(isActual = false)
    val effectiveBirthHeight = birthActualHeight ?: birthDate?.let { bDate ->
        recordsByDate[bDate]?.actualHeightDisplay
    }
    val latestHeightDelta = computeHeightDelta.computeForLatestActualInPeriod(
        records = records,
        priorActualBeforePeriod = priorHeight,
        birthActualHeight = effectiveBirthHeight,
    )
    val latestHeightSubtitle = if (previousState?.latestDisplayHeight == latestHeightInMonth) {
        previousState?.latestHeightSubtitle
    } else {
        latestHeightInMonth?.let(::formatLatestHeightSubtitle)
    }
    val latestHeightStyledText = if (previousState?.latestDisplayHeight == latestHeightInMonth) {
        previousState?.latestHeightStyledText
    } else {
        latestHeightInMonth?.let {
            styleLeadingMetric(GreekFormatters.formatHeight(it.heightMm))
        }
    }
    val latestHeightDeltaLabel = if (previousState?.latestHeightDelta == latestHeightDelta) {
        previousState?.latestHeightDeltaLabel
    } else {
        latestHeightDelta?.let(HeightFormatter::formatDeltaCompact)
    }
    val latestHeightDeltaStyledText = if (previousState?.latestHeightDelta == latestHeightDelta) {
        previousState?.latestHeightDeltaStyledText
    } else {
        latestHeightDeltaLabel?.let(::styleWeightDelta)
    }

    val monthBreakdown = FeedingBreakdown.fromRecords(records)

    return CalendarUiState(
        displayedMonth = month,
        today = today,
        babyProfile = babyProfile,
        calendarSubtitle = BabyTitleFormatter.formatCalendarTitle(babyProfile),
        monthYearLabel = monthYearLabel,
        cells = cells,
        monthTotalFeedings = records.sumOf { it.feedingSlots.size },
        monthTotalMixedFeedings = monthBreakdown.mixed,
        monthFeedingBreakdown = monthBreakdown,
        monthTotalSupplementMl = records.sumOf { it.supplementMl },
        monthTotalUrine = records.sumOf { it.urineCount },
        monthTotalStool = records.sumOf { it.stoolCount },
        loggedDaysCount = records.count { it.hasAnyLoggedData },
        latestDisplayWeight = latestWeightInMonth,
        latestWeightSubtitle = latestWeightSubtitle,
        latestWeightStyledText = latestWeightStyledText,
        latestWeightDelta = latestWeightDelta,
        latestWeightDeltaLabel = latestWeightDeltaLabel,
        latestWeightDeltaStyledText = latestWeightDeltaStyledText,
        latestDisplayHeight = latestHeightInMonth,
        latestHeightSubtitle = latestHeightSubtitle,
        latestHeightStyledText = latestHeightStyledText,
        latestHeightDelta = latestHeightDelta,
        latestHeightDeltaLabel = latestHeightDeltaLabel,
        latestHeightDeltaStyledText = latestHeightDeltaStyledText,
        monthNotes = collectSummaryNotesFromRecords(records),
        isSelectionMode = isSelectionMode,
        selectedDates = selectedDates,
        selectedDatesSummary = selectedDatesSummary,
    )
}
