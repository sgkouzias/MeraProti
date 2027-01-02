package com.dayone.app.ui.calendar

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.dayone.app.R
import com.dayone.app.ui.components.AutoSizeSingleLineText
import com.dayone.app.ui.components.dayOneHorizontalSweepNavigation
import com.dayone.app.ui.theme.DayOneMotion
import com.dayone.app.ui.theme.NightSunContainer
import com.dayone.app.ui.theme.SunAmber
import com.dayone.app.ui.theme.SunBright
import com.dayone.app.ui.theme.SunContainer
import com.dayone.app.ui.theme.dayOneAnimateContentSize
import com.dayone.app.ui.theme.performSegmentSwitch
import com.dayone.app.ui.theme.performSelectionActivate
import com.dayone.app.ui.theme.performSelectionTick
import com.dayone.app.ui.theme.performToggle
import com.dayone.app.ui.theme.tabularNumbers
import com.dayone.app.ui.util.GreekFormatters
import java.time.LocalDate

internal const val CALENDAR_MONTH_CARD_TAG = "calendar_month_card"

/**
 * Renders the 7-column monthly calendar card with month navigation, unified tap/long-press/drag
 * date selection, and a `pressedDateProvider` closure so tap feedback updates in the graphics
 * layer without recomposing sibling cells.
 */
@Composable
internal fun ClassicMonthlyCalendarCard(
    uiState: CalendarUiState,
    isDarkTheme: Boolean,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onGoToToday: () -> Unit,
    onDayClick: (LocalDate) -> Unit,
    onToggleSelectionMode: () -> Unit,
    onStartSelectionWithDate: (LocalDate) -> Unit,
    onToggleDateSelection: (LocalDate) -> Unit,
    onSetDateSelected: (LocalDate, Boolean) -> Unit,
    onClearSelection: () -> Unit,
    onFutureDateTap: () -> Unit = {},
    metrics: CalendarAdaptiveMetrics = CalendarAdaptiveMetrics.CompactPortraitDefault,
    isActive: Boolean = true,
) {
    val haptic = LocalHapticFeedback.current
    val currentIsSelectionMode by rememberUpdatedState(uiState.isSelectionMode)
    val currentSelectedDates by rememberUpdatedState(uiState.selectedDates)
    val currentToday by rememberUpdatedState(uiState.today)
    val currentOnDayClick by rememberUpdatedState(onDayClick)
    val currentOnStartSelectionWithDate by rememberUpdatedState(onStartSelectionWithDate)
    val currentOnToggleDateSelection by rememberUpdatedState(onToggleDateSelection)
    val currentOnSetDateSelected by rememberUpdatedState(onSetDateSelected)
    val currentOnFutureDateTap by rememberUpdatedState(onFutureDateTap)

    var gridCoords by remember(uiState.displayedMonth) { mutableStateOf<LayoutCoordinates?>(null) }
    val cellCoords = remember(uiState.displayedMonth) { mutableMapOf<LocalDate, LayoutCoordinates>() }
    var pressedDate by remember(uiState.displayedMonth) { mutableStateOf<LocalDate?>(null) }
    var highlightTodayOnReturn by remember { mutableStateOf(false) }

    fun hitTestDate(position: Offset): LocalDate? {
        val grid = gridCoords?.takeIf { it.isAttached } ?: return null
        return cellCoords.entries.firstOrNull { (_, coords) ->
            coords.isAttached && grid.localBoundingBoxOf(coords, clipBounds = false).contains(position)
        }?.key
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            0.75.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isDarkTheme) 0.dp else 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(CALENDAR_MONTH_CARD_TAG)
            // Horizontal month sweep respects the birth-month lower bound (canNavigatePreviousMonth),
            // disables itself during multi-day drag selection or when hidden behind an overlay,
            // protects system edge back gestures, and keeps < / > / Σήμερα controls visible.
            .dayOneHorizontalSweepNavigation(
                enabled = isActive && !uiState.isSelectionMode,
                canSwipePrevious = uiState.canNavigatePreviousMonth,
                canSwipeNext = true,
                onSwipePrevious = {
                    if (uiState.canNavigatePreviousMonth) {
                        haptic.performSelectionTick()
                        highlightTodayOnReturn = false
                        onPreviousMonth()
                    }
                },
                onSwipeNext = {
                    haptic.performSelectionTick()
                    highlightTodayOnReturn = false
                    onNextMonth()
                },
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .dayOneAnimateContentSize(),
        ) {
            // Classic calendar top banner
            CalendarMonthNavigationHeader(
                monthLabel = uiState.monthYearLabel,
                showTodayAction = uiState.showTodayAction,
                canNavigatePreviousMonth = uiState.canNavigatePreviousMonth,
                isDarkTheme = isDarkTheme,
                onPreviousMonth = {
                    if (uiState.canNavigatePreviousMonth) {
                        haptic.performSelectionTick()
                        highlightTodayOnReturn = false
                        onPreviousMonth()
                    }
                },
                onNextMonth = {
                    haptic.performSelectionTick()
                    highlightTodayOnReturn = false
                    onNextMonth()
                },
                onJumpToToday = {
                    haptic.performSegmentSwitch()
                    highlightTodayOnReturn = true
                    onGoToToday()
                },
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                thickness = 0.75.dp,
            )

            // Weekday header row (Monday to Sunday)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                GreekFormatters.weekdayShortHeaders.forEachIndexed { index, label ->
                    val isWeekend = index >= 5
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = metrics.weekdayHeaderVerticalPadding),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = metrics.weekdayHeaderFontSize,
                                lineHeight = (metrics.weekdayHeaderFontSize.value * 1.35f).sp,
                            ),
                            fontWeight = if (isWeekend) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (isWeekend) {
                                if (isDarkTheme) SunBright else SunAmber
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                thickness = 0.75.dp,
            )

            // Classic paper-style 7-column day grid with unified tap / long-press / drag selection
            val weeks = remember(uiState.cells) { uiState.cells.chunked(7) }
            val baseDensity = LocalDensity.current
            val effectiveCellFontScale = metrics.effectiveCellFontScale(baseDensity.fontScale)
            val cellGridDensity = remember(baseDensity.density, effectiveCellFontScale) {
                Density(density = baseDensity.density, fontScale = effectiveCellFontScale)
            }
            val minRowHeight = metrics.effectiveMinCellHeight(baseDensity.fontScale)
            val pressedDateProvider = remember(uiState.displayedMonth) { { pressedDate } }
            val onTodayHighlightConsumed = remember { { highlightTodayOnReturn = false } }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { gridCoords = it }
                    .pointerInput(uiState.displayedMonth) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val startDate = hitTestDate(down.position) ?: return@awaitEachGesture
                            val touchSlop = viewConfiguration.touchSlop

                            if (startDate.isAfter(currentToday)) {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        if (!change.isConsumed &&
                                            (change.position - down.position).getDistance() <= touchSlop
                                        ) {
                                            change.consume()
                                            currentOnFutureDateTap()
                                        }
                                        break
                                    }
                                    if ((change.position - down.position).getDistance() > touchSlop) {
                                        break
                                    }
                                }
                                return@awaitEachGesture
                            }

                            try {
                                pressedDate = startDate
                                if (!currentIsSelectionMode) {
                                    var pointerUpBeforeTimeout = false
                                    var movedPastSlopBeforeTimeout = false
                                    val timedOut = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (!change.pressed) {
                                                if (!movedPastSlopBeforeTimeout && !change.isConsumed) {
                                                    change.consume()
                                                    pointerUpBeforeTimeout = true
                                                }
                                                break
                                            }
                                            if ((change.position - down.position).getDistance() > touchSlop) {
                                                movedPastSlopBeforeTimeout = true
                                                pressedDate = null
                                                break
                                            }
                                        }
                                        false
                                    } ?: true

                                    if (pointerUpBeforeTimeout) {
                                        currentOnDayClick(startDate)
                                        return@awaitEachGesture
                                    }
                                    if (!timedOut || movedPastSlopBeforeTimeout) {
                                        return@awaitEachGesture
                                    }

                                    // Long-press activated selection mode and enables immediate drag selection
                                    haptic.performSelectionActivate()
                                    currentOnStartSelectionWithDate(startDate)
                                    var lastHoveredDate: LocalDate? = startDate

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) {
                                            change.consume()
                                            break
                                        }
                                        change.consume()
                                        val hoveredDate = hitTestDate(change.position)
                                        if (hoveredDate != null &&
                                            hoveredDate != lastHoveredDate &&
                                            !hoveredDate.isAfter(currentToday)
                                        ) {
                                            lastHoveredDate = hoveredDate
                                            pressedDate = hoveredDate
                                            currentOnSetDateSelected(hoveredDate, true)
                                            haptic.performSelectionTick()
                                        }
                                    }
                                } else {
                                    val targetSelected = !currentSelectedDates.contains(startDate)
                                    var isDragging = false
                                    var lastHoveredDate: LocalDate? = null

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) {
                                            if (!isDragging && !change.isConsumed) {
                                                change.consume()
                                                haptic.performSelectionTick()
                                                currentOnToggleDateSelection(startDate)
                                            } else if (isDragging) {
                                                change.consume()
                                            }
                                            break
                                        }
                                        if (!isDragging && (change.position - down.position).getDistance() > touchSlop) {
                                            isDragging = true
                                            lastHoveredDate = startDate
                                            pressedDate = startDate
                                            currentOnSetDateSelected(startDate, targetSelected)
                                            haptic.performSelectionTick()
                                        }
                                        if (isDragging) {
                                            change.consume()
                                            val hoveredDate = hitTestDate(change.position)
                                            if (hoveredDate != null &&
                                                hoveredDate != lastHoveredDate &&
                                                !hoveredDate.isAfter(currentToday)
                                            ) {
                                                lastHoveredDate = hoveredDate
                                                pressedDate = hoveredDate
                                                currentOnSetDateSelected(hoveredDate, targetSelected)
                                                haptic.performSelectionTick()
                                            }
                                        }
                                    }
                                }
                            } finally {
                                pressedDate = null
                            }
                        }
                    },
            ) {
                CompositionLocalProvider(LocalDensity provides cellGridDensity) {
                    weeks.forEachIndexed { weekIndex, weekCells ->
                        key(weekIndex) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min),
                            ) {
                                weekCells.forEachIndexed { dayIndex, cell ->
                                    val cellDate = cell.date
                                    key(cellDate ?: "pad_${weekIndex}_${dayIndex}") {
                                        val cellModifier = remember(cellDate, cellCoords) {
                                            if (cellDate != null) {
                                                Modifier.onGloballyPositioned { coords ->
                                                    cellCoords[cellDate] = coords
                                                }
                                            } else {
                                                Modifier
                                            }
                                        }
                                        val accessibilityClickLabel = when {
                                            cell.isFuture -> "Μη διαθέσιμη μελλοντική ημέρα"
                                            uiState.isSelectionMode && cell.isSelected -> "Αποεπιλογή ημέρας"
                                            uiState.isSelectionMode -> "Επιλογή ημέρας"
                                            else -> "Άνοιγμα ημέρας"
                                        }
                                        val onAccessibilityClick: (() -> Unit)? = cellDate?.let { targetDate ->
                                            {
                                                when {
                                                    cell.isFuture -> currentOnFutureDateTap()
                                                    currentIsSelectionMode -> currentOnToggleDateSelection(targetDate)
                                                    else -> currentOnDayClick(targetDate)
                                                }
                                            }
                                        }
                                        CalendarDayGridCell(
                                            cell = cell,
                                            isDarkTheme = isDarkTheme,
                                            isSelectionMode = uiState.isSelectionMode,
                                            pressedDateProvider = pressedDateProvider,
                                            showRightBorder = dayIndex < 6,
                                            showBottomBorder = weekIndex < weeks.lastIndex,
                                            metrics = metrics,
                                            highlightTodayPulse = cell.isToday && highlightTodayOnReturn,
                                            onTodayHighlightConsumed = onTodayHighlightConsumed,
                                            accessibilityClickLabel = accessibilityClickLabel,
                                            onAccessibilityClick = onAccessibilityClick,
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .heightIn(min = minRowHeight)
                                                .then(cellModifier),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                thickness = 0.75.dp,
            )

            CalendarLegendRow(
                hasDayOneInMonth = uiState.hasDayOneInMonth,
                isDarkTheme = isDarkTheme,
                metrics = metrics,
            )
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                thickness = 0.75.dp,
            )

            val footerBackground by animateColorAsState(
                targetValue = if (uiState.isSelectionMode) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                animationSpec = DayOneMotion.fastTween(),
                label = "selection_footer_bg",
            )
            val footerIconTint by animateColorAsState(
                targetValue = if (uiState.isSelectionMode) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                animationSpec = DayOneMotion.fastTween(),
                label = "selection_footer_icon",
            )
            val footerTextColor by animateColorAsState(
                targetValue = if (uiState.isSelectionMode) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                animationSpec = DayOneMotion.fastTween(),
                label = "selection_footer_text",
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(footerBackground)
                    .clickable {
                        haptic.performToggle(!uiState.isSelectionMode)
                        if (uiState.isSelectionMode) onClearSelection() else onToggleSelectionMode()
                    }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = if (uiState.isSelectionMode) {
                        Icons.Rounded.CheckCircle
                    } else {
                        Icons.Rounded.CheckCircleOutline
                    },
                    contentDescription = null,
                    tint = footerIconTint,
                    modifier = Modifier.size(metrics.footerIconSize),
                )
                AutoSizeSingleLineText(
                    text = if (uiState.isSelectionMode) {
                        "Πατήστε ή σύρετε σε ημέρες"
                    } else {
                        "Παρατεταμένο πάτημα για επιλογή"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Normal,
                        fontSize = metrics.footerMaxFontSize,
                        lineHeight = 1.35.em,
                        letterSpacing = (-0.15).sp,
                    ),
                    color = footerTextColor,
                    minFontSize = 8.5.sp,
                    maxFontSize = metrics.footerMaxFontSize,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                ) {
                    Text(
                        text = if (uiState.isSelectionMode) "Καθαρισμός" else "Επιλογή",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarLegendRow(
    hasDayOneInMonth: Boolean,
    isDarkTheme: Boolean,
    metrics: CalendarAdaptiveMetrics = CalendarAdaptiveMetrics.CompactPortraitDefault,
) {
    val legendBg = if (hasDayOneInMonth) {
        if (isDarkTheme) {
            NightSunContainer.copy(alpha = 0.28f)
        } else {
            SunContainer.copy(alpha = 0.28f)
        }
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val legendLabelStyle = MaterialTheme.typography.labelSmall.copy(
        fontSize = metrics.legendFontSize,
        lineHeight = (metrics.legendFontSize.value * 1.35f).sp,
    )

    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("calendar_legend")
            .background(legendBg)
            .padding(
                horizontal = metrics.legendHorizontalPadding,
                vertical = metrics.legendVerticalPadding,
            ),
        horizontalArrangement = Arrangement.spacedBy(metrics.legendHorizontalSpacing),
        verticalArrangement = Arrangement.spacedBy(metrics.legendVerticalSpacing),
    ) {
        if (hasDayOneInMonth) {
            Row(
                modifier = Modifier.testTag("calendar_legend_day_one"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(metrics.legendItemIconTextGap),
            ) {
                Icon(
                    imageVector = Icons.Rounded.WbSunny,
                    contentDescription = null,
                    tint = if (isDarkTheme) SunBright else SunAmber,
                    modifier = Modifier
                        .size(metrics.legendDayOneIconSize)
                        .testTag("calendar_legend_day_one_icon"),
                )
                Text(
                    text = "Ημέρα γέννησης",
                    style = legendLabelStyle,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        CalendarLegendFeedingItem(
            iconRes = R.drawable.ic_feeding_breast,
            label = "Μητρικός",
            tag = "calendar_legend_breast",
            metrics = metrics,
        )
        CalendarLegendFeedingItem(
            iconRes = R.drawable.ic_feeding_supplement,
            label = "Συμπλήρωμα",
            tag = "calendar_legend_supplement",
            metrics = metrics,
        )
        CalendarLegendFeedingItem(
            iconRes = R.drawable.ic_feeding_mixed,
            label = "Μικτός",
            tag = "calendar_legend_mixed",
            metrics = metrics,
        )
    }
}

@Composable
private fun CalendarLegendFeedingItem(
    iconRes: Int,
    label: String,
    tag: String,
    metrics: CalendarAdaptiveMetrics = CalendarAdaptiveMetrics.CompactPortraitDefault,
) {
    Row(
        modifier = Modifier.testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(metrics.legendItemIconTextGap),
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            tint = Color.Unspecified,
            modifier = Modifier
                .size(metrics.legendFeedingIconSize)
                .testTag("${tag}_icon"),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = metrics.legendFontSize,
                lineHeight = (metrics.legendFontSize.value * 1.35f).sp,
            ),
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CalendarMonthNavigationHeader(
    monthLabel: String,
    showTodayAction: Boolean,
    canNavigatePreviousMonth: Boolean = true,
    isDarkTheme: Boolean,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onJumpToToday: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(
                    alpha = if (isDarkTheme) 0.85f else 0.72f,
                ),
            )
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        IconButton(
            onClick = onPreviousMonth,
            enabled = canNavigatePreviousMonth,
            modifier = Modifier.testTag("calendar_previous_month_button"),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                contentDescription = "Προηγούμενος μήνας",
                tint = if (canNavigatePreviousMonth) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f)
                },
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.weight(1f),
        ) {
            AnimatedContent(
                targetState = monthLabel,
                transitionSpec = {
                    fadeIn(DayOneMotion.fastTween()) togetherWith fadeOut(DayOneMotion.exitTween())
                },
                label = "calendar_month_title",
                modifier = Modifier.fillMaxWidth(),
            ) { label ->
                AutoSizeSingleLineText(
                    text = label,
                    style = MaterialTheme.typography.titleLarge.tabularNumbers(),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    minFontSize = 15.sp,
                    maxFontSize = 20.sp,
                    stepSize = 0.5.sp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            AnimatedVisibility(
                visible = showTodayAction,
                enter = fadeIn(DayOneMotion.fastTween()) + expandVertically(DayOneMotion.fastTween()),
                exit = fadeOut(DayOneMotion.exitTween()) + shrinkVertically(DayOneMotion.exitTween()),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(modifier = Modifier.height(6.dp))
                    TodayJumpChip(
                        isDarkTheme = isDarkTheme,
                        onClick = onJumpToToday,
                    )
                }
            }
        }

        IconButton(
            onClick = onNextMonth,
            modifier = Modifier.testTag("calendar_next_month_button"),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "Επόμενος μήνας",
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun TodayJumpChip(
    isDarkTheme: Boolean,
    onClick: () -> Unit,
) {
    val pillShape = RoundedCornerShape(999.dp)
    Surface(
        shape = pillShape,
        color = MaterialTheme.colorScheme.primaryContainer.copy(
            alpha = if (isDarkTheme) 0.78f else 0.85f,
        ),
        border = BorderStroke(
            0.75.dp,
            MaterialTheme.colorScheme.primary.copy(
                alpha = if (isDarkTheme) 0.45f else 0.35f,
            ),
        ),
        modifier = Modifier
            .heightIn(min = 32.dp)
            .clip(pillShape)
            .clickable(
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Today,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = "Σήμερα",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
            )
        }
    }
}
