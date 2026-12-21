package com.dayone.app.ui.share

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.util.Log

private const val CLIPBOARD_LOG_TAG = "SummaryClipboardHelper"

/** Abstraction over platform clipboard reads/writes for pure-JVM unit testing. */
internal interface ClipboardOps {
    fun setSensitivePlainText(label: String, text: String)
    fun readPrimaryText(): String?
    fun clearPrimaryClip()
}

/** Abstraction over delayed main-thread task scheduling for pure-JVM unit testing. */
internal interface DelayedTaskScheduler {
    /** Schedules [action] after [delayMs] and returns a cancellation handle. */
    fun schedule(delayMs: Long, action: () -> Unit): () -> Unit
}

/**
 * Pure-JVM controller enforcing clipboard hygiene for copied summaries:
 * marks copied text as sensitive, schedules automatic clearing after [clearDelayMs],
 * and only clears the clipboard if it still contains the exact text copied by this app.
 */
internal class SummaryClipboardController(
    private val ops: ClipboardOps,
    private val scheduler: DelayedTaskScheduler,
    private val clearDelayMs: Long = SummaryClipboardHelper.DEFAULT_CLIPBOARD_CLEAR_DELAY_MS,
) {
    private var lastCopiedText: String? = null
    private var cancelPendingClear: (() -> Unit)? = null

    fun copySummary(label: String, text: String) {
        cancelPendingClear?.invoke()
        cancelPendingClear = null
        ops.setSensitivePlainText(label, text)
        lastCopiedText = text
        cancelPendingClear = scheduler.schedule(clearDelayMs) {
            cancelPendingClear = null
            clearIfMatchesLastCopied()
        }
    }

    fun clearIfMatchesLastCopied() {
        val expected = lastCopiedText ?: return
        lastCopiedText = null
        val current = ops.readPrimaryText()
        if (current == expected) {
            ops.clearPrimaryClip()
        }
    }

    fun clearNowIfAppSummary() {
        cancelPendingClear?.invoke()
        cancelPendingClear = null
        clearIfMatchesLastCopied()
    }
}

/**
 * Manages clipboard copies of baby summaries with Android sensitive-content marking
 * (`EXTRA_IS_SENSITIVE`) and best-effort auto-clearing after 60 seconds (or on full data reset).
 */
object SummaryClipboardHelper {
    const val EXTRA_IS_SENSITIVE_COMPAT = "android.content.extra.IS_SENSITIVE"
    const val DEFAULT_CLIPBOARD_CLEAR_DELAY_MS = 60_000L

    @Volatile
    private var controller: SummaryClipboardController? = null

    private fun getOrCreateController(context: Context): SummaryClipboardController {
        controller?.let { return it }
        return synchronized(this) {
            controller ?: SummaryClipboardController(
                ops = AndroidClipboardOps(context.applicationContext),
                scheduler = MainHandlerScheduler(),
                clearDelayMs = DEFAULT_CLIPBOARD_CLEAR_DELAY_MS,
            ).also { controller = it }
        }
    }

    fun copySummary(context: Context, label: String, text: String) {
        getOrCreateController(context).copySummary(label, text)
    }

    fun clearIfAppSummary(context: Context) {
        controller?.clearNowIfAppSummary() ?: run {
            // Nothing copied during this process lifecycle.
            Unit
        }
    }

    internal fun buildSensitiveClipData(label: String, text: String): ClipData =
        ClipData.newPlainText(label, text).apply {
            val extras = PersistableBundle().apply {
                val key = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ClipDescription.EXTRA_IS_SENSITIVE
                } else {
                    EXTRA_IS_SENSITIVE_COMPAT
                }
                putBoolean(key, true)
            }
            description.extras = extras
        }

    private class AndroidClipboardOps(
        private val appContext: Context,
    ) : ClipboardOps {
        private val clipboard: ClipboardManager?
            get() = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

        override fun setSensitivePlainText(label: String, text: String) {
            val clip = buildSensitiveClipData(label, text)
            runCatching { clipboard?.setPrimaryClip(clip) }
                .onFailure { error ->
                    Log.w(CLIPBOARD_LOG_TAG, "Failed to copy summary text to clipboard", error)
                }
        }

        override fun readPrimaryText(): String? = runCatching {
            val clip = clipboard?.primaryClip ?: return@runCatching null
            if (clip.itemCount > 0) clip.getItemAt(0).text?.toString() else null
        }.getOrNull()

        override fun clearPrimaryClip() {
            val manager = clipboard ?: return
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    manager.clearPrimaryClip()
                } else {
                    manager.setPrimaryClip(ClipData.newPlainText("", ""))
                }
            }.onFailure { error ->
                Log.w(CLIPBOARD_LOG_TAG, "Failed to clear summary text from clipboard", error)
            }
        }
    }

    private class MainHandlerScheduler : DelayedTaskScheduler {
        private val handler = Handler(Looper.getMainLooper())

        override fun schedule(delayMs: Long, action: () -> Unit): () -> Unit {
            val runnable = Runnable(action)
            handler.postDelayed(runnable, delayMs)
            return { handler.removeCallbacks(runnable) }
        }
    }
}
