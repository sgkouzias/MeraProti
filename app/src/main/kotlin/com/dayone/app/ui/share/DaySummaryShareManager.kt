package com.dayone.app.ui.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import com.dayone.app.domain.formatter.DayShareSummaryInput
import com.dayone.app.domain.formatter.PeriodShareSummaryInput
import com.dayone.app.domain.formatter.SelectedDatesShareSummaryInput
import com.dayone.app.domain.model.TimeSeriesMetric
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Unified payload for offline PNG summary card rendering across Day, Month, and Selected Dates. */
sealed interface SummarySharePayload {
    data class Day(val input: DayShareSummaryInput) : SummarySharePayload
    data class Month(val input: PeriodShareSummaryInput, val yearMonth: YearMonth) : SummarySharePayload
    data class SelectedDates(val input: SelectedDatesShareSummaryInput) : SummarySharePayload
}

/**
 * Coordinates offline PNG card generation, cache cleanup, and `ACTION_SEND` share intents for
 * Day, Month, and Selected Dates summaries (both compact chat text and `FileProvider`-backed PNGs).
 */
object DaySummaryShareManager {

    const val SHARE_CACHE_SUBDIR = "share"
    const val SHARE_CLIP_LABEL = "Μέρα Πρώτη"

    private val YEAR_MONTH_FILE_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM", Locale.US)

    /** Returns the deterministic cache filename for any summary PNG card type. */
    fun shareFileNameFor(payload: SummarySharePayload): String = when (payload) {
        is SummarySharePayload.Day ->
            shareFileNameForDate(payload.input.date)

        is SummarySharePayload.Month ->
            "summary_month_${payload.yearMonth.format(YEAR_MONTH_FILE_FORMATTER)}.png"

        is SummarySharePayload.SelectedDates -> {
            val sorted = payload.input.summary.selectedDates.distinct().sorted()
            when {
                sorted.isEmpty() -> "summary_selected.png"
                sorted.size == 1 -> "summary_selected_${sorted.first().format(DateTimeFormatter.ISO_LOCAL_DATE)}.png"
                else -> "summary_selected_${sorted.first().format(DateTimeFormatter.ISO_LOCAL_DATE)}_to_${sorted.last().format(DateTimeFormatter.ISO_LOCAL_DATE)}.png"
            }
        }
    }

    /** Returns the deterministic cache filename for a daily summary PNG card. */
    fun shareFileNameForDate(date: LocalDate): String =
        "summary_day_${date.format(DateTimeFormatter.ISO_LOCAL_DATE)}.png"

    /** Returns the lowercase filename slug for a chart metric. */
    fun chartMetricFileSlug(metric: TimeSeriesMetric): String = when (metric) {
        TimeSeriesMetric.FEEDINGS -> "feedings"
        TimeSeriesMetric.WEIGHT -> "weight"
        TimeSeriesMetric.SUPPLEMENT_ML -> "supplement_ml"
        TimeSeriesMetric.SUPPLEMENT_PER_FEEDING -> "supplement_per_feeding"
        TimeSeriesMetric.URINE_COUNT -> "urine"
        TimeSeriesMetric.STOOL_COUNT -> "stool"
    }

    /** Returns the deterministic cache filename for a chart PNG card (`chart_<type>_YYYY-MM-DD.png`). */
    fun shareChartFileName(metric: TimeSeriesMetric, date: LocalDate): String =
        "chart_${chartMetricFileSlug(metric)}_${date.format(DateTimeFormatter.ISO_LOCAL_DATE)}.png"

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
     * Cleans previous temporary PNGs from `cacheDir/share/`, renders the summary card for
     * [payload] off the UI thread, and writes it to the deterministic filename under `cacheDir/share/`.
     */
    suspend fun renderAndWriteSummaryPng(
        context: Context,
        payload: SummarySharePayload,
    ): Result<File> = writeSharePngBitmap(
        context = context,
        fileName = shareFileNameFor(payload),
    ) { appContext ->
        DaySummaryCardRenderer.renderSummaryCardBitmap(appContext, payload)
    }

    /**
     * Cleans previous temporary PNGs from `cacheDir/share/`, renders a high-contrast offline chart
     * card for [input] off the UI thread, and writes it to `chart_<type>_YYYY-MM-DD.png`.
     */
    suspend fun renderAndWriteChartPng(
        context: Context,
        input: ChartShareInput,
    ): Result<File> = writeSharePngBitmap(
        context = context,
        fileName = shareChartFileName(input.metric, input.endDate),
    ) { appContext ->
        ChartShareCardRenderer.renderChartCardBitmap(appContext, input)
    }

    private suspend fun writeSharePngBitmap(
        context: Context,
        fileName: String,
        renderBitmap: (Context) -> Bitmap,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val appContext = context.applicationContext
            val shareDir = File(appContext.cacheDir, SHARE_CACHE_SUBDIR).apply { mkdirs() }
            cleanOldSharePngs(shareDir)
            val outFile = File(shareDir, fileName)
            val bitmap = renderBitmap(appContext)
            try {
                FileOutputStream(outFile).use { output ->
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                        "Failed to compress share card PNG"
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

    /** Convenience overload for daily summary cards delegating to [SummarySharePayload.Day]. */
    suspend fun renderAndWriteSummaryPng(
        context: Context,
        input: DayShareSummaryInput,
    ): Result<File> = renderAndWriteSummaryPng(context, SummarySharePayload.Day(input))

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
     * Builds a `FileProvider`-backed `ACTION_SEND` chooser for a generated PNG share card with
     * `FLAG_GRANT_READ_URI_PERMISSION` and matching `ClipData`.
     */
    fun buildImageShareIntent(
        context: Context,
        imageFile: File,
        chooserTitle: String = "Κοινοποίηση σύνοψης",
    ): Intent {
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
        return Intent.createChooser(sendIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
