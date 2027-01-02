package com.dayone.app.ui.components

import android.content.Context
import android.util.Log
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
import com.dayone.app.domain.formatter.SummarySharePrivacyOptions
import com.dayone.app.ui.share.DaySummaryShareManager
import com.dayone.app.ui.share.RenderedSummarySharePreview
import com.dayone.app.ui.share.SummarySharePayload
import com.dayone.app.ui.theme.dayOneAnimateContentSize
import com.dayone.app.ui.theme.performConfirm
import com.dayone.app.ui.theme.performToggle
import kotlinx.coroutines.launch
import java.io.File

private const val PREVIEW_LOG_TAG = "SummarySharePreview"
internal const val SUMMARY_SHARE_PREVIEW_DIALOG_TAG = "summary_share_preview_dialog"

/**
 * Confirmation dialog displaying the exact rendered summary PNG before writing it to cache and
 * launching `ACTION_SEND`. The displayed bitmap and saved PNG come from the same render/compress
 * pass so there is zero divergence, privacy chip toggles refresh the preview live, and canceling
 * leaves zero orphaned temporary files on disk.
 */
@Composable
fun SummarySharePreviewDialog(
    payload: SummarySharePayload,
    hasBabyName: Boolean,
    hasNotes: Boolean,
    includeBabyName: Boolean,
    includeNotes: Boolean,
    onToggleBabyName: () -> Unit,
    onToggleNotes: () -> Unit,
    onDismiss: () -> Unit,
    onShareConfirmed: ((File) -> Unit)? = null,
    renderPreview: suspend (Context, SummarySharePayload, SummarySharePrivacyOptions) -> Result<RenderedSummarySharePreview> =
        DaySummaryShareManager::renderSummarySharePreview,
    writePngBytes: suspend (Context, ByteArray, SummarySharePayload) -> Result<File> = { ctx, bytes, effective ->
        DaySummaryShareManager.writeSummaryPngBytes(ctx, bytes, effective)
    },
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val previewScrollState = rememberScrollState()

    val privacyOptions = remember(includeBabyName, includeNotes) {
        SummarySharePrivacyOptions(
            includeBabyName = includeBabyName,
            includeNotes = includeNotes,
        )
    }
    val effectivePayload = remember(payload, privacyOptions) {
        payload.applyPrivacy(privacyOptions)
    }

    var preview by remember(effectivePayload) { mutableStateOf<RenderedSummarySharePreview?>(null) }
    var renderError by remember(effectivePayload) { mutableStateOf<String?>(null) }
    var shareError by remember { mutableStateOf<String?>(null) }
    var isWriting by remember { mutableStateOf(false) }

    LaunchedEffect(effectivePayload) {
        renderError = null
        shareError = null
        renderPreview(context, payload, privacyOptions)
            .onSuccess { rendered ->
                preview = rendered
            }
            .onFailure {
                renderError = "Δεν ήταν δυνατή η δημιουργία προεπισκόπησης σύνοψης."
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

    val privacySummary = when {
        hasBabyName && !includeBabyName && hasNotes && !includeNotes -> " (χωρίς όνομα & σημειώσεις)"
        hasBabyName && !includeBabyName -> " (χωρίς όνομα)"
        hasNotes && !includeNotes -> " (χωρίς σημειώσεις)"
        else -> ""
    }

    AlertDialog(
        onDismissRequest = {
            if (!isWriting) onDismiss()
        },
        modifier = Modifier
            .testTag(SUMMARY_SHARE_PREVIEW_DIALOG_TAG)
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
                    text = "Προεπισκόπηση σύνοψης",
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
                modifier = Modifier
                    .fillMaxWidth()
                    .dayOneAnimateContentSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (hasBabyName || hasNotes) {
                    SummaryPrivacyFilterChips(
                        hasBabyName = hasBabyName,
                        hasNotes = hasNotes,
                        includeBabyName = includeBabyName,
                        includeNotes = includeNotes,
                        onToggleBabyName = onToggleBabyName,
                        onToggleNotes = onToggleNotes,
                        enabled = !isWriting,
                        showHelperNote = false,
                        nameChipTestTag = "summary_preview_privacy_name",
                        notesChipTestTag = "summary_preview_privacy_notes",
                    )
                }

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
                                .heightIn(max = 360.dp),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(previewScrollState)
                                    .padding(6.dp),
                            ) {
                                Image(
                                    bitmap = imageBitmap,
                                    contentDescription = "Προεπισκόπηση κάρτας σύνοψης PNG",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(aspectRatio),
                                )
                            }
                        }
                        Text(
                            text = "${currentPreview.widthPx} × ${currentPreview.heightPx} px • Ίδια εικόνα με το τελικό PNG$privacySummary",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (shareError != null) {
                    Text(
                        text = shareError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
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
                    modifier = Modifier
                        .weight(1f)
                        .testTag("summary_preview_cancel"),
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
                        shareError = null
                        haptic.performConfirm()
                        coroutineScope.launch {
                            try {
                                writePngBytes(context, readyPreview.pngBytes, effectivePayload)
                                    .onSuccess { file ->
                                        if (onShareConfirmed != null) {
                                            onShareConfirmed(file)
                                            onDismiss()
                                        } else {
                                            val launched = runCatching {
                                                val intent = DaySummaryShareManager.buildImageShareIntent(
                                                    context = context,
                                                    imageFile = file,
                                                )
                                                context.startActivity(intent)
                                            }
                                            if (launched.isFailure) {
                                                runCatching { file.delete() }
                                                    .onFailure { error ->
                                                        Log.w(PREVIEW_LOG_TAG, "Failed to delete temporary summary PNG after share launch failure", error)
                                                    }
                                                shareError = "Δεν βρέθηκε εφαρμογή για κοινοποίηση."
                                            } else {
                                                onDismiss()
                                            }
                                        }
                                    }
                                    .onFailure {
                                        shareError = "Δεν ήταν δυνατή η δημιουργία της εικόνας σύνοψης."
                                    }
                            } finally {
                                isWriting = false
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("summary_preview_confirm"),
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
