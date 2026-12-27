package com.dayone.app.ui.timeseries

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dayone.app.domain.model.TimeSeriesMetric
import com.dayone.app.domain.model.TimeSeriesPoint
import com.dayone.app.domain.model.TimeSeriesRange
import com.dayone.app.domain.repository.DayOneRepository
import com.dayone.app.domain.usecase.BuildTimeSeriesUseCase
import com.dayone.app.ui.calendar.clampNavigableMonth
import com.dayone.app.ui.calendar.resolveMinNavigableMonth
import com.dayone.app.ui.util.savedStateViewModelFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth

data class MetricSummaryStats(
    val minValue: Float? = null,
    val maxValue: Float? = null,
    val averageValue: Float? = null,
    val actualMeasurementsCount: Int = 0,
)

/** Immutable UI state for [TimeSeriesScreen] holding charted points and summary statistics. */
data class TimeSeriesUiState(
    val selectedMetric: TimeSeriesMetric = TimeSeriesMetric.FEEDINGS,
    val selectedRange: TimeSeriesRange = TimeSeriesRange.DAYS_14,
    val referenceMonth: YearMonth = YearMonth.now(),
    val startDate: LocalDate = LocalDate.now().minusDays(13),
    val endDate: LocalDate = LocalDate.now(),
    val babyBirthDate: LocalDate? = null,
    val today: LocalDate = LocalDate.now(),
    val points: List<TimeSeriesPoint> = emptyList(),
    val selectedPointIndex: Int? = null,
    val summaryStats: MetricSummaryStats = MetricSummaryStats(),
) {
    val selectedPoint: TimeSeriesPoint?
        get() = selectedPointIndex?.let { points.getOrNull(it) }

    val canShiftPreviousMonth: Boolean
        get() = resolveMinNavigableMonth(babyBirthDate)?.let { referenceMonth.isAfter(it) } ?: true
}

/**
 * Coordinates metric/range selection and builds [TimeSeriesUiState] charts from repository flows.
 *
 * Persists `selectedMetric`, `selectedRange`, `referenceMonth`, and `selectedPointIndex` in
 * [SavedStateHandle] so orientation changes preserve the active chart view, and enforces the
 * pre-birth month navigation guard via [clampNavigableMonth] across state restoration, user
 * shifts, and DOB updates.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TimeSeriesViewModel(
    initialReferenceMonth: YearMonth,
    private val repository: DayOneRepository,
    private val buildTimeSeries: BuildTimeSeriesUseCase,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {

    private val selectedMetric = MutableStateFlow(
        savedStateHandle.get<String>(KEY_SELECTED_METRIC)
            ?.let { raw -> runCatching { TimeSeriesMetric.valueOf(raw) }.getOrNull() }
            ?: TimeSeriesMetric.FEEDINGS,
    )
    private val selectedRange = MutableStateFlow(
        savedStateHandle.get<String>(KEY_SELECTED_RANGE)
            ?.let { raw -> runCatching { TimeSeriesRange.valueOf(raw) }.getOrNull() }
            ?: TimeSeriesRange.DAYS_14,
    )
    private val referenceMonth = MutableStateFlow(
        savedStateHandle.get<String>(KEY_REFERENCE_MONTH)
            ?.let { raw -> runCatching { YearMonth.parse(raw) }.getOrNull() }
            ?: initialReferenceMonth,
    )
    private val selectedPointIndex = MutableStateFlow(
        savedStateHandle.get<Int>(KEY_SELECTED_POINT_INDEX)?.takeIf { it >= 0 },
    )

    @Volatile
    private var latestMinMonth: YearMonth? = null

    private val birthMonthFlow = repository.observeBabyProfile()
        .map { profile -> resolveMinNavigableMonth(profile?.birthDate) }
        .distinctUntilChanged()

    private val effectiveReferenceMonth = combine(
        referenceMonth,
        birthMonthFlow,
    ) { requested, minMonth ->
        latestMinMonth = minMonth
        val clamped = clampNavigableMonth(requested, minMonth)
        if (clamped != requested) {
            updateReferenceMonth(clamped)
        }
        clamped
    }.distinctUntilChanged()

    private val queryParams = combine(
        selectedMetric,
        selectedRange,
        effectiveReferenceMonth,
    ) { metric, range, month ->
        Triple(metric, range, month)
    }

    val uiState: StateFlow<TimeSeriesUiState> = queryParams
        .flatMapLatest { (metric, range, month) ->
            val today = LocalDate.now(clock)
            val (startDate, endDate) = resolveDateWindow(range, month, today)
            combine(
                repository.observeRecordsInRange(startDate, endDate),
                repository.observeBabyProfile(),
                selectedPointIndex,
            ) { records, profile, explicitIndex ->
                val points = buildTimeSeries(
                    metric = metric,
                    startDate = startDate,
                    endDate = endDate,
                    records = records,
                    priorActualWeight = null,
                )
                val resolvedIndex = when {
                    points.isEmpty() -> null
                    explicitIndex != null && explicitIndex in points.indices -> explicitIndex
                    metric == TimeSeriesMetric.SUPPLEMENT_PER_FEEDING ->
                        points.indexOfLast { it.value != null && it.value > 0f }
                            .takeIf { it >= 0 }
                            ?: points.indexOfLast { it.hasRecord }.takeIf { it >= 0 }
                            ?: points.lastIndex
                    else -> points.indexOfLast { it.hasRecord || it.value != null && it.value > 0f }
                        .takeIf { it >= 0 } ?: points.lastIndex
                }

                TimeSeriesUiState(
                    selectedMetric = metric,
                    selectedRange = range,
                    referenceMonth = month,
                    startDate = startDate,
                    endDate = endDate,
                    babyBirthDate = profile?.birthDate,
                    today = today,
                    points = points,
                    selectedPointIndex = resolvedIndex,
                    summaryStats = computeStats(metric, points),
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = TimeSeriesUiState(
                selectedMetric = selectedMetric.value,
                selectedRange = selectedRange.value,
                referenceMonth = referenceMonth.value,
                today = LocalDate.now(clock),
            ),
        )

    private fun updateReferenceMonth(month: YearMonth) {
        referenceMonth.value = month
        savedStateHandle[KEY_REFERENCE_MONTH] = month.toString()
    }

    private fun updateSelectedPointIndex(index: Int?) {
        selectedPointIndex.value = index
        savedStateHandle[KEY_SELECTED_POINT_INDEX] = index ?: -1
    }

    fun onSelectMetric(metric: TimeSeriesMetric) {
        updateSelectedPointIndex(null)
        selectedMetric.value = metric
        savedStateHandle[KEY_SELECTED_METRIC] = metric.name
    }

    fun onSelectRange(range: TimeSeriesRange) {
        updateSelectedPointIndex(null)
        selectedRange.value = range
        savedStateHandle[KEY_SELECTED_RANGE] = range.name
    }

    fun onShiftReferenceMonth(deltaMonths: Long) {
        val minMonth = latestMinMonth
        val current = clampNavigableMonth(referenceMonth.value, minMonth)
        val target = clampNavigableMonth(current.plusMonths(deltaMonths), minMonth)
        if (target != referenceMonth.value) {
            updateSelectedPointIndex(null)
            updateReferenceMonth(target)
        }
    }

    fun onSelectPointIndex(index: Int) {
        updateSelectedPointIndex(index)
    }

    private fun resolveDateWindow(
        range: TimeSeriesRange,
        month: YearMonth,
        today: LocalDate,
    ): Pair<LocalDate, LocalDate> {
        return when (range) {
            TimeSeriesRange.SELECTED_MONTH -> month.atDay(1) to month.atEndOfMonth()
            else -> {
                val days = range.daysCount ?: 14
                val anchorEnd = if (month == YearMonth.from(today)) today else month.atEndOfMonth()
                anchorEnd.minusDays((days - 1).toLong()) to anchorEnd
            }
        }
    }

    private fun computeStats(
        metric: TimeSeriesMetric,
        points: List<TimeSeriesPoint>,
    ): MetricSummaryStats {
        if (points.isEmpty()) return MetricSummaryStats()

        return when (metric) {
            TimeSeriesMetric.WEIGHT,
            TimeSeriesMetric.HEIGHT -> {
                val actualValues = points.mapNotNull { it.value }
                if (actualValues.isEmpty()) {
                    MetricSummaryStats(actualMeasurementsCount = 0)
                } else {
                    MetricSummaryStats(
                        minValue = actualValues.minOrNull(),
                        maxValue = actualValues.maxOrNull(),
                        averageValue = actualValues.average().toFloat(),
                        actualMeasurementsCount = actualValues.size,
                    )
                }
            }
            TimeSeriesMetric.SUPPLEMENT_PER_FEEDING -> {
                val nonNullValues = points.mapNotNull { it.value }
                if (nonNullValues.isEmpty()) {
                    MetricSummaryStats(actualMeasurementsCount = 0)
                } else {
                    MetricSummaryStats(
                        minValue = nonNullValues.minOrNull(),
                        maxValue = nonNullValues.maxOrNull(),
                        averageValue = nonNullValues.average().toFloat(),
                        actualMeasurementsCount = nonNullValues.size,
                    )
                }
            }
            else -> {
                val values = points.map { it.value ?: 0f }
                val activeValues = points.filter { it.hasRecord || (it.value ?: 0f) > 0f }.map { it.value ?: 0f }
                val avgSource = if (activeValues.isNotEmpty()) activeValues else values
                MetricSummaryStats(
                    minValue = values.minOrNull(),
                    maxValue = values.maxOrNull(),
                    averageValue = avgSource.average().toFloat(),
                    actualMeasurementsCount = activeValues.size,
                )
            }
        }
    }

    companion object {
        internal const val KEY_SELECTED_METRIC = "time_series_selected_metric"
        internal const val KEY_SELECTED_RANGE = "time_series_selected_range"
        internal const val KEY_REFERENCE_MONTH = "time_series_reference_month"
        internal const val KEY_SELECTED_POINT_INDEX = "time_series_selected_point_index"

        fun factory(
            initialReferenceMonth: YearMonth,
            repository: DayOneRepository,
            buildTimeSeries: BuildTimeSeriesUseCase,
            clock: Clock = Clock.systemDefaultZone(),
        ): ViewModelProvider.Factory = savedStateViewModelFactory { savedStateHandle ->
            TimeSeriesViewModel(
                initialReferenceMonth = initialReferenceMonth,
                repository = repository,
                buildTimeSeries = buildTimeSeries,
                clock = clock,
                savedStateHandle = savedStateHandle,
            )
        }
    }
}
