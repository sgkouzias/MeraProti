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

/**
 * Resolved surface, text, icon, and border colors for neutral info and feedback banners.
 */
@Immutable
data class DayOneBannerStyle(
    val containerColor: Color,
    val contentColor: Color,
    val iconTint: Color,
    val borderColor: Color,
)

/**
 * Returns the neutral/navy-slate banner style used for carried-forward measurement info and
 * delta banners, avoiding heavy saturated green cards on dark or cream surfaces.
 */
fun resolveDayOneInfoBannerStyle(isDarkTheme: Boolean): DayOneBannerStyle = if (isDarkTheme) {
    DayOneBannerStyle(
        containerColor = InfoBannerContainerDark,
        contentColor = InfoBannerOnContainerDark,
        iconTint = InfoBannerIconDark,
        borderColor = InfoBannerBorderDark,
    )
} else {
    DayOneBannerStyle(
        containerColor = InfoBannerContainerLight,
        contentColor = InfoBannerOnContainerLight,
        iconTint = InfoBannerIconLight,
        borderColor = InfoBannerBorderLight,
    )
}

/**
 * Returns the style for [com.dayone.app.ui.components.DayOneFeedbackBanner].
 *
 * Error banners retain Material error container semantics, whereas confirmation banners use a
 * neutral surface and reserve sage green strictly for the icon and subtle border accent.
 */
fun resolveDayOneFeedbackBannerStyle(
    isDarkTheme: Boolean,
    isError: Boolean,
): DayOneBannerStyle = if (isError) {
    val scheme = if (isDarkTheme) DayOneDarkColorScheme else DayOneLightColorScheme
    DayOneBannerStyle(
        containerColor = scheme.errorContainer,
        contentColor = scheme.onErrorContainer,
        iconTint = scheme.onErrorContainer,
        borderColor = scheme.error.copy(alpha = 0.45f),
    )
} else if (isDarkTheme) {
    DayOneBannerStyle(
        containerColor = SuccessBannerContainerDark,
        contentColor = SuccessBannerOnContainerDark,
        iconTint = SuccessBannerIconDark,
        borderColor = SuccessBannerBorderDark,
    )
} else {
    DayOneBannerStyle(
        containerColor = SuccessBannerContainerLight,
        contentColor = SuccessBannerOnContainerLight,
        iconTint = SuccessBannerIconLight,
        borderColor = SuccessBannerBorderLight,
    )
}

/**
 * Resolved container, icon, and border styling for [com.dayone.app.ui.components.DayOneConfirmIconButton].
 */
@Immutable
data class DayOneConfirmIconButtonStyle(
    val containerColor: Color,
    val contentColor: Color,
    val borderColor: Color,
    val borderWidth: Dp,
)

/**
 * Resolves the confirm-checkmark button style: unsaved changes highlight with the active primary
 * CTA palette (`BrandNavy`/`BrandGold` in dark, `SunAmber` in light), while the saved/idle state
 * uses a subtle neutral container and border in harmony with neighboring top-bar actions.
 */
fun resolveDayOneConfirmIconButtonStyle(
    isDarkTheme: Boolean,
    hasUnsavedChanges: Boolean,
    enabled: Boolean,
): DayOneConfirmIconButtonStyle {
    if (hasUnsavedChanges) {
        val ctaStyle = resolveDayOnePrimaryCtaStyle(isDarkTheme)
        val defaultBorder = ctaStyle.borderColor
            ?: DayOneLightColorScheme.primaryContainer.copy(alpha = 0.85f)
        return DayOneConfirmIconButtonStyle(
            containerColor = if (enabled) ctaStyle.containerColor else ctaStyle.containerColor.copy(alpha = 0.38f),
            contentColor = if (enabled) ctaStyle.contentColor else ctaStyle.contentColor.copy(alpha = 0.72f),
            borderColor = if (enabled) defaultBorder else defaultBorder.copy(alpha = 0.38f),
            borderWidth = if (ctaStyle.borderColor != null) ctaStyle.borderWidth else 1.dp,
        )
    }
    return if (isDarkTheme) {
        DayOneConfirmIconButtonStyle(
            containerColor = if (enabled) NightSurfaceHigh else NightSurfaceLow,
            contentColor = if (enabled) NightMutedInk else NightMutedInk.copy(alpha = 0.45f),
            borderColor = if (enabled) NightOutline else NightOutlineVariant,
            borderWidth = 1.dp,
        )
    } else {
        DayOneConfirmIconButtonStyle(
            containerColor = if (enabled) CreamSurfaceLow else CreamSurfaceLow.copy(alpha = 0.6f),
            contentColor = if (enabled) CreamMutedInk else CreamMutedInk.copy(alpha = 0.45f),
            borderColor = if (enabled) CreamPaperGrid else CreamOutlineVariant,
            borderWidth = 1.dp,
        )
    }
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
