package com.dayone.app.ui.dayentry

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.dayone.app.ui.components.AutoSizeSingleLineText
import com.dayone.app.ui.components.DayOneSectionCard
import com.dayone.app.ui.components.RetainedAnimatedVisibility
import com.dayone.app.ui.theme.DayOneMotion
import com.dayone.app.ui.theme.buildMetricValueUnit
import com.dayone.app.ui.theme.dayOneAnimateContentSize
import com.dayone.app.ui.theme.dayOneColors
import com.dayone.app.ui.theme.performSelectionTick
import com.dayone.app.ui.theme.resolveDayOneFeedbackBannerStyle
import com.dayone.app.ui.theme.styleLeadingMetric
import com.dayone.app.ui.theme.tabularNumbers

/**
 * Displays derived single-line breast-milk status (`✓` / `✕`), compact daily supplement total
 * badge on the same [Row], and optional per-feeding supplement KPI summary.
 */
@Composable
internal fun MilkAndSupplementSection(
    hasBreastMilk: Boolean,
    dailySupplementTotalMl: Int,
    supplementPerFeedingSummary: String?,
) {
    DayOneSectionCard {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .dayOneAnimateContentSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Μητρικός θηλασμός & Συμπλήρωμα",
                style = MaterialTheme.typography.titleMedium,
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Μητρικός θηλασμός",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    AnimatedContent(
                        targetState = hasBreastMilk,
                        transitionSpec = {
                            fadeIn(DayOneMotion.fastTween()) togetherWith fadeOut(DayOneMotion.exitTween())
                        },
                        label = "breast_milk_status",
                    ) { recorded ->
                        val successStyle = resolveDayOneFeedbackBannerStyle(
                            isDarkTheme = MaterialTheme.dayOneColors.isDark,
                            isError = false,
                        )
                        val containerColor = if (recorded) {
                            successStyle.containerColor
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                        val contentColor = if (recorded) {
                            successStyle.iconTint
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        val border = if (recorded) {
                            BorderStroke(1.dp, successStyle.borderColor)
                        } else {
                            null
                        }
                        val statusDescription = if (recorded) {
                            "Μητρικός θηλασμός: Καταγράφηκε (αυτόματα από τα γεύματα ημέρας)"
                        } else {
                            "Μητρικός θηλασμός: Δεν καταγράφηκε (αυτόματα από τα γεύματα ημέρας)"
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = containerColor,
                            border = border,
                            modifier = Modifier
                                .size(30.dp)
                                .semantics(mergeDescendants = true) {},
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (recorded) Icons.Rounded.Check else Icons.Rounded.Close,
                                    contentDescription = statusDescription,
                                    tint = contentColor,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Σύνολο συμπληρώματος",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.dayOneColors.supplementContainer,
                    ) {
                        val styledTotal = remember(dailySupplementTotalMl) {
                            buildMetricValueUnit(
                                value = dailySupplementTotalMl.toString(),
                                unit = "ml",
                                valueWeight = FontWeight.Bold,
                                unitWeight = FontWeight.Normal,
                            )
                        }
                        Text(
                            text = styledTotal,
                            style = MaterialTheme.typography.titleMedium.tabularNumbers(),
                            color = MaterialTheme.dayOneColors.onSupplementContainer,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            RetainedAnimatedVisibility(
                value = supplementPerFeedingSummary,
                enter = fadeIn(DayOneMotion.mediumTween()) + expandVertically(DayOneMotion.mediumTween()),
                exit = fadeOut(DayOneMotion.exitTween()) + shrinkVertically(DayOneMotion.exitTween()),
            ) { summaryText ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.dayOneColors.supplementPerFeedingContainer.copy(alpha = 0.85f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val styledSummary = remember(summaryText) {
                        styleLeadingMetric(
                            text = summaryText,
                            valueWeight = FontWeight.Bold,
                            unitWeight = FontWeight.Medium,
                        )
                    }
                    AutoSizeSingleLineText(
                        text = styledSummary,
                        style = MaterialTheme.typography.bodyMedium.tabularNumbers().copy(
                            lineHeight = 1.35.em,
                        ),
                        color = MaterialTheme.dayOneColors.onSupplementPerFeedingContainer,
                        textAlign = TextAlign.Center,
                        minFontSize = 9.5.sp,
                        maxFontSize = 14.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                    )
                }
            }
        }
    }
}

internal const val STOOL_GAP_WARNING_BANNER_TAG = "stool_gap_warning_banner"
internal const val STOOL_GAP_WARNING_TEXT_TAG = "stool_gap_warning_text"

internal fun diaperCountStateDescription(count: Int): String =
    if (count > 0) "Έγινε αλλαγή ($count)" else "Καμία καταχώρηση"

@Composable
internal fun DiapersSection(
    urineCount: Int,
    stoolCount: Int,
    onUrineCountChange: (Int) -> Unit,
    onStoolCountChange: (Int) -> Unit,
    stoolGapWarningMessage: String? = null,
    isViewOnly: Boolean = false,
) {
    DayOneSectionCard {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .dayOneAnimateContentSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Πάνες (Ούρηση & Κένωση)",
                style = MaterialTheme.typography.titleMedium,
            )

            DiaperCounterRow(
                label = "Ούρηση",
                count = urineCount,
                accentContainer = MaterialTheme.dayOneColors.urineContainer,
                onAccentContainer = MaterialTheme.dayOneColors.onUrineContainer,
                isViewOnly = isViewOnly,
                onDecrement = { onUrineCountChange((urineCount - 1).coerceAtLeast(0)) },
                onIncrement = { onUrineCountChange(urineCount + 1) },
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
            )

            DiaperCounterRow(
                label = "Κένωση",
                count = stoolCount,
                accentContainer = MaterialTheme.dayOneColors.stoolContainer,
                onAccentContainer = MaterialTheme.dayOneColors.onStoolContainer,
                isViewOnly = isViewOnly,
                onDecrement = { onStoolCountChange((stoolCount - 1).coerceAtLeast(0)) },
                onIncrement = { onStoolCountChange(stoolCount + 1) },
            )

            RetainedAnimatedVisibility(
                value = stoolGapWarningMessage,
                enter = fadeIn(DayOneMotion.mediumTween()) + expandVertically(DayOneMotion.mediumTween()),
                exit = fadeOut(DayOneMotion.exitTween()) + shrinkVertically(DayOneMotion.exitTween()),
            ) { warningMessage ->
                StoolGapWarningBanner(message = warningMessage)
            }
        }
    }
}

@Composable
internal fun StoolGapWarningBanner(
    message: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.dayOneColors
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.warningContainer,
        border = BorderStroke(0.75.dp, colors.warningBorder.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag(STOOL_GAP_WARNING_BANNER_TAG),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = colors.onWarningContainer,
                modifier = Modifier.size(18.dp),
            )
            AutoSizeSingleLineText(
                text = message,
                style = MaterialTheme.typography.bodySmall.tabularNumbers().copy(
                    fontWeight = FontWeight.Medium,
                    lineHeight = 1.35.em,
                ),
                color = colors.onWarningContainer,
                minFontSize = 7.sp,
                maxFontSize = 13.sp,
                stepSize = 0.25.sp,
                modifier = Modifier
                    .weight(1f)
                    .testTag(STOOL_GAP_WARNING_TEXT_TAG),
            )
        }
    }
}

@Composable
private fun DiaperCounterRow(
    label: String,
    count: Int,
    accentContainer: Color,
    onAccentContainer: Color,
    isViewOnly: Boolean,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
) {
    val statusDescription = diaperCountStateDescription(count)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        val haptic = LocalHapticFeedback.current
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .semantics(mergeDescendants = true) {
                    stateDescription = statusDescription
                }
                .padding(start = 4.dp, end = 8.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (count > 0) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 2,
                softWrap = true,
                overflow = TextOverflow.Ellipsis,
            )
        }

        val decInteraction = remember { MutableInteractionSource() }
        val incInteraction = remember { MutableInteractionSource() }
        val decPressed by decInteraction.collectIsPressedAsState()
        val incPressed by incInteraction.collectIsPressedAsState()
        val decScale by animateFloatAsState(
            targetValue = if (decPressed) 0.92f else 1f,
            animationSpec = DayOneMotion.pressTween(),
            label = "diaper_dec_scale",
        )
        val incScale by animateFloatAsState(
            targetValue = if (incPressed) 0.92f else 1f,
            animationSpec = DayOneMotion.pressTween(),
            label = "diaper_inc_scale",
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                onClick = {
                    haptic.performSelectionTick()
                    onDecrement()
                },
                enabled = !isViewOnly && count > 0,
                interactionSource = decInteraction,
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .size(48.dp)
                    .graphicsLayer {
                        scaleX = decScale
                        scaleY = decScale
                        alpha = if (isViewOnly) 0.35f else 1f
                    },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Remove,
                        contentDescription = "Μείωση $label",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            AnimatedContent(
                targetState = count,
                transitionSpec = {
                    fadeIn(DayOneMotion.fastTween()) togetherWith fadeOut(DayOneMotion.exitTween())
                },
                label = "diaper_count",
                modifier = Modifier.widthIn(min = 32.dp),
            ) { animatedCount ->
                val animatedStatusDescription = diaperCountStateDescription(animatedCount)
                Text(
                    text = animatedCount.toString(),
                    style = MaterialTheme.typography.titleMedium.tabularNumbers().copy(
                        fontWeight = FontWeight.Bold,
                    ),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .widthIn(min = 32.dp)
                        .semantics {
                            contentDescription = "Πλήθος $label: $animatedCount"
                            stateDescription = animatedStatusDescription
                        },
                )
            }
            Surface(
                onClick = {
                    haptic.performSelectionTick()
                    onIncrement()
                },
                enabled = !isViewOnly,
                interactionSource = incInteraction,
                shape = RoundedCornerShape(12.dp),
                color = accentContainer,
                modifier = Modifier
                    .size(48.dp)
                    .graphicsLayer {
                        scaleX = incScale
                        scaleY = incScale
                        alpha = if (isViewOnly) 0.35f else 1f
                    },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Αύξηση $label",
                        tint = onAccentContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
