package com.dayone.app.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Shared thresholds for deliberate, non-destructive sweep navigation across MeraProti.
 *
 * - [SystemEdgeExclusion] is combined with [WindowInsets.systemGestures] via `maxOf` so Android
 *   edge-to-edge system back gestures are never intercepted.
 * - [HorizontalDeadZone] and [VerticalDismissDeadZone] act as hard floors preventing taps or
 *   micro-movements (including while scrolling at `fontScale 1.5f`) from triggering navigation.
 * - Dominance ratios (`1.6f`) immediately yield diagonal drags to vertical scrolling or horizontal
 *   controls.
 */
internal object DayOneSweepDefaults {
    val SystemEdgeExclusion: Dp = 24.dp
    val HorizontalDistanceThreshold: Dp = 64.dp
    val MaxHorizontalDistanceThreshold: Dp = 96.dp
    const val HORIZONTAL_WIDTH_FRACTION: Float = 0.20f
    val HorizontalDeadZone: Dp = 40.dp
    val HorizontalVelocityThresholdDpPerSec: Dp = 450.dp
    const val HORIZONTAL_DOMINANCE_RATIO: Float = 1.6f

    val VerticalDismissDistanceThreshold: Dp = 72.dp
    val VerticalDismissDeadZone: Dp = 44.dp
    val VerticalDismissVelocityThresholdDpPerSec: Dp = 500.dp
    const val VERTICAL_DOMINANCE_RATIO: Float = 1.6f
}

internal enum class SweepDirection {
    PREVIOUS,
    NEXT,
}

/**
 * Returns `true` when a gesture starts inside the reserved system back-gesture edge zone (or when
 * the container has no measured width).
 */
internal fun isInsideSystemEdgeGuard(
    startX: Float,
    containerWidthPx: Float,
    leftExclusionPx: Float,
    rightExclusionPx: Float,
): Boolean {
    if (containerWidthPx <= 0f) return true
    return startX < leftExclusionPx || startX > containerWidthPx - rightExclusionPx
}

/**
 * Scales the horizontal sweep distance threshold to the container width while keeping it within
 * `[minDistancePx, maxDistancePx]` so narrow phones remain responsive and wide viewports stay
 * deliberate.
 */
internal fun resolveEffectiveHorizontalDistancePx(
    containerWidthPx: Float,
    minDistancePx: Float,
    maxDistancePx: Float,
    widthFraction: Float = DayOneSweepDefaults.HORIZONTAL_WIDTH_FRACTION,
): Float {
    if (containerWidthPx <= 0f) return minDistancePx
    return (containerWidthPx * widthFraction).coerceIn(minDistancePx, maxDistancePx)
}

/**
 * Pure evaluator for horizontal day/month sweep navigation.
 *
 * Enforces:
 * - Hard dead zone (`absDx >= deadZonePx`) regardless of velocity.
 * - Horizontal axis dominance (`absDx >= absDy * dominanceRatio`).
 * - Either deliberate travel (`absDx >= effectiveDistancePx`) or a matching-direction flick
 *   (`abs(velocityX) >= minVelocityPxPerSec` with `velocityX * totalDx > 0f`).
 * - Strict clamping via [canSwipePrevious] (e.g. birth-month lower bound) and [canSwipeNext]
 *   (e.g. future-date upper bound).
 */
internal fun evaluateHorizontalSweep(
    totalDx: Float,
    totalDy: Float,
    velocityX: Float,
    velocityY: Float,
    effectiveDistancePx: Float,
    deadZonePx: Float,
    minVelocityPxPerSec: Float,
    dominanceRatio: Float = DayOneSweepDefaults.HORIZONTAL_DOMINANCE_RATIO,
    canSwipePrevious: Boolean = true,
    canSwipeNext: Boolean = true,
    isRtl: Boolean = false,
): SweepDirection? {
    val absDx = abs(totalDx)
    val absDy = abs(totalDy)
    if (absDx < deadZonePx) return null
    if (absDx < absDy * dominanceRatio) return null

    val meetsDistance = absDx >= effectiveDistancePx
    val meetsVelocity = abs(velocityX) >= minVelocityPxPerSec &&
        (velocityX * totalDx > 0f) &&
        abs(velocityX) >= abs(velocityY) * dominanceRatio
    if (!meetsDistance && !meetsVelocity) return null

    val direction = if (totalDx > 0f) {
        if (isRtl) SweepDirection.NEXT else SweepDirection.PREVIOUS
    } else {
        if (isRtl) SweepDirection.PREVIOUS else SweepDirection.NEXT
    }
    return when (direction) {
        SweepDirection.PREVIOUS -> direction.takeIf { canSwipePrevious }
        SweepDirection.NEXT -> direction.takeIf { canSwipeNext }
    }
}

/**
 * Pure evaluator for vertical swipe-down dismissal on non-destructive preview overlays.
 *
 * Requires the gesture to start at scroll top (`startedAtTop == true`), remain un-scrolled
 * (`everScrolled == false`), exceed [deadZonePx], stay predominantly downward, and satisfy either
 * the distance or velocity threshold.
 */
internal fun evaluateVerticalDismissSweep(
    totalDx: Float,
    totalDy: Float,
    velocityX: Float,
    velocityY: Float,
    distanceThresholdPx: Float,
    deadZonePx: Float,
    minVelocityPxPerSec: Float,
    dominanceRatio: Float = DayOneSweepDefaults.VERTICAL_DOMINANCE_RATIO,
    startedAtTop: Boolean = true,
    everScrolled: Boolean = false,
    enabled: Boolean = true,
): Boolean {
    if (!enabled || !startedAtTop || everScrolled) return false
    if (totalDy < deadZonePx) return false
    if (totalDy < abs(totalDx) * dominanceRatio) return false

    val meetsDistance = totalDy >= distanceThresholdPx
    val meetsVelocity = velocityY >= minVelocityPxPerSec &&
        velocityY >= abs(velocityX) * dominanceRatio
    return meetsDistance || meetsVelocity
}

/**
 * Adds deliberate horizontal sweep navigation for stepping to a previous/next day or month while
 * preserving:
 * - Edge-to-edge system back gestures (via [DayOneSweepDefaults.SystemEdgeExclusion] unioned with
 *   [WindowInsets.systemGestures]).
 * - Child gesture handlers (text fields, vertical scroll, calendar long-press drag selection).
 * - Multi-touch rejection and micro-move dead zones suitable for `fontScale 1.5f`.
 */
@Composable
internal fun Modifier.dayOneHorizontalSweepNavigation(
    enabled: Boolean,
    canSwipePrevious: Boolean,
    canSwipeNext: Boolean,
    onSwipePrevious: () -> Unit,
    onSwipeNext: () -> Unit,
): Modifier {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val systemGestures = WindowInsets.systemGestures

    val baseEdgePx = with(density) { DayOneSweepDefaults.SystemEdgeExclusion.toPx() }
    val leftExclusionPx = maxOf(baseEdgePx, systemGestures.getLeft(density, layoutDirection).toFloat())
    val rightExclusionPx = maxOf(baseEdgePx, systemGestures.getRight(density, layoutDirection).toFloat())
    val minDistancePx = with(density) { DayOneSweepDefaults.HorizontalDistanceThreshold.toPx() }
    val maxDistancePx = with(density) { DayOneSweepDefaults.MaxHorizontalDistanceThreshold.toPx() }
    val deadZonePx = with(density) { DayOneSweepDefaults.HorizontalDeadZone.toPx() }
    val minVelocityPxPerSec = with(density) { DayOneSweepDefaults.HorizontalVelocityThresholdDpPerSec.toPx() }
    val isRtl = layoutDirection == LayoutDirection.Rtl

    val currentEnabled by rememberUpdatedState(enabled)
    val currentCanSwipePrevious by rememberUpdatedState(canSwipePrevious)
    val currentCanSwipeNext by rememberUpdatedState(canSwipeNext)
    val currentOnSwipePrevious by rememberUpdatedState(onSwipePrevious)
    val currentOnSwipeNext by rememberUpdatedState(onSwipeNext)
    val currentLeftExclusionPx by rememberUpdatedState(leftExclusionPx)
    val currentRightExclusionPx by rememberUpdatedState(rightExclusionPx)
    val currentMinDistancePx by rememberUpdatedState(minDistancePx)
    val currentMaxDistancePx by rememberUpdatedState(maxDistancePx)
    val currentDeadZonePx by rememberUpdatedState(deadZonePx)
    val currentMinVelocityPxPerSec by rememberUpdatedState(minVelocityPxPerSec)
    val currentIsRtl by rememberUpdatedState(isRtl)

    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!currentEnabled || size.width <= 0) return@awaitEachGesture
            if (
                isInsideSystemEdgeGuard(
                    startX = down.position.x,
                    containerWidthPx = size.width.toFloat(),
                    leftExclusionPx = currentLeftExclusionPx,
                    rightExclusionPx = currentRightExclusionPx,
                )
            ) {
                return@awaitEachGesture
            }

            val velocityTracker = VelocityTracker().apply {
                addPosition(down.uptimeMillis, down.position)
            }
            val startPos = down.position
            var lastPos = startPos
            val touchSlop = viewConfiguration.touchSlop
            var lockedHorizontal = false
            var aborted = false

            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (event.changes.count { it.pressed } > 1) {
                    aborted = true
                    break
                }
                if (!currentEnabled || (!lockedHorizontal && change.isConsumed)) {
                    aborted = true
                    break
                }

                velocityTracker.addPosition(change.uptimeMillis, change.position)
                lastPos = change.position

                if (!change.pressed) {
                    if (lockedHorizontal) {
                        change.consume()
                    }
                    break
                }

                val dx = change.position.x - startPos.x
                val dy = change.position.y - startPos.y
                if (!lockedHorizontal) {
                    val absDx = abs(dx)
                    val absDy = abs(dy)
                    if (absDy > touchSlop && absDx < absDy * DayOneSweepDefaults.HORIZONTAL_DOMINANCE_RATIO) {
                        aborted = true
                        break
                    } else if (absDx > touchSlop && absDx >= absDy * DayOneSweepDefaults.HORIZONTAL_DOMINANCE_RATIO) {
                        lockedHorizontal = true
                        change.consume()
                    }
                } else {
                    change.consume()
                }
            }

            if (!aborted && lockedHorizontal && currentEnabled) {
                val totalDelta = lastPos - startPos
                val velocity = velocityTracker.calculateVelocity()
                val effectiveDistancePx = resolveEffectiveHorizontalDistancePx(
                    containerWidthPx = size.width.toFloat(),
                    minDistancePx = currentMinDistancePx,
                    maxDistancePx = currentMaxDistancePx,
                )
                when (
                    evaluateHorizontalSweep(
                        totalDx = totalDelta.x,
                        totalDy = totalDelta.y,
                        velocityX = velocity.x,
                        velocityY = velocity.y,
                        effectiveDistancePx = effectiveDistancePx,
                        deadZonePx = currentDeadZonePx,
                        minVelocityPxPerSec = currentMinVelocityPxPerSec,
                        canSwipePrevious = currentCanSwipePrevious,
                        canSwipeNext = currentCanSwipeNext,
                        isRtl = currentIsRtl,
                    )
                ) {
                    SweepDirection.PREVIOUS -> currentOnSwipePrevious()
                    SweepDirection.NEXT -> currentOnSwipeNext()
                    null -> Unit
                }
            }
        }
    }
}

/**
 * Observes vertical swipe-down gestures on [PointerEventPass.Final] to dismiss **non-destructive**
 * preview dialogs/overlays without blocking buttons, chips, or scrolling, and without being
 * defeated by API 31+ stretch overscroll consuming drags at scroll position `0`.
 *
 * Intentionally **never** attached to dialogs carrying user input, inline validation errors,
 * conflict choices, or destructive confirmations.
 */
@Composable
internal fun Modifier.dayOneVerticalDismissSweep(
    enabled: Boolean,
    canStartDismiss: () -> Boolean = { true },
    onDismiss: () -> Unit,
): Modifier {
    val density = LocalDensity.current
    val distanceThresholdPx = with(density) { DayOneSweepDefaults.VerticalDismissDistanceThreshold.toPx() }
    val deadZonePx = with(density) { DayOneSweepDefaults.VerticalDismissDeadZone.toPx() }
    val minVelocityPxPerSec = with(density) { DayOneSweepDefaults.VerticalDismissVelocityThresholdDpPerSec.toPx() }

    val currentEnabled by rememberUpdatedState(enabled)
    val currentCanStartDismiss by rememberUpdatedState(canStartDismiss)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentDistanceThresholdPx by rememberUpdatedState(distanceThresholdPx)
    val currentDeadZonePx by rememberUpdatedState(deadZonePx)
    val currentMinVelocityPxPerSec by rememberUpdatedState(minVelocityPxPerSec)

    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(
                requireUnconsumed = false,
                pass = PointerEventPass.Final,
            )
            if (!currentEnabled) return@awaitEachGesture

            val startedAtTop = currentCanStartDismiss()
            var everScrolled = !startedAtTop
            val startPos = down.position
            var lastPos = startPos
            var aborted = false
            val velocityTracker = VelocityTracker().apply {
                addPosition(down.uptimeMillis, down.position)
            }

            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Final)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (event.changes.count { it.pressed } > 1 || !currentEnabled) {
                    aborted = true
                    break
                }
                if (!currentCanStartDismiss()) {
                    everScrolled = true
                }
                velocityTracker.addPosition(change.uptimeMillis, change.position)
                lastPos = change.position
                if (!change.pressed) {
                    break
                }
            }

            if (!aborted && currentEnabled) {
                val totalDelta = lastPos - startPos
                val velocity = velocityTracker.calculateVelocity()
                if (
                    evaluateVerticalDismissSweep(
                        totalDx = totalDelta.x,
                        totalDy = totalDelta.y,
                        velocityX = velocity.x,
                        velocityY = velocity.y,
                        distanceThresholdPx = currentDistanceThresholdPx,
                        deadZonePx = currentDeadZonePx,
                        minVelocityPxPerSec = currentMinVelocityPxPerSec,
                        startedAtTop = startedAtTop,
                        everScrolled = everScrolled,
                        enabled = currentEnabled,
                    )
                ) {
                    currentOnDismiss()
                }
            }
        }
    }
}
