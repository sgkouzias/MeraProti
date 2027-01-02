package com.dayone.app.ui.dayentry

import androidx.activity.compose.BackHandler
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.ui.components.AutoSizeSingleLineText
import com.dayone.app.ui.components.CompactIconButton
import com.dayone.app.ui.components.DayOneConfirmIconButton
import com.dayone.app.ui.components.DayOneFeedbackBanner
import com.dayone.app.ui.components.RetainedAnimatedVisibility
import com.dayone.app.ui.components.SummaryShareDialog
import com.dayone.app.ui.components.dayOneHorizontalSweepNavigation
import com.dayone.app.ui.share.SummarySharePayload
import com.dayone.app.ui.theme.DayOneMotion
import com.dayone.app.ui.theme.SunAmber
import com.dayone.app.ui.theme.SunBright
import com.dayone.app.ui.theme.dayOneColors
import com.dayone.app.ui.theme.dayOneScaffoldWindowInsets
import com.dayone.app.ui.theme.dayOneTopAppBarWindowInsets
import com.dayone.app.ui.theme.performSegmentSwitch
import com.dayone.app.ui.theme.performSelectionTick
import com.dayone.app.ui.theme.resolveDayOneInfoBannerStyle
import com.dayone.app.ui.theme.tabularNumbers
import com.dayone.app.ui.util.GreekFormatters
import java.time.LocalDate

internal const val DAY_ENTRY_FEEDBACK_BANNER_TAG = "day_entry_feedback_banner"
internal const val DAY_ENTRY_SAVE_BUTTON_TAG = "day_entry_save_button"
internal const val DAY_ENTRY_VIEW_ONLY_BUTTON_TAG = "day_entry_view_only_button"
internal const val DAY_ENTRY_VIEW_ONLY_BANNER_TAG = "day_entry_view_only_banner"
internal const val DAY_ENTRY_CONTENT_TAG = "day_entry_content"

/**
 * Daily care entry screen for a single date, hosting feeding slots, breast-milk/supplement summary,
 * diaper counters, weight entry, daily summary sharing, and top-bar Save (`Check`) feedback.
 */
@Composable
fun DayEntryScreen(
    uiState: DayEntryUiState,
    onBack: () -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onOpenAddSlot: () -> Unit,
    onOpenEditSlot: (FeedingSlot) -> Unit,
    onDismissSlotDialog: () -> Unit,
    onSaveSlot: (timeMinutes: Int, type: FeedingType, amountMlRaw: String, note: String) -> Unit,
    onDeleteSlot: (Long) -> Unit,
    onUrineCountChange: (Int) -> Unit,
    onStoolCountChange: (Int) -> Unit,
    onWeightGramsChange: (String) -> Unit,
    onClearTodayWeight: () -> Unit,
    onHeightCmChange: (String) -> Unit = {},
    onClearTodayHeight: () -> Unit = {},
    onSaveRecord: () -> Unit,
    onDismissFeedback: () -> Unit,
    onDismissRecordAlerts: () -> Unit = onDismissFeedback,
    onUndoDeleteSlot: (FeedingSlot) -> Unit = {},
    onDismissUndoDeleteSlot: (Long) -> Unit = {},
    onClearSlotDialogError: () -> Unit = {},
    onToggleViewOnly: () -> Unit = {},
) {
    var showShareDialog by rememberSaveable { mutableStateOf(false) }
    var pendingNavigationAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val layoutDirection = LocalLayoutDirection.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val canSwipeNextDay = uiState.date.isBefore(uiState.today)
    // Allow horizontal day sweep during read-only view_only browsing too, but disable whenever the
    // IME or any modal dialog is open so text entry and validation flows are never disturbed.
    val isDaySweepEnabled = !isImeVisible &&
        !uiState.isSlotDialogOpen &&
        !showShareDialog &&
        pendingNavigationAction == null

    val pendingUndo = uiState.pendingUndoDeletedSlot
    LaunchedEffect(pendingUndo?.eventId, uiState.isViewOnly) {
        if (pendingUndo != null && !uiState.isViewOnly) {
            snackbarHostState.currentSnackbarData?.dismiss()
            val timeText = GreekFormatters.formatTimeMinutes(pendingUndo.slot.timeMinutesOfDay)
            val result = snackbarHostState.showSnackbar(
                message = "Διαγράφηκε τάισμα $timeText",
                actionLabel = "Αναίρεση",
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                onUndoDeleteSlot(pendingUndo.slot)
            } else {
                onDismissUndoDeleteSlot(pendingUndo.eventId)
            }
        }
    }

    fun requestNavigation(action: () -> Unit) {
        if (uiState.hasUnsavedChanges && !uiState.isViewOnly) {
            pendingNavigationAction = action
        } else {
            action()
        }
    }

    BackHandler(enabled = uiState.hasUnsavedChanges && !uiState.isViewOnly) {
        pendingNavigationAction = onBack
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = dayOneScaffoldWindowInsets(),
        snackbarHost = {
            Column(
                modifier = Modifier
                    .consumeWindowInsets(WindowInsets.navigationBars)
                    .imePadding(),
            ) {
                SnackbarHost(hostState = snackbarHostState)
                DayEntryRecordAlertsHost(
                    recordAlertLines = uiState.recordAlertLines,
                    onDismiss = onDismissRecordAlerts,
                )
            }
        },
        topBar = {
            DayEntryTopBar(
                date = uiState.date,
                today = uiState.today,
                isBirthDate = uiState.isBirthDate,
                dayAgeLabel = uiState.dayAgeLabel,
                isBeforeBirthDate = uiState.isBeforeBirthDate,
                hasUnsavedChanges = uiState.hasUnsavedChanges,
                isViewOnly = uiState.isViewOnly,
                windowInsets = dayOneTopAppBarWindowInsets(),
                onBack = { requestNavigation(onBack) },
                onSelectDate = { date -> requestNavigation { onSelectDate(date) } },
                onToggleViewOnly = onToggleViewOnly,
                onOpenSummary = { showShareDialog = true },
                onSaveRecord = onSaveRecord,
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = innerPadding.calculateStartPadding(layoutDirection),
                    top = innerPadding.calculateTopPadding(),
                    end = innerPadding.calculateEndPadding(layoutDirection),
                )
                // Android 15 edge-to-edge guard: consume bottom Scaffold inset before imePadding()
                // so the system navigation bar height is not applied twice when the keyboard opens.
                .consumeWindowInsets(PaddingValues(bottom = innerPadding.calculateBottomPadding()))
                .imePadding()
                .testTag(DAY_ENTRY_CONTENT_TAG)
                // Deliberate horizontal sweep supplements (never replaces) visible < / > / ← buttons.
                // Guards edge-to-edge system back, IME, open dialogs, unsaved weight/height drafts
                // (via requestNavigation), and future dates, while leaving slots free of swipe-to-delete.
                .dayOneHorizontalSweepNavigation(
                    enabled = isDaySweepEnabled,
                    canSwipePrevious = true,
                    canSwipeNext = canSwipeNextDay,
                    onSwipePrevious = {
                        haptic.performSelectionTick()
                        requestNavigation { onSelectDate(uiState.date.minusDays(1)) }
                    },
                    onSwipeNext = {
                        if (canSwipeNextDay) {
                            haptic.performSelectionTick()
                            requestNavigation { onSelectDate(uiState.date.plusDays(1)) }
                        }
                    },
                )
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 16.dp,
                    top = 12.dp,
                    end = 16.dp,
                    bottom = innerPadding.calculateBottomPadding() + 24.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val currentFeedback = when {
                uiState.validationMessage != null -> uiState.validationMessage to true
                uiState.saveFeedbackMessage != null -> uiState.saveFeedbackMessage to false
                else -> null
            }
            RetainedAnimatedVisibility(
                value = currentFeedback,
                enter = fadeIn(DayOneMotion.mediumTween()) + expandVertically(DayOneMotion.mediumTween()),
                exit = fadeOut(DayOneMotion.exitTween()) + shrinkVertically(DayOneMotion.exitTween()),
            ) { feedback ->
                DayOneFeedbackBanner(
                    text = feedback.first,
                    isError = feedback.second,
                    onDismiss = onDismissFeedback,
                    modifier = Modifier.testTag(DAY_ENTRY_FEEDBACK_BANNER_TAG),
                )
            }

            RetainedAnimatedVisibility(
                value = uiState.isViewOnly.takeIf { it },
                enter = fadeIn(DayOneMotion.mediumTween()) + expandVertically(DayOneMotion.mediumTween()),
                exit = fadeOut(DayOneMotion.exitTween()) + shrinkVertically(DayOneMotion.exitTween()),
            ) {
                ViewOnlyStatusBanner(
                    modifier = Modifier.testTag(DAY_ENTRY_VIEW_ONLY_BANNER_TAG),
                )
            }

            FeedingSlotsSection(
                slots = uiState.feedingSlots,
                isViewOnly = uiState.isViewOnly,
                onOpenAddSlot = onOpenAddSlot,
                onOpenEditSlot = onOpenEditSlot,
                onDeleteSlot = onDeleteSlot,
            )

            MilkAndSupplementSection(
                hasBreastMilk = uiState.hasBreastMilk,
                dailySupplementTotalMl = uiState.totalSupplementMl,
                supplementPerFeedingSummary = uiState.supplementPerFeedingInlineSummary,
            )

            DiapersSection(
                urineCount = uiState.urineCount,
                stoolCount = uiState.stoolCount,
                isViewOnly = uiState.isViewOnly,
                onUrineCountChange = onUrineCountChange,
                onStoolCountChange = onStoolCountChange,
                stoolGapWarningMessage = uiState.stoolGapWarningMessage,
            )

            WeightSection(
                uiState = uiState,
                onWeightGramsChange = onWeightGramsChange,
                onClearTodayWeight = onClearTodayWeight,
            )

            HeightSection(
                uiState = uiState,
                onHeightCmChange = onHeightCmChange,
                onClearTodayHeight = onClearTodayHeight,
            )
        }
    }

    if (!uiState.isViewOnly && uiState.isSlotDialogOpen && uiState.editingSlot != null) {
        FeedingSlotDialog(
            initialSlot = uiState.editingSlot,
            existingSlots = uiState.feedingSlots,
            onDismiss = onDismissSlotDialog,
            onConfirm = onSaveSlot,
            externalErrorMessage = uiState.slotDialogError,
            onClearExternalError = onClearSlotDialogError,
        )
    }

    if (showShareDialog) {
        SummaryShareDialog(
            title = "Σύνοψη ημέρας",
            shareSubject = "Μέρα Πρώτη • Σύνοψη ${GreekFormatters.formatShortDate(uiState.date)}",
            summaryText = uiState.shareSummaryText,
            boldLineCount = 2,
            compactShareText = uiState.compactChatShareSummaryText,
            imageSharePayload = SummarySharePayload.Day(uiState.dayShareSummaryInput),
            onDismiss = { showShareDialog = false },
        )
    }

    val confirmDiscardAction = pendingNavigationAction
    if (confirmDiscardAction != null) {
        AlertDialog(
            onDismissRequest = { pendingNavigationAction = null },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Μη αποθηκευμένες αλλαγές") },
            text = {
                Text(
                    "Υπάρχουν μη αποθηκευμένες αλλαγές στο βάρος ή το ύψος. Θέλετε να απορριφθούν;",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingNavigationAction = null
                        confirmDiscardAction()
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(
                        text = "Απόρριψη",
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingNavigationAction = null }) {
                    Text(
                        text = "Παραμονή",
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayEntryTopBar(
    date: LocalDate,
    today: LocalDate,
    isBirthDate: Boolean,
    dayAgeLabel: String?,
    isBeforeBirthDate: Boolean,
    hasUnsavedChanges: Boolean,
    isViewOnly: Boolean,
    windowInsets: WindowInsets,
    onBack: () -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onToggleViewOnly: () -> Unit,
    onOpenSummary: () -> Unit,
    onSaveRecord: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val canGoNextDay = date.isBefore(today)
    val formattedDate = remember(date) { GreekFormatters.formatFullDate(date) }
    TopAppBar(
        windowInsets = windowInsets,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
        ),
        navigationIcon = {
            CompactIconButton(
                onClick = onBack,
                width = 48.dp,
                height = 48.dp,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Πίσω στο ημερολόγιο",
                    modifier = Modifier.size(22.dp),
                )
            }
        },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(0.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                CompactIconButton(
                    onClick = {
                        haptic.performSelectionTick()
                        onSelectDate(date.minusDays(1))
                    },
                    width = 28.dp,
                    height = 48.dp,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = "Προηγούμενη ημέρα",
                        modifier = Modifier.size(21.dp),
                    )
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 2.dp),
                ) {
                    AutoSizeSingleLineText(
                        text = formattedDate,
                        style = MaterialTheme.typography.titleMedium.tabularNumbers().copy(
                            fontSize = 15.5.sp,
                            lineHeight = 1.35.em,
                            letterSpacing = (-0.2).sp,
                        ),
                        textAlign = TextAlign.Center,
                        minFontSize = 9.sp,
                        maxFontSize = 15.5.sp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (isBirthDate) {
                        val isDark = MaterialTheme.dayOneColors.isDark
                        val accentColor = if (isDark) SunBright else SunAmber
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WbSunny,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(12.dp),
                            )
                            AutoSizeSingleLineText(
                                text = "Μέρα 1η • Γέννηση",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.5.sp,
                                    lineHeight = 1.35.em,
                                    letterSpacing = (-0.1).sp,
                                ),
                                color = accentColor,
                                textAlign = TextAlign.Center,
                                minFontSize = 8.5.sp,
                                maxFontSize = 11.5.sp,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                    } else {
                        val subtitleText = when {
                            dayAgeLabel != null && date == today -> "Σήμερα • $dayAgeLabel"
                            dayAgeLabel != null -> "Ηλικία: $dayAgeLabel"
                            isBeforeBirthDate && date == today -> "Σημερινή καταγραφή • —"
                            isBeforeBirthDate -> "Ηλικία: —"
                            date == today -> "Σημερινή καταγραφή"
                            else -> "Ημερήσια φόρμα"
                        }
                        AutoSizeSingleLineText(
                            text = subtitleText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Normal,
                                fontSize = 11.5.sp,
                                lineHeight = 1.35.em,
                                letterSpacing = (-0.1).sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            minFontSize = 8.5.sp,
                            maxFontSize = 11.5.sp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                CompactIconButton(
                    onClick = {
                        if (canGoNextDay) {
                            haptic.performSelectionTick()
                            onSelectDate(date.plusDays(1))
                        }
                    },
                    enabled = canGoNextDay,
                    width = 28.dp,
                    height = 48.dp,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Επόμενη ημέρα",
                        tint = if (canGoNextDay) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                        },
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
        },
        actions = {
            val viewOnlyStyle = resolveDayOneInfoBannerStyle(MaterialTheme.dayOneColors.isDark)
            // Keep CompactIconButton (Role.Button + explicit stateDescription, never toggleable)
            // so existing assertions that DayEntryScreen has zero toggleable checkboxes stay valid.
            CompactIconButton(
                onClick = {
                    haptic.performSegmentSwitch()
                    onToggleViewOnly()
                },
                width = 48.dp,
                height = 48.dp,
                modifier = Modifier
                    .testTag(DAY_ENTRY_VIEW_ONLY_BUTTON_TAG)
                    .semantics {
                        stateDescription = if (isViewOnly) {
                            "Προβολή μόνο: Ενεργή"
                        } else {
                            "Προβολή μόνο: Ανενεργή"
                        }
                    },
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (isViewOnly) viewOnlyStyle.containerColor else Color.Transparent,
                    border = if (isViewOnly) BorderStroke(1.dp, viewOnlyStyle.borderColor) else null,
                    modifier = Modifier.size(36.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Visibility,
                            contentDescription = if (isViewOnly) {
                                "Απενεργοποίηση προβολής μόνο"
                            } else {
                                "Ενεργοποίηση προβολής μόνο"
                            },
                            tint = if (isViewOnly) {
                                viewOnlyStyle.iconTint
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }
            }
            CompactIconButton(
                onClick = {
                    haptic.performSegmentSwitch()
                    onOpenSummary()
                },
                width = 48.dp,
                height = 48.dp,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Summarize,
                    contentDescription = "Σύνοψη ημέρας",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(21.dp),
                )
            }
            DayOneConfirmIconButton(
                onClick = onSaveRecord,
                contentDescription = "Αποθήκευση",
                enabled = !isViewOnly,
                hasUnsavedChanges = if (isViewOnly) false else hasUnsavedChanges,
                iconSize = 22.dp,
                shape = CircleShape,
                modifier = Modifier
                    .padding(end = 4.dp)
                    .size(48.dp)
                    .testTag(DAY_ENTRY_SAVE_BUTTON_TAG),
            )
        },
    )
}

@Composable
private fun ViewOnlyStatusBanner(
    modifier: Modifier = Modifier,
) {
    val style = resolveDayOneInfoBannerStyle(MaterialTheme.dayOneColors.isDark)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = style.containerColor,
        border = BorderStroke(1.dp, style.borderColor),
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
                stateDescription = "Λειτουργία προβολής μόνο ενεργή"
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Visibility,
                contentDescription = null,
                tint = style.iconTint,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "Προβολή μόνο — οι αλλαγές είναι απενεργοποιημένες.",
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = style.contentColor,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DayEntryRecordAlertsHost(
    recordAlertLines: List<String>,
    onDismiss: () -> Unit,
) {
    RetainedAnimatedVisibility(
        value = recordAlertLines.takeIf { it.isNotEmpty() },
        enter = fadeIn(DayOneMotion.mediumTween()) + slideInVertically(DayOneMotion.mediumTween()) { it / 2 },
        exit = fadeOut(DayOneMotion.exitTween()) + slideOutVertically(DayOneMotion.exitTween()) { it / 2 },
    ) { lines ->
        HistoricalRecordAlertBanner(
            lines = lines,
            onDismiss = onDismiss,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun HistoricalRecordAlertBanner(
    lines: List<String>,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
        shadowElevation = 6.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.EmojiEvents,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(22.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = "Νέο ιστορικό ρεκόρ",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                lines.forEach { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall.tabularNumbers().copy(
                            fontWeight = FontWeight.Medium,
                        ),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            TextButton(onClick = onDismiss) {
                Text(
                    text = "OK",
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
