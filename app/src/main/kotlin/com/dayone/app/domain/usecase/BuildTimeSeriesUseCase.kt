package com.dayone.app.domain.usecase

import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.TimeSeriesMetric
import com.dayone.app.domain.model.TimeSeriesPoint
import com.dayone.app.domain.model.WeightDisplay
import java.time.LocalDate

/**
 * Builds [TimeSeriesPoint] series for [TimeSeriesMetric] over a date window.
 *
 * For [TimeSeriesMetric.WEIGHT], only actual recorded weight measurements (`isActualWeightMeasurement == true`
 * and positive finite `weightGrams`) inside `[startDate, endDate]` are emitted—without carry-forward,
 * synthetic points, or intermediate empty-day gaps. All other metrics emit one point per calendar day.
 */
class BuildTimeSeriesUseCase(
    @Suppress("unused")
    private val resolveWeightCarryForward: ResolveWeightCarryForwardUseCase = ResolveWeightCarryForwardUseCase(),
) {

    /**
     * Generates a [TimeSeriesPoint] series for `[startDate, endDate]`.
     *
     * Returns an empty list if [endDate] precedes [startDate] or if charting weight with no actual
     * measurements in range.
     */
    operator fun invoke(
        metric: TimeSeriesMetric,
        startDate: LocalDate,
        endDate: LocalDate,
        records: List<DayRecord>,
        priorActualWeight: WeightDisplay?,
    ): List<TimeSeriesPoint> {
        if (endDate.isBefore(startDate)) return emptyList()

        val recordsByDate = records.associateBy { it.date }
        if (metric == TimeSeriesMetric.WEIGHT) {
            return recordsByDate.values
                .asSequence()
                .filter { record ->
                    !record.date.isBefore(startDate) &&
                        !record.date.isAfter(endDate) &&
                        record.isActualWeightMeasurement &&
                        record.weightGrams?.let { it.isFinite() && it > 0f } == true
                }
                .sortedBy { it.date }
                .map { record ->
                    TimeSeriesPoint(
                        date = record.date,
                        value = record.weightGrams,
                        isCarriedForward = false,
                        sourceDate = record.date,
                        hasRecord = true,
                    )
                }
                .toList()
        }

        if (metric == TimeSeriesMetric.HEIGHT) {
            return recordsByDate.values
                .asSequence()
                .filter { record ->
                    !record.date.isBefore(startDate) &&
                        !record.date.isAfter(endDate) &&
                        record.isActualHeightMeasurement &&
                        record.heightMm?.let { it > 0 } == true
                }
                .sortedBy { it.date }
                .map { record ->
                    TimeSeriesPoint(
                        date = record.date,
                        value = record.heightMm!!.toFloat(),
                        isCarriedForward = false,
                        sourceDate = record.date,
                        hasRecord = true,
                    )
                }
                .toList()
        }

        val dates = buildDateRange(startDate, endDate)

        return dates.map { date ->
            val record = recordsByDate[date]
            val hasRecord = record?.hasAnyLoggedData == true
            when (metric) {
                TimeSeriesMetric.FEEDINGS -> TimeSeriesPoint(
                    date = date,
                    value = (record?.feedingSlots?.size ?: 0).toFloat(),
                    hasRecord = hasRecord,
                )

                TimeSeriesMetric.WEIGHT -> error("Handled above")

                TimeSeriesMetric.HEIGHT -> error("Handled above")

                TimeSeriesMetric.SUPPLEMENT_ML -> TimeSeriesPoint(
                    date = date,
                    value = (record?.supplementMl ?: 0).toFloat(),
                    hasRecord = hasRecord,
                )

                TimeSeriesMetric.SUPPLEMENT_PER_FEEDING -> TimeSeriesPoint(
                    date = date,
                    value = record?.supplementPerFeedingMl,
                    hasRecord = hasRecord,
                )

                TimeSeriesMetric.STOOL_COUNT -> TimeSeriesPoint(
                    date = date,
                    value = (record?.stoolCount ?: 0).toFloat(),
                    hasRecord = hasRecord,
                )

                TimeSeriesMetric.URINE_COUNT -> TimeSeriesPoint(
                    date = date,
                    value = (record?.urineCount ?: 0).toFloat(),
                    hasRecord = hasRecord,
                )
            }
        }
    }

    private fun buildDateRange(startDate: LocalDate, endDate: LocalDate): List<LocalDate> {
        val dates = mutableListOf<LocalDate>()
        var cursor = startDate
        while (!cursor.isAfter(endDate)) {
            dates.add(cursor)
            cursor = cursor.plusDays(1)
        }
        return dates
    }
}
