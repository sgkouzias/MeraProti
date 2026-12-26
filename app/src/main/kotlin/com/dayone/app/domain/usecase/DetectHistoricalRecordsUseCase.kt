package com.dayone.app.domain.usecase

import com.dayone.app.domain.formatter.HeightFormatter
import com.dayone.app.domain.formatter.SupplementKpiFormatter
import com.dayone.app.domain.formatter.formatWeightGramsCompact
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.TimeSeriesMetric
import kotlin.math.abs
import kotlin.math.roundToInt

enum class RecordExtremumType {
    NEW_MAX,
    NEW_MIN,
}

data class HistoricalRecordAlert(
    val metric: TimeSeriesMetric,
    val type: RecordExtremumType,
    val newValue: Float,
    val previousRecordValue: Float,
)

/**
 * Detects new historical maximums or minimums when a day's record is saved.
 */
class DetectHistoricalRecordsUseCase {

    /**
     * Compares [candidateRecord] against all other recorded dates in [allHistoricalRecords].
     *
     * Requires at least [MIN_HISTORICAL_SAMPLES] other days per metric and skips alerts when
     * the saved metric matches [previousRecordForDate] within [EPSILON].
     */
    fun detect(
        candidateRecord: DayRecord,
        allHistoricalRecords: List<DayRecord>,
        previousRecordForDate: DayRecord? = null,
    ): List<HistoricalRecordAlert> {
        val otherDays = allHistoricalRecords.filter { it.date != candidateRecord.date }
        val alerts = mutableListOf<HistoricalRecordAlert>()

        for (metric in TimeSeriesMetric.entries) {
            val candidateValue = extractValidValue(candidateRecord, metric) ?: continue

            if (previousRecordForDate != null) {
                val previousSameDayValue = extractValidValue(previousRecordForDate, metric)
                if (previousSameDayValue != null && abs(candidateValue - previousSameDayValue) < EPSILON) {
                    continue
                }
            }

            val historicalValues = otherDays.mapNotNull { extractValidValue(it, metric) }
            if (historicalValues.size < MIN_HISTORICAL_SAMPLES) continue

            val historicalMax = historicalValues.max()
            val historicalMin = historicalValues.min()

            if (candidateValue > historicalMax + EPSILON) {
                alerts.add(
                    HistoricalRecordAlert(
                        metric = metric,
                        type = RecordExtremumType.NEW_MAX,
                        newValue = candidateValue,
                        previousRecordValue = historicalMax,
                    ),
                )
            } else if (candidateValue < historicalMin - EPSILON) {
                alerts.add(
                    HistoricalRecordAlert(
                        metric = metric,
                        type = RecordExtremumType.NEW_MIN,
                        newValue = candidateValue,
                        previousRecordValue = historicalMin,
                    ),
                )
            }
        }

        return alerts
    }

    /** Formats a single [HistoricalRecordAlert] into a Greek snackbar line. */
    fun formatAlertLine(alert: HistoricalRecordAlert): String {
        val prefix = when (alert.type) {
            RecordExtremumType.NEW_MAX -> "Νέο ιστορικό μέγιστο"
            RecordExtremumType.NEW_MIN -> "Νέο ιστορικό ελάχιστο"
        }
        val metricValue = when (alert.metric) {
            TimeSeriesMetric.WEIGHT -> "Βάρος ${formatWeightGramsCompact(alert.newValue)}"
            TimeSeriesMetric.HEIGHT -> "Ύψος ${HeightFormatter.formatHeight(alert.newValue.roundToInt())}"
            TimeSeriesMetric.SUPPLEMENT_ML -> "Συμπλήρωμα ${alert.newValue.roundToInt()} ml"
            TimeSeriesMetric.SUPPLEMENT_PER_FEEDING ->
                "Συμπλήρωμα ανά θηλασμό ${SupplementKpiFormatter.formatWithUnit(alert.newValue)}"
            TimeSeriesMetric.FEEDINGS -> "Θηλασμοί ${alert.newValue.roundToInt()}"
            TimeSeriesMetric.STOOL_COUNT -> "Κενώσεις ${alert.newValue.roundToInt()}"
            TimeSeriesMetric.URINE_COUNT -> "Ουρήσεις ${alert.newValue.roundToInt()}"
        }
        return "$prefix: $metricValue"
    }

    fun formatConsolidatedMessage(alerts: List<HistoricalRecordAlert>): String =
        alerts.joinToString("\n") { formatAlertLine(it) }

    private fun extractValidValue(record: DayRecord, metric: TimeSeriesMetric): Float? {
        return when (metric) {
            TimeSeriesMetric.FEEDINGS -> record.feedingSlots.size.takeIf { it > 0 }?.toFloat()
            TimeSeriesMetric.WEIGHT -> record.weightGrams?.takeIf {
                record.isActualWeightMeasurement && it.isFinite() && it > 0f
            }
            TimeSeriesMetric.HEIGHT -> record.heightMm?.takeIf {
                record.isActualHeightMeasurement && it > 0
            }?.toFloat()
            TimeSeriesMetric.SUPPLEMENT_ML -> record.supplementMl.takeIf { it > 0 }?.toFloat()
            TimeSeriesMetric.SUPPLEMENT_PER_FEEDING -> record.supplementPerFeedingMl
            TimeSeriesMetric.STOOL_COUNT -> record.stoolCount.takeIf { it > 0 }?.toFloat()
            TimeSeriesMetric.URINE_COUNT -> record.urineCount.takeIf { it > 0 }?.toFloat()
        }
    }

    companion object {
        const val MIN_HISTORICAL_SAMPLES = 2
        private const val EPSILON = 0.001f
    }
}
