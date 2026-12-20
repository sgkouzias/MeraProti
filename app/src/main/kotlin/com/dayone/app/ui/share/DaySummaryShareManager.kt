package com.dayone.app.ui.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import com.dayone.app.domain.formatter.DayShareSummaryInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Coordinates offline PNG card generation, cache cleanup, and `ACTION_SEND` share intents for the
 * daily summary (both compact chat text and `FileProvider`-backed PNG cards).
 */
object DaySummaryShareManager {

    const val SHARE_CACHE_SUBDIR = "share"
    const val SHARE_CLIP_LABEL = "Μέρα Πρώτη"

    /** Returns the deterministic cache filename for a daily summary PNG card. */
    fun shareFileNameForDate(date: LocalDate): String =
        "summary_${date.format(DateTimeFormatter.ISO_LOCAL_DATE)}.png"

    /**
     * Deletes existing `*.png` files directly inside [shareDir] (verified via canonical path).
     * Non-PNG files and subdirectories are left untouched.
     */
    fun cleanOldSharePngs(shareDir: File): Int {
        val baseDir = runCatching { shareDir.canonicalFile }.getOrNull() ?: return 0
        if (!baseDir.exists() || !baseDir.isDirectory) return 0
        var deletedCount = 0
        baseDir.listFiles()?.forEach { file ->
            val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return@forEach
            if (
                canonical.isFile &&
                canonical.parentFile == baseDir &&
                canonical.name.endsWith(".png", ignoreCase = true)
            ) {
                if (canonical.delete()) {
                    deletedCount++
                }
            }
        }
        return deletedCount
    }

    /**
     * Cleans previous temporary PNGs from `cacheDir/share/`, renders the daily summary card for
     * [input] off the UI thread, and writes `cacheDir/share/summary_YYYY-MM-DD.png`.
     */
    suspend fun renderAndWriteSummaryPng(
        context: Context,
        input: DayShareSummaryInput,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val appContext = context.applicationContext
            val shareDir = File(appContext.cacheDir, SHARE_CACHE_SUBDIR).apply { mkdirs() }
            cleanOldSharePngs(shareDir)
            val outFile = File(shareDir, shareFileNameForDate(input.date))
            val bitmap = DaySummaryCardRenderer.renderDaySummaryCardBitmap(appContext, input)
            try {
                FileOutputStream(outFile).use { output ->
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                        "Failed to compress summary card PNG"
                    }
                    output.flush()
                }
            } finally {
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
            outFile
        }
    }

    /**
     * Builds an `ACTION_SEND` chooser for compact chat text without `EXTRA_SUBJECT` so Viber and
     * Messenger preserve a clean bubble header.
     */
    fun buildCompactTextShareIntent(compactText: String): Intent {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, compactText)
        }
        return Intent.createChooser(sendIntent, "Κοινοποίηση σύνοψης")
    }

    /**
     * Builds a `FileProvider`-backed `ACTION_SEND` chooser for a generated PNG summary card with
     * `FLAG_GRANT_READ_URI_PERMISSION` and matching `ClipData`.
     */
    fun buildImageShareIntent(context: Context, imageFile: File): Intent {
        val appContext = context.applicationContext
        val uri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            imageFile,
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newUri(appContext.contentResolver, SHARE_CLIP_LABEL, uri)
        }
        return Intent.createChooser(sendIntent, "Κοινοποίηση σύνοψης").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
