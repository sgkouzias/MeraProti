package com.dayone.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dayone.app.data.local.DayOneDatabase
import com.dayone.app.data.repository.DayOneRepositoryImpl
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.sync.ProfileConflictPrompt
import com.dayone.app.domain.sync.SyncFeedingRecord
import com.dayone.app.domain.sync.SyncInfantRecord
import com.dayone.app.domain.sync.SyncRecordMeta
import com.dayone.app.domain.sync.SyncSnapshot
import com.dayone.app.domain.sync.SyncUuidGenerator
import com.dayone.app.domain.sync.TOMBSTONE_RETENTION_MS
import com.dayone.app.ui.sheets.PROFILE_CONFLICT_DIALOG_TAG
import com.dayone.app.ui.sheets.ProfileConflictDialog
import com.dayone.app.ui.theme.DayOneTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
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
 * Instrumented Room & Compose UI tests for `v1.2.0` Drive SAF record-level sync: transactional
 * merges, soft-delete tombstones, 90-day pruning, local photo preservation, and profile conflict UI.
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
}
