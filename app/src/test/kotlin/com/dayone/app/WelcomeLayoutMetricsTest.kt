package com.dayone.app

import androidx.compose.ui.unit.dp
import com.dayone.app.ui.welcome.resolveWelcomeLayoutMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies compact responsive logo bounds, padding, spacing, button heights, and vertical fit
 * computed by [resolveWelcomeLayoutMetrics] across compact, normal, landscape, tablet, and
 * degenerate viewport sizes.
 */
class WelcomeLayoutMetricsTest {

    @Test
    fun `compact portrait shrinks padding spacing button heights and logo proportionally`() {
        val metrics = resolveWelcomeLayoutMetrics(availableWidth = 320.dp, availableHeight = 520.dp)

        assertEquals(16.dp, metrics.contentHorizontalPadding)
        assertEquals(10.dp, metrics.contentVerticalPadding)
        assertEquals(10.dp, metrics.sectionSpacing)
        assertEquals(8.dp, metrics.buttonSpacing)
        assertEquals(48.dp, metrics.primaryButtonHeight)
        assertEquals(48.dp, metrics.secondaryButtonHeight)
        assertTrue(metrics.logoMinHeight <= metrics.logoMaxHeight)
        assertEquals(520.dp * 0.25f, metrics.logoMaxHeight.value.dp)
        assertEquals(96.dp, metrics.logoMinHeight)
    }

    @Test
    fun `normal portrait uses compact spacing and proportional logo cap`() {
        val metrics = resolveWelcomeLayoutMetrics(availableWidth = 360.dp, availableHeight = 720.dp)

        assertEquals(24.dp, metrics.contentHorizontalPadding)
        assertEquals(14.dp, metrics.contentVerticalPadding)
        assertEquals(12.dp, metrics.sectionSpacing)
        assertEquals(9.dp, metrics.buttonSpacing)
        assertEquals(50.dp, metrics.primaryButtonHeight)
        assertEquals(48.dp, metrics.secondaryButtonHeight)
        assertTrue(metrics.logoMinHeight <= metrics.logoMaxHeight)
        assertEquals(180.dp, metrics.logoMaxHeight)
    }

    @Test
    fun `portrait vertical budget fits all 5 actions without scroll at fontScale 1_0`() {
        val estimatedHeaderHeight = 88.dp
        listOf(600.dp, 640.dp, 760.dp).forEach { viewportHeight ->
            val metrics = resolveWelcomeLayoutMetrics(availableWidth = 360.dp, availableHeight = viewportHeight)
            val totalHeight = metrics.contentVerticalPadding * 2 +
                metrics.logoMaxHeight +
                metrics.sectionSpacing * 2 +
                estimatedHeaderHeight +
                metrics.primaryButtonHeight * 2 +
                metrics.secondaryButtonHeight * 3 +
                metrics.buttonSpacing * 4
            assertTrue(
                "Expected Welcome vertical budget ($totalHeight) to fit inside $viewportHeight",
                totalHeight <= viewportHeight,
            )
        }
    }

    @Test
    fun `tall phone and tablet cap logo max height at 180dp`() {
        val tall = resolveWelcomeLayoutMetrics(availableWidth = 412.dp, availableHeight = 915.dp)
        val tablet = resolveWelcomeLayoutMetrics(availableWidth = 1024.dp, availableHeight = 720.dp)

        assertEquals(180.dp, tall.logoMaxHeight)
        assertEquals(96.dp, tall.logoMinHeight)
        assertEquals(180.dp, tablet.logoMaxHeight)
        assertTrue(tablet.logoMaxHeight <= 180.dp)
        assertTrue(tablet.logoMinHeight <= tablet.logoMaxHeight)
    }

    @Test
    fun `compact landscape reduces logo height to floor and switches to compact spacing`() {
        val metrics = resolveWelcomeLayoutMetrics(availableWidth = 720.dp, availableHeight = 340.dp)

        assertEquals(24.dp, metrics.contentHorizontalPadding)
        assertEquals(10.dp, metrics.contentVerticalPadding)
        assertEquals(10.dp, metrics.sectionSpacing)
        assertEquals(8.dp, metrics.buttonSpacing)
        assertEquals(48.dp, metrics.primaryButtonHeight)
        assertEquals(48.dp, metrics.secondaryButtonHeight)
        assertEquals(96.dp, metrics.logoMaxHeight)
        assertEquals(96.dp, metrics.logoMinHeight)
    }

    @Test
    fun `non-positive inputs coerce safely without inverted bounds`() {
        val metrics = resolveWelcomeLayoutMetrics(availableWidth = (-40).dp, availableHeight = 0.dp)

        assertEquals(16.dp, metrics.contentHorizontalPadding)
        assertEquals(10.dp, metrics.contentVerticalPadding)
        assertEquals(96.dp, metrics.logoMaxHeight)
        assertEquals(96.dp, metrics.logoMinHeight)
        assertTrue(metrics.logoMinHeight <= metrics.logoMaxHeight)
    }
}
