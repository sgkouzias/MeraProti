package com.dayone.app.ui.welcome

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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

internal const val WELCOME_BABY_PROFILE_BUTTON_TAG = "welcome_baby_profile_button"
internal const val WELCOME_DATA_MANAGEMENT_BUTTON_TAG = "welcome_data_management_button"

/**
 * Initial landing screen showcasing the Μέρα Πρώτη logo artwork and primary entry actions for the
 * monthly calendar, today's daily record, baby profile settings, and Data Management.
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
    var visible by remember { mutableStateOf(false) }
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

    val safeDrawingPadding = WindowInsets.safeDrawing.asPaddingValues()
    val layoutDirection = LocalLayoutDirection.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = safeDrawingPadding.calculateStartPadding(layoutDirection) + 24.dp,
                    top = safeDrawingPadding.calculateTopPadding() + 24.dp,
                    end = safeDrawingPadding.calculateEndPadding(layoutDirection) + 24.dp,
                    bottom = safeDrawingPadding.calculateBottomPadding() + 24.dp,
                )
                .graphicsLayer {
                    alpha = contentAlpha
                    scaleX = contentScale
                    scaleY = contentScale
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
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
                    .fillMaxWidth()
                    .widthIn(max = 360.dp)
                    .aspectRatio(1f),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.logo),
                    contentDescription = stringResource(id = R.string.logo_content_description),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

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

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Παρακολούθηση διατροφής, θηλασμών & ανάπτυξης από την πρώτη ημέρα",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 340.dp),
            )

            Spacer(modifier = Modifier.height(24.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = onOpenCalendar,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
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
                    Text(
                        text = "Μηνιαίο ημερολόγιο",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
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
                        .height(52.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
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
                        Text(
                            text = "Σημερινή καταγραφή",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    TextButton(
                        onClick = onOpenBabyProfile,
                        modifier = Modifier.testTag(WELCOME_BABY_PROFILE_BUTTON_TAG),
                    ) {
                        Icon(
                            imageVector = ComicBabyFaceIcon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        AutoSizeSingleLineText(
                            text = "Στοιχεία νεογνού",
                            style = MaterialTheme.typography.labelLarge,
                            minFontSize = 10.sp,
                            maxFontSize = 14.sp,
                        )
                    }

                    TextButton(
                        onClick = onOpenDataManagement,
                        modifier = Modifier.testTag(WELCOME_DATA_MANAGEMENT_BUTTON_TAG),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderZip,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        AutoSizeSingleLineText(
                            text = "Διαχείριση Δεδομένων",
                            style = MaterialTheme.typography.labelLarge,
                            minFontSize = 10.sp,
                            maxFontSize = 14.sp,
                        )
                    }
                }
            }
        }
    }
}
