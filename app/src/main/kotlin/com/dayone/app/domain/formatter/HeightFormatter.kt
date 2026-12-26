package com.dayone.app.domain.formatter

import com.dayone.app.domain.model.HeightDeltaSummary
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Outcome of parsing a user-entered height string in centimeters. */
sealed interface HeightInputParseResult {
    data object Empty : HeightInputParseResult
    data object InvalidFormat : HeightInputParseResult
    data object NonPositive : HeightInputParseResult
    data class Parsed(val heightMm: Int) : HeightInputParseResult
}

/**
 * Single-source-of-truth formatter and parser for baby height (length) measurements.
 *
 * Canonical storage uses integer millimeters (`heightMm`):
 * - Strictly below `100 cm` (`< 1,00 m`): formatted as integer `cm` (e.g. `52 cm`, `74 cm`).
 * - At or above `100 cm` (`>= 1,00 m`): formatted in meters with 2 decimals in Greek locale
 *   (e.g. `1,00 m`, `1,05 m`). Values like `995..999 mm` that round to `100 cm` promote to `1,00 m`.
 */
object HeightFormatter {

    private const val METER_THRESHOLD_MM = 1000
    private val NUMERIC_CM_REGEX = Regex("""^[+-]?\d+(?:\.\d+)?$""")

    /** Converts a centimeter float value to rounded integer millimeters. */
    fun cmToMm(heightCm: Float): Int =
        BigDecimal.valueOf(heightCm.toDouble())
            .multiply(BigDecimal.TEN)
            .setScale(0, RoundingMode.HALF_UP)
            .intValueExact()

    /** Formats canonical [heightMm] using the unified `< 100 cm` / `>= 100 cm` Greek rule. */
    fun formatHeight(heightMm: Int): String {
        if (heightMm <= 0) return "0 cm"
        if (heightMm < METER_THRESHOLD_MM) {
            val roundedCm = BigDecimal.valueOf(heightMm.toLong(), 1)
                .setScale(0, RoundingMode.HALF_UP)
                .toInt()
            if (roundedCm >= 100) {
                return formatMetersGreek(heightMm)
            }
            return "$roundedCm cm"
        }
        return formatMetersGreek(heightMm)
    }

    /** Formats a centimeter value using the unified `< 100 cm` / `>= 100 cm` Greek rule. */
    fun formatHeightFromCm(heightCm: Float): String {
        if (!heightCm.isFinite() || heightCm <= 0f) return "0 cm"
        val mm = runCatching { cmToMm(heightCm) }.getOrElse { (heightCm * 10f).roundToInt() }
        return formatHeight(mm)
    }

    /** Formats a canonical millimeter delta with explicit `+` / `-` sign using the same `cm` / `m` rule. */
    fun formatSignedDelta(deltaMm: Int): String {
        if (deltaMm == 0) return "0 cm"
        val sign = if (deltaMm > 0) "+" else "-"
        val absMm = abs(deltaMm.toLong())
        if (absMm < METER_THRESHOLD_MM) {
            val roundedCm = BigDecimal.valueOf(absMm, 1)
                .setScale(0, RoundingMode.HALF_UP)
                .toInt()
            return when {
                roundedCm == 0 -> "0 cm"
                roundedCm >= 100 -> "$sign${formatMetersGreek(absMm)}"
                else -> "$sign$roundedCm cm"
            }
        }
        return "$sign${formatMetersGreek(absMm)}"
    }

    /** Formats previous-measurement and birth-height deltas into a single compact Greek label. */
    fun formatDeltaCompact(delta: HeightDeltaSummary): String {
        val deltaPrev = delta.deltaFromPreviousMm
        val deltaBirth = delta.deltaFromBirthMm

        return when {
            delta.isPreviousSameAsBirth && deltaBirth != null ->
                "${formatSignedDelta(deltaBirth)} από γέννηση"

            deltaPrev != null && deltaBirth != null -> {
                val prevRef = delta.previousActualDate?.let { " από ${it.format(DAY_MONTH_SHORT_FORMATTER)}" } ?: " από προηγ."
                "${formatSignedDelta(deltaPrev)}$prevRef • ${formatSignedDelta(deltaBirth)} από γέννηση"
            }

            deltaPrev != null -> {
                val prevRef = delta.previousActualDate?.let { " από ${it.format(DAY_MONTH_SHORT_FORMATTER)}" } ?: " από προηγ."
                "${formatSignedDelta(deltaPrev)}$prevRef"
            }

            deltaBirth != null ->
                "${formatSignedDelta(deltaBirth)} από γέννηση"

            else -> ""
        }
    }

    /** Formats canonical [heightMm] for lossless editing in the cm input field (e.g. `52`, `52,5`, `105`). */
    fun formatInputCm(heightMm: Int): String {
        if (heightMm <= 0) return ""
        return if (heightMm % 10 == 0) {
            (heightMm / 10).toString()
        } else {
            String.format(GREEK_LOCALE, "%.1f", BigDecimal.valueOf(heightMm.toLong(), 1))
        }
    }

    /** Formats canonical [heightMm] as a Locale.US numeric centimeter string for XLSX/CSV export. */
    fun formatExportCm(heightMm: Int): String =
        if (heightMm % 10 == 0) {
            (heightMm / 10).toString()
        } else {
            String.format(Locale.US, "%.1f", BigDecimal.valueOf(heightMm.toLong(), 1))
        }

    /**
     * Parses user-entered centimeter text (accepting comma or dot decimal separator) into canonical
     * rounded millimeters using [BigDecimal] arithmetic.
     */
    fun parseInputCm(raw: String): HeightInputParseResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return HeightInputParseResult.Empty

        val normalized = trimmed.replace(',', '.')
        if (!NUMERIC_CM_REGEX.matches(normalized)) {
            return HeightInputParseResult.InvalidFormat
        }

        val cmDecimal = runCatching { BigDecimal(normalized) }
            .getOrElse { return HeightInputParseResult.InvalidFormat }
        if (cmDecimal.compareTo(BigDecimal.ZERO) <= 0) {
            return HeightInputParseResult.NonPositive
        }

        val mmDecimal = cmDecimal
            .multiply(BigDecimal.TEN)
            .setScale(0, RoundingMode.HALF_UP)

        val mmInt = runCatching { mmDecimal.intValueExact() }
            .getOrElse { return HeightInputParseResult.InvalidFormat }
        if (mmInt <= 0) {
            return HeightInputParseResult.NonPositive
        }
        return HeightInputParseResult.Parsed(mmInt)
    }

    private fun formatMetersGreek(heightMm: Long): String {
        val meters = BigDecimal.valueOf(heightMm, 3).setScale(2, RoundingMode.HALF_UP)
        return String.format(GREEK_LOCALE, "%.2f m", meters)
    }

    private fun formatMetersGreek(heightMm: Int): String = formatMetersGreek(heightMm.toLong())
}
