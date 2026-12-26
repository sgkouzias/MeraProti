package com.dayone.app.ui.timeseries

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dayone.app.domain.model.TimeSeriesMetric
import com.dayone.app.domain.model.TimeSeriesPoint
import com.dayone.app.domain.model.TimeSeriesRange
import com.dayone.app.domain.repository.DayOneRepository
import com.dayone.app.domain.usecase.BuildTimeSeriesUseCase
import com.dayone.app.ui.util.singleViewModelFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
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
}

/**
 * Coordinates metric/range selection and builds [TimeSeriesUiState] charts from repository flows.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TimeSeriesViewModel(
    initialReferenceMonth: YearMonth,
    private val repository: DayOneRepository,
    private val buildTimeSeries: BuildTimeSeriesUseCase,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModel() {

    private val selectedMetric = MutableStateFlow(TimeSeriesMetric.FEEDINGS)
    private val selectedRange = MutableStateFlow(TimeSeriesRange.DAYS_14)
    private val referenceMonth = MutableStateFlow(initialReferenceMonth)
    private val selectedPointIndex = MutableStateFlow<Int?>(null)

    private val queryParams = combine(
        selectedMetric,
        selectedRange,
        referenceMonth,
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
                referenceMonth = initialReferenceMonth,
                today = LocalDate.now(clock),
            ),
        )

    fun onSelectMetric(metric: TimeSeriesMetric) {
        selectedPointIndex.value = null
        selectedMetric.value = metric
    }

    fun onSelectRange(range: TimeSeriesRange) {
        selectedPointIndex.value = null
        selectedRange.value = range
    }

    fun onShiftReferenceMonth(deltaMonths: Long) {
        selectedPointIndex.value = null
        referenceMonth.update { it.plusMonths(deltaMonths) }
    }

    fun onSelectPointIndex(index: Int) {
        selectedPointIndex.value = index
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
        fun factory(
            initialReferenceMonth: YearMonth,
            repository: DayOneRepository,
            buildTimeSeries: BuildTimeSeriesUseCase,
            clock: Clock = Clock.systemDefaultZone(),
        ): ViewModelProvider.Factory = singleViewModelFactory {
            TimeSeriesViewModel(
                initialReferenceMonth = initialReferenceMonth,
                repository = repository,
                buildTimeSeries = buildTimeSeries,
                clock = clock,
            )
        }
    }
}
