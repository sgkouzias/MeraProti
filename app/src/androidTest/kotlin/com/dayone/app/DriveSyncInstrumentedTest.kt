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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dayone.app.data.local.DayOneDatabase
import com.dayone.app.data.repository.DayOneRepositoryImpl
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.sync.CloudSyncCoordinator
import com.dayone.app.domain.sync.DriveSyncSettings
import com.dayone.app.domain.sync.ProfileConflictPrompt
import com.dayone.app.domain.sync.SYNC_FILE_DEFAULT_NAME
import com.dayone.app.domain.sync.SyncFeedingRecord
import com.dayone.app.domain.sync.SyncFileGateway
import com.dayone.app.domain.sync.SyncFileReadResult
import com.dayone.app.domain.sync.SyncFileWriteResult
import com.dayone.app.domain.sync.SyncInfantRecord
import com.dayone.app.domain.sync.SyncRecordMeta
import com.dayone.app.domain.sync.SyncSettingsStore
import com.dayone.app.domain.sync.SyncSnapshotCodec
import com.dayone.app.domain.sync.SyncUuidGenerator
import com.dayone.app.domain.sync.TOMBSTONE_RETENTION_MS
import com.dayone.app.ui.CloudSyncOnResumeEffect
import com.dayone.app.ui.datamanagement.DRIVE_SYNC_CANCEL_BUTTON_TAG
import com.dayone.app.ui.datamanagement.DRIVE_SYNC_CREATE_BUTTON_TEXT_TAG
import com.dayone.app.ui.datamanagement.DRIVE_SYNC_EXISTING_BUTTON_TEXT_TAG
import com.dayone.app.ui.datamanagement.DRIVE_SYNC_NOW_BUTTON_TEXT_TAG
import com.dayone.app.ui.datamanagement.DRIVE_SYNC_OPT_IN_DIALOG_TAG
import com.dayone.app.ui.datamanagement.DRIVE_SYNC_PICK_BUTTON_TEXT_TAG
import com.dayone.app.ui.datamanagement.DRIVE_SYNC_SUBTITLE_TAG
import com.dayone.app.ui.datamanagement.DRIVE_SYNC_TITLE_TAG
import com.dayone.app.ui.datamanagement.CloudSyncCard
import com.dayone.app.ui.datamanagement.CloudSyncOptInDialog
import com.dayone.app.ui.datamanagement.PROFILE_CONFLICT_DIALOG_TAG
import com.dayone.app.ui.datamanagement.ProfileConflictDialog
import com.dayone.app.ui.theme.DayOneTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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
import java.util.concurrent.atomic.AtomicInteger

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

        // Verify sync JSON payload excludes photos and stays strictly separate from backup ZIP archives.
        val encodedSyncBytes = SyncSnapshotCodec.encodeToBytes(mergedWithRemoteProfile)
        val encodedSyncJson = encodedSyncBytes.toString(Charsets.UTF_8)
        val isZipHeader = encodedSyncBytes.size >= 4 &&
            encodedSyncBytes[0] == 0x50.toByte() &&
            encodedSyncBytes[1] == 0x4B.toByte() &&
            encodedSyncBytes[2] == 0x03.toByte() &&
            encodedSyncBytes[3] == 0x04.toByte()
        assertEquals("meraproti-sync.json", SYNC_FILE_DEFAULT_NAME)
        assertFalse(isZipHeader)
        assertTrue(encodedSyncJson.trimStart().startsWith("{"))
        assertFalse(encodedSyncJson.contains("keep_me.jpg"))
        assertFalse(encodedSyncJson.contains("photoPath"))
        assertFalse(encodedSyncJson.contains("baby_photo"))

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
                        CloudSyncCard(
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
                        CloudSyncOptInDialog(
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

    private class TestLifecycleOwner : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry
    }

    private class InstrumentedMutableClock(
        @Volatile var currentEpochMs: Long,
        private val zoneId: ZoneId,
    ) : Clock() {
        override fun getZone(): ZoneId = zoneId
        override fun withZone(zone: ZoneId): Clock = InstrumentedMutableClock(currentEpochMs, zone)
        override fun instant(): Instant = Instant.ofEpochMilli(currentEpochMs)
    }

    private class CountingSyncSettingsStore(deviceId: String, uri: String) : SyncSettingsStore {
        private val state = MutableStateFlow(
            DriveSyncSettings(
                deviceId = deviceId,
                syncEnabled = true,
                syncFileUri = uri,
                syncFileDisplayName = SYNC_FILE_DEFAULT_NAME,
            ),
        )
        val currentSettings: DriveSyncSettings
            get() = state.value

        override fun observeSettings(): Flow<DriveSyncSettings> = state
        override suspend fun getSettings(): DriveSyncSettings = state.value
        override suspend fun getOrCreateDeviceId(): String = state.value.deviceId
        override suspend fun setLinkedFile(uri: String, displayName: String, enableSync: Boolean) {
            state.value = state.value.copy(syncFileUri = uri, syncFileDisplayName = displayName, syncEnabled = enableSync)
        }
        override suspend fun setSyncEnabled(enabled: Boolean) {
            state.value = state.value.copy(syncEnabled = enabled)
        }
        override suspend fun markPendingLocalChanges(pending: Boolean) {
            state.value = state.value.copy(hasPendingLocalChanges = pending)
        }
        override suspend fun recordSyncSuccess(epochMs: Long, markFirstSyncCompleted: Boolean) {
            state.value = state.value.copy(
                lastSyncSuccessEpochMs = epochMs,
                lastSyncAttemptEpochMs = epochMs,
                lastSyncError = null,
                isPermissionRevoked = false,
                hasPendingLocalChanges = false,
                hasCompletedFirstSync = state.value.hasCompletedFirstSync || markFirstSyncCompleted,
            )
        }
        override suspend fun recordSyncFailure(attemptEpochMs: Long, errorMessage: String, permissionRevoked: Boolean) {
            state.value = state.value.copy(
                lastSyncAttemptEpochMs = attemptEpochMs,
                lastSyncError = errorMessage,
                isPermissionRevoked = permissionRevoked,
            )
        }
        override suspend fun clearSyncError() {
            state.value = state.value.copy(lastSyncError = null, isPermissionRevoked = false)
        }
        override suspend fun clearOnAppReset() {
            state.value = DriveSyncSettings(deviceId = state.value.deviceId)
        }
    }

    private class CountingSyncGateway : SyncFileGateway {
        val readCount = AtomicInteger(0)
        override fun hasPersistedReadWritePermission(uriString: String): Boolean = true
        override fun releasePersistableDocumentPermission(uriString: String?) = Unit
        override suspend fun readFile(uriString: String): SyncFileReadResult {
            readCount.incrementAndGet()
            return SyncFileReadResult.Content(ByteArray(0), SyncSnapshotCodec.sha256Hex(ByteArray(0)))
        }
        override suspend fun writeFile(uriString: String, bytes: ByteArray): SyncFileWriteResult =
            SyncFileWriteResult.Success(SyncSnapshotCodec.sha256Hex(bytes))
    }

    private fun waitForSyncCycleCompletion(
        testScope: CoroutineScope,
        coordinator: CloudSyncCoordinator,
        gateway: CountingSyncGateway,
        settingsStore: CountingSyncSettingsStore,
        minReadCount: Int,
        expectedLastSyncEpochMs: Long,
    ) {
        val rootJob = requireNotNull(testScope.coroutineContext[Job])
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            gateway.readCount.get() >= minReadCount &&
                settingsStore.currentSettings.lastSyncSuccessEpochMs == expectedLastSyncEpochMs &&
                !coordinator.state.value.isSyncing &&
                rootJob.children.none { it.isActive }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun driveSyncOnResumeEffect_triggersOnResume_respectsSharedCooldown_andDisposesCleanly() {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val rootJob = requireNotNull(testScope.coroutineContext[Job])
        val clock = InstrumentedMutableClock(fixedInstant.toEpochMilli(), ZoneId.of("Europe/Athens"))
        val gateway = CountingSyncGateway()
        val settingsStore = CountingSyncSettingsStore(deviceA, "content://test/$SYNC_FILE_DEFAULT_NAME")
        val coordinator = CloudSyncCoordinator(
            repository = repository,
            settingsStore = settingsStore,
            fileGateway = gateway,
            createPreSyncLocalBackup = { Result.success(it) },
            scope = testScope,
            clock = clock,
            entryCooldownMs = 60_000L,
        )
        val owner = TestLifecycleOwner()
        var mounted by mutableStateOf(true)

        try {
            composeRule.runOnIdle {
                owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
                owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            }
            composeRule.setContent {
                CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                    if (mounted) {
                        CloudSyncOnResumeEffect(coordinator = coordinator)
                    }
                }
            }

            composeRule.runOnIdle {
                assertEquals(1, owner.registry.observerCount)
                owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            }
            waitForSyncCycleCompletion(
                testScope = testScope,
                coordinator = coordinator,
                gateway = gateway,
                settingsStore = settingsStore,
                minReadCount = 1,
                expectedLastSyncEpochMs = clock.currentEpochMs,
            )
            val afterFirst = gateway.readCount.get()

            // Return from background within 60 s -> suppressed by shared cooldown
            composeRule.runOnIdle {
                owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
                owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
                clock.currentEpochMs += 30_000L
                owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
                owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            }
            composeRule.waitForIdle()
            assertTrue(rootJob.children.none { it.isActive })
            assertEquals(afterFirst, gateway.readCount.get())

            // Return from background after cooldown elapses -> runs 2nd sync
            composeRule.runOnIdle {
                owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
                owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
                clock.currentEpochMs += 30_000L
                owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
                owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            }
            waitForSyncCycleCompletion(
                testScope = testScope,
                coordinator = coordinator,
                gateway = gateway,
                settingsStore = settingsStore,
                minReadCount = afterFirst + 1,
                expectedLastSyncEpochMs = clock.currentEpochMs,
            )
            val afterSecond = gateway.readCount.get()

            // Unmount disposes observer cleanly -> subsequent ON_RESUME does not trigger sync
            composeRule.runOnIdle { mounted = false }
            composeRule.waitForIdle()
            composeRule.runOnIdle {
                assertEquals(0, owner.registry.observerCount)
                owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
                owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
                clock.currentEpochMs += 120_000L
                owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
                owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            }
            composeRule.waitForIdle()
            assertTrue(rootJob.children.none { it.isActive })
            assertEquals(afterSecond, gateway.readCount.get())
        } finally {
            testScope.cancel()
        }
    }

    @Test
    fun driveSyncOnResumeEffect_suppressesDuplicateSyncAcrossRecreateSimulation() {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val rootJob = requireNotNull(testScope.coroutineContext[Job])
        val clock = InstrumentedMutableClock(fixedInstant.toEpochMilli(), ZoneId.of("Europe/Athens"))
        val gateway = CountingSyncGateway()
        val settingsStore = CountingSyncSettingsStore(deviceA, "content://test/$SYNC_FILE_DEFAULT_NAME")
        val coordinator = CloudSyncCoordinator(
            repository = repository,
            settingsStore = settingsStore,
            fileGateway = gateway,
            createPreSyncLocalBackup = { Result.success(it) },
            scope = testScope,
            clock = clock,
            entryCooldownMs = 60_000L,
        )
        val owner1 = TestLifecycleOwner()
        val owner2 = TestLifecycleOwner()
        var activeOwner by mutableStateOf(owner1)

        try {
            composeRule.runOnIdle {
                owner1.registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
                owner1.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
                owner1.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
                owner2.registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
                owner2.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            }
            composeRule.setContent {
                CompositionLocalProvider(LocalLifecycleOwner provides activeOwner) {
                    CloudSyncOnResumeEffect(coordinator = coordinator)
                }
            }
            waitForSyncCycleCompletion(
                testScope = testScope,
                coordinator = coordinator,
                gateway = gateway,
                settingsStore = settingsStore,
                minReadCount = 1,
                expectedLastSyncEpochMs = clock.currentEpochMs,
            )
            val afterFirst = gateway.readCount.get()

            // Simulate Activity.recreate(): dispose owner1 observer, attach fresh owner2 within cooldown
            composeRule.runOnIdle {
                activeOwner = owner2
            }
            composeRule.waitForIdle()
            composeRule.runOnIdle {
                assertEquals(0, owner1.registry.observerCount)
                assertEquals(1, owner2.registry.observerCount)
                owner2.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            }
            composeRule.waitForIdle()
            assertTrue(rootJob.children.none { it.isActive })
            assertEquals(afterFirst, gateway.readCount.get())
        } finally {
            testScope.cancel()
        }
    }
}
