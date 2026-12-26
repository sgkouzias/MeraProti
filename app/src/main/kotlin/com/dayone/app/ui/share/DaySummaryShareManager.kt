package com.dayone.app.ui.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import com.dayone.app.domain.backup.runCatchingExceptCancellation
import com.dayone.app.domain.formatter.DayShareSummaryInput
import com.dayone.app.domain.formatter.PeriodShareSummaryInput
import com.dayone.app.domain.formatter.SelectedDatesShareSummaryInput
import com.dayone.app.domain.formatter.SummaryShareFormatter
import com.dayone.app.domain.formatter.SummarySharePrivacyOptions
import com.dayone.app.domain.formatter.normalizeWhitespace
import com.dayone.app.domain.model.TimeSeriesMetric
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/** Unified payload for offline PNG summary card rendering across Day, Month, and Selected Dates. */
sealed interface SummarySharePayload {
    data class Day(val input: DayShareSummaryInput) : SummarySharePayload
    data class Month(val input: PeriodShareSummaryInput, val yearMonth: YearMonth) : SummarySharePayload
    data class SelectedDates(val input: SelectedDatesShareSummaryInput) : SummarySharePayload

    fun applyPrivacy(options: SummarySharePrivacyOptions): SummarySharePayload = when (this) {
        is Day -> Day(input.applyPrivacy(options))
        is Month -> Month(input.applyPrivacy(options), yearMonth)
        is SelectedDates -> SelectedDates(input.applyPrivacy(options))
    }

    fun hasBabyName(): Boolean = when (this) {
        is Day -> normalizeWhitespace(input.babyName) != null
        is Month -> normalizeWhitespace(input.babyName) != null
        is SelectedDates -> normalizeWhitespace(input.babyName) != null
    }

    fun hasNotes(): Boolean = when (this) {
        is Day -> SummaryShareFormatter.normalizeSortedNotes(input.notes).isNotEmpty()
        is Month -> SummaryShareFormatter.normalizeSortedNotes(input.notes).isNotEmpty()
        is SelectedDates -> SummaryShareFormatter.normalizeSortedNotes(input.summary.notes).isNotEmpty()
    }

    fun formatFullSummary(
        options: SummarySharePrivacyOptions = SummarySharePrivacyOptions(),
    ): String = when (this) {
        is Day -> SummaryShareFormatter.formatDaySummary(input, options)
        is Month -> SummaryShareFormatter.formatPeriodSummary(input, options)
        is SelectedDates -> SummaryShareFormatter.formatSelectedDatesSummary(input, options)
    }

    fun formatCompactSummary(
        options: SummarySharePrivacyOptions = SummarySharePrivacyOptions(),
    ): String = when (this) {
        is Day -> SummaryShareFormatter.formatDaySummaryCompactChat(input, options)
        is Month -> SummaryShareFormatter.formatPeriodSummaryCompactChat(input, options)
        is SelectedDates -> SummaryShareFormatter.formatSelectedDatesSummaryCompactChat(input, options)
    }
}

/** Category prefix used to keep summary and chart PNG cache retention independent. */
enum class SharePngCategory(val filePrefix: String) {
    SUMMARY("summary_"),
    CHART("chart_"),
}

/**
 * Holds a single rendered summary preview alongside its exact compressed PNG bytes so the
 * confirmation preview and final shared PNG are guaranteed byte-for-byte identical.
 *
 * Caller owns [bitmap] and should recycle it when no longer displayed.
 */
data class RenderedSummarySharePreview(
    val bitmap: Bitmap,
    val pngBytes: ByteArray,
    val widthPx: Int,
    val heightPx: Int,
    val model: DaySummaryCardModel,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RenderedSummarySharePreview) return false
        return widthPx == other.widthPx &&
            heightPx == other.heightPx &&
            model == other.model &&
            bitmap === other.bitmap &&
            pngBytes.contentEquals(other.pngBytes)
    }

    override fun hashCode(): Int {
        var result = bitmap.hashCode()
        result = 31 * result + pngBytes.contentHashCode()
        result = 31 * result + widthPx
        result = 31 * result + heightPx
        result = 31 * result + model.hashCode()
        return result
    }
}

/**
 * Holds a single rendered chart preview alongside its exact compressed PNG bytes so the
 * confirmation preview and final shared PNG are guaranteed byte-for-byte identical.
 *
 * Caller owns [bitmap] and should recycle it when no longer displayed.
 */
data class RenderedChartSharePreview(
    val bitmap: Bitmap,
    val pngBytes: ByteArray,
    val widthPx: Int,
    val heightPx: Int,
    val model: ChartShareCardModel,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RenderedChartSharePreview) return false
        return widthPx == other.widthPx &&
            heightPx == other.heightPx &&
            model == other.model &&
            bitmap === other.bitmap &&
            pngBytes.contentEquals(other.pngBytes)
    }

    override fun hashCode(): Int {
        var result = bitmap.hashCode()
        result = 31 * result + pngBytes.contentHashCode()
        result = 31 * result + widthPx
        result = 31 * result + heightPx
        result = 31 * result + model.hashCode()
        return result
    }
}

/**
 * Coordinates offline PNG card generation, unique timestamp/nonce filenames, separate category
 * cache cleanup, chart preview compression, and `ACTION_SEND` share intents for Day, Month,
 * Selected Dates summaries, and Time-Series charts.
 */
object DaySummaryShareManager {

    const val SHARE_CACHE_SUBDIR = "share"
    const val SHARE_CLIP_LABEL = "Μέρα Πρώτη"
    const val MAX_RETAINED_PNGS_PER_CATEGORY = 5
    const val HARD_MAX_PNGS_PER_CATEGORY = 20
    const val MIN_DELETE_AGE_MS = 60_000L
    const val MAX_SHARE_PNG_AGE_MS = 24L * 60L * 60L * 1000L

    private val YEAR_MONTH_FILE_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM", Locale.US)

    private val UNIQUE_TIMESTAMP_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS", Locale.US).withZone(ZoneOffset.UTC)

    private val SAFE_NONCE_REGEX = Regex("[^a-z0-9]")

    internal fun generateFileNonce(): String =
        UUID.randomUUID().toString().replace("-", "").take(8)

    private fun formatUniqueSuffix(nowEpochMs: Long, nonce: String): String {
        val ts = UNIQUE_TIMESTAMP_FORMATTER.format(Instant.ofEpochMilli(nowEpochMs))
        val cleanNonce = nonce.lowercase(Locale.US).replace(SAFE_NONCE_REGEX, "").take(12)
            .ifEmpty { generateFileNonce() }
        return "${ts}_$cleanNonce"
    }

    /** Returns a unique cache filename for any summary PNG card type. */
    fun shareFileNameFor(
        payload: SummarySharePayload,
        nowEpochMs: Long = System.currentTimeMillis(),
        nonce: String = generateFileNonce(),
    ): String {
        val baseName = when (payload) {
            is SummarySharePayload.Day ->
                "summary_day_${payload.input.date.format(DateTimeFormatter.ISO_LOCAL_DATE)}"

            is SummarySharePayload.Month ->
                "summary_month_${payload.yearMonth.format(YEAR_MONTH_FILE_FORMATTER)}"

            is SummarySharePayload.SelectedDates -> {
                val sorted = payload.input.summary.selectedDates.distinct().sorted()
                when {
                    sorted.isEmpty() -> "summary_selected"
                    sorted.size == 1 -> "summary_selected_${sorted.first().format(DateTimeFormatter.ISO_LOCAL_DATE)}"
                    else -> "summary_selected_${sorted.first().format(DateTimeFormatter.ISO_LOCAL_DATE)}_to_${sorted.last().format(DateTimeFormatter.ISO_LOCAL_DATE)}"
                }
            }
        }
        return "${baseName}_${formatUniqueSuffix(nowEpochMs, nonce)}.png"
    }

    /** Returns a unique cache filename for a daily summary PNG card. */
    fun shareFileNameForDate(
        date: LocalDate,
        nowEpochMs: Long = System.currentTimeMillis(),
        nonce: String = generateFileNonce(),
    ): String =
        "summary_day_${date.format(DateTimeFormatter.ISO_LOCAL_DATE)}_${formatUniqueSuffix(nowEpochMs, nonce)}.png"

    /** Returns the lowercase filename slug for a chart metric. */
    fun chartMetricFileSlug(metric: TimeSeriesMetric): String = when (metric) {
        TimeSeriesMetric.FEEDINGS -> "feedings"
        TimeSeriesMetric.WEIGHT -> "weight"
        TimeSeriesMetric.HEIGHT -> "height"
        TimeSeriesMetric.SUPPLEMENT_ML -> "supplement_ml"
        TimeSeriesMetric.SUPPLEMENT_PER_FEEDING -> "supplement_per_feeding"
        TimeSeriesMetric.URINE_COUNT -> "urine"
        TimeSeriesMetric.STOOL_COUNT -> "stool"
    }

    /** Returns a unique cache filename for a chart PNG card (`chart_<type>_YYYY-MM-DD_<ts>_<nonce>.png`). */
    fun shareChartFileName(
        metric: TimeSeriesMetric,
        date: LocalDate,
        nowEpochMs: Long = System.currentTimeMillis(),
        nonce: String = generateFileNonce(),
    ): String =
        "chart_${chartMetricFileSlug(metric)}_${date.format(DateTimeFormatter.ISO_LOCAL_DATE)}_${formatUniqueSuffix(nowEpochMs, nonce)}.png"

    /**
     * Deletes stale `*.png` files belonging strictly to [category] directly inside [shareDir]
     * (verified via canonical path).
     *
     * Protects recent unread files younger than [minAgeToDeleteMs] unless total category count
     * exceeds [hardMaxCount]. Files of the other category, non-PNG files, and subdirectories are
     * left untouched.
     */
    fun cleanOldSharePngs(
        shareDir: File,
        category: SharePngCategory,
        nowEpochMs: Long = System.currentTimeMillis(),
        maxRetainCount: Int = MAX_RETAINED_PNGS_PER_CATEGORY,
        minAgeToDeleteMs: Long = MIN_DELETE_AGE_MS,
        maxAgeMs: Long = MAX_SHARE_PNG_AGE_MS,
        hardMaxCount: Int = HARD_MAX_PNGS_PER_CATEGORY,
        excludeFileName: String? = null,
    ): Int {
        val baseDir = runCatching { shareDir.canonicalFile }.getOrNull() ?: return 0
        if (!baseDir.exists() || !baseDir.isDirectory) return 0

        val candidates = baseDir.listFiles()
            ?.mapNotNull { file ->
                val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return@mapNotNull null
                if (
                    canonical.isFile &&
                    canonical.parentFile == baseDir &&
                    canonical.name.endsWith(".png", ignoreCase = true) &&
                    canonical.name.startsWith(category.filePrefix, ignoreCase = true) &&
                    canonical.name != excludeFileName
                ) {
                    canonical
                } else {
                    null
                }
            }
            .orEmpty()
            .sortedWith(
                compareByDescending<File> { it.lastModified() }
                    .thenByDescending { it.name },
            )

        val effectiveMaxRetain = if (excludeFileName != null) {
            (maxRetainCount - 1).coerceAtLeast(0)
        } else {
            maxRetainCount.coerceAtLeast(0)
        }
        val effectiveHardMax = if (excludeFileName != null) {
            (hardMaxCount - 1).coerceAtLeast(0)
        } else {
            hardMaxCount.coerceAtLeast(0)
        }

        var deletedCount = 0
        candidates.forEachIndexed { idx, file ->
            val modified = file.lastModified()
            val ageMs = if (modified > 0L) (nowEpochMs - modified).coerceAtLeast(0L) else Long.MAX_VALUE
            val isWithinUnreadGrace = modified > 0L && ageMs < minAgeToDeleteMs
            val shouldDelete = idx >= effectiveHardMax ||
                (!isWithinUnreadGrace && (idx >= effectiveMaxRetain || ageMs > maxAgeMs))
            if (shouldDelete && file.delete()) {
                deletedCount++
            }
        }
        return deletedCount
    }

    /**
     * Deletes all `*.png` files directly inside [shareDir] (verified via canonical path).
     * Intended for full data reset and test teardown. Non-PNG files and subdirectories remain untouched.
     */
    fun cleanAllSharePngs(shareDir: File): Int {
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
     * Renders a summary preview bitmap and compresses the exact PNG bytes once off the UI thread
     * without writing to disk, so the confirmation dialog displays the identical image that will
     * be written and shared.
     */
    suspend fun renderSummarySharePreview(
        context: Context,
        payload: SummarySharePayload,
        privacyOptions: SummarySharePrivacyOptions = SummarySharePrivacyOptions(),
    ): Result<RenderedSummarySharePreview> = withContext(Dispatchers.Default) {
        val appContext = context.applicationContext
        val effectivePayload = payload.applyPrivacy(privacyOptions)
        val model = DaySummaryCardRenderer.buildSummaryCardModel(effectivePayload)
        var bitmap: Bitmap? = null
        try {
            val rendered = DaySummaryCardRenderer.renderSummaryCardBitmap(appContext, effectivePayload)
            bitmap = rendered
            val pngBytes = compressBitmapToPng(rendered)
            if (!coroutineContext.isActive) {
                if (!rendered.isRecycled) {
                    rendered.recycle()
                }
                throw CancellationException("Summary share preview cancelled")
            }
            Result.success(
                RenderedSummarySharePreview(
                    bitmap = rendered,
                    pngBytes = pngBytes,
                    widthPx = rendered.width,
                    heightPx = rendered.height,
                    model = model,
                ),
            )
        } catch (err: CancellationException) {
            if (bitmap != null && !bitmap.isRecycled) {
                bitmap.recycle()
            }
            throw err
        } catch (err: Throwable) {
            if (bitmap != null && !bitmap.isRecycled) {
                bitmap.recycle()
            }
            Result.failure(err)
        }
    }

    /**
     * Writes pre-rendered summary [pngBytes] to a unique filename under `cacheDir/share/` and
     * prunes only stale summary PNGs.
     */
    suspend fun writeSummaryPngBytes(
        context: Context,
        pngBytes: ByteArray,
        payload: SummarySharePayload,
        nowEpochMs: Long = System.currentTimeMillis(),
        nonce: String = generateFileNonce(),
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatchingExceptCancellation {
            val appContext = context.applicationContext
            writeSharePngBytes(
                appContext = appContext,
                category = SharePngCategory.SUMMARY,
                preferredFileName = shareFileNameFor(payload, nowEpochMs, nonce),
                fallbackFileNameBuilder = { shareFileNameFor(payload, nowEpochMs, generateFileNonce()) },
                pngBytes = pngBytes,
                nowEpochMs = nowEpochMs,
            )
        }
    }

    /**
     * Renders the summary card for [payload] (with [privacyOptions]) off the UI thread, writes it
     * to a unique filename under `cacheDir/share/`, and prunes only stale summary PNGs.
     */
    suspend fun renderAndWriteSummaryPng(
        context: Context,
        payload: SummarySharePayload,
        privacyOptions: SummarySharePrivacyOptions = SummarySharePrivacyOptions(),
        nowEpochMs: Long = System.currentTimeMillis(),
        nonce: String = generateFileNonce(),
    ): Result<File> {
        val effectivePayload = payload.applyPrivacy(privacyOptions)
        val preview = renderSummarySharePreview(context, effectivePayload).getOrElse { return Result.failure(it) }
        return try {
            writeSummaryPngBytes(
                context = context,
                pngBytes = preview.pngBytes,
                payload = effectivePayload,
                nowEpochMs = nowEpochMs,
                nonce = nonce,
            )
        } finally {
            if (!preview.bitmap.isRecycled) {
                preview.bitmap.recycle()
            }
        }
    }

    /** Convenience overload for daily summary cards delegating to [SummarySharePayload.Day]. */
    suspend fun renderAndWriteSummaryPng(
        context: Context,
        input: DayShareSummaryInput,
        privacyOptions: SummarySharePrivacyOptions = SummarySharePrivacyOptions(),
    ): Result<File> = renderAndWriteSummaryPng(context, SummarySharePayload.Day(input), privacyOptions)

    /**
     * Renders a chart preview bitmap and compresses the exact PNG bytes once off the UI thread so
     * the confirmation dialog displays the identical image that will be written and shared.
     */
    suspend fun renderChartSharePreview(
        context: Context,
        input: ChartShareInput,
    ): Result<RenderedChartSharePreview> = withContext(Dispatchers.Default) {
        runCatching {
            val appContext = context.applicationContext
            val model = ChartShareCardRenderer.buildChartShareCardModel(input)
            val bitmap = ChartShareCardRenderer.renderChartCardBitmap(appContext, input)
            val pngBytes = try {
                compressBitmapToPng(bitmap)
            } catch (err: Throwable) {
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
                throw err
            }
            RenderedChartSharePreview(
                bitmap = bitmap,
                pngBytes = pngBytes,
                widthPx = bitmap.width,
                heightPx = bitmap.height,
                model = model,
            )
        }
    }

    /**
     * Writes pre-rendered chart [pngBytes] to a unique filename under `cacheDir/share/` and prunes
     * only stale chart PNGs.
     */
    suspend fun writeChartPngBytes(
        context: Context,
        pngBytes: ByteArray,
        metric: TimeSeriesMetric,
        date: LocalDate,
        nowEpochMs: Long = System.currentTimeMillis(),
        nonce: String = generateFileNonce(),
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val appContext = context.applicationContext
            writeSharePngBytes(
                appContext = appContext,
                category = SharePngCategory.CHART,
                preferredFileName = shareChartFileName(metric, date, nowEpochMs, nonce),
                fallbackFileNameBuilder = { shareChartFileName(metric, date, nowEpochMs, generateFileNonce()) },
                pngBytes = pngBytes,
                nowEpochMs = nowEpochMs,
            )
        }
    }

    /**
     * Renders a high-contrast offline chart card for [input] off the UI thread, writes it to a
     * unique `chart_<type>_YYYY-MM-DD_<ts>_<nonce>.png` under `cacheDir/share/`, and prunes only
     * stale chart PNGs.
     */
    suspend fun renderAndWriteChartPng(
        context: Context,
        input: ChartShareInput,
        nowEpochMs: Long = System.currentTimeMillis(),
        nonce: String = generateFileNonce(),
    ): Result<File> {
        val preview = renderChartSharePreview(context, input).getOrElse { return Result.failure(it) }
        return try {
            writeChartPngBytes(
                context = context,
                pngBytes = preview.pngBytes,
                metric = input.metric,
                date = input.endDate,
                nowEpochMs = nowEpochMs,
                nonce = nonce,
            )
        } finally {
            if (!preview.bitmap.isRecycled) {
                preview.bitmap.recycle()
            }
        }
    }

    private fun compressBitmapToPng(bitmap: Bitmap): ByteArray =
        ByteArrayOutputStream().use { output ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                "Failed to compress share card PNG"
            }
            output.toByteArray()
        }

    private fun writeSharePngBytes(
        appContext: Context,
        category: SharePngCategory,
        preferredFileName: String,
        fallbackFileNameBuilder: () -> String,
        pngBytes: ByteArray,
        nowEpochMs: Long,
    ): File {
        val shareDir = File(appContext.cacheDir, SHARE_CACHE_SUBDIR).apply { mkdirs() }
        var outFile = File(shareDir, preferredFileName)
        var attempts = 0
        while (outFile.exists() && attempts < 8) {
            outFile = File(shareDir, fallbackFileNameBuilder())
            attempts++
        }
        FileOutputStream(outFile).use { output ->
            output.write(pngBytes)
            output.flush()
        }
        cleanOldSharePngs(
            shareDir = shareDir,
            category = category,
            nowEpochMs = nowEpochMs,
            excludeFileName = outFile.name,
        )
        return outFile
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
            clipData = sendIntent.clipData
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
