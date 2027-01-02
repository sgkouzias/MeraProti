package com.dayone.app.ui.dayentry

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.byValue
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.allowsSupplementMl
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.domain.validation.ValidationError
import com.dayone.app.ui.components.AutoSizeSingleLineText
import com.dayone.app.ui.components.DayOneCancelIconButton
import com.dayone.app.ui.components.DayOneConfirmIconButton
import com.dayone.app.ui.theme.performSelectionTick
import com.dayone.app.ui.theme.tabularNumbers
import com.dayone.app.ui.util.GreekFormatters
import java.time.Clock
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale

internal val FEEDING_ML_PRESETS = listOf(30, 60, 90, 120)
internal const val FEEDING_SLOT_TIME_ERROR_TAG = "feeding_slot_time_error"
internal const val FEEDING_SLOT_HOUR_INPUT_TAG = "feeding_slot_hour_input"
internal const val FEEDING_SLOT_MINUTE_INPUT_TAG = "feeding_slot_minute_input"

/**
 * Modal dialog for creating or editing a [FeedingSlot], featuring exact hour/minute steppers,
 * a clock picker, feeding type chips, optional `ml` with `30/60/90/120` preset chips (hidden and
 * cleared via `rememberSaveable` whenever [FeedingType.BREAST] is selected so prior values never
 * resurrect after rotation), inline exact-minute (`HH:mm`) duplicate validation with edit
 * self-exclusion (`initialSlot.id > 0L`) and TalkBack semantics that keep the dialog open with
 * user input intact, a multiline wrapping note field, future-timestamp guards (local `ZoneId`),
 * and `Close`/`Check` action buttons reflecting [hasFeedingSlotUnsavedChanges].
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun FeedingSlotDialog(
    initialSlot: FeedingSlot,
    onDismiss: () -> Unit,
    onConfirm: (timeMinutes: Int, type: FeedingType, amountMlRaw: String, note: String) -> Unit,
    existingSlots: List<FeedingSlot> = emptyList(),
    clock: Clock = Clock.systemDefaultZone(),
    externalErrorMessage: String? = null,
    onClearExternalError: () -> Unit = {},
) {
    val initialHour = (initialSlot.timeMinutesOfDay / 60).coerceIn(0, 23)
    val initialMinute = (initialSlot.timeMinutesOfDay % 60).coerceIn(0, 59)
    val slotKey = "${initialSlot.id}_${initialSlot.dayDate}_${initialSlot.timeMinutesOfDay}"

    var hour by rememberSaveable(slotKey) { mutableIntStateOf(initialHour) }
    var minute by rememberSaveable(slotKey) { mutableIntStateOf(initialMinute) }
    val hourState = rememberSaveable(slotKey, saver = TextFieldState.Saver) {
        TextFieldState(initialText = formatTwoDigits(initialHour))
    }
    val minuteState = rememberSaveable(slotKey, saver = TextFieldState.Saver) {
        TextFieldState(initialText = formatTwoDigits(initialMinute))
    }
    var showClockPicker by rememberSaveable(slotKey) { mutableStateOf(false) }

    var selectedType by rememberSaveable(slotKey) { mutableStateOf(initialSlot.feedingType) }
    var amountMlRaw by rememberSaveable(slotKey) {
        mutableStateOf(
            if (initialSlot.feedingType.allowsSupplementMl) {
                initialSlot.amountMl?.toString().orEmpty()
            } else {
                ""
            },
        )
    }
    var note by rememberSaveable(slotKey) { mutableStateOf(initialSlot.note) }

    val allowsSupplementMl = selectedType.allowsSupplementMl
    if (!allowsSupplementMl && amountMlRaw.isNotEmpty()) {
        amountMlRaw = ""
    }

    LaunchedEffect(hourState) {
        var isFirstEmission = true
        snapshotFlow { hourState.text.toString() }.collect { text ->
            text.toIntOrNull()?.takeIf { it in 0..23 }?.let { hour = it }
            if (isFirstEmission) {
                isFirstEmission = false
            } else {
                onClearExternalError()
            }
        }
    }
    LaunchedEffect(minuteState) {
        var isFirstEmission = true
        snapshotFlow { minuteState.text.toString() }.collect { text ->
            text.toIntOrNull()?.takeIf { it in 0..59 }?.let { minute = it }
            if (isFirstEmission) {
                isFirstEmission = false
            } else {
                onClearExternalError()
            }
        }
    }

    fun setExactTime(newHour: Int, newMinute: Int) {
        val h = newHour.coerceIn(0, 23)
        val m = newMinute.coerceIn(0, 59)
        hour = h
        minute = m
        hourState.setTextAndPlaceCursorAtEnd(formatTwoDigits(h))
        minuteState.setTextAndPlaceCursorAtEnd(formatTwoDigits(m))
    }

    val hourText = hourState.text.toString()
    val minuteText = minuteState.text.toString()
    val parsedHour = hourText.toIntOrNull()?.takeIf { it in 0..23 }
    val parsedMinute = minuteText.toIntOrNull()?.takeIf { it in 0..59 }
    val isTimeValid = parsedHour != null && parsedMinute != null
    val nowDateTime = LocalDateTime.now(clock)
    val today = nowDateTime.toLocalDate()
    val nowMinutes = DayOneValidator.toCanonicalMinuteOfDay(nowDateTime.toLocalTime())
    val selectedMinutes = (parsedHour ?: hour) * 60 + (parsedMinute ?: minute)
    val isFutureDate = initialSlot.dayDate.isAfter(today)
    val isFutureTime = !isFutureDate && initialSlot.dayDate == today && selectedMinutes > nowMinutes
    val isTimestampAllowed = !isFutureDate && !isFutureTime
    val duplicateTimeErrorText = GreekFormatters.validationErrorMessage(ValidationError.DUPLICATE_SLOT_TIME)
    // Self-exclude initialSlot.id during edits (id > 0L) so changing only type/ml/note is allowed.
    val isDuplicateTime = isTimeValid && DayOneValidator.hasDuplicateSlotTime(
        candidateDayDate = initialSlot.dayDate,
        candidateTimeMinutes = selectedMinutes,
        existingSlots = existingSlots,
        excludingSlotId = initialSlot.id.takeIf { it > 0L },
    )
    val isExternalDuplicateError = externalErrorMessage == duplicateTimeErrorText
    val timeErrorText: String? = when {
        !isTimeValid -> "Εισάγετε έγκυρη ώρα (00–23) και λεπτά (00–59)"
        isFutureDate -> "Δεν επιτρέπεται καταχώρηση σε μελλοντική ημερομηνία."
        isFutureTime -> "Δεν επιτρέπεται καταχώρηση σε μελλοντική ώρα."
        isDuplicateTime -> duplicateTimeErrorText
        isExternalDuplicateError -> externalErrorMessage
        else -> null
    }
    val isNoteTooLong = note.trim().length > DayOneValidator.MAX_SLOT_NOTE_LENGTH
    val amountMlError: String? = if (allowsSupplementMl && amountMlRaw.isNotBlank()) {
        val parsed = amountMlRaw.trim().toIntOrNull()
        when {
            parsed == null ->
                "Τα ml του διαστήματος πρέπει να είναι ακέραιος αριθμός (0 – ${DayOneValidator.MAX_SLOT_AMOUNT_ML} ml)."
            parsed < DayOneValidator.MIN_SLOT_AMOUNT_ML ->
                GreekFormatters.validationErrorMessage(ValidationError.NEGATIVE_SLOT_AMOUNT_ML)
            parsed > DayOneValidator.MAX_SLOT_AMOUNT_ML ->
                GreekFormatters.validationErrorMessage(ValidationError.SLOT_AMOUNT_ML_TOO_HIGH)
            else -> null
        }
    } else {
        null
    }
    val effectiveAmountMlError = amountMlError
        ?: externalErrorMessage?.takeIf { allowsSupplementMl && it.contains("ml", ignoreCase = true) }
    val nonMlExternalError = externalErrorMessage?.takeUnless {
        (allowsSupplementMl && it.contains("ml", ignoreCase = true)) ||
            it == duplicateTimeErrorText
    }
    val hasUnsavedChanges = hasFeedingSlotUnsavedChanges(
        initialSlot = initialSlot,
        hourText = hourText,
        minuteText = minuteText,
        selectedType = selectedType,
        amountMlRaw = amountMlRaw,
        note = note,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        // Intentionally omit swipe-down dismissal: this dialog holds user drafts and inline
        // validation errors (ml > 500, duplicate HH:mm) that must never be lost accidentally.
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            AutoSizeSingleLineText(
                text = if (initialSlot.id == 0L) "Νέο διάστημα ταΐσματος" else "Επεξεργασία διαστήματος",
                style = MaterialTheme.typography.titleLarge,
                minFontSize = 16.sp,
                maxFontSize = 20.sp,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .imePadding()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = { showClockPicker = true },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AccessTime,
                                contentDescription = "Επιλογή ώρας από ρολόι",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = GreekFormatters.formatTimeMinutes(
                                    (parsedHour ?: hour) * 60 + (parsedMinute ?: minute),
                                ),
                                style = MaterialTheme.typography.titleMedium.tabularNumbers().copy(
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            val now = LocalTime.now(clock)
                            setExactTime(now.hour, now.minute)
                        },
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccessTime,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Τώρα",
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }

                // Exact hour and 1-minute steppers + direct numeric entry (00..23, 00..59)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val currentHour = parsedHour ?: hour
                    val currentMinute = parsedMinute ?: minute
                    val isTodaySlot = initialSlot.dayDate == today
                    TimeUnitStepper(
                        label = "Ώρα",
                        state = hourState,
                        isError = parsedHour == null || isFutureDate || isFutureTime || isDuplicateTime || isExternalDuplicateError,
                        onMinus = { setExactTime((currentHour + 23) % 24, currentMinute) },
                        onPlus = {
                            val nextHour = (currentHour + 1) % 24
                            if (!isTodaySlot || nextHour * 60 + currentMinute <= nowMinutes) {
                                setExactTime(nextHour, currentMinute)
                            }
                        },
                        inputTestTag = FEEDING_SLOT_HOUR_INPUT_TAG,
                        errorDescription = timeErrorText,
                        modifier = Modifier.weight(1f),
                    )
                    TimeUnitStepper(
                        label = "Λεπτά",
                        state = minuteState,
                        isError = parsedMinute == null || isFutureDate || isFutureTime || isDuplicateTime || isExternalDuplicateError,
                        onMinus = { setExactTime(currentHour, (currentMinute + 59) % 60) },
                        onPlus = {
                            val nextMinute = (currentMinute + 1) % 60
                            if (!isTodaySlot || currentHour * 60 + nextMinute <= nowMinutes) {
                                setExactTime(currentHour, nextMinute)
                            }
                        },
                        inputTestTag = FEEDING_SLOT_MINUTE_INPUT_TAG,
                        errorDescription = timeErrorText,
                        modifier = Modifier.weight(1f),
                    )
                }

                if (timeErrorText != null) {
                    Text(
                        text = timeErrorText,
                        style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .testTag(FEEDING_SLOT_TIME_ERROR_TAG)
                            .semantics {
                                liveRegion = LiveRegionMode.Polite
                                error(timeErrorText)
                                contentDescription = "Σφάλμα ώρας: $timeErrorText"
                            },
                    )
                } else {
                    Text(
                        text = "Πληκτρολογήστε, πατήστε ±1 ή αγγίξτε την ώρα για ρολόι",
                        style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Τύπος ταΐσματος",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FeedingType.entries.forEach { type ->
                            FilterChip(
                                selected = selectedType == type,
                                onClick = {
                                    selectedType = type
                                    if (!type.allowsSupplementMl) {
                                        amountMlRaw = ""
                                    }
                                },
                                label = {
                                    Text(
                                        text = GreekFormatters.feedingTypeLabel(type),
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                },
                                modifier = Modifier.testTag("feeding_type_chip_${type.name.lowercase(Locale.US)}"),
                            )
                        }
                    }
                }

                if (allowsSupplementMl) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = amountMlRaw,
                            onValueChange = { raw ->
                                amountMlRaw = raw.filter { it.isDigit() }
                                onClearExternalError()
                            },
                            isError = effectiveAmountMlError != null,
                            supportingText = effectiveAmountMlError?.let { errorText ->
                                {
                                    Text(
                                        text = errorText,
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.testTag("feeding_slot_amount_ml_error"),
                                    )
                                }
                            },
                            textStyle = MaterialTheme.typography.bodyLarge.tabularNumbers().copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                            label = { Text("Ποσότητα ml (προαιρετικό)") },
                            suffix = {
                                Text(
                                    text = "ml",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Normal,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("feeding_slot_amount_ml_field"),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            FEEDING_ML_PRESETS.forEach { preset ->
                                val isSelected = amountMlRaw.trim() == preset.toString()
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        amountMlRaw = preset.toString()
                                        onClearExternalError()
                                    },
                                    label = {
                                        Text(
                                            text = "$preset ml",
                                            style = MaterialTheme.typography.labelMedium.tabularNumbers(),
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    },
                                    modifier = Modifier.testTag("feeding_ml_preset_$preset"),
                                )
                            }
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            0.75.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("feeding_slot_breast_ml_notice"),
                    ) {
                        Text(
                            text = "Η ποσότητα σε ml δεν εφαρμόζεται στον μητρικό θηλασμό.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Σημείωση (προαιρετικό)") },
                    placeholder = { Text("π.χ. Αριστερό / Δεξί, ήρεμο") },
                    isError = isNoteTooLong,
                    supportingText = {
                        Text(
                            text = if (isNoteTooLong) {
                                "Έως ${DayOneValidator.MAX_SLOT_NOTE_LENGTH} χαρακτήρες (${note.trim().length}/${DayOneValidator.MAX_SLOT_NOTE_LENGTH})"
                            } else {
                                "${note.trim().length}/${DayOneValidator.MAX_SLOT_NOTE_LENGTH}"
                            },
                            style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                        )
                    },
                    singleLine = false,
                    minLines = 2,
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Default,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (nonMlExternalError != null) {
                    Text(
                        text = nonMlExternalError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("feeding_slot_dialog_error"),
                    )
                }
            }
        },
        confirmButton = {
            DayOneConfirmIconButton(
                enabled = isTimeValid && isTimestampAllowed && !isDuplicateTime && !isNoteTooLong,
                hasUnsavedChanges = hasUnsavedChanges,
                contentDescription = "Αποθήκευση",
                iconSize = 22.dp,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.size(width = 56.dp, height = 48.dp),
                onClick = {
                    if (amountMlError != null || isDuplicateTime) {
                        return@DayOneConfirmIconButton
                    }
                    val finalHour = parsedHour ?: hour
                    val finalMinute = parsedMinute ?: minute
                    val finalMinutes = finalHour * 60 + finalMinute
                    val freshNow = LocalDateTime.now(clock)
                    val freshToday = freshNow.toLocalDate()
                    val freshNowMinutes = DayOneValidator.toCanonicalMinuteOfDay(freshNow.toLocalTime())
                    val stillAllowed = !initialSlot.dayDate.isAfter(freshToday) &&
                        (initialSlot.dayDate != freshToday || finalMinutes <= freshNowMinutes)
                    if (stillAllowed) {
                        onConfirm(
                            finalMinutes,
                            selectedType,
                            if (allowsSupplementMl) amountMlRaw else "",
                            note,
                        )
                    }
                },
            )
        },
        dismissButton = {
            DayOneCancelIconButton(
                onClick = onDismiss,
                contentDescription = "Άκυρο",
                iconSize = 20.dp,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.size(width = 48.dp, height = 48.dp),
            )
        },
    )

    if (showClockPicker) {
        val timePickerState = rememberTimePickerState(
            initialHour = parsedHour ?: hour,
            initialMinute = parsedMinute ?: minute,
            is24Hour = true,
        )
        val pickedMinutes = timePickerState.hour * 60 + timePickerState.minute
        val clockNow = LocalDateTime.now(clock)
        val isPickedFuture = initialSlot.dayDate.isAfter(clockNow.toLocalDate()) ||
            (initialSlot.dayDate == clockNow.toLocalDate() &&
                pickedMinutes > DayOneValidator.toCanonicalMinuteOfDay(clockNow.toLocalTime()))
        val isPickedDuplicate = DayOneValidator.hasDuplicateSlotTime(
            candidateDayDate = initialSlot.dayDate,
            candidateTimeMinutes = pickedMinutes,
            existingSlots = existingSlots,
            excludingSlotId = initialSlot.id.takeIf { it > 0L },
        )
        val clockPickerErrorText = when {
            isPickedFuture -> "Δεν επιτρέπεται επιλογή μελλοντικής ώρας."
            isPickedDuplicate -> duplicateTimeErrorText
            else -> null
        }
        AlertDialog(
            onDismissRequest = { showClockPicker = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Επιλογή ακριβούς ώρας") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TimePicker(state = timePickerState)
                    if (clockPickerErrorText != null) {
                        Text(
                            text = clockPickerErrorText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.semantics {
                                liveRegion = LiveRegionMode.Polite
                                error(clockPickerErrorText)
                                contentDescription = "Σφάλμα ώρας: $clockPickerErrorText"
                            },
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isPickedFuture && !isPickedDuplicate,
                    onClick = {
                        setExactTime(timePickerState.hour, timePickerState.minute)
                        showClockPicker = false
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
                TextButton(onClick = { showClockPicker = false }) {
                    Text(
                        text = "Άκυρο",
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            },
        )
    }
}

@Composable
private fun TimeUnitStepper(
    label: String,
    state: TextFieldState,
    isError: Boolean,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier,
    inputTestTag: String? = null,
    errorDescription: String? = null,
) {
    val haptic = LocalHapticFeedback.current
    val borderColor = if (isError) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    }
    val borderWidth = if (isError) 1.dp else 0.75.dp

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(width = borderWidth, color = borderColor),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(
                    onClick = {
                        haptic.performSelectionTick()
                        onMinus()
                    },
                    modifier = Modifier.size(width = 36.dp, height = 48.dp),
                ) {
                    Icon(Icons.Rounded.Remove, contentDescription = "Μείωση $label")
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(width = borderWidth, color = borderColor),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicTextField(
                            state = state,
                            inputTransformation = TwoDigitNumericInputTransformation,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            textStyle = MaterialTheme.typography.titleMedium.tabularNumbers().copy(
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                color = if (isError) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics {
                                    contentDescription = label
                                    if (isError && errorDescription != null) {
                                        error(errorDescription)
                                    }
                                }
                                .then(
                                    if (inputTestTag != null) Modifier.testTag(inputTestTag) else Modifier,
                                ),
                        )
                    }
                }
                IconButton(
                    onClick = {
                        haptic.performSelectionTick()
                        onPlus()
                    },
                    modifier = Modifier.size(width = 36.dp, height = 48.dp),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Αύξηση $label")
                }
            }
        }
    }
}

private val TwoDigitNumericInputTransformation = InputTransformation.byValue { _, proposed ->
    if (proposed.length <= 2 && proposed.all { it.isDigit() }) {
        proposed
    } else {
        proposed.filter { it.isDigit() }.take(2)
    }
}

private fun formatTwoDigits(value: Int): String =
    String.format(Locale.US, "%02d", value)

/**
 * Returns `true` when creating a new slot (`id == 0L`) or when any editable field in the dialog
 * differs from [initialSlot].
 */
internal fun hasFeedingSlotUnsavedChanges(
    initialSlot: FeedingSlot,
    hourText: String,
    minuteText: String,
    selectedType: FeedingType,
    amountMlRaw: String,
    note: String,
): Boolean {
    if (initialSlot.id == 0L) return true
    val parsedHour = hourText.toIntOrNull()?.takeIf { it in 0..23 } ?: return true
    val parsedMinute = minuteText.toIntOrNull()?.takeIf { it in 0..59 } ?: return true
    if (parsedHour * 60 + parsedMinute != initialSlot.timeMinutesOfDay) return true
    if (selectedType != initialSlot.feedingType) return true
    if (note != initialSlot.note) return true

    val currentAmountTrimmed = if (selectedType.allowsSupplementMl) amountMlRaw.trim() else ""
    return if (currentAmountTrimmed.isEmpty()) {
        initialSlot.amountMl != null
    } else {
        val parsedAmount = currentAmountTrimmed.toIntOrNull() ?: return true
        parsedAmount != initialSlot.amountMl
    }
}
