package com.dayone.app.ui.profile

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Boy
import androidx.compose.material.icons.rounded.Girl
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.ui.components.AutoSizeSingleLineText
import com.dayone.app.ui.components.DayOneConfirmIconButton
import com.dayone.app.ui.theme.dayOneScaffoldWindowInsets
import com.dayone.app.ui.theme.dayOneTopAppBarWindowInsets
import com.dayone.app.ui.theme.performToggle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Onboarding and settings screen for editing the baby's name, gender, birth date, photo, and
 * record alerts, with `Check` save-state feedback and access to history export/import management.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BabyProfileScreen(
    uiState: BabyProfileUiState,
    isDarkTheme: Boolean,
    onBack: () -> Unit,
    onNameChange: (String) -> Unit,
    onGenderSelect: (BabyGender) -> Unit,
    onBirthDateSelect: (LocalDate) -> Unit,
    onClearBirthDate: () -> Unit,
    onPhotoPicked: (String) -> Unit,
    onRemovePhoto: () -> Unit,
    onToggleRecordAlerts: (Boolean) -> Unit,
    onSave: () -> Unit,
    onSkipOnboarding: () -> Unit,
    onOpenGoogleSheetsSync: () -> Unit = {},
) {
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val isMandatoryGate = uiState.isOnboarding || uiState.requiresBirthDateCompletion

    BackHandler(enabled = !isMandatoryGate) {
        onBack()
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            onPhotoPicked(uri.toString())
        }
    }

    val launchPhotoPicker = {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
        )
    }

    if (showDatePicker) {
        val maxSelectableDate = uiState.maxSelectableDate
        val initialDate = (uiState.birthDate ?: maxSelectableDate).let { candidate ->
            if (candidate.isAfter(maxSelectableDate)) maxSelectableDate else candidate
        }
        val initialMillis = remember(initialDate) {
            initialDate
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli()
        }
        val selectableDates = remember(maxSelectableDate) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    val date = Instant.ofEpochMilli(utcTimeMillis)
                        .atZone(ZoneOffset.UTC)
                        .toLocalDate()
                    return !date.isAfter(maxSelectableDate)
                }

                override fun isSelectableYear(year: Int): Boolean =
                    year <= maxSelectableDate.year
            }
        }
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialMillis,
            selectableDates = selectableDates,
        )

        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val selectedMillis = datePickerState.selectedDateMillis
                        if (selectedMillis != null) {
                            val selectedDate = Instant.ofEpochMilli(selectedMillis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                            onBirthDateSelect(selectedDate)
                        }
                        showDatePicker = false
                    },
                ) {
                    Text(
                        text = "Επιλογή",
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(
                        text = "Άκυρο",
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            },
        ) {
            Box(modifier = Modifier.verticalScroll(rememberScrollState())) {
                DatePicker(state = datePickerState)
            }
        }
    }

    val layoutDirection = LocalLayoutDirection.current

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = dayOneScaffoldWindowInsets(),
        topBar = {
            if (!uiState.isOnboarding) {
                TopAppBar(
                    windowInsets = dayOneTopAppBarWindowInsets(),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                    ),
                    navigationIcon = {
                        if (!isMandatoryGate) {
                            IconButton(onClick = onBack) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Πίσω",
                                )
                            }
                        }
                    },
                    title = {
                        AutoSizeSingleLineText(
                            text = "Στοιχεία νεογνού",
                            style = MaterialTheme.typography.titleLarge,
                            minFontSize = 15.sp,
                            maxFontSize = 20.sp,
                        )
                    },
                )
            }
        },
    ) { innerPadding ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = innerPadding.calculateStartPadding(layoutDirection),
                        top = innerPadding.calculateTopPadding(),
                        end = innerPadding.calculateEndPadding(layoutDirection),
                    )
                    .consumeWindowInsets(PaddingValues(bottom = innerPadding.calculateBottomPadding()))
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = 18.dp,
                        top = 14.dp,
                        end = 18.dp,
                        bottom = innerPadding.calculateBottomPadding() + 14.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (uiState.isOnboarding) {
                    OnboardingHeader()
                } else if (uiState.requiresBirthDateCompletion) {
                    MissingBirthDateGateBanner()
                }

                BabyPhotoPickerSection(
                    photoPath = uiState.photoPath,
                    isProcessing = uiState.isProcessingPhoto,
                    onPickPhoto = launchPhotoPicker,
                    onRemovePhoto = onRemovePhoto,
                )

                TitlePreviewCard(
                    previewTitle = uiState.previewTitle,
                    photoPath = uiState.photoPath,
                    birthDate = uiState.birthDate,
                    isDarkTheme = isDarkTheme,
                )

                // Baby name
                val nameLength = uiState.nameInput.trim().length
                val isNameTooLong = nameLength > DayOneValidator.MAX_BABY_NAME_LENGTH
                val showNameCounter = nameLength >= (DayOneValidator.MAX_BABY_NAME_LENGTH - 15)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = uiState.nameInput,
                        onValueChange = onNameChange,
                        label = { Text("Όνομα νεογνού") },
                        placeholder = { Text("π.χ. Νίκος ή Μαρία (προαιρετικό)") },
                        isError = isNameTooLong,
                        supportingText = {
                            Text(
                                text = when {
                                    isNameTooLong ->
                                        "Έως ${DayOneValidator.MAX_BABY_NAME_LENGTH} χαρακτήρες ($nameLength/${DayOneValidator.MAX_BABY_NAME_LENGTH})"
                                    showNameCounter ->
                                        "$nameLength/${DayOneValidator.MAX_BABY_NAME_LENGTH}"
                                    else ->
                                        "Μπορείτε να το συμπληρώσετε ή να το τροποποιήσετε αργότερα."
                                },
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Gender selection
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Φύλο",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        GenderOptionCard(
                            label = "Αγόρι",
                            icon = Icons.Rounded.Boy,
                            selected = uiState.selectedGender == BabyGender.BOY,
                            onClick = { onGenderSelect(BabyGender.BOY) },
                            modifier = Modifier.weight(1f),
                        )
                        GenderOptionCard(
                            label = "Κορίτσι",
                            icon = Icons.Rounded.Girl,
                            selected = uiState.selectedGender == BabyGender.GIRL,
                            onClick = { onGenderSelect(BabyGender.GIRL) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // Birth date (DayOne) — mandatory
                BirthDateSection(
                    birthDate = uiState.birthDate,
                    isDarkTheme = isDarkTheme,
                    isError = uiState.birthDate == null && uiState.validationError != null,
                    onOpenPicker = { showDatePicker = true },
                    onSelectToday = { onBirthDateSelect(uiState.maxSelectableDate) },
                    onClearDate = onClearBirthDate,
                )

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        0.75.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AutoSizeSingleLineText(
                            text = "Ειδοποιήσεις ιστορικών ρεκόρ",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            minFontSize = 11.sp,
                            maxFontSize = 14.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = uiState.recordAlertsEnabled,
                            onCheckedChange = { checked ->
                                haptic.performToggle(checked)
                                onToggleRecordAlerts(checked)
                            },
                        )
                    }
                }

                if (uiState.validationError != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = uiState.validationError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                DayOneConfirmIconButton(
                    onClick = onSave,
                    contentDescription = if (uiState.isOnboarding) "Αποθήκευση & Συνέχεια" else "Αποθήκευση",
                    enabled = !uiState.isSaving && !uiState.isProcessingPhoto,
                    hasUnsavedChanges = uiState.hasUnsavedChanges,
                    iconSize = 26.dp,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                )

                if (!uiState.isOnboarding && uiState.requiresBirthDateCompletion) {
                    HorizontalDivider(
                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                        thickness = 0.75.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                    )
                    HistoryDataManagementSection(onOpenGoogleSheetsSync = onOpenGoogleSheetsSync)
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}
