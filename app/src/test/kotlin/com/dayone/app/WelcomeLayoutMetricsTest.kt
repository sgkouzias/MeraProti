package com.dayone.app

import androidx.compose.ui.unit.dp
import com.dayone.app.ui.welcome.resolveWelcomeLayoutMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies responsive logo bounds, padding, and spacing computed by [resolveWelcomeLayoutMetrics]
 * across compact, normal, landscape, tablet, and degenerate viewport sizes.
 */
class WelcomeLayoutMetricsTest {

    @Test
    fun `compact portrait shrinks padding spacing and logo proportionally`() {
        val metrics = resolveWelcomeLayoutMetrics(availableWidth = 320.dp, availableHeight = 520.dp)

        assertEquals(16.dp, metrics.contentHorizontalPadding)
        assertEquals(16.dp, metrics.contentVerticalPadding)
        assertEquals(12.dp, metrics.sectionSpacing)
        assertEquals(10.dp, metrics.buttonSpacing)
        assertTrue(metrics.logoMinHeight <= metrics.logoMaxHeight)
        assertTrue("Expected logoMaxHeight >= 112.dp, got ${metrics.logoMaxHeight}", metrics.logoMaxHeight >= 112.dp)
        assertTrue("Expected proportional shrink below 260.dp, got ${metrics.logoMaxHeight}", metrics.logoMaxHeight < 200.dp)
        assertEquals(520.dp * 0.34f, metrics.logoMaxHeight.value.dp)
    }

    @Test
    fun `normal portrait uses comfortable spacing and proportional cap`() {
        val metrics = resolveWelcomeLayoutMetrics(availableWidth = 360.dp, availableHeight = 760.dp)

        assertEquals(24.dp, metrics.contentHorizontalPadding)
        assertEquals(24.dp, metrics.contentVerticalPadding)
        assertEquals(18.dp, metrics.sectionSpacing)
        assertEquals(12.dp, metrics.buttonSpacing)
        assertTrue(metrics.logoMinHeight <= metrics.logoMaxHeight)
        assertEquals(258.4f.dp, metrics.logoMaxHeight)
    }

    @Test
    fun `tall phone and tablet cap logo max height at 260dp`() {
        val tall = resolveWelcomeLayoutMetrics(availableWidth = 412.dp, availableHeight = 915.dp)
        val tablet = resolveWelcomeLayoutMetrics(availableWidth = 1024.dp, availableHeight = 720.dp)

        assertEquals(260.dp, tall.logoMaxHeight)
        assertEquals(112.dp, tall.logoMinHeight)
        assertEquals(244.8f.dp, tablet.logoMaxHeight)
        assertTrue(tablet.logoMaxHeight <= 260.dp)
        assertTrue(tablet.logoMinHeight <= tablet.logoMaxHeight)
    }

    @Test
    fun `compact landscape reduces logo height to floor and switches to compact spacing`() {
        val metrics = resolveWelcomeLayoutMetrics(availableWidth = 720.dp, availableHeight = 340.dp)

        assertEquals(24.dp, metrics.contentHorizontalPadding)
        assertEquals(16.dp, metrics.contentVerticalPadding)
        assertEquals(12.dp, metrics.sectionSpacing)
        assertEquals(10.dp, metrics.buttonSpacing)
        assertEquals(115.6f.dp, metrics.logoMaxHeight)
        assertEquals(112.dp, metrics.logoMinHeight)
    }

    @Test
    fun `non-positive inputs coerce safely without inverted bounds`() {
        val metrics = resolveWelcomeLayoutMetrics(availableWidth = (-40).dp, availableHeight = 0.dp)

        assertEquals(16.dp, metrics.contentHorizontalPadding)
        assertEquals(16.dp, metrics.contentVerticalPadding)
        assertEquals(112.dp, metrics.logoMaxHeight)
        assertEquals(112.dp, metrics.logoMinHeight)
        assertTrue(metrics.logoMinHeight <= metrics.logoMaxHeight)
    }
}
