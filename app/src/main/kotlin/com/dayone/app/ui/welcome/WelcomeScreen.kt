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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.Button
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dayone.app.R
import com.dayone.app.ui.components.AutoSizeSingleLineText
import com.dayone.app.ui.components.ComicBabyFaceIcon
import com.dayone.app.ui.theme.CreamBackground
import com.dayone.app.ui.theme.CreamSurfaceLow
import com.dayone.app.ui.theme.DayOneMotion
import com.dayone.app.ui.theme.NightBackground
import com.dayone.app.ui.theme.NightSurfaceHigh
import com.dayone.app.ui.theme.SunGold
import com.dayone.app.ui.theme.dayOneHorizontalCutoutInsets

internal const val WELCOME_LOGO_CARD_TAG = "welcome_logo_card"
internal const val WELCOME_LOGO_IMAGE_TAG = "welcome_logo_image"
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
)

/**
 * Computes responsive padding, spacing, and logo height bounds from finite viewport dimensions.
 *
 * Non-positive inputs are coerced to `0.dp`. The logo height is capped at `34%` of viewport
 * height within `[112.dp, 260.dp]` and bounded by the available horizontal content width (max
 * `360.dp`) so the square card never overflows or crops on narrow or compact-height screens.
 */
internal fun resolveWelcomeLayoutMetrics(
    availableWidth: Dp,
    availableHeight: Dp,
): WelcomeLayoutMetrics {
    val safeWidth = availableWidth.coerceAtLeast(0.dp)
    val safeHeight = availableHeight.coerceAtLeast(0.dp)
    val isCompactHeight = safeHeight < 640.dp
    val contentHorizontalPadding = if (safeWidth < 340.dp) 16.dp else 24.dp
    val contentVerticalPadding = if (isCompactHeight) 16.dp else 24.dp
    val sectionSpacing = if (isCompactHeight) 12.dp else 18.dp
    val buttonSpacing = if (isCompactHeight) 10.dp else 12.dp
    val contentMaxWidth = (safeWidth - contentHorizontalPadding * 2)
        .coerceAtLeast(0.dp)
        .coerceAtMost(360.dp)
    val proportionalMaxHeight = (safeHeight * 0.34f).coerceIn(112.dp, 260.dp)
    val logoMaxHeight = minOf(proportionalMaxHeight, contentMaxWidth.coerceAtLeast(112.dp))
    val logoMinHeight = minOf(112.dp, logoMaxHeight)

    return WelcomeLayoutMetrics(
        contentHorizontalPadding = contentHorizontalPadding,
        contentVerticalPadding = contentVerticalPadding,
        sectionSpacing = sectionSpacing,
        buttonSpacing = buttonSpacing,
        logoMinHeight = logoMinHeight,
        logoMaxHeight = logoMaxHeight,
    )
}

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

    val backgroundBrush = if (isDarkTheme) {
        Brush.verticalGradient(
            colors = listOf(NightSurfaceHigh, NightBackground),
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(CreamBackground, CreamSurfaceLow, Color(0xFFFAF1DC)),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .windowInsetsPadding(dayOneHorizontalCutoutInsets()),
        ) {
            val configuration = LocalConfiguration.current
            val availableWidth = if (maxWidth != Dp.Infinity) maxWidth else configuration.screenWidthDp.dp
            val availableHeight = if (maxHeight != Dp.Infinity) maxHeight else configuration.screenHeightDp.dp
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
                    .navigationBarsPadding()
                    .padding(
                        horizontal = metrics.contentHorizontalPadding,
                        vertical = metrics.contentVerticalPadding,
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
                    shape = RoundedCornerShape(28.dp),
                    shadowElevation = 6.dp,
                    border = BorderStroke(
                        width = 1.5.dp,
                        color = SunGold.copy(alpha = if (isDarkTheme) 0.55f else 0.7f),
                    ),
                    color = Color(0xFFFBF6E3),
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
                    verticalArrangement = Arrangement.spacedBy(6.dp),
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
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 340.dp),
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(metrics.buttonSpacing),
                ) {
                    Button(
                        onClick = onOpenCalendar,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .testTag(WELCOME_CALENDAR_BUTTON_TAG),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CalendarMonth,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        AutoSizeSingleLineText(
                            text = "Μηνιαίο ημερολόγιο",
                            style = MaterialTheme.typography.labelLarge,
                            minFontSize = 11.sp,
                            maxFontSize = 15.sp,
                            overflow = TextOverflow.Clip,
                        )
                    }

                    Surface(
                        onClick = onOpenTodayEntry,
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            0.75.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag(WELCOME_TODAY_ENTRY_BUTTON_TAG),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Today,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            AutoSizeSingleLineText(
                                text = "Σημερινή καταγραφή",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                minFontSize = 11.sp,
                                maxFontSize = 15.sp,
                                overflow = TextOverflow.Clip,
                            )
                        }
                    }

                    WelcomeSecondaryOutlinedButton(
                        label = "Στοιχεία νεογνού",
                        icon = ComicBabyFaceIcon,
                        isDarkTheme = isDarkTheme,
                        testTag = WELCOME_BABY_PROFILE_BUTTON_TAG,
                        onClick = onOpenBabyProfile,
                    )

                    WelcomeSecondaryOutlinedButton(
                        label = "Διαχείριση Δεδομένων",
                        icon = Icons.Rounded.FolderZip,
                        isDarkTheme = isDarkTheme,
                        testTag = WELCOME_DATA_MANAGEMENT_BUTTON_TAG,
                        onClick = onOpenDataManagement,
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeSecondaryOutlinedButton(
    label: String,
    icon: ImageVector,
    isDarkTheme: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = if (isDarkTheme) 0.70f else 0.75f),
        ),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(
                alpha = if (isDarkTheme) 0.55f else 0.72f,
            ),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag(testTag),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        AutoSizeSingleLineText(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            minFontSize = 10.sp,
            maxFontSize = 14.sp,
            overflow = TextOverflow.Clip,
        )
    }
}
