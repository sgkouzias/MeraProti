package com.dayone.app.ui.timeseries

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dayone.app.ui.components.AutoSizeSingleLineText
import com.dayone.app.ui.components.dayOnePrimaryCtaBorder
import com.dayone.app.ui.components.dayOnePrimaryCtaButtonColors
import com.dayone.app.ui.components.dayOneVerticalDismissSweep
import com.dayone.app.ui.share.ChartShareInput
import com.dayone.app.ui.share.DaySummaryShareManager
import com.dayone.app.ui.share.RenderedChartSharePreview
import com.dayone.app.ui.theme.performConfirm
import com.dayone.app.ui.theme.performToggle
import kotlinx.coroutines.launch

internal const val CHART_SHARE_PREVIEW_DIALOG_TAG = "chart_share_preview_dialog"

/**
 * Confirmation dialog displaying the exact rendered chart PNG before writing it to cache and
 * launching `ACTION_SEND`. The displayed bitmap and saved PNG come from the same render/compress
 * pass so there is zero silent cropping or divergence.
 */
@Composable
internal fun ChartSharePreviewDialog(
    shareInput: ChartShareInput,
    onDismiss: () -> Unit,
    onShareError: (String) -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val previewScrollState = rememberScrollState()

    var preview by remember(shareInput) { mutableStateOf<RenderedChartSharePreview?>(null) }
    var renderError by remember(shareInput) { mutableStateOf<String?>(null) }
    var isWriting by remember(shareInput) { mutableStateOf(false) }

    LaunchedEffect(shareInput) {
        renderError = null
        DaySummaryShareManager.renderChartSharePreview(context, shareInput)
            .onSuccess { rendered ->
                preview = rendered
            }
            .onFailure {
                renderError = "Δεν ήταν δυνατή η δημιουργία προεπισκόπησης γραφήματος."
            }
    }

    DisposableEffect(preview) {
        val current = preview
        onDispose {
            if (current != null && !current.bitmap.isRecycled) {
                current.bitmap.recycle()
            }
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (!isWriting) onDismiss()
        },
        modifier = Modifier
            .testTag(CHART_SHARE_PREVIEW_DIALOG_TAG)
            // Non-destructive preview overlay: allow swipe-down dismiss when idle and at scroll top.
            .dayOneVerticalDismissSweep(
                enabled = !isWriting,
                canStartDismiss = { previewScrollState.value == 0 },
                onDismiss = {
                    haptic.performToggle(false)
                    onDismiss()
                },
            ),
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AutoSizeSingleLineText(
                    text = "Προεπισκόπηση γραφήματος",
                    style = MaterialTheme.typography.titleLarge,
                    minFontSize = 15.sp,
                    maxFontSize = 20.sp,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onDismiss,
                    enabled = !isWriting,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Κλείσιμο",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val currentPreview = preview
                when {
                    renderError != null -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = renderError.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }

                    currentPreview == null -> {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(32.dp))
                        }
                    }

                    else -> {
                        val imageBitmap = remember(currentPreview) {
                            currentPreview.bitmap.asImageBitmap()
                        }
                        val aspectRatio = remember(currentPreview) {
                            currentPreview.widthPx.toFloat() / currentPreview.heightPx.toFloat().coerceAtLeast(1f)
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                0.75.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .heightIn(max = 380.dp),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(previewScrollState)
                                    .padding(6.dp),
                            ) {
                                Image(
                                    bitmap = imageBitmap,
                                    contentDescription = "Προεπισκόπηση κάρτας γραφήματος PNG",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(aspectRatio),
                                )
                            }
                        }
                        Text(
                            text = "${currentPreview.widthPx} × ${currentPreview.heightPx} px • Ίδια εικόνα με το τελικό PNG (χωρίς όνομα ή σημειώσεις)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isWriting,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    AutoSizeSingleLineText(
                        text = "Άκυρο",
                        style = MaterialTheme.typography.labelLarge,
                        minFontSize = 11.sp,
                        maxFontSize = 14.sp,
                    )
                }
                Button(
                    enabled = preview != null && renderError == null && !isWriting,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    border = dayOnePrimaryCtaBorder(
                        enabled = preview != null && renderError == null && !isWriting,
                    ),
                    colors = dayOnePrimaryCtaButtonColors(),
                    onClick = {
                        val readyPreview = preview ?: return@Button
                        if (isWriting) return@Button
                        isWriting = true
                        haptic.performConfirm()
                        coroutineScope.launch {
                            try {
                                val writeResult = DaySummaryShareManager.writeChartPngBytes(
                                    context = context,
                                    pngBytes = readyPreview.pngBytes,
                                    metric = shareInput.metric,
                                    date = shareInput.endDate,
                                )
                                writeResult
                                    .onSuccess { file ->
                                        val launched = runCatching {
                                            val intent = DaySummaryShareManager.buildImageShareIntent(
                                                context = context,
                                                imageFile = file,
                                                chooserTitle = "Κοινοποίηση γραφήματος",
                                            )
                                            context.startActivity(intent)
                                        }
                                        if (launched.isFailure) {
                                            onShareError("Δεν βρέθηκε εφαρμογή για κοινοποίηση.")
                                        }
                                        onDismiss()
                                    }
                                    .onFailure {
                                        onShareError("Δεν ήταν δυνατή η δημιουργία της εικόνας γραφήματος.")
                                        onDismiss()
                                    }
                            } finally {
                                isWriting = false
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    if (isWriting) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        AutoSizeSingleLineText(
                            text = "Κοινοποίηση",
                            style = MaterialTheme.typography.labelLarge,
                            minFontSize = 11.sp,
                            maxFontSize = 14.sp,
                        )
                    }
                }
            }
        },
    )
}
