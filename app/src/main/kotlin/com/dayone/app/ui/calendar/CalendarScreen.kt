package com.dayone.app.ui.calendar

import androidx.activity.compose.BackHandler
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.dayone.app.R
import com.dayone.app.ui.components.AutoSizeSingleLineText
import com.dayone.app.ui.components.BabyAvatar
import com.dayone.app.ui.components.BackupReminderBanner
import com.dayone.app.ui.components.RetainedAnimatedVisibility
import com.dayone.app.ui.components.SummaryShareDialog
import com.dayone.app.ui.share.SummarySharePayload
import com.dayone.app.ui.theme.DayOneMotion
import com.dayone.app.ui.theme.SunAmber
import com.dayone.app.ui.theme.SunBright
import com.dayone.app.ui.theme.SunGold
import com.dayone.app.ui.theme.performConfirm
import com.dayone.app.ui.theme.performToggle
import com.dayone.app.ui.theme.styleLeadingMetric
import com.dayone.app.ui.theme.tabularNumbers
import java.time.LocalDate
import java.time.YearMonth

private data class SelectionBarSnapshot(
    val selectedCount: Int,
    val datesLabel: String,
)

/**
 * Main monthly calendar dashboard supporting single-day navigation, multi-day drag/tap selection,
 * monthly/selected shareable summaries, and shortcuts to charts, profile, and spreadsheet sync.
 */
@Composable
fun CalendarScreen(
    uiState: CalendarUiState,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onGoToToday: () -> Unit,
    onDayClick: (LocalDate) -> Unit,
    onToggleSelectionMode: () -> Unit,
    onStartSelectionWithDate: (LocalDate) -> Unit,
    onToggleDateSelection: (LocalDate) -> Unit,
    onSetDateSelected: (LocalDate, Boolean) -> Unit,
    onClearSelection: () -> Unit,
    onOpenTimeSeries: (YearMonth) -> Unit,
    onOpenBabyProfile: () -> Unit,
    onOpenGoogleSheetsSync: () -> Unit,
    onSnoozeBackupReminder: () -> Unit = {},
    isActive: Boolean = true,
) {
    var showSelectedSummaryDialog by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val layoutDirection = LocalLayoutDirection.current

    LaunchedEffect(uiState.selectedDatesCount) {
        if (uiState.selectedDatesCount == 0) {
            showSelectedSummaryDialog = false
        }
    }

    BackHandler(enabled = isActive && uiState.isSelectionMode) {
        onClearSelection()
    }

    val selectionSnapshot = if (uiState.selectedDates.isNotEmpty()) {
        SelectionBarSnapshot(
            selectedCount = uiState.selectedDatesCount,
            datesLabel = uiState.selectedDatesLabel,
        )
    } else {
        null
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CalendarTopBar(
                babyPhotoPath = uiState.babyProfile?.photoPath,
                calendarSubtitle = uiState.calendarSubtitle,
                isDarkTheme = isDarkTheme,
                onOpenBabyProfile = onOpenBabyProfile,
                onToggleTheme = {
                    haptic.performToggle(!isDarkTheme)
                    onToggleTheme()
                },
                onOpenTimeSeries = { onOpenTimeSeries(uiState.displayedMonth) },
            )
        },
        bottomBar = {
            CalendarSelectionBottomBar(
                selectionSnapshot = selectionSnapshot,
                onOpenSummary = { showSelectedSummaryDialog = true },
                onClearSelection = onClearSelection,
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
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 10.dp,
                    top = 10.dp,
                    end = 10.dp,
                    bottom = innerPadding.calculateBottomPadding() + 24.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ClassicMonthlyCalendarCard(
                uiState = uiState,
                isDarkTheme = isDarkTheme,
                onPreviousMonth = onPreviousMonth,
                onNextMonth = onNextMonth,
                onGoToToday = onGoToToday,
                onDayClick = onDayClick,
                onToggleSelectionMode = onToggleSelectionMode,
                onStartSelectionWithDate = onStartSelectionWithDate,
                onToggleDateSelection = onToggleDateSelection,
                onSetDateSelected = onSetDateSelected,
                onClearSelection = onClearSelection,
            )

            MonthlySummaryCard(uiState = uiState, isDarkTheme = isDarkTheme)

            if (uiState.showBackupReminder) {
                BackupReminderBanner(
                    daysSinceLastBackup = uiState.daysSinceLastBackup,
                    onExportNow = onOpenGoogleSheetsSync,
                    onSnooze = onSnoozeBackupReminder,
                )
            }

            GoogleSheetsSyncEntryCard(onClick = onOpenGoogleSheetsSync)
        }
    }

    if (showSelectedSummaryDialog) {
        val selectedSummaryText = uiState.selectedDatesShareSummaryText
        if (selectedSummaryText != null) {
            SummaryShareDialog(
                title = "Σύνοψη επιλεγμένων",
                shareSubject = "Μέρα Πρώτη • ${uiState.selectedDatesLabel}",
                summaryText = selectedSummaryText,
                boldLineCount = 2,
                compactShareText = uiState.selectedDatesCompactChatShareSummaryText,
                imageSharePayload = uiState.selectedDatesShareSummaryInput?.let(SummarySharePayload::SelectedDates),
                onDismiss = { showSelectedSummaryDialog = false },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalendarTopBar(
    babyPhotoPath: String?,
    calendarSubtitle: String,
    isDarkTheme: Boolean,
    onOpenBabyProfile: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenTimeSeries: () -> Unit,
) {
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
        ),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenBabyProfile)
                    .padding(end = 2.dp, top = 2.dp, bottom = 2.dp),
            ) {
                BabyAvatar(
                    photoPath = babyPhotoPath,
                    contentDescription = if (!babyPhotoPath.isNullOrBlank()) {
                        "Φωτογραφία νεογνού"
                    } else {
                        stringResource(id = R.string.logo_content_description)
                    },
                    borderWidth = 2.dp,
                    borderColor = SunGold,
                    shadowElevation = 2.dp,
                    shape = CircleShape,
                    modifier = Modifier.size(40.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    val onBackground = MaterialTheme.colorScheme.onBackground
                    val brandTitle = remember(isDarkTheme, onBackground) {
                        buildAnnotatedString {
                            withStyle(
                                SpanStyle(
                                    color = onBackground,
                                    fontWeight = FontWeight.ExtraBold,
                                ),
                            ) {
                                append("Μέρα ")
                            }
                            withStyle(
                                SpanStyle(
                                    color = if (isDarkTheme) SunBright else SunAmber,
                                    fontWeight = FontWeight.ExtraBold,
                                ),
                            ) {
                                append("Πρώτη")
                            }
                        }
                    }
                    AutoSizeSingleLineText(
                        text = brandTitle,
                        style = MaterialTheme.typography.titleLarge,
                        minFontSize = 15.sp,
                        maxFontSize = 20.sp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    AutoSizeSingleLineText(
                        text = calendarSubtitle,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Normal,
                            fontSize = 11.5.sp,
                            lineHeight = 1.35.em,
                            letterSpacing = (-0.15).sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        minFontSize = 8.5.sp,
                        maxFontSize = 11.5.sp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        actions = {
            IconButton(
                onClick = onOpenBabyProfile,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChildCare,
                    contentDescription = "Στοιχεία νεογνού",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
            IconButton(
                onClick = onToggleTheme,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = if (isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = "Εναλλαγή φωτεινού/νυχτερινού θέματος",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
            IconButton(
                onClick = onOpenTimeSeries,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ShowChart,
                    contentDescription = "Γράφημα",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
        },
    )
}

@Composable
private fun CalendarSelectionBottomBar(
    selectionSnapshot: SelectionBarSnapshot?,
    onOpenSummary: () -> Unit,
    onClearSelection: () -> Unit,
) {
    RetainedAnimatedVisibility(
        value = selectionSnapshot,
        enter = fadeIn(DayOneMotion.mediumTween()) +
            expandVertically(
                animationSpec = DayOneMotion.mediumTween(),
                expandFrom = Alignment.Top,
            ),
        exit = fadeOut(DayOneMotion.exitTween()) +
            shrinkVertically(
                animationSpec = DayOneMotion.exitTween(),
                shrinkTowards = Alignment.Top,
            ),
    ) { snapshot ->
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 0.dp,
            shadowElevation = 4.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                )
                SelectedDatesActionBar(
                    selectedCount = snapshot.selectedCount,
                    datesLabel = snapshot.datesLabel,
                    onOpenSummary = onOpenSummary,
                    onClearSelection = onClearSelection,
                )
            }
        }
    }
}

@Composable
private fun GoogleSheetsSyncEntryCard(
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            0.75.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.TableChart,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            AutoSizeSingleLineText(
                text = "Εξαγωγή & Ενημέρωση ιστορικού",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                minFontSize = 11.sp,
                maxFontSize = 14.sp,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SelectedDatesActionBar(
    selectedCount: Int,
    datesLabel: String,
    onOpenSummary: () -> Unit,
    onClearSelection: () -> Unit,
) {
    val countLabel = if (selectedCount == 1) "1 ημέρα" else "$selectedCount ημέρες"
    val haptic = LocalHapticFeedback.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = {
                haptic.performToggle(false)
                onClearSelection()
            },
            modifier = Modifier.size(40.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Ακύρωση επιλογής",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            AutoSizeSingleLineText(
                text = styleLeadingMetric(
                    text = countLabel,
                    valueWeight = FontWeight.Bold,
                    unitWeight = FontWeight.Medium,
                ),
                style = MaterialTheme.typography.titleMedium.tabularNumbers(),
                color = MaterialTheme.colorScheme.onSurface,
                minFontSize = 12.sp,
                maxFontSize = 16.sp,
            )
            if (datesLabel.isNotBlank()) {
                AutoSizeSingleLineText(
                    text = datesLabel,
                    style = MaterialTheme.typography.labelSmall.tabularNumbers().copy(
                        fontWeight = FontWeight.Normal,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    minFontSize = 9.5.sp,
                    maxFontSize = 11.sp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Button(
            onClick = {
                haptic.performConfirm()
                onOpenSummary()
            },
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = Modifier.height(46.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Share,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Σύνοψη",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
