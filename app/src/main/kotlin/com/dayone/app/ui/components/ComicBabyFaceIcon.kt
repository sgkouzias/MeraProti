package com.dayone.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Monochrome comic baby-face vector icon matching the Μέρα Πρώτη v1.1.4 comic logo artwork
 * (round chubby face, side ears, signature swooping top hair curl, bright comic eyes, and
 * happy smile).
 */
val ComicBabyFaceIcon: ImageVector
    get() {
        val cached = comicBabyFaceIconCache
        if (cached != null) return cached
        return ImageVector.Builder(
            name = "ComicBabyFaceIcon",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        )
            // Round chubby comic baby head outline
            .path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 6.6f)
                curveTo(16.2f, 6.6f, 19.2f, 9.5f, 19.2f, 13.3f)
                curveTo(19.2f, 17.2f, 16.1f, 20.0f, 12f, 20.0f)
                curveTo(7.9f, 20.0f, 4.8f, 17.2f, 4.8f, 13.3f)
                curveTo(4.8f, 9.5f, 7.8f, 6.6f, 12f, 6.6f)
                close()
            }
            // Left and right rounded comic ears
            .path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4.85f, 11.7f)
                curveTo(3.4f, 11.7f, 2.9f, 12.6f, 3.0f, 13.5f)
                curveTo(3.1f, 14.5f, 3.9f, 15.1f, 5.05f, 15.0f)
                moveTo(19.15f, 11.7f)
                curveTo(20.6f, 11.7f, 21.1f, 12.6f, 21.0f, 13.5f)
                curveTo(20.9f, 14.5f, 20.1f, 15.1f, 18.95f, 15.0f)
            }
            // Signature swooping top hair curl echoing the logo.png baby tuft
            .path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(10.7f, 6.7f)
                curveTo(10.2f, 4.7f, 11.7f, 3.0f, 13.8f, 3.3f)
                curveTo(12.6f, 4.1f, 12.7f, 5.5f, 14.1f, 6.1f)
            }
            // Bright round comic eyes
            .path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
            ) {
                // Left eye circle centered at (9.4, 12.6), r = 1.05
                moveTo(9.4f, 11.55f)
                arcToRelative(1.05f, 1.05f, 0f, isMoreThanHalf = true, isPositiveArc = true, dx1 = 0f, dy1 = 2.1f)
                arcToRelative(1.05f, 1.05f, 0f, isMoreThanHalf = true, isPositiveArc = true, dx1 = 0f, dy1 = -2.1f)
                close()
                // Right eye circle centered at (14.6, 12.6), r = 1.05
                moveTo(14.6f, 11.55f)
                arcToRelative(1.05f, 1.05f, 0f, isMoreThanHalf = true, isPositiveArc = true, dx1 = 0f, dy1 = 2.1f)
                arcToRelative(1.05f, 1.05f, 0f, isMoreThanHalf = true, isPositiveArc = true, dx1 = 0f, dy1 = -2.1f)
                close()
            }
            // Happy open comic smile
            .path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.65f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(9.2f, 15.2f)
                curveTo(10.0f, 17.5f, 14.0f, 17.5f, 14.8f, 15.2f)
                quadTo(12.0f, 15.8f, 9.2f, 15.2f)
                close()
            }
            .build()
            .also { comicBabyFaceIconCache = it }
    }

private var comicBabyFaceIconCache: ImageVector? = null
