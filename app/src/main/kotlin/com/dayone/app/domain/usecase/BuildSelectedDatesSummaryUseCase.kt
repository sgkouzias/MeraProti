package com.dayone.app.domain.usecase

import com.dayone.app.domain.formatter.BabyAgeFormatter
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingBreakdown
import com.dayone.app.domain.model.HeightDisplay
import com.dayone.app.domain.model.SelectedDatesSummary
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.domain.model.collectSummaryNotesFromRecords
import java.time.LocalDate

/**
 * Aggregates metrics exclusively across the user-selected set of dates (contiguous or non-contiguous),
 * while resolving carry-forward or actual weight and height context cleanly.
 */
class BuildSelectedDatesSummaryUseCase(
    private val computeWeightDelta: ComputeWeightDeltaUseCase = ComputeWeightDeltaUseCase(),
    private val computeHeightDelta: ComputeHeightDeltaUseCase = ComputeHeightDeltaUseCase(),
) {

    operator fun invoke(
        selectedDates: Set<LocalDate>,
        records: List<DayRecord>,
        priorActualWeightBeforeRange: WeightDisplay?,
        birthActualWeight: WeightDisplay? = null,
        birthDate: LocalDate? = null,
        priorActualHeightBeforeRange: HeightDisplay? = null,
        birthActualHeight: HeightDisplay? = null,
    ): SelectedDatesSummary? {
        if (selectedDates.isEmpty()) return null

        val sortedDates = selectedDates.sorted()
        val maxSelectedDate = sortedDates.last()
        val recordsByDate = records.associateBy { it.date }
        val selectedRecords = sortedDates.mapNotNull { recordsByDate[it] }

        val loggedDaysCount = selectedRecords.count { it.hasAnyLoggedData }
        val feedingBreakdown = FeedingBreakdown.fromRecords(selectedRecords)
        val totalFeedings = selectedRecords.sumOf { it.feedingCount }
        val totalMixedFeedings = feedingBreakdown.mixed
        val totalSupplementMl = selectedRecords.sumOf { it.supplementMl }
        val totalUrineCount = selectedRecords.sumOf { it.urineCount }
        val totalStoolCount = selectedRecords.sumOf { it.stoolCount }
        val notes = collectSummaryNotesFromRecords(selectedRecords)

        val actualsInSelection = selectedRecords
            .filter { it.actualWeightDisplay != null }
            .sortedBy { it.date }

        val allActualsUpToMax = records
            .filter { !it.date.isAfter(maxSelectedDate) && it.actualWeightDisplay != null }
            .sortedBy { it.date }

        val (latestWeight, latestWeightDelta) = if (actualsInSelection.isNotEmpty()) {
            val latestActual = actualsInSelection.last()
            val actualDisplay = latestActual.actualWeightDisplay!!
            val priorBeforeLatest = allActualsUpToMax
                .lastOrNull { it.date.isBefore(latestActual.date) }
                ?.actualWeightDisplay
                ?: priorActualWeightBeforeRange?.takeIf {
                    it.isActual && it.measuredOnDate.isBefore(latestActual.date)
                }

            val delta = computeWeightDelta.computeForLatestActualInPeriod(
                records = selectedRecords,
                priorActualBeforePeriod = priorBeforeLatest,
                birthActualWeight = birthActualWeight,
            )
            actualDisplay to delta
        } else {
            val carriedSource = allActualsUpToMax
                .lastOrNull()
                ?.actualWeightDisplay
                ?: priorActualWeightBeforeRange?.takeIf {
                    it.isActual && it.measuredOnDate.isBefore(maxSelectedDate)
                }
            carriedSource?.copy(isActual = false) to null
        }

        val actualHeightsInSelection = selectedRecords
            .filter { it.actualHeightDisplay != null }
            .sortedBy { it.date }

        val allActualHeightsUpToMax = records
            .filter { !it.date.isAfter(maxSelectedDate) && it.actualHeightDisplay != null }
            .sortedBy { it.date }

        val (latestHeight, latestHeightDelta) = if (actualHeightsInSelection.isNotEmpty()) {
            val latestActual = actualHeightsInSelection.last()
            val actualDisplay = latestActual.actualHeightDisplay!!
            val priorBeforeLatest = allActualHeightsUpToMax
                .lastOrNull { it.date.isBefore(latestActual.date) }
                ?.actualHeightDisplay
                ?: priorActualHeightBeforeRange?.takeIf {
                    it.isActual && it.measuredOnDate.isBefore(latestActual.date)
                }

            val delta = computeHeightDelta.computeForLatestActualInPeriod(
                records = selectedRecords,
                priorActualBeforePeriod = priorBeforeLatest,
                birthActualHeight = birthActualHeight,
            )
            actualDisplay to delta
        } else {
            val carriedSource = allActualHeightsUpToMax
                .lastOrNull()
                ?.actualHeightDisplay
                ?: priorActualHeightBeforeRange?.takeIf {
                    it.isActual && it.measuredOnDate.isBefore(maxSelectedDate)
                }
            carriedSource?.copy(isActual = false) to null
        }

        return SelectedDatesSummary(
            selectedDates = sortedDates,
            loggedDaysCount = loggedDaysCount,
            totalFeedings = totalFeedings,
            totalMixedFeedings = totalMixedFeedings,
            feedingBreakdown = feedingBreakdown,
            totalSupplementMl = totalSupplementMl,
            totalUrineCount = totalUrineCount,
            totalStoolCount = totalStoolCount,
            latestWeight = latestWeight,
            latestWeightDelta = latestWeightDelta,
            notes = notes,
            ageRangeLabel = BabyAgeFormatter.formatPeriodAgeRange(birthDate, sortedDates),
            latestHeight = latestHeight,
            latestHeightDelta = latestHeightDelta,
        )
    }
}
