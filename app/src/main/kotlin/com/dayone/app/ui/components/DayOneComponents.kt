package com.dayone.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingFlat
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dayone.app.domain.model.HeightDeltaSummary
import com.dayone.app.domain.model.WeightDeltaSummary
import com.dayone.app.ui.theme.DayOneMotion
import com.dayone.app.ui.theme.dayOneColors
import com.dayone.app.ui.theme.performConfirm
import com.dayone.app.ui.theme.performToggle
import com.dayone.app.ui.theme.resolveDayOnePrimaryCtaStyle
import com.dayone.app.ui.theme.tabularNumbers

/**
 * Shared primary CTA [ButtonColors] bridging dark mode to [com.dayone.app.ui.theme.BrandNavy]
 * with [com.dayone.app.ui.theme.BrandOnNavy] text, while preserving light mode colors.
 */
@Composable
fun dayOnePrimaryCtaButtonColors(): ButtonColors {
    val style = resolveDayOnePrimaryCtaStyle(MaterialTheme.dayOneColors.isDark)
    return ButtonDefaults.buttonColors(
        containerColor = style.containerColor,
        contentColor = style.contentColor,
        disabledContainerColor = if (MaterialTheme.dayOneColors.isDark) {
            style.containerColor.copy(alpha = 0.42f)
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
        },
        disabledContentColor = if (MaterialTheme.dayOneColors.isDark) {
            style.contentColor.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        },
    )
}

/**
 * Shared primary CTA [BorderStroke] applying a crisp [com.dayone.app.ui.theme.BrandGold] outline
 * in dark mode (matching the Welcome screen), or `null` in light mode.
 */
@Composable
fun dayOnePrimaryCtaBorder(enabled: Boolean = true): BorderStroke? {
    val style = resolveDayOnePrimaryCtaStyle(MaterialTheme.dayOneColors.isDark)
    val borderColor = style.borderColor ?: return null
    return BorderStroke(
        width = style.borderWidth,
        color = if (enabled) borderColor else borderColor.copy(alpha = 0.38f),
    )
}

/** Rounded bordered card container used across DayOne dashboard and entry sections. */
@Composable
fun DayOneSectionCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(
            0.75.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(content = content)
    }
}

@Composable
fun DayOneFeedbackBanner(
    text: String,
    isError: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    dismissLabel: String? = null,
) {
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.tertiaryContainer
    }
    val contentColor = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onTertiaryContainer
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (isError) Icons.Rounded.WarningAmber else Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = contentColor,
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
                color = contentColor,
                modifier = Modifier.weight(1f),
            )
            if (dismissLabel == null) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Κλείσιμο",
                        tint = contentColor,
                        modifier = Modifier.size(18.dp),
                    )
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text(
                        text = dismissLabel,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
fun CompactIconButton(
    onClick: () -> Unit,
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .size(width = width, height = height)
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/**
 * Primary check action button with warm-amber emphasis for unsaved changes, calm sage confirmation
 * once saved, invariant layout bounds, tactile press motion, and confirm haptic feedback.
 */
@Composable
fun DayOneConfirmIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "Αποθήκευση",
    enabled: Boolean = true,
    hasUnsavedChanges: Boolean = true,
    iconSize: Dp = 22.dp,
    shape: Shape = RoundedCornerShape(14.dp),
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.94f else 1f,
        animationSpec = DayOneMotion.pressTween(),
        label = "confirm_icon_btn_scale",
    )
    val ctaStyle = resolveDayOnePrimaryCtaStyle(MaterialTheme.dayOneColors.isDark)
    val containerColor by animateColorAsState(
        targetValue = when {
            !enabled && hasUnsavedChanges -> ctaStyle.containerColor.copy(alpha = 0.38f)
            !enabled -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.50f)
            hasUnsavedChanges -> ctaStyle.containerColor
            else -> MaterialTheme.colorScheme.tertiaryContainer
        },
        animationSpec = DayOneMotion.fastTween(),
        label = "confirm_icon_btn_bg",
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            !enabled && hasUnsavedChanges -> ctaStyle.contentColor.copy(alpha = 0.72f)
            !enabled -> MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.50f)
            hasUnsavedChanges -> ctaStyle.contentColor
            else -> MaterialTheme.colorScheme.onTertiaryContainer
        },
        animationSpec = DayOneMotion.fastTween(),
        label = "confirm_icon_btn_fg",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            !enabled -> ctaStyle.borderColor?.copy(alpha = 0.38f)
                ?: MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            hasUnsavedChanges -> ctaStyle.borderColor
                ?: MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
            else -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)
        },
        animationSpec = DayOneMotion.fastTween(),
        label = "confirm_icon_btn_border",
    )
    val borderWidth = if (hasUnsavedChanges && ctaStyle.borderColor != null) {
        ctaStyle.borderWidth
    } else {
        1.dp
    }
    val shadowElevation by animateDpAsState(
        targetValue = if (enabled && hasUnsavedChanges && !MaterialTheme.dayOneColors.isDark) 2.dp else 0.dp,
        animationSpec = DayOneMotion.fastTween(),
        label = "confirm_icon_btn_elevation",
    )
    val stateLabel = if (hasUnsavedChanges) "Μη αποθηκευμένες αλλαγές" else "Αποθηκευμένο"

    // Use non-clickable Surface + inner clickable Box so compact sizes avoid forced 48dp M3 expansion
    // and Surface shadowElevation is not clipped by an outer clip modifier.
    Surface(
        shape = shape,
        color = containerColor,
        border = BorderStroke(borderWidth, borderColor),
        shadowElevation = shadowElevation,
        modifier = modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .semantics { stateDescription = stateLabel }
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = {
                        haptic.performConfirm()
                        onClick()
                    },
                ),
        ) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = contentDescription,
                tint = contentColor,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

/**
 * Subtle secondary close/cancel action button with warm border, press motion, and haptic feedback.
 */
@Composable
fun DayOneCancelIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    iconSize: Dp = 20.dp,
    shape: Shape = RoundedCornerShape(14.dp),
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.94f else 1f,
        animationSpec = DayOneMotion.pressTween(),
        label = "cancel_icon_btn_scale",
    )
    val contentColor = if (enabled) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    }

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            0.75.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
        ),
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = {
                    haptic.performToggle(false)
                    onClick()
                },
            ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = contentDescription,
                tint = contentColor,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

/**
 * Single-line text that steps down font size between [minFontSize] and [maxFontSize] before
 * ellipsizing, preventing awkward wrapping on narrow top bars and summary cards.
 */
@Composable
fun AutoSizeSingleLineText(
    text: String,
    style: TextStyle,
    minFontSize: TextUnit,
    maxFontSize: TextUnit,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    stepSize: TextUnit = 0.25.sp,
    overflow: TextOverflow = TextOverflow.Ellipsis,
) {
    val autoSize = remember(minFontSize, maxFontSize, stepSize) {
        TextAutoSize.StepBased(
            minFontSize = minFontSize,
            maxFontSize = maxFontSize,
            stepSize = stepSize,
        )
    }
    Text(
        text = text,
        style = style,
        color = color,
        fontWeight = fontWeight,
        textAlign = textAlign,
        maxLines = 1,
        softWrap = false,
        overflow = overflow,
        autoSize = autoSize,
        modifier = modifier,
    )
}

/**
 * Single-line text that steps down font size between [minFontSize] and [maxFontSize] before
 * ellipsizing, preventing awkward wrapping on narrow top bars and summary cards.
 */
@Composable
fun AutoSizeSingleLineText(
    text: AnnotatedString,
    style: TextStyle,
    minFontSize: TextUnit,
    maxFontSize: TextUnit,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    stepSize: TextUnit = 0.25.sp,
    overflow: TextOverflow = TextOverflow.Ellipsis,
) {
    val autoSize = remember(minFontSize, maxFontSize, stepSize) {
        TextAutoSize.StepBased(
            minFontSize = minFontSize,
            maxFontSize = maxFontSize,
            stepSize = stepSize,
        )
    }
    Text(
        text = text,
        style = style,
        color = color,
        fontWeight = fontWeight,
        textAlign = textAlign,
        maxLines = 1,
        softWrap = false,
        overflow = overflow,
        autoSize = autoSize,
        modifier = modifier,
    )
}

/**
 * Animates visibility of nullable [value] while retaining the last non-null value during the exit
 * animation so banners/bars do not flash empty content while collapsing.
 */
@Composable
fun <T : Any> RetainedAnimatedVisibility(
    value: T?,
    enter: EnterTransition,
    exit: ExitTransition,
    content: @Composable (T) -> Unit,
) {
    var lastValue by remember { mutableStateOf<T?>(null) }
    if (value != null) {
        lastValue = value
    }
    AnimatedVisibility(
        visible = value != null,
        enter = enter,
        exit = exit,
    ) {
        val itemToShow = value ?: lastValue
        if (itemToShow != null) {
            content(itemToShow)
        }
    }
}

fun WeightDeltaSummary.trendIcon(): ImageVector = when {
    primaryDeltaGrams > 0 -> Icons.AutoMirrored.Rounded.TrendingUp
    primaryDeltaGrams < 0 -> Icons.AutoMirrored.Rounded.TrendingDown
    else -> Icons.AutoMirrored.Rounded.TrendingFlat
}

fun HeightDeltaSummary.trendIcon(): ImageVector = when {
    primaryDeltaMm > 0 -> Icons.AutoMirrored.Rounded.TrendingUp
    primaryDeltaMm < 0 -> Icons.AutoMirrored.Rounded.TrendingDown
    else -> Icons.AutoMirrored.Rounded.TrendingFlat
}
