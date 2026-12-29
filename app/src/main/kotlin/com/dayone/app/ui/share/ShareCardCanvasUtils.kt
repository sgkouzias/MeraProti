package com.dayone.app.ui.share

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import com.dayone.app.ui.theme.CreamOutlineVariant
import com.dayone.app.ui.theme.CreamSurface
import com.dayone.app.ui.theme.CreamSurfaceLow
import com.dayone.app.ui.theme.SunAmber
import com.dayone.app.ui.theme.SunContainer
import com.dayone.app.ui.theme.SunGold
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal const val SHARE_CARD_OUTER_MARGIN = 44f
internal const val SHARE_CARD_PADDING = 52f
internal const val SHARE_CARD_CORNER_RADIUS = 40f

internal fun shareCardTextPaint(sizePx: Float, color: Int, typeface: Typeface): TextPaint =
    TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sizePx
        this.color = color
        this.typeface = typeface
    }

internal fun buildShareStaticLayout(
    text: String,
    paint: TextPaint,
    widthPx: Int,
    lineSpacingMultiplier: Float,
    alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
): StaticLayout = StaticLayout.Builder
    .obtain(text, 0, text.length, paint, widthPx.coerceAtLeast(1))
    .setAlignment(alignment)
    .setLineSpacing(0f, lineSpacingMultiplier)
    .setIncludePad(false)
    .build()

internal fun drawShareStaticLayout(canvas: Canvas, layout: StaticLayout, x: Float, y: Float) {
    canvas.withTranslation(x, y) {
        layout.draw(this)
    }
}

internal fun shareTextLineHeight(paint: Paint): Float {
    val fm = paint.fontMetrics
    return fm.descent - fm.ascent
}

internal fun shareTextBaselineFromTop(topY: Float, paint: Paint): Float =
    topY - paint.fontMetrics.ascent

internal fun shareTextCenteredBaseline(centerY: Float, paint: Paint): Float {
    val fm = paint.fontMetrics
    return centerY - (fm.ascent + fm.descent) / 2f
}

internal fun drawShareSunSymbol(
    canvas: Canvas,
    centerX: Float,
    centerY: Float,
    coreRadius: Float,
    rayInnerRadius: Float,
    rayOuterRadius: Float,
    color: Int,
) {
    val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = color
    }
    val rayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.6f
        strokeCap = Paint.Cap.ROUND
        this.color = color
    }
    canvas.drawCircle(centerX, centerY, coreRadius, corePaint)
    for (i in 0 until 8) {
        val angle = i * (PI / 4.0)
        val cosA = cos(angle).toFloat()
        val sinA = sin(angle).toFloat()
        canvas.drawLine(
            centerX + cosA * rayInnerRadius,
            centerY + sinA * rayInnerRadius,
            centerX + cosA * rayOuterRadius,
            centerY + sinA * rayOuterRadius,
            rayPaint,
        )
    }
}

/**
 * Draws the shared warm-linen backdrop, outer rounded card, subtle circular logo badge (falling
 * back to [drawShareSunSymbol] when [logoBitmap] is null), `"Μέρα Πρώτη"` brand wordmark, right
 * sun-icon pill for [pillLabel], and the subtle header divider.
 *
 * Returns the vertical cursor position directly below [dividerGapBottom].
 */
internal fun drawShareCardFrameAndHeader(
    canvas: Canvas,
    width: Int,
    cardHeight: Float,
    contentLeft: Float,
    contentWidth: Int,
    badgeDiameter: Float,
    headerRowHeight: Float,
    dividerGapTop: Float,
    dividerGapBottom: Float,
    logoSpec: SummaryLogoSpec,
    logoBitmap: Bitmap?,
    brandMeraPaint: TextPaint,
    brandProtiPaint: TextPaint,
    pillTextPaint: TextPaint,
    pillLabel: String,
    fillPaint: Paint,
    strokePaint: Paint,
): Float {
    canvas.drawColor(CreamSurfaceLow.toArgb())

    val cardRect = RectF(
        SHARE_CARD_OUTER_MARGIN,
        SHARE_CARD_OUTER_MARGIN,
        width - SHARE_CARD_OUTER_MARGIN,
        SHARE_CARD_OUTER_MARGIN + cardHeight,
    )
    fillPaint.color = CreamSurface.toArgb()
    canvas.drawRoundRect(cardRect, SHARE_CARD_CORNER_RADIUS, SHARE_CARD_CORNER_RADIUS, fillPaint)
    canvas.drawRoundRect(cardRect, SHARE_CARD_CORNER_RADIUS, SHARE_CARD_CORNER_RADIUS, strokePaint)

    var y = SHARE_CARD_OUTER_MARGIN + SHARE_CARD_PADDING
    val headerCenterY = y + headerRowHeight / 2f

    // Subtle header badge + app logo
    val badgeRadius = badgeDiameter / 2f
    val badgeCenterX = contentLeft + badgeRadius
    fillPaint.color = SunContainer.copy(alpha = 0.65f).toArgb()
    canvas.drawCircle(badgeCenterX, headerCenterY, badgeRadius, fillPaint)
    strokePaint.strokeWidth = 1.5f
    strokePaint.color = SunGold.copy(alpha = 0.55f).toArgb()
    canvas.drawCircle(badgeCenterX, headerCenterY, badgeRadius, strokePaint)

    val logoRadius = logoSpec.sizePx / 2f
    if (logoBitmap != null) {
        val clipPath = Path().apply {
            addCircle(badgeCenterX, headerCenterY, logoRadius, Path.Direction.CW)
        }
        val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = logoSpec.alpha
        }
        val destRect = Rect(
            (badgeCenterX - logoRadius).roundToInt(),
            (headerCenterY - logoRadius).roundToInt(),
            (badgeCenterX + logoRadius).roundToInt(),
            (headerCenterY + logoRadius).roundToInt(),
        )
        canvas.withClip(clipPath) {
            drawBitmap(logoBitmap, null, destRect, logoPaint)
        }
    } else {
        drawShareSunSymbol(
            canvas = canvas,
            centerX = badgeCenterX,
            centerY = headerCenterY,
            coreRadius = logoRadius * 0.42f,
            rayInnerRadius = logoRadius * 0.58f,
            rayOuterRadius = logoRadius * 0.80f,
            color = SunAmber.copy(alpha = 0.82f).toArgb(),
        )
    }

    val brandX = contentLeft + badgeDiameter + 18f
    val brandBaseline = shareTextCenteredBaseline(headerCenterY, brandMeraPaint)
    val meraPart = "Μέρα "
    canvas.drawText(meraPart, brandX, brandBaseline, brandMeraPaint)
    canvas.drawText("Πρώτη", brandX + brandMeraPaint.measureText(meraPart), brandBaseline, brandProtiPaint)

    // Right pill with crisp sun symbol
    val pillPaddingH = 22f
    val pillHeight = 52f
    val sunRadius = 8.5f
    val sunToTextGap = 14f
    val pillTextWidth = pillTextPaint.measureText(pillLabel)
    val sunVisualWidth = (sunRadius + 6f) * 2f
    val pillWidth = pillPaddingH * 2f + sunVisualWidth + sunToTextGap + pillTextWidth
    val pillRect = RectF(
        contentLeft + contentWidth - pillWidth,
        headerCenterY - pillHeight / 2f,
        contentLeft + contentWidth,
        headerCenterY + pillHeight / 2f,
    )
    fillPaint.color = SunContainer.copy(alpha = 0.82f).toArgb()
    canvas.drawRoundRect(pillRect, pillHeight / 2f, pillHeight / 2f, fillPaint)

    drawShareSunSymbol(
        canvas = canvas,
        centerX = pillRect.left + pillPaddingH + sunVisualWidth / 2f,
        centerY = headerCenterY,
        coreRadius = 6.2f,
        rayInnerRadius = 9.5f,
        rayOuterRadius = 13.0f,
        color = SunAmber.toArgb(),
    )
    canvas.drawText(
        pillLabel,
        pillRect.left + pillPaddingH + sunVisualWidth + sunToTextGap,
        shareTextCenteredBaseline(headerCenterY, pillTextPaint),
        pillTextPaint,
    )

    // Subtle header divider
    y += headerRowHeight + dividerGapTop
    strokePaint.strokeWidth = 1.5f
    strokePaint.color = CreamOutlineVariant.toArgb()
    canvas.drawLine(contentLeft, y, contentLeft + contentWidth, y, strokePaint)
    return y + dividerGapBottom
}
