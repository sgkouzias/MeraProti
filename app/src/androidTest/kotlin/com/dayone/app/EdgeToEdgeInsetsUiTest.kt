package com.dayone.app

import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dayone.app.domain.model.TimeSeriesMetric
import com.dayone.app.domain.model.TimeSeriesPoint
import com.dayone.app.domain.model.TimeSeriesRange
import com.dayone.app.ui.dayentry.DayEntryScreen
import com.dayone.app.ui.dayentry.DayEntryUiState
import com.dayone.app.ui.profile.BabyProfileScreen
import com.dayone.app.ui.profile.BabyProfileUiState
import com.dayone.app.ui.sheets.GoogleSheetsSyncScreen
import com.dayone.app.ui.sheets.GoogleSheetsSyncUiState
import com.dayone.app.ui.theme.DayOneTheme
import com.dayone.app.ui.timeseries.MetricSummaryStats
import com.dayone.app.ui.timeseries.TimeSeriesScreen
import com.dayone.app.ui.timeseries.TimeSeriesUiState
import com.dayone.app.ui.welcome.WelcomeScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.YearMonth

/**
 * Verifies that key screens render cleanly under edge-to-edge WindowInsets across phone portrait,
 * phone landscape, and tablet landscape viewports with primary actions reachable and visible.
 */
@RunWith(AndroidJUnit4::class)
class EdgeToEdgeInsetsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun welcomeScreen_rendersCleanlyAcrossPortraitLandscapeAndTablet() {
        val viewports = listOf(
            DpSize(360.dp, 780.dp),
            DpSize(780.dp, 360.dp),
            DpSize(1024.dp, 720.dp),
        )
        var currentSize by mutableStateOf(viewports.first())
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(currentSize)) {
                DayOneTheme {
                    WelcomeScreen(
                        isDarkTheme = false,
                        calendarSubtitle = "Μέρα Πρώτη",
                        onOpenCalendar = {},
                        onOpenTodayEntry = {},
                        onOpenBabyProfile = {},
                    )
                }
            }
        }
        viewports.forEach { size ->
            composeRule.runOnIdle { currentSize = size }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Μηνιαίο ημερολόγιο")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithText("Σημερινή καταγραφή")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithText("Στοιχεία νεογνού")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithText("Διαχείριση Δεδομένων")
                .performScrollTo()
                .assertIsDisplayed()
        }
    }

    @Test
    fun babyProfileScreen_onboardingAndEdit_saveButtonReachableInLandscape() {
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(780.dp, 360.dp))) {
                DayOneTheme {
                    BabyProfileScreen(
                        uiState = BabyProfileUiState(
                            isOnboarding = true,
                            isLoading = false,
                        ),
                        isDarkTheme = false,
                        onBack = {},
                        onNameChange = {},
                        onGenderSelect = {},
                        onBirthDateSelect = {},
                        onClearBirthDate = {},
                        onPhotoPicked = {},
                        onRemovePhoto = {},
                        onToggleRecordAlerts = {},
                        onSave = {},
                        onSkipOnboarding = {},
                    )
                }
            }
        }

        composeRule.onNodeWithContentDescription("Αποθήκευση & Συνέχεια")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Ημερομηνία γέννησης (Μέρα Πρώτη)")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun babyProfileScreen_editMode_topBarAndSaveReachableInLandscape() {
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(780.dp, 360.dp))) {
                DayOneTheme {
                    BabyProfileScreen(
                        uiState = BabyProfileUiState(
                            isOnboarding = false,
                            isLoading = false,
                        ),
                        isDarkTheme = false,
                        onBack = {},
                        onNameChange = {},
                        onGenderSelect = {},
                        onBirthDateSelect = {},
                        onClearBirthDate = {},
                        onPhotoPicked = {},
                        onRemovePhoto = {},
                        onToggleRecordAlerts = {},
                        onSave = {},
                        onSkipOnboarding = {},
                        onOpenGoogleSheetsSync = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("Στοιχεία νεογνού").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Πίσω").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Αποθήκευση")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun dayEntryScreen_rendersTopBarActionsAndContentInLandscape() {
        val date = LocalDate.of(2026, 12, 25)
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(780.dp, 360.dp))) {
                DayOneTheme {
                    DayEntryScreen(
                        uiState = DayEntryUiState(
                            date = date,
                        ),
                        onBack = {},
                        onSelectDate = {},
                        onOpenAddSlot = {},
                        onOpenEditSlot = {},
                        onDismissSlotDialog = {},
                        onSaveSlot = { _, _, _, _ -> },
                        onDeleteSlot = {},
                        onToggleUrineChecked = {},
                        onUrineCountChange = {},
                        onToggleStoolChecked = {},
                        onStoolCountChange = {},
                        onWeightGramsChange = {},
                        onClearTodayWeight = {},
                        onSaveRecord = {},
                        onDismissFeedback = {},
                    )
                }
            }
        }

        composeRule.onNodeWithContentDescription("Πίσω στο ημερολόγιο").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Αποθήκευση").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Σύνοψη ημέρας").assertIsDisplayed()
        composeRule.onNodeWithText("Χρονικά διαστήματα ταΐσματος")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun timeSeriesScreen_rendersTopBarAndChartInLandscape() {
        val d1 = LocalDate.of(2026, 12, 12)
        val d2 = LocalDate.of(2026, 12, 25)
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(780.dp, 360.dp))) {
                DayOneTheme {
                    TimeSeriesScreen(
                        uiState = TimeSeriesUiState(
                            selectedMetric = TimeSeriesMetric.FEEDINGS,
                            selectedRange = TimeSeriesRange.DAYS_14,
                            referenceMonth = YearMonth.of(2026, 12),
                            startDate = d1,
                            endDate = d2,
                            points = listOf(
                                TimeSeriesPoint(date = d1, value = 6f, hasRecord = true),
                                TimeSeriesPoint(date = d2, value = 8f, hasRecord = true),
                            ),
                            summaryStats = MetricSummaryStats(
                                minValue = 6f,
                                maxValue = 8f,
                                averageValue = 7f,
                                actualMeasurementsCount = 2,
                            ),
                        ),
                        onBack = {},
                        onSelectMetric = {},
                        onSelectRange = {},
                        onShiftMonth = {},
                        onSelectPointIndex = {},
                        onOpenDayEntry = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("Γράφημα").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Πίσω").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Κοινοποίηση γραφήματος").assertIsDisplayed()
    }

    @Test
    fun googleSheetsSyncScreen_rendersTopBarAndExportContentInLandscape() {
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(780.dp, 360.dp))) {
                DayOneTheme {
                    GoogleSheetsSyncScreen(
                        uiState = GoogleSheetsSyncUiState(),
                        onBack = {},
                        onExport = { _, _ -> },
                        onSaveFullBackupZipToUri = {},
                        buildShareIntent = { Intent(Intent.ACTION_SEND) },
                        onImportFileSelected = {},
                        onSelectStrategy = {},
                        onToggleRestoreProfileAndSettings = {},
                        onConfirmImport = {},
                        onCancelPendingImport = {},
                        onToggleReminder = {},
                        onSelectReminderInterval = {},
                        onSnoozeReminder = {},
                        onToggleAutoBackup = {},
                        onSelectAutoBackupInterval = {},
                        onAutoBackupFolderSelected = { _, _ -> },
                        onRunAutoBackupNow = {},
                        onDismissAutoBackupError = {},
                        onDismissMessages = {},
                        onResetAllData = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("Διαχείριση Δεδομένων").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Πίσω").assertIsDisplayed()
    }
}
