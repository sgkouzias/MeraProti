package com.dayone.app

import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.sync.DriveSyncCoordinator
import com.dayone.app.domain.sync.DriveSyncSettings
import com.dayone.app.domain.sync.ProfileConflictResolution
import com.dayone.app.domain.sync.SYNC_FILE_DEFAULT_NAME
import com.dayone.app.domain.sync.SyncFileGateway
import com.dayone.app.domain.sync.SyncFileReadResult
import com.dayone.app.domain.sync.SyncFileWriteResult
import com.dayone.app.domain.sync.SyncRunResult
import com.dayone.app.domain.sync.SyncSettingsStore
import com.dayone.app.domain.sync.SyncSnapshotCodec
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * End-to-end two-device simulations for [DriveSyncCoordinator] covering offline adds, edits,
 * tombstones, optimistic re-read under concurrent writes, corrupt Drive files, revoked SAF
 * permissions, automatic pre-first-sync backup ZIP, profile UUID conflict picker, entry cooldown,
 * mutation debounce, disable, and reset behavior.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DriveSyncCoordinatorTest {

    private val sharedUri = "content://com.google.android.apps.docs.storage/document/shared"
    private val zone = ZoneId.of("Europe/Athens")
    private val fixedInstant = Instant.parse("2026-12-30T14:00:00Z")
    private val today = LocalDate.of(2026, 12, 30)
    private val birthDate = LocalDate.of(2026, 12, 10)
    private val deviceA = "11111111-1111-1111-1111-11111111111a"
    private val deviceB = "22222222-2222-2222-2222-22222222222b"

    private class MutableClock(
        initialEpochMs: Long,
        private val zoneId: ZoneId,
    ) : Clock() {
        @Volatile
        private var currentEpochMs: Long = initialEpochMs

        fun advanceBy(deltaMs: Long) {
            currentEpochMs += deltaMs
        }

        override fun getZone(): ZoneId = zoneId
        override fun withZone(zone: ZoneId): Clock = MutableClock(currentEpochMs, zone)
        override fun instant(): Instant = Instant.ofEpochMilli(currentEpochMs)
    }

    private class InMemoryDriveFile {
        var bytes: ByteArray = ByteArray(0)
        var readCount: Int = 0
        var writeCount: Int = 0
        var onBeforeSecondRead: (() -> Unit)? = null
        var onFirstReadStarted: CompletableDeferred<Unit>? = null
        var releaseFirstRead: CompletableDeferred<Unit>? = null
        var revoked: Boolean = false
        var failIo: Boolean = false
    }

    private class FakeSyncFileGateway(private val drive: InMemoryDriveFile) : SyncFileGateway {
        var releasedUris = mutableListOf<String>()

        override fun hasPersistedReadWritePermission(uriString: String): Boolean = !drive.revoked

        override fun releasePersistableDocumentPermission(uriString: String?) {
            if (uriString != null) releasedUris.add(uriString)
        }

        override suspend fun readFile(uriString: String): SyncFileReadResult {
            if (drive.revoked) return SyncFileReadResult.PermissionRevoked("Permission revoked")
            if (drive.failIo) return SyncFileReadResult.Error("Offline")
            drive.readCount++
            if (drive.readCount == 1) {
                drive.onFirstReadStarted?.complete(Unit)
                drive.releaseFirstRead?.await()
            }
            if (drive.readCount == 2) {
                drive.onBeforeSecondRead?.invoke()
                drive.onBeforeSecondRead = null
            }
            return SyncFileReadResult.Content(drive.bytes.copyOf(), SyncSnapshotCodec.sha256Hex(drive.bytes))
        }

        override suspend fun writeFile(uriString: String, bytes: ByteArray): SyncFileWriteResult {
            if (drive.revoked) return SyncFileWriteResult.PermissionRevoked("Permission revoked")
            if (drive.failIo) return SyncFileWriteResult.Error("Offline")
            drive.bytes = bytes.copyOf()
            drive.writeCount++
            return SyncFileWriteResult.Success(SyncSnapshotCodec.sha256Hex(bytes))
        }
    }

    private class FakeSyncSettingsStore(initialDeviceId: String, initialUri: String?) : SyncSettingsStore {
        val state = MutableStateFlow(
            DriveSyncSettings(
                deviceId = initialDeviceId,
                syncEnabled = initialUri != null,
                syncFileUri = initialUri,
                syncFileDisplayName = initialUri?.let { SYNC_FILE_DEFAULT_NAME },
            ),
        )
        override fun observeSettings(): Flow<DriveSyncSettings> = state
        override suspend fun getSettings(): DriveSyncSettings = state.value
        override suspend fun getOrCreateDeviceId(): String = state.value.deviceId
        override suspend fun setLinkedFile(uri: String, displayName: String, enableSync: Boolean) {
            state.value = state.value.copy(syncFileUri = uri, syncFileDisplayName = displayName, syncEnabled = enableSync, hasCompletedFirstSync = false)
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

    private fun makeClock(epochMs: Long) = Clock.fixed(Instant.ofEpochMilli(epochMs), zone)

    @Test
    fun `two devices sync offline adds, conflicting edits, and delete tombstones`() = runTest {
        val drive = InMemoryDriveFile()
        val nowMs = fixedInstant.toEpochMilli()
        val repoA = FakeDayOneRepository(deviceId = deviceA, clockEpochMs = { nowMs })
        val repoB = FakeDayOneRepository(deviceId = deviceB, clockEpochMs = { nowMs })
        val settingsA = FakeSyncSettingsStore(deviceA, sharedUri)
        val settingsB = FakeSyncSettingsStore(deviceB, sharedUri)
        val backupsA = mutableListOf<String>()
        val backupsB = mutableListOf<String>()

        val coordA = DriveSyncCoordinator(
            repository = repoA,
            settingsStore = settingsA,
            fileGateway = FakeSyncFileGateway(drive),
            createPreSyncLocalBackup = { backupsA.add(it); Result.success(it) },
            scope = backgroundScope,
            clock = makeClock(nowMs),
        )
        val coordB = DriveSyncCoordinator(
            repository = repoB,
            settingsStore = settingsB,
            fileGateway = FakeSyncFileGateway(drive),
            createPreSyncLocalBackup = { backupsB.add(it); Result.success(it) },
            scope = backgroundScope,
            clock = makeClock(nowMs),
        )

        // Device A adds a breast feeding offline; Device B adds a supplement feeding offline
        val idA = repoA.addFeedingSlot(FeedingSlot(dayDate = today, timeMinutesOfDay = 480, feedingType = FeedingType.BREAST, note = "A"))
        repoB.addFeedingSlot(FeedingSlot(dayDate = today, timeMinutesOfDay = 600, feedingType = FeedingType.SUPPLEMENT, amountMl = 70, note = "B"))

        val resA1 = coordA.syncNow() as SyncRunResult.Success
        assertTrue(resA1.createdPreSyncBackup)
        assertEquals(1, backupsA.size)
        val resB1 = coordB.syncNow() as SyncRunResult.Success
        assertTrue(resB1.createdPreSyncBackup)
        assertEquals(1, backupsB.size)
        val resA2 = coordA.syncNow() as SyncRunResult.Success
        assertFalse(resA2.createdPreSyncBackup)

        assertEquals(2, repoA.getAllDayRecords().single().feedingSlots.size)
        assertEquals(2, repoB.getAllDayRecords().single().feedingSlots.size)

        // Device A deletes its slot -> tombstone propagates to B and does NOT resurrect
        repoA.deleteFeedingSlot(idA)
        coordA.syncNow()
        coordB.syncNow()
        coordA.syncNow()

        assertEquals(1, repoA.getAllDayRecords().single().feedingSlots.size)
        assertEquals(1, repoB.getAllDayRecords().single().feedingSlots.size)
        assertEquals("B", repoA.getAllDayRecords().single().feedingSlots.single().note)
        assertEquals("B", repoB.getAllDayRecords().single().feedingSlots.single().note)
    }

    @Test
    fun `simultaneous write triggers optimistic re-read and preserves both changes`() = runTest {
        val drive = InMemoryDriveFile()
        val nowMs = fixedInstant.toEpochMilli()
        val repoA = FakeDayOneRepository(deviceId = deviceA, clockEpochMs = { nowMs })
        val repoB = FakeDayOneRepository(deviceId = deviceB, clockEpochMs = { nowMs })
        val settingsA = FakeSyncSettingsStore(deviceA, sharedUri)

        repoA.addFeedingSlot(FeedingSlot(dayDate = today, timeMinutesOfDay = 480, feedingType = FeedingType.BREAST, note = "Parent A"))
        // Simulate Parent B writing to Drive right between Parent A's initial read and optimistic re-read
        drive.onBeforeSecondRead = {
            kotlinx.coroutines.runBlocking {
                repoB.addFeedingSlot(FeedingSlot(dayDate = today, timeMinutesOfDay = 540, feedingType = FeedingType.SUPPLEMENT, amountMl = 90, note = "Parent B"))
                val snapB = repoB.getSyncDatabaseSnapshot(deviceB)
                drive.bytes = SyncSnapshotCodec.encodeToBytes(snapB)
            }
        }

        val coordA = DriveSyncCoordinator(
            repository = repoA,
            settingsStore = settingsA,
            fileGateway = FakeSyncFileGateway(drive),
            createPreSyncLocalBackup = { Result.success(it) },
            scope = backgroundScope,
            clock = makeClock(nowMs),
        )

        val result = coordA.syncNow()
        assertTrue(result is SyncRunResult.Success)
        val notes = repoA.getAllDayRecords().single().feedingSlots.map { it.note }.toSet()
        assertEquals(setOf("Parent A", "Parent B"), notes)
        assertTrue(drive.readCount >= 3)
    }

    @Test
    fun `corrupt drive file leaves local DB untouched and does not overwrite remote`() = runTest {
        val corruptBytes = "{broken-json".toByteArray(StandardCharsets.UTF_8)
        val drive = InMemoryDriveFile().apply { bytes = corruptBytes }
        val repo = FakeDayOneRepository(deviceId = deviceA)
        val settings = FakeSyncSettingsStore(deviceA, sharedUri)
        repo.addFeedingSlot(FeedingSlot(dayDate = today, timeMinutesOfDay = 480, feedingType = FeedingType.BREAST))

        val coord = DriveSyncCoordinator(
            repository = repo,
            settingsStore = settings,
            fileGateway = FakeSyncFileGateway(drive),
            createPreSyncLocalBackup = { Result.success(it) },
            scope = backgroundScope,
            clock = makeClock(fixedInstant.toEpochMilli()),
        )

        val res = coord.syncNow()
        assertTrue(res is SyncRunResult.Error && res.isCorruptFile)
        assertEquals(0, drive.writeCount)
        assertEquals(corruptBytes.decodeToString(), drive.bytes.decodeToString())
        assertEquals(1, repo.getAllDayRecords().single().feedingSlots.size)
        assertNotNull(settings.getSettings().lastSyncError)
    }

    @Test
    fun `revoked permission keeps app working offline and surfaces revoked status`() = runTest {
        val drive = InMemoryDriveFile().apply { revoked = true }
        val repo = FakeDayOneRepository(deviceId = deviceA)
        val settings = FakeSyncSettingsStore(deviceA, sharedUri)
        val coord = DriveSyncCoordinator(
            repository = repo,
            settingsStore = settings,
            fileGateway = FakeSyncFileGateway(drive),
            createPreSyncLocalBackup = { Result.success(it) },
            scope = backgroundScope,
            clock = makeClock(fixedInstant.toEpochMilli()),
        )

        val res = coord.syncNow()
        assertTrue(res is SyncRunResult.PermissionRevoked)
        assertTrue(settings.getSettings().isPermissionRevoked)
        assertNotNull(settings.getSettings().lastSyncError)
    }

    @Test
    fun `first sync with distinct profile UUIDs prompts conflict and preserves local photo`() = runTest {
        val drive = InMemoryDriveFile()
        val nowMs = fixedInstant.toEpochMilli()
        val repoA = FakeDayOneRepository(deviceId = deviceA, clockEpochMs = { nowMs })
        val repoB = FakeDayOneRepository(deviceId = deviceB, clockEpochMs = { nowMs })
        val settingsA = FakeSyncSettingsStore(deviceA, sharedUri)
        var backupCalledBeforeMerge = false

        repoA.saveBabyProfile(BabyProfile(name = "Τοπικό", gender = BabyGender.GIRL, birthDate = birthDate, isOnboardingCompleted = true, photoPath = "/local/photo.jpg"))
        repoB.saveBabyProfile(BabyProfile(name = "Αρχείου", gender = BabyGender.BOY, birthDate = birthDate, isOnboardingCompleted = true))
        drive.bytes = SyncSnapshotCodec.encodeToBytes(repoB.getSyncDatabaseSnapshot(deviceB))

        val coordA = DriveSyncCoordinator(
            repository = repoA,
            settingsStore = settingsA,
            fileGateway = FakeSyncFileGateway(drive),
            createPreSyncLocalBackup = { backupCalledBeforeMerge = true; Result.success(it) },
            scope = backgroundScope,
            clock = makeClock(nowMs),
        )

        val conflictRes = coordA.syncNow()
        assertTrue(conflictRes is SyncRunResult.ProfileConflict)
        assertNotNull(coordA.state.value.pendingProfileConflict)
        assertFalse(backupCalledBeforeMerge)

        val resolved = coordA.syncNow(profileResolution = ProfileConflictResolution.KEEP_REMOTE)
        assertTrue(resolved is SyncRunResult.Success && resolved.createdPreSyncBackup)
        assertTrue(backupCalledBeforeMerge)
        assertNull(coordA.state.value.pendingProfileConflict)
        assertEquals("Αρχείου", repoA.getBabyProfile()?.name)
        assertEquals("/local/photo.jpg", repoA.getBabyProfile()?.photoPath)
    }

    @Test
    fun `cooldown, debounce, disable, and reset behave safely without touching Drive`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(dispatcher)
        val drive = InMemoryDriveFile()
        val nowMs = fixedInstant.toEpochMilli()
        val repo = FakeDayOneRepository(deviceId = deviceA, clockEpochMs = { nowMs })
        val settings = FakeSyncSettingsStore(deviceA, sharedUri)
        val gateway = FakeSyncFileGateway(drive)

        val coord = DriveSyncCoordinator(
            repository = repo,
            settingsStore = settings,
            fileGateway = gateway,
            createPreSyncLocalBackup = { Result.success(it) },
            scope = scope,
            clock = makeClock(nowMs),
            entryCooldownMs = 60_000L,
            mutationDebounceMs = 15_000L,
        )

        // Entry cooldown skips repeat call within 60s
        repo.addFeedingSlot(FeedingSlot(dayDate = today, timeMinutesOfDay = 480, feedingType = FeedingType.BREAST))
        coord.triggerEntrySyncIfEligible()
        runCurrent()
        val readsAfterFirst = drive.readCount
        coord.triggerEntrySyncIfEligible()
        runCurrent()
        assertEquals(readsAfterFirst, drive.readCount)

        // Debounce coalesces mutations
        coord.onLocalDataMutated()
        coord.onLocalDataMutated()
        advanceTimeBy(14_900L)
        runCurrent()
        assertEquals(readsAfterFirst, drive.readCount)
        advanceTimeBy(200L)
        runCurrent()
        assertTrue(drive.readCount > readsAfterFirst)

        // Disable stops sync and leaves Drive file intact
        val savedBytes = drive.bytes.copyOf()
        coord.disableSync()
        assertFalse(settings.getSettings().syncEnabled)
        assertEquals(savedBytes.decodeToString(), drive.bytes.decodeToString())

        // Reset releases SAF URI grant and clears local settings without touching Drive file
        coord.resetLocalSyncState()
        assertTrue(gateway.releasedUris.contains(sharedUri))
        assertNull(settings.getSettings().syncFileUri)
        assertEquals(savedBytes.decodeToString(), drive.bytes.decodeToString())
    }

    @Test
    fun `on_resume trigger respects shared cooldown and merges remote updates after cooldown elapses`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(dispatcher)
        val drive = InMemoryDriveFile()
        val clock = MutableClock(fixedInstant.toEpochMilli(), zone)
        val repoA = FakeDayOneRepository(deviceId = deviceA, clockEpochMs = { clock.millis() })
        val repoB = FakeDayOneRepository(deviceId = deviceB, clockEpochMs = { clock.millis() })
        val settingsA = FakeSyncSettingsStore(deviceA, sharedUri)

        val coordA = DriveSyncCoordinator(
            repository = repoA,
            settingsStore = settingsA,
            fileGateway = FakeSyncFileGateway(drive),
            createPreSyncLocalBackup = { Result.success(it) },
            scope = scope,
            clock = clock,
            entryCooldownMs = 60_000L,
        )

        // Initial ON_RESUME / entry sync at t = 0
        coordA.triggerEntrySyncIfEligible()
        runCurrent()
        val readsAfterInitial = drive.readCount
        assertTrue(readsAfterInitial >= 1)

        // Remote parent writes a new feeding to the shared Drive file
        repoB.addFeedingSlot(
            FeedingSlot(dayDate = today, timeMinutesOfDay = 510, feedingType = FeedingType.SUPPLEMENT, amountMl = 80, note = "Remote"),
        )
        drive.bytes = SyncSnapshotCodec.encodeToBytes(repoB.getSyncDatabaseSnapshot(deviceB))

        // Return from background 59_999 ms later -> suppressed by shared cooldown
        clock.advanceBy(59_999L)
        coordA.triggerEntrySyncIfEligible()
        runCurrent()
        assertEquals(readsAfterInitial, drive.readCount)
        assertTrue(repoA.getAllDayRecords().isEmpty())

        // 1 ms later (total 60_000 ms) -> ON_RESUME triggers sync and merges remote feeding
        clock.advanceBy(1L)
        coordA.triggerEntrySyncIfEligible()
        runCurrent()
        assertTrue(drive.readCount > readsAfterInitial)
        val mergedNotes = repoA.getAllDayRecords().single().feedingSlots.map { it.note }
        assertEquals(listOf("Remote"), mergedNotes)
    }

    @Test
    fun `on_resume trigger enforces single-flight guard while sync is already in flight`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(dispatcher)
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val drive = InMemoryDriveFile().apply {
            onFirstReadStarted = started
            releaseFirstRead = release
        }
        val clock = MutableClock(fixedInstant.toEpochMilli(), zone)
        val repo = FakeDayOneRepository(deviceId = deviceA, clockEpochMs = { clock.millis() })
        val settings = FakeSyncSettingsStore(deviceA, sharedUri)

        val coord = DriveSyncCoordinator(
            repository = repo,
            settingsStore = settings,
            fileGateway = FakeSyncFileGateway(drive),
            createPreSyncLocalBackup = { Result.success(it) },
            scope = scope,
            clock = clock,
            entryCooldownMs = 60_000L,
        )

        val syncJob = launch { coord.syncNow() }
        started.await()
        assertTrue(coord.state.value.isSyncing)

        // Advance well past cooldown and fire multiple ON_RESUME triggers while sync is in flight
        clock.advanceBy(120_000L)
        coord.triggerEntrySyncIfEligible()
        coord.triggerEntrySyncIfEligible()
        runCurrent()

        // Release the single in-flight sync and verify no second sync cycle was queued
        release.complete(Unit)
        syncJob.join()
        runCurrent()
        assertFalse(coord.state.value.isSyncing)
        assertEquals(1, drive.readCount)
    }

    @Test
    fun `on_resume trigger respects disabled sync, offline failure, and revoked SAF permission`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(dispatcher)
        val drive = InMemoryDriveFile()
        val clock = MutableClock(fixedInstant.toEpochMilli(), zone)
        val repo = FakeDayOneRepository(deviceId = deviceA, clockEpochMs = { clock.millis() })
        val settings = FakeSyncSettingsStore(deviceA, sharedUri)
        settings.setSyncEnabled(false)
        repo.addFeedingSlot(FeedingSlot(dayDate = today, timeMinutesOfDay = 480, feedingType = FeedingType.BREAST, note = "Local"))

        val coord = DriveSyncCoordinator(
            repository = repo,
            settingsStore = settings,
            fileGateway = FakeSyncFileGateway(drive),
            createPreSyncLocalBackup = { Result.success(it) },
            scope = scope,
            clock = clock,
            entryCooldownMs = 60_000L,
        )

        // Disabled sync -> zero reads, and does not consume cooldown for a later enable
        coord.triggerEntrySyncIfEligible()
        runCurrent()
        assertEquals(0, drive.readCount)

        settings.setSyncEnabled(true)
        drive.failIo = true
        coord.triggerEntrySyncIfEligible()
        runCurrent()
        assertNotNull(settings.getSettings().lastSyncError)
        assertEquals(1, repo.getAllDayRecords().single().feedingSlots.size)

        // Recover after cooldown elapses -> succeeds
        drive.failIo = false
        clock.advanceBy(60_000L)
        coord.triggerEntrySyncIfEligible()
        runCurrent()
        assertNull(settings.getSettings().lastSyncError)
        assertTrue(drive.readCount >= 1)

        // Revoked SAF permission after cooldown elapses -> flagged without losing local data
        drive.revoked = true
        clock.advanceBy(60_000L)
        coord.triggerEntrySyncIfEligible()
        runCurrent()
        assertTrue(settings.getSettings().isPermissionRevoked)
        assertEquals(1, repo.getAllDayRecords().single().feedingSlots.size)
    }
}
