package com.dayone.app

import com.dayone.app.domain.model.TimeSeriesMetric
import com.dayone.app.ui.timeseries.buildChartHeaderText
import com.dayone.app.ui.timeseries.computeYBounds
import com.dayone.app.ui.timeseries.formatYAxisTick
import com.dayone.app.ui.timeseries.indexToX
import com.dayone.app.ui.timeseries.mapXToIndex
import com.dayone.app.ui.timeseries.valueToChartY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

class TimeSeriesChartAccuracyAndFormattingTest {

    @Test
    fun `buildChartHeaderText separates period and age lines cleanly`() {
        val sevenDays = buildChartHeaderText(
            startDate = LocalDate.of(2026, 12, 21),
            endDate = LocalDate.of(2026, 12, 27),
            babyBirthDate = LocalDate.of(2026, 12, 3),
        )
        assertEquals("21/12–27/12/2026", sevenDays.periodLabel)
        assertEquals("2 εβδ. 4 ημ. – 3 εβδ. 3 ημ.", sevenDays.ageRangeLabel)

        val sameYear = buildChartHeaderText(
            startDate = LocalDate.of(2026, 12, 1),
            endDate = LocalDate.of(2026, 12, 31),
            babyBirthDate = LocalDate.of(2026, 10, 15),
        )
        assertEquals("01/12–31/12/2026", sameYear.periodLabel)
        assertTrue(!sameYear.ageRangeLabel.isNullOrBlank())

        val crossYear = buildChartHeaderText(
            startDate = LocalDate.of(2026, 12, 20),
            endDate = LocalDate.of(2027, 1, 2),
            babyBirthDate = null,
        )
        assertEquals("20/12/2026–02/01/2027", crossYear.periodLabel)
        assertNull(crossYear.ageRangeLabel)

        val sameYearNoDob = buildChartHeaderText(
            startDate = LocalDate.of(2026, 12, 1),
            endDate = LocalDate.of(2026, 12, 14),
            babyBirthDate = null,
        )
        assertEquals("01/12–14/12/2026", sameYearNoDob.periodLabel)
        assertNull(sameYearNoDob.ageRangeLabel)
    }

    @Test
    fun `weight Y-axis bounds land on exact 50g multiples with zero tick rounding error`() {
        val datasets = listOf(
            listOf(3540f),
            listOf(3500f),
            listOf(250f),
            listOf(3200f, 3220f),
            listOf(3250f, 3420f),
            listOf(3000f, 5500f),
            listOf(12450f),
        )
        val topPad = 32f
        val chartHeightPx = 400f
        val gridSteps = 4

        datasets.forEach { values ->
            val (yMin, yMax) = computeYBounds(TimeSeriesMetric.WEIGHT, values)
            assertTrue("yMin ($yMin) must be >= 0 for $values", yMin >= 0f)
            assertTrue("yMax ($yMax) must exceed yMin ($yMin) for $values", yMax > yMin)
            val span = yMax - yMin
            assertEquals(
                "Weight Y span ($span) must be an exact multiple of 200g (4 * 50g) for $values",
                0f,
                span % 200f,
                0.001f,
            )

            values.forEach { value ->
                assertTrue("Value $value below yMin $yMin", value >= yMin)
                assertTrue("Value $value above yMax $yMax", value <= yMax)
            }

            for (i in 0..gridSteps) {
                val fraction = i / gridSteps.toFloat()
                val tickValue = yMin + span * fraction
                assertEquals(
                    "Tick $tickValue must be an exact integer gram multiple",
                    tickValue.roundToInt().toFloat(),
                    tickValue,
                    0.001f,
                )
                assertEquals("${tickValue.roundToInt()}g", formatYAxisTick(TimeSeriesMetric.WEIGHT, tickValue))

                val expectedGridY = topPad + chartHeightPx * (1f - fraction)
                val mappedY = valueToChartY(tickValue, yMin, yMax, topPad, chartHeightPx)
                assertEquals(expectedGridY, mappedY, 0.001f)
            }

            val sortedUnique = values.distinct().sorted()
            for ((lower, upper) in sortedUnique.zipWithNext()) {
                val yLower = valueToChartY(lower, yMin, yMax, topPad, chartHeightPx)
                val yUpper = valueToChartY(upper, yMin, yMax, topPad, chartHeightPx)
                assertTrue("Expected higher value $upper to map above lower $lower", yUpper < yLower)
            }
        }

        // Exact interpolation verification for a single weighing of 3540g
        val (singleMin, singleMax) = computeYBounds(TimeSeriesMetric.WEIGHT, listOf(3540f))
        val y3540 = valueToChartY(3540f, singleMin, singleMax, topPad, chartHeightPx)
        val expectedNorm = (3540f - singleMin) / (singleMax - singleMin)
        val expectedY = topPad + chartHeightPx * (1f - expectedNorm)
        assertEquals(expectedY, y3540, 0.001f)
        assertTrue(abs(expectedNorm - 0.5f) < 0.25f)
    }

    @Test
    fun `other metrics produce valid ordered Y bounds and monotonic valueToChartY mapping`() {
        val cases = listOf(
            TimeSeriesMetric.HEIGHT to listOf(520f, 680f),
            TimeSeriesMetric.FEEDINGS to listOf(6f, 9f, 11f),
            TimeSeriesMetric.SUPPLEMENT_ML to listOf(0f, 120f, 210f),
            TimeSeriesMetric.SUPPLEMENT_PER_FEEDING to listOf(15f, 32.5f),
            TimeSeriesMetric.STOOL_COUNT to listOf(0f, 3f, 5f),
            TimeSeriesMetric.URINE_COUNT to listOf(4f, 6f, 8f),
        )
        val topPad = 24f
        val chartHeightPx = 320f

        cases.forEach { (metric, values) ->
            val (yMin, yMax) = computeYBounds(metric, values)
            assertTrue("Expected yMax > yMin for $metric", yMax > yMin)
            values.forEach { v ->
                assertTrue("$v below $yMin for $metric", v >= yMin)
                assertTrue("$v above $yMax for $metric", v <= yMax)
            }
            val sorted = values.distinct().sorted()
            for ((v1, v2) in sorted.zipWithNext()) {
                val y1 = valueToChartY(v1, yMin, yMax, topPad, chartHeightPx)
                val y2 = valueToChartY(v2, yMin, yMax, topPad, chartHeightPx)
                assertTrue("Expected monotonic Y for $metric: $v2 > $v1 => $y2 < $y1", y2 < y1)
            }
        }
    }

    @Test
    fun `indexToX and mapXToIndex round-trip accurately for common range lengths`() {
        val leftPad = 64f
        val rightPad = 16f
        val totalWidth = 400f
        val chartWidth = totalWidth - leftPad - rightPad

        listOf(1, 2, 3, 7, 14, 30, 31).forEach { count ->
            for (index in 0 until count) {
                val x = indexToX(index, count, leftPad, chartWidth)
                val mapped = mapXToIndex(x, totalWidth, leftPad, rightPad, count)
                assertEquals(
                    "Round-trip failed for index=$index totalCount=$count",
                    index,
                    mapped,
                )
            }
        }
    }
}
