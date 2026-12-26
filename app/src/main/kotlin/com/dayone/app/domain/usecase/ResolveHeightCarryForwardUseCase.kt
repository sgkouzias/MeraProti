package com.dayone.app.domain.usecase

import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.HeightDisplay
import java.time.LocalDate

/**
 * Resolves effective display height across dates by carrying forward the latest
 * actual measurement (`isActualHeightMeasurement == true`) without mutating raw day records.
 */
class ResolveHeightCarryForwardUseCase {

    fun resolveSeries(
        dates: List<LocalDate>,
        recordsByDate: Map<LocalDate, DayRecord>,
        priorActualHeight: HeightDisplay?,
    ): Map<LocalDate, HeightDisplay?> {
        var latestKnown: HeightDisplay? = priorActualHeight?.copy(isActual = true)
        val result = LinkedHashMap<LocalDate, HeightDisplay?>(dates.size)

        for (date in dates) {
            val actualDisplay = recordsByDate[date]?.actualHeightDisplay
            if (actualDisplay != null) {
                latestKnown = actualDisplay
                result[date] = actualDisplay
            } else {
                result[date] = latestKnown?.copy(isActual = false)
            }
        }
        return result
    }

    fun resolveForDay(
        record: DayRecord?,
        priorActualHeight: HeightDisplay?,
    ): HeightDisplay? =
        record?.actualHeightDisplay ?: priorActualHeight?.copy(isActual = false)
}
