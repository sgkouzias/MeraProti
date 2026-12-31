package com.dayone.app.ui.calendar

import androidx.activity.compose.BackHandler
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.dayone.app.R
import com.dayone.app.ui.components.AutoSizeSingleLineText
import com.dayone.app.ui.components.BabyAvatar
import com.dayone.app.ui.components.BackupReminderBanner
import com.dayone.app.ui.components.ComicBabyFaceIcon
import com.dayone.app.ui.components.CompactIconButton
import com.dayone.app.ui.components.RetainedAnimatedVisibility
import com.dayone.app.ui.components.SummaryShareDialog
import com.dayone.app.ui.share.SummarySharePayload
import com.dayone.app.ui.sheets.DriveSyncWarningBanner
import com.dayone.app.ui.theme.DayOneMotion
import com.dayone.app.ui.theme.SunGold
import com.dayone.app.ui.theme.calendarBrandTitleColors
import com.dayone.app.ui.theme.dayOneScaffoldWindowInsets
import com.dayone.app.ui.theme.dayOneTopAppBarWindowInsets
import com.dayone.app.ui.theme.performConfirm
import com.dayone.app.ui.theme.performToggle
import com.dayone.app.ui.theme.styleLeadingMetric
import com.dayone.app.ui.theme.tabularNumbers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

internal const val CALENDAR_BRAND_TITLE_TAG = "calendar_brand_title"
internal const val CALENDAR_BRAND_SUBTITLE_TAG = "calendar_brand_subtitle"
internal const val CALENDAR_TOP_BAR_PROFILE_TAG = "calendar_top_bar_profile_button"
internal const val CALENDAR_TOP_BAR_DATA_MANAGEMENT_TAG = "calendar_top_bar_data_management_button"
internal const val CALENDAR_TOP_BAR_THEME_TAG = "calendar_top_bar_theme_button"
internal const val CALENDAR_TOP_BAR_CHARTS_TAG = "calendar_top_bar_charts_button"

private data class SelectionBarSnapshot(
    val selectedCount: Int,
    val datesLabel: String,
    val ageRangeLabel: String? = null,
)

/**
 * Main monthly calendar dashboard supporting single-day navigation, multi-day drag/tap selection,
 * monthly/selected shareable summaries, and shortcuts to charts and baby profile.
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
    var showSelectedSummaryDialog by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val layoutDirection = LocalLayoutDirection.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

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
            ageRangeLabel = uiState.selectedDatesSummary?.ageRangeLabel,
        )
    } else {
        null
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = dayOneScaffoldWindowInsets(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            CalendarTopBar(
                babyPhotoPath = uiState.babyProfile?.photoPath,
                calendarSubtitle = uiState.calendarSubtitle,
                isDarkTheme = isDarkTheme,
                windowInsets = dayOneTopAppBarWindowInsets(),
                onOpenBabyProfile = onOpenBabyProfile,
                onOpenDataManagement = onOpenGoogleSheetsSync,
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
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = innerPadding.calculateStartPadding(layoutDirection),
                    top = innerPadding.calculateTopPadding(),
                    end = innerPadding.calculateEndPadding(layoutDirection),
                ),
        ) {
            val configuration = LocalConfiguration.current
            val availableWidth = if (maxWidth != Dp.Infinity) maxWidth else configuration.screenWidthDp.dp
            val availableHeight = if (maxHeight != Dp.Infinity) maxHeight else configuration.screenHeightDp.dp
            val adaptiveMetrics = remember(availableWidth, availableHeight) {
                resolveCalendarAdaptiveMetrics(
                    availableWidth = availableWidth,
                    availableHeight = availableHeight,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = adaptiveMetrics.screenHorizontalPadding,
                        top = 10.dp,
                        end = adaptiveMetrics.screenHorizontalPadding,
                        bottom = innerPadding.calculateBottomPadding() + 24.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(adaptiveMetrics.screenSectionSpacing),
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
                    onFutureDateTap = {
                        coroutineScope.launch {
                            snackbarHostState.currentSnackbarData?.dismiss()
                            snackbarHostState.showSnackbar("Δεν επιτρέπεται καταχώρηση σε μελλοντική ημερομηνία.")
                        }
                    },
                    metrics = adaptiveMetrics,
                )

                MonthlySummaryCard(uiState = uiState, isDarkTheme = isDarkTheme)

                if (uiState.showDriveSyncWarning) {
                    DriveSyncWarningBanner(
                        onOpenSettings = onOpenGoogleSheetsSync,
                    )
                }

                if (uiState.showBackupReminder) {
                    BackupReminderBanner(
                        daysSinceLastBackup = uiState.daysSinceLastBackup,
                        onExportNow = onOpenGoogleSheetsSync,
                        onSnooze = onSnoozeBackupReminder,
                    )
                }
            }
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

@Composable
private fun CalendarTopBar(
    babyPhotoPath: String?,
    calendarSubtitle: String,
    isDarkTheme: Boolean,
    windowInsets: WindowInsets,
    onOpenBabyProfile: () -> Unit,
    onOpenDataManagement: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenTimeSeries: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(windowInsets)
                .heightIn(min = 60.dp)
                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .weight(1f)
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
                    modifier = Modifier.size(36.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    val titleColors = calendarBrandTitleColors(isDarkTheme)
                    val brandTitle = remember(titleColors) {
                        buildAnnotatedString {
                            withStyle(
                                SpanStyle(
                                    color = titleColors.mera,
                                    fontWeight = FontWeight.ExtraBold,
                                ),
                            ) {
                                append("Μέρα ")
                            }
                            withStyle(
                                SpanStyle(
                                    color = titleColors.proti,
                                    fontWeight = FontWeight.ExtraBold,
                                ),
                            ) {
                                append("Πρώτη")
                            }
                        }
                    }
                    AutoSizeSingleLineText(
                        text = brandTitle,
                        style = MaterialTheme.typography.titleLarge.copy(
                            lineHeight = 1.15.em,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        minFontSize = 11.sp,
                        maxFontSize = 20.sp,
                        stepSize = 0.25.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(CALENDAR_BRAND_TITLE_TAG),
                    )
                    AutoSizeSingleLineText(
                        text = calendarSubtitle,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Normal,
                            fontSize = 11.5.sp,
                            lineHeight = 1.25.em,
                            letterSpacing = (-0.15).sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        minFontSize = 7.sp,
                        maxFontSize = 11.5.sp,
                        stepSize = 0.25.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(CALENDAR_BRAND_SUBTITLE_TAG),
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CompactIconButton(
                    onClick = onOpenBabyProfile,
                    width = 32.dp,
                    height = 44.dp,
                    modifier = Modifier.testTag(CALENDAR_TOP_BAR_PROFILE_TAG),
                ) {
                    Icon(
                        imageVector = ComicBabyFaceIcon,
                        contentDescription = "Στοιχεία νεογνού",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
                CompactIconButton(
                    onClick = onOpenDataManagement,
                    width = 32.dp,
                    height = 44.dp,
                    modifier = Modifier.testTag(CALENDAR_TOP_BAR_DATA_MANAGEMENT_TAG),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderZip,
                        contentDescription = "Διαχείριση δεδομένων",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
                CompactIconButton(
                    onClick = onToggleTheme,
                    width = 32.dp,
                    height = 44.dp,
                    modifier = Modifier.testTag(CALENDAR_TOP_BAR_THEME_TAG),
                ) {
                    Icon(
                        imageVector = if (isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        contentDescription = "Εναλλαγή φωτεινού/νυχτερινού θέματος",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
                CompactIconButton(
                    onClick = onOpenTimeSeries,
                    width = 32.dp,
                    height = 44.dp,
                    modifier = Modifier.testTag(CALENDAR_TOP_BAR_CHARTS_TAG),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ShowChart,
                        contentDescription = "Γράφημα",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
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
                    .windowInsetsPadding(
                        WindowInsets.navigationBars.union(
                            WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
                        ),
                    ),
            ) {
                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                )
                SelectedDatesActionBar(
                    selectedCount = snapshot.selectedCount,
                    datesLabel = snapshot.datesLabel,
                    ageRangeLabel = snapshot.ageRangeLabel,
                    onOpenSummary = onOpenSummary,
                    onClearSelection = onClearSelection,
                )
            }
        }
    }
}

@Composable
private fun SelectedDatesActionBar(
    selectedCount: Int,
    datesLabel: String,
    ageRangeLabel: String?,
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
            val subtitleText = when {
                datesLabel.isNotBlank() && ageRangeLabel != null -> "$datesLabel • $ageRangeLabel"
                datesLabel.isNotBlank() -> datesLabel
                ageRangeLabel != null -> "Ηλικία: $ageRangeLabel"
                else -> ""
            }
            if (subtitleText.isNotBlank()) {
                AutoSizeSingleLineText(
                    text = subtitleText,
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
