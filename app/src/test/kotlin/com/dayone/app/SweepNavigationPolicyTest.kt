package com.dayone.app

import com.dayone.app.ui.components.DayOneSweepDefaults
import com.dayone.app.ui.components.SweepDirection
import com.dayone.app.ui.components.evaluateHorizontalSweep
import com.dayone.app.ui.components.evaluateVerticalDismissSweep
import com.dayone.app.ui.components.isInsideSystemEdgeGuard
import com.dayone.app.ui.components.resolveEffectiveHorizontalDistancePx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure unit tests for the v1.2.13 sweep navigation policy thresholds, edge-back guard,
 * birth-month/future-day clamping, RTL mapping, and vertical preview-dismiss rules.
 */
class SweepNavigationPolicyTest {

    @Test
    fun `isInsideSystemEdgeGuard reserves both edges and honors larger OS inset`() {
        val containerWidth = 1080f
        val baseEdge = 72f // 24dp @ 3x

        assertTrue(isInsideSystemEdgeGuard(0f, containerWidth, baseEdge, baseEdge))
        assertTrue(isInsideSystemEdgeGuard(71.9f, containerWidth, baseEdge, baseEdge))
        assertFalse(isInsideSystemEdgeGuard(72f, containerWidth, baseEdge, baseEdge))
        assertFalse(isInsideSystemEdgeGuard(540f, containerWidth, baseEdge, baseEdge))
        assertFalse(isInsideSystemEdgeGuard(1008f, containerWidth, baseEdge, baseEdge))
        assertTrue(isInsideSystemEdgeGuard(1008.1f, containerWidth, baseEdge, baseEdge))

        // Larger OS systemGestures inset on left edge expands guarded zone
        assertTrue(isInsideSystemEdgeGuard(110f, containerWidth, 120f, baseEdge))
        assertFalse(isInsideSystemEdgeGuard(120f, containerWidth, 120f, baseEdge))

        // Zero / invalid width fails closed
        assertTrue(isInsideSystemEdgeGuard(50f, 0f, baseEdge, baseEdge))
        assertTrue(isInsideSystemEdgeGuard(50f, -10f, baseEdge, baseEdge))
    }

    @Test
    fun `resolveEffectiveHorizontalDistancePx scales proportionally and clamps to min and max`() {
        val minPx = 192f // 64dp @ 3x
        val maxPx = 288f // 96dp @ 3x

        // Narrow 300dp (900px) -> 180px clamped up to min 192px
        assertEquals(minPx, resolveEffectiveHorizontalDistancePx(900f, minPx, maxPx), 0.01f)
        // Standard 360dp (1080px) -> 216px
        assertEquals(216f, resolveEffectiveHorizontalDistancePx(1080f, minPx, maxPx), 0.01f)
        // Wide landscape 780dp (2340px) -> 468px clamped down to max 288px
        assertEquals(maxPx, resolveEffectiveHorizontalDistancePx(2340f, minPx, maxPx), 0.01f)
        // Non-positive width falls back to minPx
        assertEquals(minPx, resolveEffectiveHorizontalDistancePx(0f, minPx, maxPx), 0.01f)
    }

    @Test
    fun `evaluateHorizontalSweep enforces dead zone even at high velocity`() {
        val deadZone = 120f // 40dp @ 3x
        val effectiveDist = 216f
        val minVel = 1350f // 450dp/s @ 3x

        // Fast micro-move below dead zone must NEVER trigger
        assertNull(
            evaluateHorizontalSweep(
                totalDx = 119f,
                totalDy = 0f,
                velocityX = 4000f,
                velocityY = 0f,
                effectiveDistancePx = effectiveDist,
                deadZonePx = deadZone,
                minVelocityPxPerSec = minVel,
            ),
        )
        assertNull(
            evaluateHorizontalSweep(
                totalDx = -119f,
                totalDy = 0f,
                velocityX = -4000f,
                velocityY = 0f,
                effectiveDistancePx = effectiveDist,
                deadZonePx = deadZone,
                minVelocityPxPerSec = minVel,
            ),
        )
    }

    @Test
    fun `evaluateHorizontalSweep accepts deliberate drag or matching flick and rejects diagonal`() {
        val deadZone = 120f
        val effectiveDist = 216f
        val minVel = 1350f

        // Deliberate slow drag past effective distance
        assertEquals(
            SweepDirection.PREVIOUS,
            evaluateHorizontalSweep(
                totalDx = 220f,
                totalDy = 30f,
                velocityX = 100f,
                velocityY = 0f,
                effectiveDistancePx = effectiveDist,
                deadZonePx = deadZone,
                minVelocityPxPerSec = minVel,
            ),
        )
        assertEquals(
            SweepDirection.NEXT,
            evaluateHorizontalSweep(
                totalDx = -220f,
                totalDy = -20f,
                velocityX = -100f,
                velocityY = 0f,
                effectiveDistancePx = effectiveDist,
                deadZonePx = deadZone,
                minVelocityPxPerSec = minVel,
            ),
        )

        // Short fast flick above dead zone with matching sign
        assertEquals(
            SweepDirection.PREVIOUS,
            evaluateHorizontalSweep(
                totalDx = 140f,
                totalDy = 10f,
                velocityX = 1500f,
                velocityY = 20f,
                effectiveDistancePx = effectiveDist,
                deadZonePx = deadZone,
                minVelocityPxPerSec = minVel,
            ),
        )

        // Opposing final velocity cancels flick trigger below effective distance
        assertNull(
            evaluateHorizontalSweep(
                totalDx = 140f,
                totalDy = 0f,
                velocityX = -1500f,
                velocityY = 0f,
                effectiveDistancePx = effectiveDist,
                deadZonePx = deadZone,
                minVelocityPxPerSec = minVel,
            ),
        )

        // Diagonal drag failing 1.6x dominance ratio yields to vertical scroll
        assertNull(
            evaluateHorizontalSweep(
                totalDx = 240f,
                totalDy = 160f, // 240 / 160 = 1.5 < 1.6
                velocityX = 2000f,
                velocityY = 0f,
                effectiveDistancePx = effectiveDist,
                deadZonePx = deadZone,
                minVelocityPxPerSec = minVel,
                dominanceRatio = DayOneSweepDefaults.HORIZONTAL_DOMINANCE_RATIO,
            ),
        )
    }

    @Test
    fun `evaluateHorizontalSweep respects clamp flags and RTL inversion`() {
        val deadZone = 120f
        val effectiveDist = 216f
        val minVel = 1350f

        // Birth-month clamp blocks PREVIOUS
        assertNull(
            evaluateHorizontalSweep(
                totalDx = 300f,
                totalDy = 0f,
                velocityX = 100f,
                velocityY = 0f,
                effectiveDistancePx = effectiveDist,
                deadZonePx = deadZone,
                minVelocityPxPerSec = minVel,
                canSwipePrevious = false,
            ),
        )

        // Future-day guard blocks NEXT
        assertNull(
            evaluateHorizontalSweep(
                totalDx = -300f,
                totalDy = 0f,
                velocityX = -100f,
                velocityY = 0f,
                effectiveDistancePx = effectiveDist,
                deadZonePx = deadZone,
                minVelocityPxPerSec = minVel,
                canSwipeNext = false,
            ),
        )

        // RTL inverts swipe direction mapping
        assertEquals(
            SweepDirection.NEXT,
            evaluateHorizontalSweep(
                totalDx = 300f,
                totalDy = 0f,
                velocityX = 100f,
                velocityY = 0f,
                effectiveDistancePx = effectiveDist,
                deadZonePx = deadZone,
                minVelocityPxPerSec = minVel,
                isRtl = true,
            ),
        )
        assertEquals(
            SweepDirection.PREVIOUS,
            evaluateHorizontalSweep(
                totalDx = -300f,
                totalDy = 0f,
                velocityX = -100f,
                velocityY = 0f,
                effectiveDistancePx = effectiveDist,
                deadZonePx = deadZone,
                minVelocityPxPerSec = minVel,
                isRtl = true,
            ),
        )
    }

    @Test
    fun `evaluateVerticalDismissSweep validates top start, scroll state, dead zone, and direction`() {
        val distancePx = 216f // 72dp @ 3x
        val deadZonePx = 132f // 44dp @ 3x
        val minVel = 1500f // 500dp/s @ 3x

        // Deliberate downward drag from scroll top dismisses
        assertTrue(
            evaluateVerticalDismissSweep(
                totalDx = 10f,
                totalDy = 240f,
                velocityX = 0f,
                velocityY = 200f,
                distanceThresholdPx = distancePx,
                deadZonePx = deadZonePx,
                minVelocityPxPerSec = minVel,
            ),
        )

        // Fast downward flick above dead zone dismisses
        assertTrue(
            evaluateVerticalDismissSweep(
                totalDx = 0f,
                totalDy = 140f,
                velocityX = 0f,
                velocityY = 1600f,
                distanceThresholdPx = distancePx,
                deadZonePx = deadZonePx,
                minVelocityPxPerSec = minVel,
            ),
        )

        // Upward drag, micro-move below dead zone, and diagonal drag are rejected
        assertFalse(
            evaluateVerticalDismissSweep(
                totalDx = 0f,
                totalDy = -260f,
                velocityX = 0f,
                velocityY = -2000f,
                distanceThresholdPx = distancePx,
                deadZonePx = deadZonePx,
                minVelocityPxPerSec = minVel,
            ),
        )
        assertFalse(
            evaluateVerticalDismissSweep(
                totalDx = 0f,
                totalDy = 131f,
                velocityX = 0f,
                velocityY = 4000f,
                distanceThresholdPx = distancePx,
                deadZonePx = deadZonePx,
                minVelocityPxPerSec = minVel,
            ),
        )
        assertFalse(
            evaluateVerticalDismissSweep(
                totalDx = 180f,
                totalDy = 240f, // 240 / 180 = 1.33 < 1.6
                velocityX = 0f,
                velocityY = 2000f,
                distanceThresholdPx = distancePx,
                deadZonePx = deadZonePx,
                minVelocityPxPerSec = minVel,
            ),
        )

        // Must start at top, never have scrolled, and be enabled
        assertFalse(
            evaluateVerticalDismissSweep(
                totalDx = 0f,
                totalDy = 300f,
                velocityX = 0f,
                velocityY = 2000f,
                distanceThresholdPx = distancePx,
                deadZonePx = deadZonePx,
                minVelocityPxPerSec = minVel,
                startedAtTop = false,
            ),
        )
        assertFalse(
            evaluateVerticalDismissSweep(
                totalDx = 0f,
                totalDy = 300f,
                velocityX = 0f,
                velocityY = 2000f,
                distanceThresholdPx = distancePx,
                deadZonePx = deadZonePx,
                minVelocityPxPerSec = minVel,
                everScrolled = true,
            ),
        )
        assertFalse(
            evaluateVerticalDismissSweep(
                totalDx = 0f,
                totalDy = 300f,
                velocityX = 0f,
                velocityY = 2000f,
                distanceThresholdPx = distancePx,
                deadZonePx = deadZonePx,
                minVelocityPxPerSec = minVel,
                enabled = false,
            ),
        )
    }
}
