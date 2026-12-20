package com.dayone.app.ui.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import com.dayone.app.R
import kotlin.math.roundToInt

/** Sizing and subtlety specification for the small header logo rendered on summary PNG cards. */
data class SummaryLogoSpec(
    val sizePx: Int,
    val alpha: Int,
    val badgePaddingPx: Int,
)

/** Destination bounds used to draw a logo drawable with preserved aspect ratio inside a square. */
data class LogoBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
)

/**
 * Safely loads and scales the app logo for off-UI-thread Canvas rendering on daily summary cards.
 *
 * Keeps the header logo subtle (~6.5% of card width, alpha ~0.89) and falls back across drawable
 * and launcher mipmap resources (including adaptive icons and vectors without intrinsic bounds).
 */
object SummaryCardLogoLoader {

    const val LOGO_WIDTH_RATIO = 0.065f
    const val MIN_LOGO_SIZE_PX = 32
    const val MAX_LOGO_SIZE_PX = 80
    const val SUBTLE_LOGO_ALPHA = 226

    /** Computes subtle logo size (~6.5% of card width), alpha (~0.89), and chip padding. */
    fun computeSubtleLogoSpec(cardWidthPx: Int): SummaryLogoSpec {
        val sizePx = (cardWidthPx.coerceAtLeast(1) * LOGO_WIDTH_RATIO)
            .roundToInt()
            .coerceIn(MIN_LOGO_SIZE_PX, MAX_LOGO_SIZE_PX)
        val badgePaddingPx = (sizePx * 0.14f).roundToInt().coerceAtLeast(4)
        return SummaryLogoSpec(
            sizePx = sizePx,
            alpha = SUBTLE_LOGO_ALPHA,
            badgePaddingPx = badgePaddingPx,
        )
    }

    /** Returns unique positive resource IDs preserving priority order. */
    fun resolveLogoResourceCandidates(
        primaryResId: Int,
        fallbackResIds: List<Int>,
    ): List<Int> = buildList {
        add(primaryResId)
        addAll(fallbackResIds)
    }.filter { it > 0 }.distinct()

    /** Invokes [loader] across [candidateIds], skipping failures/nulls and returning the first hit. */
    fun <T> loadFirstAvailableLogo(
        candidateIds: List<Int>,
        loader: (Int) -> T?,
    ): T? {
        for (resId in candidateIds) {
            val loaded = runCatching { loader(resId) }.getOrNull()
            if (loaded != null) return loaded
        }
        return null
    }

    /**
     * Computes centered aspect-fit bounds inside `[0..targetSizePx]`.
     *
     * Drawables with non-positive intrinsic sizes (e.g. adaptive icons or unsized vectors) fill
     * the full square target bounds.
     */
    fun computeAspectFitBounds(
        intrinsicWidth: Int,
        intrinsicHeight: Int,
        targetSizePx: Int,
    ): LogoBounds {
        val safeTarget = targetSizePx.coerceAtLeast(1)
        if (intrinsicWidth <= 0 || intrinsicHeight <= 0) {
            return LogoBounds(0, 0, safeTarget, safeTarget)
        }
        val scale = minOf(
            safeTarget.toFloat() / intrinsicWidth.toFloat(),
            safeTarget.toFloat() / intrinsicHeight.toFloat(),
        )
        val width = (intrinsicWidth * scale).roundToInt().coerceIn(1, safeTarget)
        val height = (intrinsicHeight * scale).roundToInt().coerceIn(1, safeTarget)
        val left = (safeTarget - width) / 2
        val top = (safeTarget - height) / 2
        return LogoBounds(
            left = left,
            top = top,
            right = left + width,
            bottom = top + height,
        )
    }

    /**
     * Loads the header logo into an `ARGB_8888` [Bitmap] safely off the UI thread.
     *
     * Caller owns and should recycle the returned [Bitmap]. Returns `null` if all candidate
     * resources fail to decode/render so the card renderer can draw its vector sun fallback.
     */
    fun loadHeaderLogoBitmap(
        context: Context,
        targetSizePx: Int,
        primaryResId: Int = R.drawable.dayone_sun_badge,
    ): Bitmap? {
        val appContext = context.applicationContext
        val safeTarget = targetSizePx.coerceAtLeast(1)
        val candidates = resolveLogoResourceCandidates(
            primaryResId = primaryResId,
            fallbackResIds = listOf(
                R.mipmap.ic_launcher_round,
                R.mipmap.ic_launcher,
                appContext.applicationInfo.icon,
            ),
        )
        return loadFirstAvailableLogo(candidates) { resId ->
            renderResourceToBitmap(appContext, resId, safeTarget)
        }
    }

    private fun renderResourceToBitmap(
        appContext: Context,
        resId: Int,
        targetSizePx: Int,
    ): Bitmap? {
        val viaDrawable = runCatching {
            val rawDrawable = ContextCompat.getDrawable(appContext, resId) ?: return@runCatching null
            val drawable = runCatching { rawDrawable.mutate() }.getOrDefault(rawDrawable)
            val bitmap = createBitmap(targetSizePx, targetSizePx)
            try {
                val canvas = Canvas(bitmap)
                val bounds = computeAspectFitBounds(
                    intrinsicWidth = drawable.intrinsicWidth,
                    intrinsicHeight = drawable.intrinsicHeight,
                    targetSizePx = targetSizePx,
                )
                drawable.setBounds(bounds.left, bounds.top, bounds.right, bounds.bottom)
                drawable.draw(canvas)
                bitmap
            } catch (t: Throwable) {
                bitmap.recycle()
                throw t
            }
        }.getOrNull()

        if (viaDrawable != null) return viaDrawable

        return runCatching {
            val decoded = BitmapFactory.decodeResource(appContext.resources, resId)
                ?: return@runCatching null
            val bitmap = createBitmap(targetSizePx, targetSizePx)
            try {
                val canvas = Canvas(bitmap)
                val bounds = computeAspectFitBounds(decoded.width, decoded.height, targetSizePx)
                val destRect = Rect(bounds.left, bounds.top, bounds.right, bounds.bottom)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(decoded, null, destRect, paint)
                bitmap
            } catch (t: Throwable) {
                bitmap.recycle()
                throw t
            } finally {
                if (!decoded.isRecycled) {
                    decoded.recycle()
                }
            }
        }.getOrNull()
    }
}
