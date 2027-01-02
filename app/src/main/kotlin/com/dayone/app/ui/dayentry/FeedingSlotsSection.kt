package com.dayone.app.ui.dayentry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.effectiveSupplementMl
import com.dayone.app.ui.components.AutoSizeSingleLineText
import com.dayone.app.ui.components.CompactIconButton
import com.dayone.app.ui.components.DayOneSectionCard
import com.dayone.app.ui.theme.buildMetricValueUnit
import com.dayone.app.ui.theme.dayOneAnimateContentSize
import com.dayone.app.ui.theme.dayOneColors
import com.dayone.app.ui.theme.performToggle
import com.dayone.app.ui.theme.tabularNumbers
import com.dayone.app.ui.util.GreekFormatters

/**
 * Displays the chronological list of [FeedingSlot] entries for the selected day under the
 * «Έναρξη ταΐσματος» header, hiding add/edit/delete controls and showing saved notes read-only
 * when [isViewOnly] is enabled.
 */
@Composable
internal fun FeedingSlotsSection(
    slots: List<FeedingSlot>,
    onOpenAddSlot: () -> Unit,
    onOpenEditSlot: (FeedingSlot) -> Unit,
    onDeleteSlot: (Long) -> Unit,
    isViewOnly: Boolean = false,
) {
    DayOneSectionCard {
        Column(
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 16.dp)
                .dayOneAnimateContentSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Έναρξη ταΐσματος",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.dayOneColors.feedingsContainer,
                ) {
                    Text(
                        text = "${slots.size}",
                        style = MaterialTheme.typography.labelLarge.tabularNumbers().copy(
                            fontWeight = FontWeight.Bold,
                        ),
                        color = MaterialTheme.dayOneColors.onFeedingsContainer,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            if (slots.isEmpty()) {
                Text(
                    text = "Δεν έχουν καταχωρηθεί διαστήματα ταΐσματος για αυτή την ημέρα.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    slots.forEachIndexed { index, slot ->
                        key(slot.id) {
                            FeedingSlotRow(
                                index = index,
                                slot = slot,
                                isViewOnly = isViewOnly,
                                onEdit = { onOpenEditSlot(slot) },
                                onDelete = { onDeleteSlot(slot.id) },
                            )
                        }
                    }
                }
            }

            if (!isViewOnly) {
                OutlinedButton(
                    onClick = onOpenAddSlot,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Προσθήκη ταΐσματος",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun FeedingSlotRow(
    index: Int,
    slot: FeedingSlot,
    isViewOnly: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.dayOneColors.feedingsContainer,
            ) {
                Text(
                    text = GreekFormatters.formatTimeMinutes(slot.timeMinutesOfDay),
                    style = MaterialTheme.typography.labelMedium.tabularNumbers().copy(
                        fontSize = 13.sp,
                        lineHeight = 1.35.em,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp,
                    ),
                    color = MaterialTheme.dayOneColors.onFeedingsContainer,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                AutoSizeSingleLineText(
                    text = "${index + 1}. ${GreekFormatters.feedingTypeLabel(slot.feedingType)}",
                    style = MaterialTheme.typography.labelLarge.tabularNumbers().copy(
                        fontSize = 13.5.sp,
                        lineHeight = 1.35.em,
                        letterSpacing = (-0.15).sp,
                    ),
                    minFontSize = 9.5.sp,
                    maxFontSize = 13.5.sp,
                    modifier = Modifier.fillMaxWidth(),
                )
                val displayAmountMl = slot.effectiveSupplementMl
                if (displayAmountMl > 0) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.dayOneColors.supplementContainer,
                    ) {
                        val styledAmount = remember(displayAmountMl) {
                            buildMetricValueUnit(
                                value = displayAmountMl.toString(),
                                unit = "ml",
                                valueWeight = FontWeight.Bold,
                                unitWeight = FontWeight.Normal,
                            )
                        }
                        Text(
                            text = styledAmount,
                            style = MaterialTheme.typography.labelMedium.tabularNumbers().copy(
                                fontSize = 11.5.sp,
                                lineHeight = 1.35.em,
                            ),
                            color = MaterialTheme.dayOneColors.onSupplementContainer,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
                if (isViewOnly && slot.note.isNotBlank()) {
                    Text(
                        text = slot.note.trim(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!isViewOnly) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CompactIconButton(
                        onClick = onEdit,
                        width = 48.dp,
                        height = 48.dp,
                        modifier = Modifier.testTag("feeding_slot_edit_${slot.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Επεξεργασία διαστήματος",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    CompactIconButton(
                        onClick = {
                            haptic.performToggle(false)
                            onDelete()
                        },
                        width = 48.dp,
                        height = 48.dp,
                        modifier = Modifier.testTag("feeding_slot_delete_${slot.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Διαγραφή διαστήματος",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}
