package com.dayone.app

import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.sync.MAX_SYNC_JSON_BYTES
import com.dayone.app.domain.sync.ProfileConflictResolution
import com.dayone.app.domain.sync.RecordMergeEngine
import com.dayone.app.domain.sync.SYNC_SCHEMA_VERSION
import com.dayone.app.domain.sync.SyncDiaperRecord
import com.dayone.app.domain.sync.SyncFeedingRecord
import com.dayone.app.domain.sync.SyncHeightRecord
import com.dayone.app.domain.sync.SyncInfantRecord
import com.dayone.app.domain.sync.SyncRecordMeta
import com.dayone.app.domain.sync.SyncSnapshot
import com.dayone.app.domain.sync.SyncSnapshotCodec
import com.dayone.app.domain.sync.SyncSnapshotDecodeResult
import com.dayone.app.domain.sync.SyncUuidGenerator
import com.dayone.app.domain.sync.SyncWeightRecord
import com.dayone.app.domain.sync.TOMBSTONE_RETENTION_MS
import com.dayone.app.domain.validation.DayOneValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Unit tests for [RecordMergeEngine] and [SyncSnapshotCodec] verifying deterministic
 * `(revision, deviceId)` merge, 90-day tombstone retention, strict JSON validation, photo
 * exclusion, and `breast`/`ml` sanitization.
 */
class DriveSyncEngineTest {

    private val deviceA = "11111111-1111-1111-1111-11111111111a"
    private val deviceB = "22222222-2222-2222-2222-22222222222b"
    private val zone = ZoneId.of("Europe/Athens")
    private val fixedInstant = Instant.parse("2026-12-30T12:00:00Z")
    private val fixedClock = Clock.fixed(fixedInstant, zone)
    private val validator = DayOneValidator(fixedClock)
    private val nowMs = fixedInstant.toEpochMilli()
    private val today = LocalDate.of(2026, 12, 30)
    private val birthDate = LocalDate.of(2026, 12, 10)

    @Test
    fun `offline additions on A and B both survive merge`() {
        val slotA = feeding(uuid = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa", rev = 1, dev = deviceA, minutes = 480, type = FeedingType.BREAST)
        val slotB = feeding(uuid = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb", rev = 1, dev = deviceB, minutes = 600, type = FeedingType.SUPPLEMENT, ml = 80)

        val snapA = SyncSnapshot(feedings = listOf(slotA))
        val snapB = SyncSnapshot(feedings = listOf(slotB))

        val mergedOnA = RecordMergeEngine.merge(snapA, snapB, deviceA, nowMs) as RecordMergeEngine.MergeOutcome.Merged
        val mergedOnB = RecordMergeEngine.merge(snapB, snapA, deviceB, nowMs) as RecordMergeEngine.MergeOutcome.Merged

        assertEquals(2, mergedOnA.snapshot.feedings.size)
        assertTrue(mergedOnA.localChanged)
        assertTrue(mergedOnA.remoteNeedsWrite)
        assertTrue(mergedOnA.snapshot.hasSameContentAs(mergedOnB.snapshot))
    }

    @Test
    fun `conflicting edits converge deterministically by revision then deviceId`() {
        val sharedUuid = "cccccccc-cccc-cccc-cccc-cccccccccccc"
        // Revision tie: deviceB > deviceA lexicographically -> B wins on both devices
        val editA = feeding(uuid = sharedUuid, rev = 2, dev = deviceA, minutes = 500, type = FeedingType.SUPPLEMENT, ml = 60, note = "from A")
        val editB = feeding(uuid = sharedUuid, rev = 2, dev = deviceB, minutes = 510, type = FeedingType.SUPPLEMENT, ml = 90, note = "from B")

        val tieOnA = RecordMergeEngine.merge(SyncSnapshot(feedings = listOf(editA)), SyncSnapshot(feedings = listOf(editB)), deviceA, nowMs) as RecordMergeEngine.MergeOutcome.Merged
        val tieOnB = RecordMergeEngine.merge(SyncSnapshot(feedings = listOf(editB)), SyncSnapshot(feedings = listOf(editA)), deviceB, nowMs) as RecordMergeEngine.MergeOutcome.Merged

        assertEquals(90, tieOnA.snapshot.feedings.single().amountMl)
        assertEquals("from B", tieOnA.snapshot.feedings.single().note)
        assertTrue(tieOnA.snapshot.hasSameContentAs(tieOnB.snapshot))

        // Strictly higher revision wins even with lower deviceId (A rev 3 beats B rev 2)
        val editAHigher = editA.copy(meta = editA.meta.copy(revision = 3), amountMl = 120, note = "A rev 3")
        val revOnA = RecordMergeEngine.merge(SyncSnapshot(feedings = listOf(editAHigher)), SyncSnapshot(feedings = listOf(editB)), deviceA, nowMs) as RecordMergeEngine.MergeOutcome.Merged
        val revOnB = RecordMergeEngine.merge(SyncSnapshot(feedings = listOf(editB)), SyncSnapshot(feedings = listOf(editAHigher)), deviceB, nowMs) as RecordMergeEngine.MergeOutcome.Merged

        assertEquals(120, revOnA.snapshot.feedings.single().amountMl)
        assertEquals("A rev 3", revOnA.snapshot.feedings.single().note)
        assertTrue(revOnA.snapshot.hasSameContentAs(revOnB.snapshot))
    }

    @Test
    fun `tombstone prevents resurrection and prunes only after 90 days`() {
        val sharedUuid = "dddddddd-dddd-dddd-dddd-dddddddddddd"
        val liveOnB = feeding(uuid = sharedUuid, rev = 1, dev = deviceB, minutes = 480, type = FeedingType.BREAST)
        val recentTombstone = liveOnB.copy(
            meta = SyncRecordMeta(sharedUuid, revision = 2, deviceId = deviceA, deletedAtEpochMs = nowMs - 10_000L),
        )

        val mergedRecent = RecordMergeEngine.merge(
            local = SyncSnapshot(feedings = listOf(liveOnB)),
            remote = SyncSnapshot(feedings = listOf(recentTombstone)),
            localDeviceId = deviceB,
            nowEpochMs = nowMs,
        ) as RecordMergeEngine.MergeOutcome.Merged
        assertEquals(1, mergedRecent.snapshot.feedings.size)
        assertTrue(mergedRecent.snapshot.feedings.single().meta.isDeleted)
        assertTrue(mergedRecent.localChanged)

        // Tombstone older than 90 days is pruned
        val expiredTombstone = liveOnB.copy(
            meta = SyncRecordMeta(sharedUuid, revision = 2, deviceId = deviceA, deletedAtEpochMs = nowMs - TOMBSTONE_RETENTION_MS - 1L),
        )
        val mergedExpired = RecordMergeEngine.merge(
            local = SyncSnapshot(feedings = listOf(expiredTombstone)),
            remote = SyncSnapshot(feedings = listOf(expiredTombstone)),
            localDeviceId = deviceA,
            nowEpochMs = nowMs,
        ) as RecordMergeEngine.MergeOutcome.Merged
        assertTrue(mergedExpired.snapshot.feedings.isEmpty())
    }

    @Test
    fun `distinct active infant profile UUIDs return ProfileConflict and resolve cleanly`() {
        val localInfant = SyncInfantRecord(
            meta = SyncRecordMeta("10000000-0000-0000-0000-000000000001", 1, deviceA),
            name = "Ελένη",
            gender = BabyGender.GIRL,
            birthDate = birthDate,
            isOnboardingCompleted = true,
            recordAlertsEnabled = true,
        )
        val remoteInfant = SyncInfantRecord(
            meta = SyncRecordMeta("20000000-0000-0000-0000-000000000002", 2, deviceB),
            name = "Μαρία",
            gender = BabyGender.GIRL,
            birthDate = birthDate,
            isOnboardingCompleted = true,
            recordAlertsEnabled = true,
        )

        val conflict = RecordMergeEngine.merge(
            SyncSnapshot(infant = localInfant),
            SyncSnapshot(infant = remoteInfant),
            deviceA,
            nowMs,
        )
        assertTrue(conflict is RecordMergeEngine.MergeOutcome.ProfileConflict)

        val keepLocal = RecordMergeEngine.merge(
            SyncSnapshot(infant = localInfant),
            SyncSnapshot(infant = remoteInfant),
            deviceA,
            nowMs,
            profileResolution = ProfileConflictResolution.KEEP_LOCAL,
        ) as RecordMergeEngine.MergeOutcome.Merged
        assertEquals("Ελένη", keepLocal.snapshot.infant!!.name)
        assertEquals(3L, keepLocal.snapshot.infant.meta.revision)
        assertTrue(keepLocal.remoteNeedsWrite)

        val keepRemote = RecordMergeEngine.merge(
            SyncSnapshot(infant = localInfant),
            SyncSnapshot(infant = remoteInfant),
            deviceA,
            nowMs,
            profileResolution = ProfileConflictResolution.KEEP_REMOTE,
        ) as RecordMergeEngine.MergeOutcome.Merged
        assertEquals("Μαρία", keepRemote.snapshot.infant!!.name)
        assertEquals(remoteInfant.meta.uuid, keepRemote.snapshot.infant.meta.uuid)
        assertTrue(keepRemote.localChanged)
    }

    @Test
    fun `codec round trip preserves all fields and excludes photos`() {
        val snapshot = SyncSnapshot(
            schemaVersion = SYNC_SCHEMA_VERSION,
            updatedAtEpochMs = nowMs,
            lastWriterDeviceId = deviceA,
            infant = SyncInfantRecord(
                meta = SyncRecordMeta(SyncUuidGenerator.randomUuid(), 2, deviceA),
                name = "Νίκος",
                gender = BabyGender.BOY,
                birthDate = birthDate,
                isOnboardingCompleted = true,
                recordAlertsEnabled = true,
            ),
            feedings = listOf(
                feeding(SyncUuidGenerator.randomUuid(), 1, deviceA, 480, FeedingType.MIXED, ml = 60, note = "πρωί"),
            ),
            diapers = listOf(
                SyncDiaperRecord(SyncRecordMeta(SyncUuidGenerator.forDiapers(today), 1, deviceA), today, urineCount = 4, stoolCount = 2),
            ),
            weights = listOf(
                SyncWeightRecord(SyncRecordMeta(SyncUuidGenerator.forWeight(today), 1, deviceA), today, weightGrams = 3550f),
            ),
            heights = listOf(
                SyncHeightRecord(SyncRecordMeta(SyncUuidGenerator.forHeight(today), 1, deviceA), today, heightMm = 525),
            ),
        )

        val json = SyncSnapshotCodec.encode(snapshot)
        assertFalse(json.contains("photoPath"))
        assertFalse(json.contains("photoBytes"))

        val decoded = SyncSnapshotCodec.decode(json, validator)
        assertTrue("Expected success, got $decoded", decoded is SyncSnapshotDecodeResult.Success)
        val result = decoded as SyncSnapshotDecodeResult.Success
        assertEquals(0, result.sanitizedBreastMlCount)
        assertTrue(snapshot.hasSameContentAs(result.snapshot))
    }

    @Test
    fun `codec sanitizes ml on breast feedings and rejects corrupt or disallowed payloads`() {
        val uuid = "eeeeeeee-eeee-eeee-eeee-eeeeeeeeeeee"
        val jsonWithBreastMl = """
            {
              "schemaVersion": 1,
              "updatedAtEpochMs": $nowMs,
              "lastWriterDeviceId": "$deviceA",
              "infant": null,
              "feedings": [
                {
                  "uuid": "$uuid",
                  "revision": 1,
                  "deviceId": "$deviceA",
                  "deletedAtEpochMs": null,
                  "dayDate": "$today",
                  "timeMinutesOfDay": 480,
                  "feedingType": "BREAST",
                  "amountMl": 60,
                  "note": "legacy",
                  "orderIndex": 0
                }
              ],
              "diapers": [],
              "weights": [],
              "heights": []
            }
        """.trimIndent()

        val sanitized = SyncSnapshotCodec.decode(jsonWithBreastMl, validator) as SyncSnapshotDecodeResult.Success
        assertEquals(1, sanitized.sanitizedBreastMlCount)
        assertNull(sanitized.snapshot.feedings.single().amountMl)

        // Reject unknown photoPath field
        val withPhotoField = """{"schemaVersion":1,"infant":{"uuid":"$uuid","revision":1,"deviceId":"$deviceA","photoPath":"/tmp/a.jpg"}}"""
        assertTrue(SyncSnapshotCodec.decode(withPhotoField, validator) is SyncSnapshotDecodeResult.Error)

        // Reject wrong schemaVersion
        assertTrue(SyncSnapshotCodec.decode("""{"schemaVersion":99,"feedings":[]}""", validator) is SyncSnapshotDecodeResult.Error)

        // Reject truncated JSON
        assertTrue(SyncSnapshotCodec.decode("""{"schemaVersion":1,"feedings":[{""", validator) is SyncSnapshotDecodeResult.Error)

        // Reject duplicate keys
        assertTrue(SyncSnapshotCodec.decode("""{"schemaVersion":1,"schemaVersion":1}""", validator) is SyncSnapshotDecodeResult.Error)

        // Reject oversized payload
        val oversized = ByteArray(MAX_SYNC_JSON_BYTES + 1) { ' '.code.toByte() }
        assertTrue(SyncSnapshotCodec.decodeBytes(oversized, validator) is SyncSnapshotDecodeResult.Error)

        // Deterministic date-keyed UUIDs match across devices
        assertNotNull(SyncUuidGenerator.forWeight(today))
        assertEquals(SyncUuidGenerator.forDiapers(today), SyncUuidGenerator.forDiapers(today))
    }

    private fun feeding(
        uuid: String,
        rev: Long,
        dev: String,
        minutes: Int,
        type: FeedingType,
        ml: Int? = null,
        note: String = "",
    ) = SyncFeedingRecord(
        meta = SyncRecordMeta(uuid = uuid, revision = rev, deviceId = dev),
        dayDate = today,
        timeMinutesOfDay = minutes,
        feedingType = type,
        amountMl = ml,
        note = note,
        orderIndex = 0,
    )
}
