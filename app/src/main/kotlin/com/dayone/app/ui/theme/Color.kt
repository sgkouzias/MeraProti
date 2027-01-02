package com.dayone.app.ui.theme

import androidx.compose.ui.graphics.Color

/** Single source of truth for Μέρα Πρώτη navy-and-gold brand tokens. */
val BrandNavy = Color(0xFF205694)
val BrandNavyDeep = Color(0xFF1B4B7C)
val BrandNavyWordmark = Color(0xFF1E4063)
val BrandNavyOnDark = Color(0xFF9DC4E2)
val BrandGold = Color(0xFFF1A336)
val BrandGoldMuted = Color(0xFFD7AA59)
val BrandGoldSoft = Color(0xFFF3B548)
val BrandOnNavy = Color(0xFFF6FCFF)

/** Brand palette colors sampled from the Μέρα Πρώτη baby-in-sun artwork. */
val SunBright = Color(0xFFFFD360)
val SunGold = Color(0xFFF6C04D)
val SunAmber = Color(0xFF9C5E06)
val SunContainer = Color(0xFFFBE9BE)
val SunOnContainer = Color(0xFF3E2600)

/** Wordmark colors derived from single-source brand tokens ("Μέρα" navy + "Πρώτη" golden amber). */
val BrandLogoNavy = BrandNavyWordmark       // Exact logo "Μέρα" (9.90:1 on CreamBackground)
val BrandLogoNavyDark = BrandNavyOnDark     // Accessible dark companion on logo navy hue (10.16:1 on NightBackground)
val BrandLogoGold = Color(0xFFF3AB45)       // Exact logo "Πρώτη" (9.53:1 on NightBackground)
val BrandLogoGoldLight = SunAmber           // Same 35.2° hue as BrandLogoGold (4.85:1 on CreamBackground)

data class BrandTitleColors(
    val mera: Color,
    val proti: Color,
)

fun calendarBrandTitleColors(isDarkTheme: Boolean): BrandTitleColors = if (isDarkTheme) {
    BrandTitleColors(mera = BrandLogoNavyDark, proti = BrandLogoGold)
} else {
    BrandTitleColors(mera = BrandLogoNavy, proti = BrandLogoGoldLight)
}

val SkyTeal = Color(0xFF28647E)
val SkyContainer = Color(0xFFDCEEF5)
val SkyOnContainer = Color(0xFF103546)

val NavyDeep = Color(0xFF182633)

// Light warm linen/paper surface ladder
val CreamBackground = Color(0xFFFAF6EE)
val CreamSurface = Color(0xFFFFFEFA)
val CreamSurfaceLow = Color(0xFFF4EDE1)
val CreamWarmContainer = Color(0xFFEDE4D5)
val CreamSurfaceHigh = Color(0xFFE5DAC7)
val CreamSurfaceHighest = Color(0xFFDDD0BA)
val CreamPaperGrid = Color(0xFFCFC4B0)
val CreamOutlineVariant = Color(0xFFE5DCCB)
val CreamInk = Color(0xFF231F1A)
val CreamMutedInk = Color(0xFF665E54)

val SoftSage = Color(0xFF286A4E)
val SoftSageContainer = Color(0xFFDCEEE5)
val SoftSageOnContainer = Color(0xFF103828)

val ErrorCoral = Color(0xFFB33A2E)
val ErrorCoralContainer = Color(0xFFFCE0DC)

// Dark warm organic espresso/stone surface ladder (night-feeding friendly)
val NightSurfaceLowest = Color(0xFF120F0C)
val NightBackground = Color(0xFF15120F)
val NightSurfaceLow = Color(0xFF1C1814)
val NightSurface = Color(0xFF221D18)
val NightSurfaceHigh = Color(0xFF2B251F)
val NightSurfaceHighest = Color(0xFF352E26)
val NightOutline = Color(0xFF4D4339)
val NightOutlineVariant = Color(0xFF342D26)
val NightInk = Color(0xFFF4EDE2)
val NightMutedInk = Color(0xFFC2B7A9)
val NightSunContainer = Color(0xFF3E2F16)
val NightOnSunContainer = Color(0xFFFFE59E)
val NightSkyContainer = Color(0xFF21343F)
val NightOnSkyContainer = Color(0xFFD2EAF5)
val NightSageContainer = Color(0xFF1E372B)
val NightOnSageContainer = Color(0xFFC3EDD8)

val NightError = Color(0xFFFFB4A8)
val NightOnError = Color(0xFF561810)
val NightErrorContainer = Color(0xFF5C231B)
val NightOnErrorContainer = Color(0xFFFFDAD4)

// Semantic category colors — Light
val CategoryFeedingsLight = Color(0xFF9D5B10)
val CategoryFeedingsContainerLight = Color(0xFFF9EBD7)
val CategoryFeedingsOnContainerLight = Color(0xFF3F2305)

val CategorySupplementLight = Color(0xFF28647E)
val CategorySupplementContainerLight = Color(0xFFDCEEF5)
val CategorySupplementOnContainerLight = Color(0xFF103546)

val CategorySupplementPerFeedingLight = Color(0xFF7F1D42)
val CategorySupplementPerFeedingContainerLight = Color(0xFFF9E4EC)
val CategorySupplementPerFeedingOnContainerLight = Color(0xFF4A0E27)

val CategoryWeightLight = Color(0xFF286A4E)
val CategoryWeightContainerLight = Color(0xFFDCEEE5)
val CategoryWeightOnContainerLight = Color(0xFF103828)

val CategoryHeightLight = Color(0xFF2F528F)
val CategoryHeightContainerLight = Color(0xFFE0E8F6)
val CategoryHeightOnContainerLight = Color(0xFF142A4F)

val CategoryUrineLight = Color(0xFF346482)
val CategoryUrineContainerLight = Color(0xFFDFEDF5)
val CategoryUrineOnContainerLight = Color(0xFF133346)

val CategoryStoolLight = Color(0xFF95562B)
val CategoryStoolContainerLight = Color(0xFFF4E4D8)
val CategoryStoolOnContainerLight = Color(0xFF42220D)

// Semantic category colors — Dark
val CategoryFeedingsDark = Color(0xFFF0B96B)
val CategoryFeedingsContainerDark = Color(0xFF3B2D1A)
val CategoryFeedingsOnContainerDark = Color(0xFFF7D7A5)

val CategorySupplementDark = Color(0xFF8CC4DC)
val CategorySupplementContainerDark = Color(0xFF1D313B)
val CategorySupplementOnContainerDark = Color(0xFFC4E4F2)

val CategorySupplementPerFeedingDark = Color(0xFFF8B0C4)
val CategorySupplementPerFeedingContainerDark = Color(0xFF3E1D2B)
val CategorySupplementPerFeedingOnContainerDark = Color(0xFFFFD6E3)

val CategoryWeightDark = Color(0xFF88CEAE)
val CategoryWeightContainerDark = Color(0xFF1C3329)
val CategoryWeightOnContainerDark = Color(0xFFC1EAD7)

val CategoryHeightDark = Color(0xFF9AB8EC)
val CategoryHeightContainerDark = Color(0xFF1E293D)
val CategoryHeightOnContainerDark = Color(0xFFD0E0FA)

val CategoryUrineDark = Color(0xFF8DBFD9)
val CategoryUrineContainerDark = Color(0xFF1D303B)
val CategoryUrineOnContainerDark = Color(0xFFC4E2F2)

val CategoryStoolDark = Color(0xFFDEA074)
val CategoryStoolContainerDark = Color(0xFF39291E)
val CategoryStoolOnContainerDark = Color(0xFFF2C8A9)

// Non-blocking warning banner tokens (WCAG AAA contrast on Light & Dark)
val WarningBannerContainerLight = Color(0xFFFBF0D9)
val WarningBannerOnContainerLight = Color(0xFF5C3A06)
val WarningBannerBorderLight = Color(0xFFD9A441)

val WarningBannerContainerDark = Color(0xFF3A2D18)
val WarningBannerOnContainerDark = Color(0xFFFCE2A6)
val WarningBannerBorderDark = Color(0xFFD9A441)

// Welcome screen flat navy-and-gold palette (aligned with the Μέρα Πρώτη reference screen)
val WelcomeDarkBackdropTop = Color(0xFF27221C)
val WelcomeDarkBackdropBottom = Color(0xFF191411)
val WelcomeLightBackdropBottom = Color(0xFFFAF1DC)
val WelcomeLogoCardSurface = Color(0xFFFBF6E3)
val WelcomeLogoCardBorderDark = Color(0xFFEFD193)
val WelcomeLogoCardBorderLight = BrandGoldMuted
val WelcomePrimaryButtonContainer = BrandNavy
val WelcomePrimaryButtonBorder = BrandGold
val WelcomePrimaryButtonIcon = BrandGold
val WelcomeSecondaryButtonContainer = BrandNavyDeep
val WelcomeSecondaryButtonBorder = BrandGoldMuted
val WelcomeSecondaryButtonIcon = BrandGoldSoft
val WelcomeActionContent = BrandOnNavy

// Neutral / navy-slate info banner tokens (previous weight/height measurement banners)
val InfoBannerContainerLight = Color(0xFFF0F3F8)
val InfoBannerOnContainerLight = Color(0xFF1E2D3D)
val InfoBannerIconLight = BrandNavy
val InfoBannerBorderLight = Color(0xFFC9D5E3)

val InfoBannerContainerDark = Color(0xFF1E252E)
val InfoBannerOnContainerDark = Color(0xFFE5ECF4)
val InfoBannerIconDark = BrandNavyOnDark
val InfoBannerBorderDark = Color(0xFF344354)

// Subtle confirmation feedback banner tokens (neutral surface; sage green reserved for icon/border accent)
val SuccessBannerContainerLight = CreamSurface
val SuccessBannerOnContainerLight = CreamInk
val SuccessBannerIconLight = SoftSage
val SuccessBannerBorderLight = Color(0xFF5D967B)

val SuccessBannerContainerDark = NightSurfaceHigh
val SuccessBannerOnContainerDark = NightInk
val SuccessBannerIconDark = CategoryWeightDark
val SuccessBannerBorderDark = Color(0xFF4F8A6E)
