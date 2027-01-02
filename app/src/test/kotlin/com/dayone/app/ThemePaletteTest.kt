package com.dayone.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.dayone.app.ui.calendar.resolveMonthlyMeasurementCardStyle
import com.dayone.app.ui.theme.BrandGold
import com.dayone.app.ui.theme.BrandLogoGold
import com.dayone.app.ui.theme.BrandLogoGoldLight
import com.dayone.app.ui.theme.BrandLogoNavy
import com.dayone.app.ui.theme.BrandLogoNavyDark
import com.dayone.app.ui.theme.BrandNavy
import com.dayone.app.ui.theme.BrandNavyDeep
import com.dayone.app.ui.theme.BrandNavyOnDark
import com.dayone.app.ui.theme.BrandNavyWordmark
import com.dayone.app.ui.theme.BrandOnNavy
import com.dayone.app.ui.theme.CreamBackground
import com.dayone.app.ui.theme.CreamSurface
import com.dayone.app.ui.theme.CreamSurfaceHigh
import com.dayone.app.ui.theme.CreamSurfaceLow
import com.dayone.app.ui.theme.CreamWarmContainer
import com.dayone.app.ui.theme.DayOneDarkColorScheme
import com.dayone.app.ui.theme.DayOneDarkExtendedColors
import com.dayone.app.ui.theme.DayOneLightColorScheme
import com.dayone.app.ui.theme.DayOneLightExtendedColors
import com.dayone.app.ui.theme.NightBackground
import com.dayone.app.ui.theme.NightSageContainer
import com.dayone.app.ui.theme.NightSurface
import com.dayone.app.ui.theme.NightSurfaceHigh
import com.dayone.app.ui.theme.NightSurfaceHighest
import com.dayone.app.ui.theme.NightSurfaceLow
import com.dayone.app.ui.theme.NightSurfaceLowest
import com.dayone.app.ui.theme.SoftSageContainer
import com.dayone.app.ui.theme.WelcomeActionContent
import com.dayone.app.ui.theme.WelcomeDarkBackdropBottom
import com.dayone.app.ui.theme.WelcomePrimaryButtonBorder
import com.dayone.app.ui.theme.WelcomePrimaryButtonContainer
import com.dayone.app.ui.theme.WelcomeSecondaryButtonBorder
import com.dayone.app.ui.theme.WelcomeSecondaryButtonContainer
import com.dayone.app.ui.theme.calendarBrandTitleColors
import com.dayone.app.ui.theme.resolveDayOneConfirmIconButtonStyle
import com.dayone.app.ui.theme.resolveDayOneFeedbackBannerStyle
import com.dayone.app.ui.theme.resolveDayOneInfoBannerStyle
import com.dayone.app.ui.theme.resolveDayOnePrimaryCtaStyle
import com.dayone.app.ui.welcome.resolveWelcomePalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class ThemePaletteTest {

    @Test
    fun `dark surfaces are warm and strictly increase in luminance across depth ladder`() {
        val ladder = listOf(
            "NightSurfaceLowest" to NightSurfaceLowest,
            "NightBackground" to NightBackground,
            "NightSurfaceLow" to NightSurfaceLow,
            "NightSurface" to NightSurface,
            "NightSurfaceHigh" to NightSurfaceHigh,
            "NightSurfaceHighest" to NightSurfaceHighest,
        )

        ladder.forEach { (name, color) ->
            assertTrue("$name must be warm (red >= blue)", color.red >= color.blue)
        }

        for (i in 0 until ladder.lastIndex) {
            val (lowerName, lowerColor) = ladder[i]
            val (higherName, higherColor) = ladder[i + 1]
            assertTrue(
                "$higherName luminance (${higherColor.luminance()}) must be > $lowerName (${lowerColor.luminance()})",
                higherColor.luminance() > lowerColor.luminance(),
            )
        }
    }

    @Test
    fun `light surfaces are warm and maintain clean surface-to-background separation`() {
        val lightSurfaces = listOf(
            "CreamSurface" to CreamSurface,
            "CreamBackground" to CreamBackground,
            "CreamSurfaceLow" to CreamSurfaceLow,
            "CreamWarmContainer" to CreamWarmContainer,
            "CreamSurfaceHigh" to CreamSurfaceHigh,
        )

        lightSurfaces.forEach { (name, color) ->
            assertTrue("$name must be warm (red >= blue)", color.red >= color.blue)
        }

        assertTrue(
            "CreamSurface must be brighter than CreamBackground",
            CreamSurface.luminance() > CreamBackground.luminance(),
        )
        assertTrue(
            "CreamBackground must be brighter than CreamSurfaceLow",
            CreamBackground.luminance() > CreamSurfaceLow.luminance(),
        )
    }

    @Test
    fun `light and dark color schemes satisfy WCAG AA contrast for text and primary actions`() {
        listOf(
            "Light" to DayOneLightColorScheme,
            "Dark" to DayOneDarkColorScheme,
        ).forEach { (themeName, scheme) ->
            assertWcagAa("$themeName onBackground/background", scheme.onBackground, scheme.background)
            assertWcagAa("$themeName onSurface/surface", scheme.onSurface, scheme.surface)
            assertWcagAa("$themeName onSurfaceVariant/surface", scheme.onSurfaceVariant, scheme.surface)
            assertWcagAa("$themeName onPrimary/primary", scheme.onPrimary, scheme.primary)
            assertWcagAa("$themeName onPrimaryContainer/primaryContainer", scheme.onPrimaryContainer, scheme.primaryContainer)
            assertWcagAa("$themeName onTertiaryContainer/tertiaryContainer", scheme.onTertiaryContainer, scheme.tertiaryContainer)
        }
    }

    @Test
    fun `semantic category colors and containers satisfy WCAG AA contrast in light and dark themes`() {
        listOf(
            Triple("Light", DayOneLightColorScheme, DayOneLightExtendedColors),
            Triple("Dark", DayOneDarkColorScheme, DayOneDarkExtendedColors),
        ).forEach { (themeName, scheme, ext) ->
            assertWcagAa("$themeName feedings/surface", ext.feedings, scheme.surface)
            assertWcagAa("$themeName supplement/surface", ext.supplement, scheme.surface)
            assertWcagAa("$themeName supplementPerFeeding/surface", ext.supplementPerFeeding, scheme.surface)
            assertWcagAa("$themeName weight/surface", ext.weight, scheme.surface)
            assertWcagAa("$themeName height/surface", ext.height, scheme.surface)
            assertWcagAa("$themeName urine/surface", ext.urine, scheme.surface)
            assertWcagAa("$themeName stool/surface", ext.stool, scheme.surface)

            assertWcagAa("$themeName onFeedingsContainer", ext.onFeedingsContainer, ext.feedingsContainer)
            assertWcagAa("$themeName onSupplementContainer", ext.onSupplementContainer, ext.supplementContainer)
            assertWcagAa(
                "$themeName onSupplementPerFeedingContainer",
                ext.onSupplementPerFeedingContainer,
                ext.supplementPerFeedingContainer,
            )
            assertWcagAa("$themeName onWeightContainer", ext.onWeightContainer, ext.weightContainer)
            assertWcagAa("$themeName onHeightContainer", ext.onHeightContainer, ext.heightContainer)
            assertWcagAa("$themeName onUrineContainer", ext.onUrineContainer, ext.urineContainer)
            assertWcagAa("$themeName onStoolContainer", ext.onStoolContainer, ext.stoolContainer)
            assertWcagAaa("$themeName onWarningContainer", ext.onWarningContainer, ext.warningContainer)
        }
    }

    @Test
    fun `calendar brand title colors match logo tokens and satisfy WCAG AA contrast`() {
        val lightColors = calendarBrandTitleColors(isDarkTheme = false)
        assertEquals(BrandLogoNavy, lightColors.mera)
        assertEquals(BrandLogoGoldLight, lightColors.proti)
        assertWcagAa("Light brand title Μέρα/background", lightColors.mera, DayOneLightColorScheme.background)
        assertWcagAa("Light brand title Πρώτη/background", lightColors.proti, DayOneLightColorScheme.background)

        val darkColors = calendarBrandTitleColors(isDarkTheme = true)
        assertEquals(BrandLogoNavyDark, darkColors.mera)
        assertEquals(BrandLogoGold, darkColors.proti)
        assertWcagAa("Dark brand title Μέρα/background", darkColors.mera, DayOneDarkColorScheme.background)
        assertWcagAa("Dark brand title Πρώτη/background", darkColors.proti, DayOneDarkColorScheme.background)
    }

    @Test
    fun `supplementPerFeeding KPI tokens satisfy WCAG AAA on calendar cell surfaces and AA on selected cells`() {
        val lightSurface = DayOneLightColorScheme.surface
        val lightHasData = lerp(lightSurface, DayOneLightColorScheme.surfaceContainerHigh, 0.38f)
        val lightToday = lerp(lightSurface, DayOneLightColorScheme.primaryContainer, 0.48f)
        val lightDayOne = lerp(lightSurface, DayOneLightColorScheme.primaryContainer, 0.62f)
        val lightSelected = lerp(lightSurface, DayOneLightColorScheme.primary, 0.14f)

        val lightKpi = DayOneLightExtendedColors.supplementPerFeeding
        assertWcagAaa("Light KPI/surface", lightKpi, lightSurface)
        assertWcagAaa("Light KPI/hasData", lightKpi, lightHasData)
        assertWcagAaa("Light KPI/today", lightKpi, lightToday)
        assertWcagAaa("Light KPI/dayOne", lightKpi, lightDayOne)
        assertWcagAaa("Light KPI/selected", lightKpi, lightSelected)

        val darkSurface = DayOneDarkColorScheme.surface
        val darkHasData = lerp(darkSurface, DayOneDarkColorScheme.surfaceContainerHigh, 0.48f)
        val darkToday = lerp(darkSurface, DayOneDarkColorScheme.primaryContainer, 0.36f)
        val darkDayOne = lerp(darkSurface, DayOneDarkColorScheme.primaryContainer, 0.78f)
        val darkSelected = lerp(darkSurface, DayOneDarkColorScheme.primary, 0.22f)

        val darkKpi = DayOneDarkExtendedColors.supplementPerFeeding
        assertWcagAaa("Dark KPI/surface", darkKpi, darkSurface)
        assertWcagAaa("Dark KPI/hasData", darkKpi, darkHasData)
        assertWcagAaa("Dark KPI/today", darkKpi, darkToday)
        assertWcagAaa("Dark KPI/dayOne", darkKpi, darkDayOne)
        assertWcagAa("Dark KPI/selected", darkKpi, darkSelected)

        listOf(
            "Light" to Pair(DayOneLightColorScheme, DayOneLightExtendedColors),
            "Dark" to Pair(DayOneDarkColorScheme, DayOneDarkExtendedColors),
        ).forEach { (themeName, pair) ->
            val (scheme, ext) = pair
            val kpi = ext.supplementPerFeeding
            assertTrue("$themeName KPI distinct from supplement", kpi != ext.supplement)
            assertTrue("$themeName KPI distinct from weight", kpi != ext.weight)
            assertTrue("$themeName KPI distinct from height", kpi != ext.height)
            assertTrue("$themeName KPI distinct from onSurfaceVariant", kpi != scheme.onSurfaceVariant)
        }
    }

    @Test
    fun `welcome screen flat navy-and-gold palette satisfies WCAG contrast and preserves primary hierarchy`() {
        listOf(
            "Light" to resolveWelcomePalette(isDarkTheme = false),
            "Dark" to resolveWelcomePalette(isDarkTheme = true),
        ).forEach { (themeName, palette) ->
            assertEquals(WelcomePrimaryButtonContainer, palette.primaryContainer)
            assertEquals(WelcomePrimaryButtonBorder, palette.primaryBorder)
            assertEquals(WelcomeSecondaryButtonContainer, palette.secondaryContainer)
            assertEquals(WelcomeSecondaryButtonBorder, palette.secondaryBorder)
            assertEquals(WelcomeActionContent, palette.actionContent)
            assertTrue(
                "$themeName primary and secondary containers must be distinct",
                palette.primaryContainer != palette.secondaryContainer,
            )
            assertTrue(
                "$themeName primary and secondary borders must be distinct",
                palette.primaryBorder != palette.secondaryBorder,
            )
            assertWcagAaa("$themeName welcome primary text", palette.actionContent, palette.primaryContainer)
            assertWcagAaa("$themeName welcome secondary text", palette.actionContent, palette.secondaryContainer)
            assertWcagUi("$themeName welcome primary icon", palette.primaryIcon, palette.primaryContainer)
            assertWcagUi("$themeName welcome secondary icon", palette.secondaryIcon, palette.secondaryContainer)
            assertWcagAa("$themeName welcome primary border/dark backdrop", palette.primaryBorder, WelcomeDarkBackdropBottom)
            assertWcagAa("$themeName welcome secondary border/dark backdrop", palette.secondaryBorder, WelcomeDarkBackdropBottom)
        }

        val darkPalette = resolveWelcomePalette(isDarkTheme = true)
        darkPalette.backdropColors.forEachIndexed { index, color ->
            assertTrue("Welcome dark backdrop[$index] must be warm (red >= blue)", color.red >= color.blue)
        }
    }

    @Test
    fun `BrandNavy and BrandGold act as single source of truth for dark-mode primary CTAs`() {
        assertEquals(BrandNavyWordmark, BrandLogoNavy)
        assertEquals(BrandNavyOnDark, BrandLogoNavyDark)
        assertEquals(BrandNavy, WelcomePrimaryButtonContainer)
        assertEquals(BrandGold, WelcomePrimaryButtonBorder)
        assertEquals(BrandNavyDeep, WelcomeSecondaryButtonContainer)
        assertEquals(BrandOnNavy, WelcomeActionContent)

        val darkCta = resolveDayOnePrimaryCtaStyle(isDarkTheme = true)
        assertEquals(BrandNavy, darkCta.containerColor)
        assertEquals(BrandOnNavy, darkCta.contentColor)
        assertEquals(BrandGold, darkCta.borderColor)
        assertTrue("Dark CTA border must be positive", darkCta.borderWidth.value > 0f)
        assertWcagAaa("Dark CTA text on BrandNavy", darkCta.contentColor, darkCta.containerColor)
        assertWcagUi("Dark CTA BrandGold border on BrandNavy", darkCta.borderColor!!, darkCta.containerColor)
        assertWcagAa("Dark CTA BrandGold border on NightSurface", darkCta.borderColor, NightSurface)

        val lightCta = resolveDayOnePrimaryCtaStyle(isDarkTheme = false)
        assertEquals(DayOneLightColorScheme.primary, lightCta.containerColor)
        assertEquals(DayOneLightColorScheme.onPrimary, lightCta.contentColor)
        assertEquals(null, lightCta.borderColor)
        assertWcagAa("Light CTA text on primary", lightCta.contentColor, lightCta.containerColor)
    }

    @Test
    fun `previous measurement info banners use neutral navy-slate surfaces with WCAG contrast`() {
        listOf(
            Triple("Light", false, DayOneLightExtendedColors),
            Triple("Dark", true, DayOneDarkExtendedColors),
        ).forEach { (themeName, isDark, ext) ->
            val style = resolveDayOneInfoBannerStyle(isDarkTheme = isDark)
            assertTrue(
                "$themeName info banner must be navy-slate (blue >= green), not green",
                style.containerColor.blue >= style.containerColor.green,
            )
            assertTrue("$themeName info banner must not use NightSageContainer", style.containerColor != NightSageContainer)
            assertTrue("$themeName info banner must not use SoftSageContainer", style.containerColor != SoftSageContainer)
            assertTrue("$themeName info banner must not use weightContainer", style.containerColor != ext.weightContainer)
            assertTrue("$themeName info banner border must differ from container", style.borderColor != style.containerColor)
            assertWcagAaa("$themeName info banner text", style.contentColor, style.containerColor)
            assertWcagAa("$themeName info banner icon", style.iconTint, style.containerColor)
        }
    }

    @Test
    fun `saved confirm icon button uses neutral container and border without green fill`() {
        listOf(
            "Light" to false,
            "Dark" to true,
        ).forEach { (themeName, isDark) ->
            val savedEnabled = resolveDayOneConfirmIconButtonStyle(
                isDarkTheme = isDark,
                hasUnsavedChanges = false,
                enabled = true,
            )
            val scheme = if (isDark) DayOneDarkColorScheme else DayOneLightColorScheme
            assertTrue("$themeName saved checkmark must not use tertiaryContainer", savedEnabled.containerColor != scheme.tertiaryContainer)
            assertTrue("$themeName saved checkmark must not use NightSageContainer", savedEnabled.containerColor != NightSageContainer)
            assertTrue("$themeName saved checkmark must not use SoftSageContainer", savedEnabled.containerColor != SoftSageContainer)
            assertTrue("$themeName saved checkmark border must be positive", savedEnabled.borderWidth.value > 0f)
            assertTrue("$themeName saved checkmark border must differ from container", savedEnabled.borderColor != savedEnabled.containerColor)
            assertWcagAa("$themeName saved checkmark icon contrast", savedEnabled.contentColor, savedEnabled.containerColor)

            val savedDisabled = resolveDayOneConfirmIconButtonStyle(
                isDarkTheme = isDark,
                hasUnsavedChanges = false,
                enabled = false,
            )
            assertTrue("$themeName disabled saved checkmark must not use tertiaryContainer", savedDisabled.containerColor != scheme.tertiaryContainer)

            val unsavedEnabled = resolveDayOneConfirmIconButtonStyle(
                isDarkTheme = isDark,
                hasUnsavedChanges = true,
                enabled = true,
            )
            val expectedCta = resolveDayOnePrimaryCtaStyle(isDark)
            assertEquals(expectedCta.containerColor, unsavedEnabled.containerColor)
            assertEquals(expectedCta.contentColor, unsavedEnabled.contentColor)
            if (isDark) {
                assertEquals(BrandGold, unsavedEnabled.borderColor)
            }
        }
    }

    @Test
    fun `success feedback banner keeps neutral surface and reserves green for icon and border accent`() {
        listOf(
            "Light" to false,
            "Dark" to true,
        ).forEach { (themeName, isDark) ->
            val scheme = if (isDark) DayOneDarkColorScheme else DayOneLightColorScheme
            val success = resolveDayOneFeedbackBannerStyle(isDarkTheme = isDark, isError = false)
            assertTrue("$themeName success banner must not use tertiaryContainer", success.containerColor != scheme.tertiaryContainer)
            assertTrue("$themeName success banner must not use NightSageContainer", success.containerColor != NightSageContainer)
            assertTrue("$themeName success banner must not use SoftSageContainer", success.containerColor != SoftSageContainer)
            assertTrue(
                "$themeName success banner icon must carry green semantic accent",
                success.iconTint.green > success.iconTint.red,
            )
            assertTrue(
                "$themeName success banner border must carry green semantic accent",
                success.borderColor.green > success.borderColor.red,
            )
            assertWcagAaa("$themeName success banner text", success.contentColor, success.containerColor)
            assertWcagAa("$themeName success banner icon", success.iconTint, success.containerColor)

            val error = resolveDayOneFeedbackBannerStyle(isDarkTheme = isDark, isError = true)
            assertEquals(scheme.errorContainer, error.containerColor)
            assertEquals(scheme.onErrorContainer, error.contentColor)
            assertWcagAa("$themeName error banner text", error.contentColor, error.containerColor)
        }
    }

    @Test
    fun `monthly summary measurement card uses neutral navy-slate surface without heavy green and satisfies WCAG contrast`() {
        listOf(
            Triple("Light", false, DayOneLightExtendedColors),
            Triple("Dark", true, DayOneDarkExtendedColors),
        ).forEach { (themeName, isDark, ext) ->
            val style = resolveMonthlyMeasurementCardStyle(isDarkTheme = isDark)
            assertEquals(resolveDayOneInfoBannerStyle(isDark), style)
            assertTrue(
                "$themeName monthly measurement card must be navy-slate (blue >= green)",
                style.containerColor.blue >= style.containerColor.green,
            )
            assertTrue("$themeName monthly card must not use weightContainer", style.containerColor != ext.weightContainer)
            assertTrue("$themeName monthly card must not use NightSageContainer", style.containerColor != NightSageContainer)
            assertTrue("$themeName monthly card must not use SoftSageContainer", style.containerColor != SoftSageContainer)
            assertTrue("$themeName monthly card border must differ from container", style.borderColor != style.containerColor)
            assertWcagAaa("$themeName monthly card primary text", style.contentColor, style.containerColor)
            val compositedSubtitle = style.contentColor.copy(alpha = 0.85f).compositeOver(style.containerColor)
            assertWcagAaa("$themeName monthly card subtitle text", compositedSubtitle, style.containerColor)
            assertWcagAa("$themeName monthly card weight icon", ext.weight, style.containerColor)
            assertWcagAa("$themeName monthly card height icon", ext.height, style.containerColor)
        }
    }

    private fun assertWcagAaa(label: String, foreground: Color, background: Color) {
        val ratio = contrastRatio(foreground, background)
        assertTrue("$label contrast ratio $ratio must be >= 7.0", ratio >= 7.0f)
    }

    private fun assertWcagAa(label: String, foreground: Color, background: Color) {
        val ratio = contrastRatio(foreground, background)
        assertTrue("$label contrast ratio $ratio must be >= 4.5", ratio >= 4.5f)
    }

    private fun assertWcagUi(label: String, foreground: Color, background: Color) {
        val ratio = contrastRatio(foreground, background)
        assertTrue("$label contrast ratio $ratio must be >= 3.0", ratio >= 3.0f)
    }

    private fun contrastRatio(c1: Color, c2: Color): Float {
        val l1 = c1.luminance()
        val l2 = c2.luminance()
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05f) / (darker + 0.05f)
    }
}
