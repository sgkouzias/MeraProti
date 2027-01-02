package com.dayone.app.ui.dayentry

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.dayone.app.ui.components.AutoSizeSingleLineText
import com.dayone.app.ui.theme.dayOneColors
import com.dayone.app.ui.theme.resolveDayOneInfoBannerStyle
import com.dayone.app.ui.theme.styleWeightDelta
import com.dayone.app.ui.theme.tabularNumbers

/**
 * Neutral/navy-slate banner displaying a carried-forward measurement notice (weight or height)
 * with a subtle border and accessible contrast instead of heavy green filled cards.
 */
@Composable
internal fun PreviousMeasurementInfoBanner(
    title: String,
    body: AnnotatedString,
    modifier: Modifier = Modifier,
) {
    val style = resolveDayOneInfoBannerStyle(MaterialTheme.dayOneColors.isDark)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = style.containerColor,
        border = BorderStroke(1.dp, style.borderColor),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = style.iconTint,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge.tabularNumbers(),
                    color = style.contentColor,
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
                    color = style.contentColor,
                )
            }
        }
    }
}

@Composable
internal fun PreviousMeasurementInfoBanner(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    PreviousMeasurementInfoBanner(
        title = title,
        body = remember(body) { AnnotatedString(body) },
        modifier = modifier,
    )
}

/**
 * Neutral/navy-slate delta summary pill for saved daily measurements (weight or height),
 * applying semantic hue strictly to the trend icon rather than filling the entire pill.
 */
@Composable
internal fun MeasurementDeltaBanner(
    icon: ImageVector,
    deltaLabel: String,
    iconTint: Color,
    modifier: Modifier = Modifier,
) {
    val style = resolveDayOneInfoBannerStyle(MaterialTheme.dayOneColors.isDark)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = style.containerColor,
        border = BorderStroke(0.75.dp, style.borderColor),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(16.dp),
            )
            val styledDelta = remember(deltaLabel) {
                styleWeightDelta(deltaLabel)
            }
            AutoSizeSingleLineText(
                text = styledDelta,
                style = MaterialTheme.typography.labelMedium.tabularNumbers().copy(
                    lineHeight = 1.35.em,
                ),
                color = style.contentColor,
                minFontSize = 9.5.sp,
                maxFontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * Shared auto-sizing destructive text button for clearing today's saved weight or height entry.
 */
@Composable
internal fun ClearMeasurementButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clearButtonAutoSize = remember {
        TextAutoSize.StepBased(
            minFontSize = 11.sp,
            maxFontSize = 14.sp,
            stepSize = 0.5.sp,
        )
    }

    TextButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.DeleteOutline,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                lineHeight = 1.35.em,
            ),
            maxLines = 2,
            softWrap = true,
            overflow = TextOverflow.Ellipsis,
            autoSize = clearButtonAutoSize,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}
