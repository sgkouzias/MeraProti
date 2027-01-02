package com.dayone.app.ui.welcome

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dayone.app.R
import com.dayone.app.domain.formatter.LastFeedingFormatter
import com.dayone.app.ui.components.AutoSizeSingleLineText
import com.dayone.app.ui.components.ComicBabyFaceIcon
import com.dayone.app.ui.theme.CreamBackground
import com.dayone.app.ui.theme.CreamSurfaceLow
import com.dayone.app.ui.theme.DayOneMotion
import com.dayone.app.ui.theme.WelcomeActionContent
import com.dayone.app.ui.theme.WelcomeDarkBackdropBottom
import com.dayone.app.ui.theme.WelcomeDarkBackdropTop
import com.dayone.app.ui.theme.WelcomeLightBackdropBottom
import com.dayone.app.ui.theme.WelcomeLogoCardBorderDark
import com.dayone.app.ui.theme.WelcomeLogoCardBorderLight
import com.dayone.app.ui.theme.WelcomeLogoCardSurface
import com.dayone.app.ui.theme.WelcomePrimaryButtonBorder
import com.dayone.app.ui.theme.WelcomePrimaryButtonContainer
import com.dayone.app.ui.theme.WelcomePrimaryButtonIcon
import com.dayone.app.ui.theme.WelcomeSecondaryButtonBorder
import com.dayone.app.ui.theme.WelcomeSecondaryButtonContainer
import com.dayone.app.ui.theme.WelcomeSecondaryButtonIcon
import com.dayone.app.ui.theme.dayOneSafeSystemWindowInsets

internal const val WELCOME_ROOT_TAG = "welcome_root"
internal const val WELCOME_LOGO_CARD_TAG = "welcome_logo_card"
internal const val WELCOME_LOGO_IMAGE_TAG = "welcome_logo_image"
internal const val WELCOME_LAST_FEEDING_TEXT_TAG = "welcome_last_feeding_text"
internal const val WELCOME_QUICK_FEEDING_BUTTON_TAG = "welcome_quick_feeding_button"
internal const val WELCOME_CALENDAR_BUTTON_TAG = "welcome_calendar_button"
internal const val WELCOME_TODAY_ENTRY_BUTTON_TAG = "welcome_today_entry_button"
internal const val WELCOME_BABY_PROFILE_BUTTON_TAG = "welcome_baby_profile_button"
internal const val WELCOME_DATA_MANAGEMENT_BUTTON_TAG = "welcome_data_management_button"

/**
 * Responsive layout dimensions for [WelcomeScreen], keeping the 1:1 logo artwork uncropped and
 * action buttons comfortably spaced across compact, normal, landscape, and tablet viewports.
 */
@Immutable
internal data class WelcomeLayoutMetrics(
    val contentHorizontalPadding: Dp,
    val contentVerticalPadding: Dp,
    val sectionSpacing: Dp,
    val buttonSpacing: Dp,
    val logoMinHeight: Dp,
    val logoMaxHeight: Dp,
    val primaryButtonHeight: Dp,
    val secondaryButtonHeight: Dp,
)

/**
 * Computes responsive padding, spacing, button heights, and logo height bounds from finite
 * viewport dimensions.
 *
 * Vertical budget invariant: keeps all 5 entry actions (including «Διαχείριση Δεδομένων») visible
 * without scrolling on normal portrait viewports at `fontScale 1.0f`, while `verticalScroll` stays
 * enabled as a safety net for `fontScale 1.5f`, compact heights, and landscape viewports.
 * Non-positive inputs are coerced to `0.dp`. The logo height is capped at `25%` of viewport
 * height within `[96.dp, 180.dp]` and bounded by the available horizontal content width (max
 * `360.dp`) so the square card never overflows or crops.
 */
internal fun resolveWelcomeLayoutMetrics(
    availableWidth: Dp,
    availableHeight: Dp,
): WelcomeLayoutMetrics {
    val safeWidth = availableWidth.coerceAtLeast(0.dp)
    val safeHeight = availableHeight.coerceAtLeast(0.dp)
    val isCompactHeight = safeHeight < 640.dp
    val contentHorizontalPadding = if (safeWidth < 340.dp) 16.dp else 24.dp
    val contentVerticalPadding = if (isCompactHeight) 10.dp else 14.dp
    val sectionSpacing = if (isCompactHeight) 10.dp else 12.dp
    val buttonSpacing = if (isCompactHeight) 8.dp else 9.dp
    val primaryButtonHeight = if (isCompactHeight) 48.dp else 50.dp
    val secondaryButtonHeight = 48.dp
    val contentMaxWidth = (safeWidth - contentHorizontalPadding * 2)
        .coerceAtLeast(0.dp)
        .coerceAtMost(360.dp)
    val proportionalMaxHeight = (safeHeight * 0.25f).coerceIn(96.dp, 180.dp)
    val logoMaxHeight = minOf(proportionalMaxHeight, contentMaxWidth.coerceAtLeast(96.dp))
    val logoMinHeight = minOf(96.dp, logoMaxHeight)

    return WelcomeLayoutMetrics(
        contentHorizontalPadding = contentHorizontalPadding,
        contentVerticalPadding = contentVerticalPadding,
        sectionSpacing = sectionSpacing,
        buttonSpacing = buttonSpacing,
        logoMinHeight = logoMinHeight,
        logoMaxHeight = logoMaxHeight,
        primaryButtonHeight = primaryButtonHeight,
        secondaryButtonHeight = secondaryButtonHeight,
    )
}

/**
 * Resolved flat navy-and-gold color palette for [WelcomeScreen].
 *
 * Contrast invariants: [actionContent] meets WCAG AAA (`>= 7.0:1`) against both
 * [primaryContainer] (`7.19:1`) and [secondaryContainer] (`8.65:1`), while primary and
 * secondary actions remain visually distinct via container shade and border gold tone.
 */
@Immutable
internal data class WelcomePalette(
    val backdropColors: List<Color>,
    val logoBorder: Color,
    val primaryContainer: Color,
    val primaryBorder: Color,
    val primaryIcon: Color,
    val secondaryContainer: Color,
    val secondaryBorder: Color,
    val secondaryIcon: Color,
    val actionContent: Color,
)

/**
 * Returns the [WelcomePalette] for the active theme while keeping the four flat navy-and-gold
 * action controls aligned with the Μέρα Πρώτη reference screen.
 */
internal fun resolveWelcomePalette(isDarkTheme: Boolean): WelcomePalette = WelcomePalette(
    backdropColors = if (isDarkTheme) {
        listOf(WelcomeDarkBackdropTop, WelcomeDarkBackdropBottom)
    } else {
        listOf(CreamBackground, CreamSurfaceLow, WelcomeLightBackdropBottom)
    },
    logoBorder = if (isDarkTheme) WelcomeLogoCardBorderDark else WelcomeLogoCardBorderLight,
    primaryContainer = WelcomePrimaryButtonContainer,
    primaryBorder = WelcomePrimaryButtonBorder,
    primaryIcon = WelcomePrimaryButtonIcon,
    secondaryContainer = WelcomeSecondaryButtonContainer,
    secondaryBorder = WelcomeSecondaryButtonBorder,
    secondaryIcon = WelcomeSecondaryButtonIcon,
    actionContent = WelcomeActionContent,
)

/**
 * Initial landing screen showcasing the Μέρα Πρώτη logo artwork and entry actions for the
 * monthly calendar, today's daily record, baby profile settings, and Data Management.
 *
 * Persists entry-animation visibility with `rememberSaveable` so configuration changes and
 * `Activity.recreate()` keep the screen settled without replaying the fade-in.
 */
@Composable
fun WelcomeScreen(
    isDarkTheme: Boolean,
    calendarSubtitle: String,
    onOpenCalendar: () -> Unit,
    onOpenTodayEntry: () -> Unit,
    onOpenBabyProfile: () -> Unit,
    onOpenDataManagement: () -> Unit = {},
    lastFeedingLabel: String = LastFeedingFormatter.NO_FEEDING_YET_LABEL,
    onQuickAddFeedingNow: () -> Unit = {},
) {
    var visible by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        visible = true
    }

    val contentAlpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 220, easing = DayOneMotion.Easing),
        label = "welcome_alpha",
    )
    val contentScale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.94f,
        animationSpec = tween(durationMillis = 220, easing = DayOneMotion.Easing),
        label = "welcome_scale",
    )

    val palette = remember(isDarkTheme) { resolveWelcomePalette(isDarkTheme) }
    val backgroundBrush = Brush.verticalGradient(colors = palette.backdropColors)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush)
            .testTag(WELCOME_ROOT_TAG),
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
        ) {
            val configuration = LocalConfiguration.current
            val layoutDirection = LocalLayoutDirection.current
            val safeInsetsPadding = dayOneSafeSystemWindowInsets().asPaddingValues()
            val safeStart = safeInsetsPadding.calculateStartPadding(layoutDirection)
            val safeEnd = safeInsetsPadding.calculateEndPadding(layoutDirection)
            val safeTop = safeInsetsPadding.calculateTopPadding()
            val safeBottom = safeInsetsPadding.calculateBottomPadding()
            val availableWidth = ((if (maxWidth != Dp.Infinity) maxWidth else configuration.screenWidthDp.dp) - safeStart - safeEnd).coerceAtLeast(0.dp)
            val availableHeight = ((if (maxHeight != Dp.Infinity) maxHeight else configuration.screenHeightDp.dp) - safeTop - safeBottom).coerceAtLeast(0.dp)
            val metrics = remember(availableWidth, availableHeight) {
                resolveWelcomeLayoutMetrics(
                    availableWidth = availableWidth,
                    availableHeight = availableHeight,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = safeStart + metrics.contentHorizontalPadding,
                        top = safeTop + metrics.contentVerticalPadding,
                        end = safeEnd + metrics.contentHorizontalPadding,
                        bottom = safeBottom + metrics.contentVerticalPadding,
                    )
                    .graphicsLayer {
                        alpha = contentAlpha
                        scaleX = contentScale
                        scaleY = contentScale
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(
                    space = metrics.sectionSpacing,
                    alignment = Alignment.CenterVertically,
                ),
            ) {
                Surface(
                    onClick = onOpenCalendar,
                    shape = RoundedCornerShape(24.dp),
                    shadowElevation = 0.dp,
                    border = BorderStroke(
                        width = 1.5.dp,
                        color = palette.logoBorder,
                    ),
                    color = WelcomeLogoCardSurface,
                    modifier = Modifier
                        .testTag(WELCOME_LOGO_CARD_TAG)
                        .heightIn(min = metrics.logoMinHeight, max = metrics.logoMaxHeight)
                        .aspectRatio(1f, matchHeightConstraintsFirst = true),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.logo),
                        contentDescription = stringResource(id = R.string.logo_content_description),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag(WELCOME_LOGO_IMAGE_TAG),
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AutoSizeSingleLineText(
                        text = calendarSubtitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        minFontSize = 12.sp,
                        maxFontSize = 20.sp,
                        stepSize = 0.5.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 360.dp),
                    )

                    Text(
                        text = "Παρακολούθηση διατροφής, θηλασμών & ανάπτυξης από την πρώτη ημέρα",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.sp,
                            lineHeight = 17.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 340.dp),
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 340.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                            modifier = Modifier.size(14.dp),
                        )
                        AutoSizeSingleLineText(
                            text = lastFeedingLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            minFontSize = 10.sp,
                            maxFontSize = 12.sp,
                            stepSize = 0.25.sp,
                            modifier = Modifier.testTag(WELCOME_LAST_FEEDING_TEXT_TAG),
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(metrics.buttonSpacing),
                ) {
                    WelcomeActionButton(
                        label = "Τάισμα τώρα",
                        icon = Icons.Rounded.Add,
                        containerColor = palette.primaryContainer,
                        borderColor = palette.primaryBorder,
                        borderWidth = 2.dp,
                        iconTint = palette.primaryIcon,
                        contentColor = palette.actionContent,
                        minHeight = metrics.primaryButtonHeight,
                        iconSize = 20.dp,
                        minFontSize = 11.sp,
                        maxFontSize = 16.sp,
                        testTag = WELCOME_QUICK_FEEDING_BUTTON_TAG,
                        onClick = onQuickAddFeedingNow,
                    )

                    WelcomeActionButton(
                        label = "Μηνιαίο ημερολόγιο",
                        icon = Icons.Rounded.CalendarMonth,
                        containerColor = palette.primaryContainer,
                        borderColor = palette.primaryBorder,
                        borderWidth = 2.dp,
                        iconTint = palette.primaryIcon,
                        contentColor = palette.actionContent,
                        minHeight = metrics.primaryButtonHeight,
                        iconSize = 20.dp,
                        minFontSize = 11.sp,
                        maxFontSize = 16.sp,
                        testTag = WELCOME_CALENDAR_BUTTON_TAG,
                        onClick = onOpenCalendar,
                    )

                    WelcomeActionButton(
                        label = "Σημερινή καταγραφή",
                        icon = Icons.Rounded.Today,
                        containerColor = palette.secondaryContainer,
                        borderColor = palette.secondaryBorder,
                        borderWidth = 1.25.dp,
                        iconTint = palette.secondaryIcon,
                        contentColor = palette.actionContent,
                        minHeight = metrics.secondaryButtonHeight,
                        iconSize = 20.dp,
                        minFontSize = 11.sp,
                        maxFontSize = 15.sp,
                        testTag = WELCOME_TODAY_ENTRY_BUTTON_TAG,
                        onClick = onOpenTodayEntry,
                    )

                    WelcomeActionButton(
                        label = "Στοιχεία νεογνού",
                        icon = ComicBabyFaceIcon,
                        containerColor = palette.secondaryContainer,
                        borderColor = palette.secondaryBorder,
                        borderWidth = 1.25.dp,
                        iconTint = palette.secondaryIcon,
                        contentColor = palette.actionContent,
                        minHeight = metrics.secondaryButtonHeight,
                        iconSize = 20.dp,
                        minFontSize = 10.sp,
                        maxFontSize = 15.sp,
                        testTag = WELCOME_BABY_PROFILE_BUTTON_TAG,
                        onClick = onOpenBabyProfile,
                    )

                    WelcomeActionButton(
                        label = "Διαχείριση Δεδομένων",
                        icon = Icons.Rounded.FolderZip,
                        containerColor = palette.secondaryContainer,
                        borderColor = palette.secondaryBorder,
                        borderWidth = 1.25.dp,
                        iconTint = palette.secondaryIcon,
                        contentColor = palette.actionContent,
                        minHeight = metrics.secondaryButtonHeight,
                        iconSize = 20.dp,
                        minFontSize = 10.sp,
                        maxFontSize = 15.sp,
                        testTag = WELCOME_DATA_MANAGEMENT_BUTTON_TAG,
                        onClick = onOpenDataManagement,
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeActionButton(
    label: String,
    icon: ImageVector,
    containerColor: Color,
    borderColor: Color,
    borderWidth: Dp,
    iconTint: Color,
    contentColor: Color,
    minHeight: Dp,
    iconSize: Dp,
    minFontSize: TextUnit,
    maxFontSize: TextUnit,
    testTag: String,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(width = borderWidth, color = borderColor),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        elevation = null,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .testTag(testTag),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(iconSize),
        )
        Spacer(modifier = Modifier.width(10.dp))
        AutoSizeSingleLineText(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            minFontSize = minFontSize,
            maxFontSize = maxFontSize,
            overflow = TextOverflow.Clip,
        )
    }
}
