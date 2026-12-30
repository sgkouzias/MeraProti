package com.dayone.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dayone.app.data.local.DayOneDatabase
import com.dayone.app.data.repository.DayOneRepositoryImpl
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.sync.DriveSyncSettings
import com.dayone.app.domain.sync.ProfileConflictPrompt
import com.dayone.app.domain.sync.SYNC_FILE_DEFAULT_NAME
import com.dayone.app.domain.sync.SyncFeedingRecord
import com.dayone.app.domain.sync.SyncInfantRecord
import com.dayone.app.domain.sync.SyncRecordMeta
import com.dayone.app.domain.sync.SyncUuidGenerator
import com.dayone.app.domain.sync.TOMBSTONE_RETENTION_MS
import com.dayone.app.ui.sheets.DRIVE_SYNC_CANCEL_BUTTON_TAG
import com.dayone.app.ui.sheets.DRIVE_SYNC_CREATE_BUTTON_TEXT_TAG
import com.dayone.app.ui.sheets.DRIVE_SYNC_EXISTING_BUTTON_TEXT_TAG
import com.dayone.app.ui.sheets.DRIVE_SYNC_NOW_BUTTON_TEXT_TAG
import com.dayone.app.ui.sheets.DRIVE_SYNC_OPT_IN_DIALOG_TAG
import com.dayone.app.ui.sheets.DRIVE_SYNC_PICK_BUTTON_TEXT_TAG
import com.dayone.app.ui.sheets.DRIVE_SYNC_SUBTITLE_TAG
import com.dayone.app.ui.sheets.DRIVE_SYNC_TITLE_TAG
import com.dayone.app.ui.sheets.DriveSyncCard
import com.dayone.app.ui.sheets.DriveSyncOptInDialog
import com.dayone.app.ui.sheets.PROFILE_CONFLICT_DIALOG_TAG
import com.dayone.app.ui.sheets.ProfileConflictDialog
import com.dayone.app.ui.theme.DayOneTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Instrumented Room & Compose UI tests for `v1.2.0`/`v1.2.1` Drive SAF record-level sync:
 * transactional merges, soft-delete tombstones, 90-day pruning, local photo preservation,
 * profile conflict UI, and zero text truncation on narrow `fontScale 1.5f` and landscape viewports.
 */
@RunWith(AndroidJUnit4::class)
class DriveSyncInstrumentedTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var database: DayOneDatabase
    private lateinit var repository: DayOneRepositoryImpl
    private val fixedInstant = Instant.parse("2026-12-30T12:00:00Z")
    private val fixedClock = Clock.fixed(fixedInstant, ZoneId.of("Europe/Athens"))
    private val today = LocalDate.of(2026, 12, 30)
    private val birthDate = LocalDate.of(2026, 12, 10)
    private val deviceA = "11111111-1111-1111-1111-11111111111a"
    private val deviceB = "22222222-2222-2222-2222-22222222222b"

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, DayOneDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = DayOneRepositoryImpl(
            dao = database.dayOneDao(),
            clock = fixedClock,
            deviceIdProvider = { deviceA },
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun roomSoftDeleteTombstone_filtersReadsAndAggregates_andPreservesLocalPhotoOnMerge() = runTest {
        repository.saveBabyProfile(
            BabyProfile(
                name = "Ελένη",
                gender = BabyGender.GIRL,
                birthDate = birthDate,
                isOnboardingCompleted = true,
                photoPath = "/local/keep_me.jpg",
            ),
        )
        val breastId = repository.addFeedingSlot(
            FeedingSlot(dayDate = today, timeMinutesOfDay = 480, feedingType = FeedingType.BREAST, note = "α"),
        )
        val suppId = repository.addFeedingSlot(
            FeedingSlot(dayDate = today, timeMinutesOfDay = 600, feedingType = FeedingType.SUPPLEMENT, amountMl = 90, note = "β"),
        )

        repository.deleteFeedingSlot(breastId)
        val dayAfterDelete = repository.observeDayRecord(today).first()!!
        assertEquals(1, dayAfterDelete.feedingSlots.size)
        assertEquals(suppId, dayAfterDelete.feedingSlots.single().id)
        assertEquals(90, dayAfterDelete.supplementMl)
        assertEquals(1, repository.getSlotCountForDay(today))

        // Sync snapshot still exposes the tombstone so it propagates to Device B
        val snapshot = repository.getSyncDatabaseSnapshot(deviceA)
        assertEquals(2, snapshot.feedings.size)
        assertEquals(1, snapshot.feedings.count { it.meta.isDeleted })

        // Applying remote profile update preserves local photoPath
        val mergedWithRemoteProfile = snapshot.copy(
            infant = snapshot.infant!!.copy(
                name = "Ελένη-Νέο",
                meta = snapshot.infant.meta.copy(revision = 5, deviceId = deviceB),
            ),
            feedings = snapshot.feedings + SyncFeedingRecord(
                meta = SyncRecordMeta(SyncUuidGenerator.randomUuid(), 1, deviceB, deletedAtEpochMs = fixedInstant.toEpochMilli() - TOMBSTONE_RETENTION_MS - 10L),
                dayDate = today,
                timeMinutesOfDay = 720,
                feedingType = FeedingType.BREAST,
                amountMl = 45, // Must be sanitized to null on BREAST
                note = "expired",
                orderIndex = 2,
            ),
        )

        repository.applyMergedSyncSnapshot(
            snapshot = mergedWithRemoteProfile,
            tombstoneCutoffEpochMs = fixedInstant.toEpochMilli() - TOMBSTONE_RETENTION_MS,
        )

        val updatedProfile = repository.getBabyProfile()!!
        assertEquals("Ελένη-Νέο", updatedProfile.name)
        assertEquals("/local/keep_me.jpg", updatedProfile.photoPath)

        // Expired tombstone was pruned; breast slot tombstone remains active
        val rawSlots = database.dayOneDao().getAllFeedingSlotsRaw()
        assertEquals(2, rawSlots.size)
        assertTrue(rawSlots.any { it.deletedAtEpochMs != null })
        assertTrue(rawSlots.filter { it.feedingType == "BREAST" }.all { it.amountMl == null })
        assertNull(rawSlots.firstOrNull { it.note == "expired" })
    }

    @Test
    fun profileConflictDialog_displaysBothProfiles() {
        val prompt = ProfileConflictPrompt(
            localProfile = SyncInfantRecord(
                meta = SyncRecordMeta(SyncUuidGenerator.randomUuid(), 1, deviceA),
                name = "Ελένη",
                gender = BabyGender.GIRL,
                birthDate = birthDate,
                isOnboardingCompleted = true,
                recordAlertsEnabled = true,
            ),
            remoteProfile = SyncInfantRecord(
                meta = SyncRecordMeta(SyncUuidGenerator.randomUuid(), 1, deviceB),
                name = "Νίκος",
                gender = BabyGender.BOY,
                birthDate = birthDate,
                isOnboardingCompleted = true,
                recordAlertsEnabled = true,
            ),
        )

        composeRule.setContent {
            DayOneTheme {
                ProfileConflictDialog(
                    conflict = prompt,
                    onResolve = {},
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag(PROFILE_CONFLICT_DIALOG_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("Ποιο προφίλ κρατάμε;").assertIsDisplayed()
        composeRule.onNodeWithText("Τοπικό προφίλ").assertIsDisplayed()
        composeRule.onNodeWithText("Προφίλ αρχείου (Drive)").assertIsDisplayed()
    }

    @Test
    fun driveSyncCard_hasNoTextTruncationOrOverflow_onNarrowLargeFontAndLandscape() {
        var useLandscape by mutableStateOf(false)
        var useDarkTheme by mutableStateOf(false)
        var settings by mutableStateOf(DriveSyncSettings())

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density,
                    fontScale = 1.5f,
                ),
            ) {
                DayOneTheme(darkTheme = useDarkTheme) {
                    val modifier = if (useLandscape) {
                        Modifier.width(720.dp).height(360.dp)
                    } else {
                        Modifier.width(320.dp)
                    }
                    Box(modifier = modifier) {
                        DriveSyncCard(
                            settings = settings,
                            isWorking = false,
                            isSyncing = false,
                            onToggleSync = {},
                            onCreateOrPickFile = {},
                            onSyncNow = {},
                            onDismissError = {},
                        )
                    }
                }
            }
        }

        val disabledSettings = DriveSyncSettings(syncEnabled = false)
        val enabledSettings = DriveSyncSettings(
            syncEnabled = true,
            syncFileUri = "content://example/$SYNC_FILE_DEFAULT_NAME",
            syncFileDisplayName = SYNC_FILE_DEFAULT_NAME,
            lastSyncSuccessEpochMs = fixedInstant.toEpochMilli(),
        )
        val scenarios = listOf(
            Triple(false, false, disabledSettings),
            Triple(false, true, enabledSettings),
            Triple(true, false, disabledSettings),
            Triple(true, true, enabledSettings),
        )
        for ((landscape, dark, s) in scenarios) {
            composeRule.runOnIdle {
                useLandscape = landscape
                useDarkTheme = dark
                settings = s
            }
            composeRule.waitForIdle()
            val ctx = "landscape=$landscape, dark=$dark, enabled=${s.syncEnabled}"
            assertNoTextOverflow(DRIVE_SYNC_TITLE_TAG, ctx, maxLines = 2)
            assertNoTextOverflow(DRIVE_SYNC_SUBTITLE_TAG, ctx, maxLines = 2)
            assertNoTextOverflow(DRIVE_SYNC_PICK_BUTTON_TEXT_TAG, ctx, maxLines = 2)
            assertNoTextOverflow(DRIVE_SYNC_NOW_BUTTON_TEXT_TAG, ctx, maxLines = 2)
        }
    }

    @Test
    fun driveSyncOptInDialog_hasNoTextTruncation_andCancelVisible_onLargeFontAndLandscape() {
        var useLandscape by mutableStateOf(false)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density,
                    fontScale = 1.5f,
                ),
            ) {
                DayOneTheme {
                    val modifier = if (useLandscape) {
                        Modifier.width(720.dp).height(360.dp)
                    } else {
                        Modifier.width(320.dp)
                    }
                    Box(modifier = modifier) {
                        DriveSyncOptInDialog(
                            onCreateNewFile = {},
                            onPickExistingFile = {},
                            onDismiss = {},
                        )
                    }
                }
            }
        }

        for (landscape in listOf(false, true)) {
            composeRule.runOnIdle { useLandscape = landscape }
            composeRule.waitForIdle()
            val ctx = "dialog landscape=$landscape"
            composeRule.onNodeWithTag(DRIVE_SYNC_OPT_IN_DIALOG_TAG).assertIsDisplayed()
            assertNoTextOverflow(DRIVE_SYNC_CREATE_BUTTON_TEXT_TAG, ctx, maxLines = 2)
            assertNoTextOverflow(DRIVE_SYNC_EXISTING_BUTTON_TEXT_TAG, ctx, maxLines = 2)
            composeRule.onNodeWithTag(DRIVE_SYNC_CANCEL_BUTTON_TAG).assertIsDisplayed()
        }
    }

    private fun assertNoTextOverflow(tag: String, context: String, maxLines: Int) {
        val node = composeRule.onNodeWithTag(tag, useUnmergedTree = true).assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        val ok = node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
            .action?.invoke(layouts) == true
        assertTrue("Expected GetTextLayoutResult for $tag ($context)", ok)
        assertTrue("Expected non-empty layout for $tag ($context)", layouts.isNotEmpty())
        val layout = layouts.first()
        val maxW = layout.layoutInput.constraints.maxWidth.toFloat()
        val boxW = layout.size.width.toFloat()
        val lineInfo = (0 until layout.lineCount).joinToString(";") { idx ->
            "L$idx=[${layout.getLineLeft(idx)}..${layout.getLineRight(idx)}],ell=${layout.isLineEllipsized(idx)}"
        }
        val metrics = "lines=${layout.lineCount}, size=${layout.size}, maxW=$maxW, $lineInfo, " +
            "didOverflowW=${layout.didOverflowWidth}, didOverflowH=${layout.didOverflowHeight}, " +
            "hasVisualOverflow=${layout.hasVisualOverflow}, text='${layout.layoutInput.text.text}'"
        assertTrue("Expected lineCount <= $maxLines for $tag ($context): $metrics", layout.lineCount <= maxLines)
        assertFalse("Expected no height overflow for $tag ($context): $metrics", layout.didOverflowHeight)
        for (idx in 0 until layout.lineCount) {
            assertFalse("Expected line $idx not ellipsized for $tag ($context): $metrics", layout.isLineEllipsized(idx))
            assertTrue(
                "Expected line $idx within constraints.maxWidth for $tag ($context): $metrics",
                layout.getLineRight(idx) <= maxW + 1f,
            )
            assertTrue(
                "Expected line $idx within layout box width for $tag ($context): $metrics",
                layout.getLineRight(idx) <= boxW + 1f,
            )
        }
    }
}
