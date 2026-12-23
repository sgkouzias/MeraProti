package com.dayone.app

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dayone.app.ui.calendar.CalendarAdaptiveBounds
import com.dayone.app.ui.calendar.CalendarLayoutBucket
import com.dayone.app.ui.calendar.resolveCalendarAdaptiveMetrics
import com.dayone.app.ui.calendar.resolveCalendarLayoutBucket
import com.dayone.app.ui.calendar.resolveCalendarScaleFactor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarAdaptiveMetricsTest {

    @Test
    fun `resolveCalendarLayoutBucket classifies phone, landscape, and tablet viewports accurately`() {
        assertEquals(
            CalendarLayoutBucket.COMPACT_PORTRAIT,
            resolveCalendarLayoutBucket(320.dp, 640.dp),
        )
        assertEquals(
            CalendarLayoutBucket.COMPACT_PORTRAIT,
            resolveCalendarLayoutBucket(360.dp, 780.dp),
        )
        assertEquals(
            CalendarLayoutBucket.COMPACT_PORTRAIT,
            resolveCalendarLayoutBucket(412.dp, 915.dp),
        )
        assertEquals(
            CalendarLayoutBucket.COMPACT_PORTRAIT,
            resolveCalendarLayoutBucket(360.dp, 300.dp),
        )
        assertEquals(
            CalendarLayoutBucket.COMPACT_MEDIUM_LANDSCAPE,
            resolveCalendarLayoutBucket(560.dp, 360.dp),
        )
        assertEquals(
            CalendarLayoutBucket.COMPACT_MEDIUM_LANDSCAPE,
            resolveCalendarLayoutBucket(780.dp, 380.dp),
        )
        assertEquals(
            CalendarLayoutBucket.COMPACT_MEDIUM_LANDSCAPE,
            resolveCalendarLayoutBucket(900.dp, 412.dp),
        )
        assertEquals(
            CalendarLayoutBucket.EXPANDED_TABLET_PORTRAIT,
            resolveCalendarLayoutBucket(600.dp, 960.dp),
        )
        assertEquals(
            CalendarLayoutBucket.EXPANDED_TABLET_PORTRAIT,
            resolveCalendarLayoutBucket(768.dp, 1024.dp),
        )
        assertEquals(
            CalendarLayoutBucket.EXPANDED_TABLET_LANDSCAPE,
            resolveCalendarLayoutBucket(840.dp, 600.dp),
        )
        assertEquals(
            CalendarLayoutBucket.EXPANDED_TABLET_LANDSCAPE,
            resolveCalendarLayoutBucket(1024.dp, 700.dp),
        )
        assertEquals(
            CalendarLayoutBucket.EXPANDED_TABLET_LANDSCAPE,
            resolveCalendarLayoutBucket(1280.dp, 800.dp),
        )
    }

    @Test
    fun `compact portrait baseline preserves exact v1_1_2 metrics up to 412dp`() {
        listOf(320.dp, 360.dp, 412.dp).forEach { width ->
            val metrics = resolveCalendarAdaptiveMetrics(width, 780.dp)
            assertEquals(CalendarLayoutBucket.COMPACT_PORTRAIT, metrics.bucket)
            assertEquals(1.0f, metrics.scaleFactor, 0.0001f)
            assertEquals(10.dp, metrics.screenHorizontalPadding)
            assertEquals(14.dp, metrics.screenSectionSpacing)
            assertEquals(124.dp, metrics.baseCellHeight)
            assertEquals(22.dp, metrics.dayCircleSize)
            assertEquals(12.sp, metrics.dayNumberFontSize)
            assertEquals(14.sp, metrics.dayNumberLineHeight)
            assertEquals(14.dp, metrics.dayOneBadgeSize)
            assertEquals(10.dp, metrics.dayOneBadgeIconSize)
            assertEquals(5.dp, metrics.statusDotSize)
            assertEquals(11.dp, metrics.selectionCheckIconSize)
            assertEquals(2.5.dp, metrics.cornerBadgeInset)
            assertEquals(1.5.dp, metrics.cellHorizontalPadding)
            assertEquals(3.dp, metrics.cellVerticalPadding)
            assertEquals(1.dp, metrics.cellSectionSpacing)
            assertEquals(1.dp, metrics.cellMetricSpacing)
            assertEquals(6.5.sp, metrics.feedingsPrimaryMinFont)
            assertEquals(11.sp, metrics.feedingsPrimaryMaxFont)
            assertEquals(10.dp, metrics.breakdownIconSize)
            assertEquals(6.5.sp, metrics.breakdownNumberMinFont)
            assertEquals(8.5.sp, metrics.breakdownNumberMaxFont)
            assertEquals(1.5.dp, metrics.breakdownItemSpacing)
            assertEquals(1.dp, metrics.breakdownRowSpacing)
            assertEquals(0.5.dp, metrics.breakdownIconNumberGap)
            assertEquals(7.sp, metrics.metricMinFont)
            assertEquals(10.sp, metrics.metricMaxFont)
            assertEquals(5.5.sp, metrics.kpiMinFont)
            assertEquals(9.sp, metrics.kpiMaxFont)
            assertEquals(12.dp, metrics.legendFeedingIconSize)
            assertEquals(13.dp, metrics.legendDayOneIconSize)
            assertEquals(11.sp, metrics.legendFontSize)
            assertEquals(4.dp, metrics.legendItemIconTextGap)
            assertEquals(12.dp, metrics.legendHorizontalSpacing)
            assertEquals(5.dp, metrics.legendVerticalSpacing)
            assertEquals(12.dp, metrics.legendHorizontalPadding)
            assertEquals(7.dp, metrics.legendVerticalPadding)
            assertEquals(15.dp, metrics.footerIconSize)
            assertEquals(11.sp, metrics.footerMaxFontSize)
        }
    }

    @Test
    fun `icons, numbers, cell height, and legend scale monotonically across buckets`() {
        val compact = resolveCalendarAdaptiveMetrics(360.dp, 780.dp)
        val landscape = resolveCalendarAdaptiveMetrics(780.dp, 380.dp)
        val tabletPortrait = resolveCalendarAdaptiveMetrics(768.dp, 1024.dp)
        val tabletLandscape = resolveCalendarAdaptiveMetrics(1024.dp, 700.dp)

        assertTrue(compact.scaleFactor < landscape.scaleFactor)
        assertTrue(landscape.scaleFactor < tabletPortrait.scaleFactor)
        assertTrue(tabletPortrait.scaleFactor < tabletLandscape.scaleFactor)

        val ordered = listOf(compact, landscape, tabletPortrait, tabletLandscape)
        ordered.zipWithNext().forEach { (smaller, larger) ->
            assertTrue(larger.baseCellHeight > smaller.baseCellHeight)
            assertTrue(larger.dayCircleSize > smaller.dayCircleSize)
            assertTrue(larger.dayNumberFontSize.value > smaller.dayNumberFontSize.value)
            assertTrue(larger.breakdownIconSize > smaller.breakdownIconSize)
            assertTrue(larger.breakdownNumberMaxFont.value > smaller.breakdownNumberMaxFont.value)
            assertTrue(larger.feedingsPrimaryMaxFont.value > smaller.feedingsPrimaryMaxFont.value)
            assertTrue(larger.metricMaxFont.value > smaller.metricMaxFont.value)
            assertTrue(larger.kpiMaxFont.value > smaller.kpiMaxFont.value)
            assertTrue(larger.legendFeedingIconSize > smaller.legendFeedingIconSize)
            assertTrue(larger.legendDayOneIconSize > smaller.legendDayOneIconSize)
            assertTrue(larger.legendFontSize.value > smaller.legendFontSize.value)
            assertTrue(larger.legendHorizontalSpacing > smaller.legendHorizontalSpacing)
            assertTrue(larger.breakdownItemSpacing >= smaller.breakdownItemSpacing)
            assertTrue(larger.cellHorizontalPadding >= smaller.cellHorizontalPadding)
        }
    }

    @Test
    fun `extreme dimensions clamp cleanly to min and max bounds with valid auto-size ranges`() {
        val tiny = resolveCalendarAdaptiveMetrics(240.dp, 400.dp)
        val negative = resolveCalendarAdaptiveMetrics((-50).dp, (-10).dp)
        val huge = resolveCalendarAdaptiveMetrics(2560.dp, 1600.dp)

        assertEquals(CalendarAdaptiveBounds.MIN_SCALE, tiny.scaleFactor, 0.0001f)
        assertEquals(CalendarAdaptiveBounds.MIN_SCALE, negative.scaleFactor, 0.0001f)
        assertEquals(CalendarAdaptiveBounds.MAX_SCALE, huge.scaleFactor, 0.0001f)
        assertEquals(
            CalendarAdaptiveBounds.MAX_SCALE,
            resolveCalendarScaleFactor(CalendarLayoutBucket.EXPANDED_TABLET_LANDSCAPE, 5000.dp),
            0.0001f,
        )

        // Exact max endpoints at huge viewport
        assertEquals(20.dp, huge.screenHorizontalPadding)
        assertEquals(164.dp, huge.baseCellHeight)
        assertEquals(30.dp, huge.dayCircleSize)
        assertEquals(16.sp, huge.dayNumberFontSize)
        assertEquals(16.dp, huge.breakdownIconSize)
        assertEquals(13.sp, huge.breakdownNumberMaxFont)
        assertEquals(18.dp, huge.legendFeedingIconSize)
        assertEquals(19.dp, huge.legendDayOneIconSize)
        assertEquals(14.sp, huge.legendFontSize)

        listOf(tiny, negative, huge).forEach { m ->
            assertTrue(m.feedingsPrimaryMinFont.value <= m.feedingsPrimaryMaxFont.value)
            assertTrue(m.breakdownNumberMinFont.value <= m.breakdownNumberMaxFont.value)
            assertTrue(m.metricMinFont.value <= m.metricMaxFont.value)
            assertTrue(m.kpiMinFont.value <= m.kpiMaxFont.value)
        }
    }

    @Test
    fun `effectiveCellHeight and effectiveDayCircleSize clamp fontScale safely`() {
        val compact = resolveCalendarAdaptiveMetrics(360.dp, 780.dp)
        assertEquals(124f, compact.effectiveCellHeight(0.85f).value, 0.01f)
        assertEquals(124f, compact.effectiveCellHeight(1.0f).value, 0.01f)
        assertEquals(167.4f, compact.effectiveCellHeight(1.35f).value, 0.05f)
        assertEquals(186f, compact.effectiveCellHeight(1.5f).value, 0.01f)
        assertEquals(186f, compact.effectiveCellHeight(2.0f).value, 0.01f)

        assertEquals(22f, compact.effectiveDayCircleSize(0.85f).value, 0.01f)
        assertEquals(22f, compact.effectiveDayCircleSize(1.0f).value, 0.01f)
        assertTrue(compact.effectiveDayCircleSize(1.35f) > compact.dayCircleSize)
        assertEquals(
            compact.effectiveDayCircleSize(1.5f).value,
            compact.effectiveDayCircleSize(2.0f).value,
            0.01f,
        )
    }
}
