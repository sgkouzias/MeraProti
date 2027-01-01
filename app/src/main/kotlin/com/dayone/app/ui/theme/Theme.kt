package com.dayone.app.ui.theme

import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dayone.app.domain.model.TimeSeriesMetric

/** Light Material 3 color scheme for Μέρα Πρώτη. */
internal val DayOneLightColorScheme = lightColorScheme(
    primary = SunAmber,
    onPrimary = Color.White,
    primaryContainer = SunContainer,
    onPrimaryContainer = SunOnContainer,
    secondary = SkyTeal,
    onSecondary = Color.White,
    secondaryContainer = SkyContainer,
    onSecondaryContainer = SkyOnContainer,
    tertiary = SoftSage,
    onTertiary = Color.White,
    tertiaryContainer = SoftSageContainer,
    onTertiaryContainer = SoftSageOnContainer,
    background = CreamBackground,
    onBackground = CreamInk,
    surface = CreamSurface,
    onSurface = CreamInk,
    surfaceVariant = CreamWarmContainer,
    onSurfaceVariant = CreamMutedInk,
    surfaceContainerLowest = CreamSurface,
    surfaceContainerLow = CreamSurfaceLow,
    surfaceContainer = CreamWarmContainer,
    surfaceContainerHigh = CreamSurfaceHigh,
    surfaceContainerHighest = CreamSurfaceHighest,
    outline = CreamPaperGrid,
    outlineVariant = CreamOutlineVariant,
    error = ErrorCoral,
    onError = Color.White,
    errorContainer = ErrorCoralContainer,
    onErrorContainer = Color(0xFF410E08),
)

internal val DayOneDarkColorScheme = darkColorScheme(
    primary = SunBright,
    onPrimary = Color(0xFF2C1C00),
    primaryContainer = NightSunContainer,
    onPrimaryContainer = NightOnSunContainer,
    secondary = Color(0xFF9AC5D8),
    onSecondary = Color(0xFF102A36),
    secondaryContainer = NightSkyContainer,
    onSecondaryContainer = NightOnSkyContainer,
    tertiary = Color(0xFF8CCFB0),
    onTertiary = Color(0xFF0A3322),
    tertiaryContainer = NightSageContainer,
    onTertiaryContainer = NightOnSageContainer,
    background = NightBackground,
    onBackground = NightInk,
    surface = NightSurface,
    onSurface = NightInk,
    surfaceVariant = NightSurfaceHigh,
    onSurfaceVariant = NightMutedInk,
    surfaceContainerLowest = NightSurfaceLowest,
    surfaceContainerLow = NightSurfaceLow,
    surfaceContainer = NightSurface,
    surfaceContainerHigh = NightSurfaceHigh,
    surfaceContainerHighest = NightSurfaceHighest,
    outline = NightOutline,
    outlineVariant = NightOutlineVariant,
    error = NightError,
    onError = NightOnError,
    errorContainer = NightErrorContainer,
    onErrorContainer = NightOnErrorContainer,
)

@Immutable
data class DayOnePrimaryCtaStyle(
    val containerColor: Color,
    val contentColor: Color,
    val borderColor: Color?,
    val borderWidth: Dp,
)

/**
 * Resolves the primary CTA style: dark mode bridges to the Welcome screen's flat [BrandNavy]
 * container with a crisp [BrandGold] border, while light mode preserves the warm [SunAmber] CTA.
 */
fun resolveDayOnePrimaryCtaStyle(isDarkTheme: Boolean): DayOnePrimaryCtaStyle = if (isDarkTheme) {
    DayOnePrimaryCtaStyle(
        containerColor = BrandNavy,
        contentColor = BrandOnNavy,
        borderColor = BrandGold,
        borderWidth = 1.25.dp,
    )
} else {
    DayOnePrimaryCtaStyle(
        containerColor = DayOneLightColorScheme.primary,
        contentColor = DayOneLightColorScheme.onPrimary,
        borderColor = null,
        borderWidth = 0.dp,
    )
}

@Immutable
data class DayOneExtendedColors(
    val isDark: Boolean,
    val feedings: Color,
    val feedingsContainer: Color,
    val onFeedingsContainer: Color,
    val supplement: Color,
    val supplementContainer: Color,
    val onSupplementContainer: Color,
    val supplementPerFeeding: Color,
    val supplementPerFeedingContainer: Color,
    val onSupplementPerFeedingContainer: Color,
    val weight: Color,
    val weightContainer: Color,
    val onWeightContainer: Color,
    val height: Color,
    val heightContainer: Color,
    val onHeightContainer: Color,
    val urine: Color,
    val urineContainer: Color,
    val onUrineContainer: Color,
    val stool: Color,
    val stoolContainer: Color,
    val onStoolContainer: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val warningBorder: Color,
) {
    fun forMetric(metric: TimeSeriesMetric): Color = when (metric) {
        TimeSeriesMetric.FEEDINGS -> feedings
        TimeSeriesMetric.WEIGHT -> weight
        TimeSeriesMetric.HEIGHT -> height
        TimeSeriesMetric.SUPPLEMENT_ML -> supplement
        TimeSeriesMetric.SUPPLEMENT_PER_FEEDING -> supplementPerFeeding
        TimeSeriesMetric.STOOL_COUNT -> stool
        TimeSeriesMetric.URINE_COUNT -> urine
    }
}

internal val DayOneLightExtendedColors = DayOneExtendedColors(
    isDark = false,
    feedings = CategoryFeedingsLight,
    feedingsContainer = CategoryFeedingsContainerLight,
    onFeedingsContainer = CategoryFeedingsOnContainerLight,
    supplement = CategorySupplementLight,
    supplementContainer = CategorySupplementContainerLight,
    onSupplementContainer = CategorySupplementOnContainerLight,
    supplementPerFeeding = CategorySupplementPerFeedingLight,
    supplementPerFeedingContainer = CategorySupplementPerFeedingContainerLight,
    onSupplementPerFeedingContainer = CategorySupplementPerFeedingOnContainerLight,
    weight = CategoryWeightLight,
    weightContainer = CategoryWeightContainerLight,
    onWeightContainer = CategoryWeightOnContainerLight,
    height = CategoryHeightLight,
    heightContainer = CategoryHeightContainerLight,
    onHeightContainer = CategoryHeightOnContainerLight,
    urine = CategoryUrineLight,
    urineContainer = CategoryUrineContainerLight,
    onUrineContainer = CategoryUrineOnContainerLight,
    stool = CategoryStoolLight,
    stoolContainer = CategoryStoolContainerLight,
    onStoolContainer = CategoryStoolOnContainerLight,
    warningContainer = WarningBannerContainerLight,
    onWarningContainer = WarningBannerOnContainerLight,
    warningBorder = WarningBannerBorderLight,
)

internal val DayOneDarkExtendedColors = DayOneExtendedColors(
    isDark = true,
    feedings = CategoryFeedingsDark,
    feedingsContainer = CategoryFeedingsContainerDark,
    onFeedingsContainer = CategoryFeedingsOnContainerDark,
    supplement = CategorySupplementDark,
    supplementContainer = CategorySupplementContainerDark,
    onSupplementContainer = CategorySupplementOnContainerDark,
    supplementPerFeeding = CategorySupplementPerFeedingDark,
    supplementPerFeedingContainer = CategorySupplementPerFeedingContainerDark,
    onSupplementPerFeedingContainer = CategorySupplementPerFeedingOnContainerDark,
    weight = CategoryWeightDark,
    weightContainer = CategoryWeightContainerDark,
    onWeightContainer = CategoryWeightOnContainerDark,
    height = CategoryHeightDark,
    heightContainer = CategoryHeightContainerDark,
    onHeightContainer = CategoryHeightOnContainerDark,
    urine = CategoryUrineDark,
    urineContainer = CategoryUrineContainerDark,
    onUrineContainer = CategoryUrineOnContainerDark,
    stool = CategoryStoolDark,
    stoolContainer = CategoryStoolContainerDark,
    onStoolContainer = CategoryStoolOnContainerDark,
    warningContainer = WarningBannerContainerDark,
    onWarningContainer = WarningBannerOnContainerDark,
    warningBorder = WarningBannerBorderDark,
)

val LocalDayOneColors = staticCompositionLocalOf { DayOneLightExtendedColors }

val MaterialTheme.dayOneColors: DayOneExtendedColors
    @Composable
    @ReadOnlyComposable
    get() = LocalDayOneColors.current

@Composable
fun DayOneTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DayOneDarkColorScheme else DayOneLightColorScheme
    val extendedColors = if (darkTheme) DayOneDarkExtendedColors else DayOneLightExtendedColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        DisposableEffect(view, darkTheme) {
            view.context.findComponentActivity()?.enableEdgeToEdge(
                statusBarStyle = createDayOneStatusBarStyle(darkTheme),
                navigationBarStyle = createDayOneNavigationBarStyle(darkTheme),
            )
            onDispose {}
        }
    }

    CompositionLocalProvider(LocalDayOneColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DayOneTypography,
            content = content,
        )
    }
}
