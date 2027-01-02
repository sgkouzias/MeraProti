package com.dayone.app.domain.sync

import com.dayone.app.domain.model.allowsSupplementMl

/**
 * Deterministic, clock-independent merge engine for record-level synchronization snapshots.
 *
 * ## Conflict Resolution Rules
 * - **Identity:** Every record is matched strictly by [SyncRecordMeta.uuid] (never auto-increment
 *   SQLite IDs).
 * - **Winner Selection:** [chooseWinner] selects the entry with the strictly higher
 *   [SyncRecordMeta.revision]. Ties are broken deterministically by lexicographically greater
 *   [SyncRecordMeta.deviceId], guaranteeing identical convergence on both parents' devices
 *   regardless of device clock skew or sync order.
 * - **Tombstones:** Deleted records carry a non-null [SyncRecordMeta.deletedAtEpochMs]. Active
 *   tombstones participate normally in revision comparison so deletions beat older live edits and
 *   do not resurrect. Tombstones older than [TOMBSTONE_RETENTION_MS] (90 days) are pruned from the
 *   merged output once both sides have resolved them.
 * - **Singleton Infant Conflict:** If both devices have active profiles with different UUIDs, the
 *   engine returns [MergeOutcome.ProfileConflict] so the user chooses which profile to keep before
 *   any database or Drive mutation occurs.
 * - **Domain Invariant:** Exclusive breastfeeding (`FeedingType.BREAST`) entries are always
 *   sanitized with `amountMl = null` inside merged output.
 */
object SyncMergeEngine {

    /** Result of attempting to merge a local and remote [SyncSnapshot]. */
    sealed interface MergeOutcome {
        data class Merged(
            val snapshot: SyncSnapshot,
            val localChanged: Boolean,
            val remoteNeedsWrite: Boolean,
        ) : MergeOutcome

        data class ProfileConflict(
            val localProfile: SyncInfantRecord,
            val remoteProfile: SyncInfantRecord,
        ) : MergeOutcome
    }

    /**
     * Selects the winning metadata between [local] and [remote]: higher `revision` wins, with
     * lexicographical `deviceId` as deterministic tie-breaker.
     *
     * @return `true` when [remote] wins over [local], `false` when [local] wins (or is identical).
     */
    fun remoteWins(local: SyncRecordMeta, remote: SyncRecordMeta): Boolean = when {
        remote.revision != local.revision -> remote.revision > local.revision
        remote.deviceId != local.deviceId -> remote.deviceId > local.deviceId
        else -> false
    }

    /**
     * Merges [local] and [remote] snapshots deterministically.
     *
     * Returns [MergeOutcome.ProfileConflict] when both sides contain distinct active infant
     * profile UUIDs and [profileResolution] is `null`.
     */
    fun merge(
        local: SyncSnapshot,
        remote: SyncSnapshot,
        localDeviceId: String,
        nowEpochMs: Long,
        profileResolution: ProfileConflictResolution? = null,
    ): MergeOutcome {
        val tombstoneCutoffEpochMs = nowEpochMs - TOMBSTONE_RETENTION_MS

        val mergedInfant = when (
            val infantResult = mergeInfant(
                local = local.infant,
                remote = remote.infant,
                localDeviceId = localDeviceId,
                tombstoneCutoffEpochMs = tombstoneCutoffEpochMs,
                profileResolution = profileResolution,
            )
        ) {
            is InfantMergeResult.Conflict -> {
                return MergeOutcome.ProfileConflict(
                    localProfile = infantResult.local,
                    remoteProfile = infantResult.remote,
                )
            }
            is InfantMergeResult.Resolved -> infantResult.record
        }

        val normalizedLocalFeedings = canonicalizeFeedings(local.feedings)
        val normalizedRemoteFeedings = canonicalizeFeedings(remote.feedings)
        val mergedFeedings = canonicalizeFeedings(
            mergeCollection(
                local = normalizedLocalFeedings,
                remote = normalizedRemoteFeedings,
                metaOf = { it.meta },
                tombstoneCutoffEpochMs = tombstoneCutoffEpochMs,
            ),
        )

        val normalizedLocalDiapers = canonicalizeDiapers(local.diapers)
        val normalizedRemoteDiapers = canonicalizeDiapers(remote.diapers)
        val mergedDiapers = canonicalizeDiapers(
            mergeCollection(
                local = normalizedLocalDiapers,
                remote = normalizedRemoteDiapers,
                metaOf = { it.meta },
                tombstoneCutoffEpochMs = tombstoneCutoffEpochMs,
            ),
        )

        val normalizedLocalWeights = canonicalizeWeights(local.weights)
        val normalizedRemoteWeights = canonicalizeWeights(remote.weights)
        val mergedWeights = canonicalizeWeights(
            mergeCollection(
                local = normalizedLocalWeights,
                remote = normalizedRemoteWeights,
                metaOf = { it.meta },
                tombstoneCutoffEpochMs = tombstoneCutoffEpochMs,
            ),
        )

        val normalizedLocalHeights = canonicalizeHeights(local.heights)
        val normalizedRemoteHeights = canonicalizeHeights(remote.heights)
        val mergedHeights = canonicalizeHeights(
            mergeCollection(
                local = normalizedLocalHeights,
                remote = normalizedRemoteHeights,
                metaOf = { it.meta },
                tombstoneCutoffEpochMs = tombstoneCutoffEpochMs,
            ),
        )

        val mergedSnapshot = SyncSnapshot(
            schemaVersion = SYNC_SCHEMA_VERSION,
            updatedAtEpochMs = nowEpochMs,
            lastWriterDeviceId = localDeviceId,
            infant = mergedInfant,
            feedings = mergedFeedings,
            diapers = mergedDiapers,
            weights = mergedWeights,
            heights = mergedHeights,
        )

        val canonicalLocal = SyncSnapshot(
            schemaVersion = SYNC_SCHEMA_VERSION,
            infant = local.infant?.takeUnless { it.meta.isExpiredTombstone(tombstoneCutoffEpochMs) },
            feedings = normalizedLocalFeedings,
            diapers = normalizedLocalDiapers,
            weights = normalizedLocalWeights,
            heights = normalizedLocalHeights,
        )
        val canonicalRemote = SyncSnapshot(
            schemaVersion = SYNC_SCHEMA_VERSION,
            infant = remote.infant?.takeUnless { it.meta.isExpiredTombstone(tombstoneCutoffEpochMs) },
            feedings = normalizedRemoteFeedings,
            diapers = normalizedRemoteDiapers,
            weights = normalizedRemoteWeights,
            heights = normalizedRemoteHeights,
        )

        val localChanged = !mergedSnapshot.hasSameContentAs(canonicalLocal)
        val remoteNeedsWrite = !mergedSnapshot.hasSameContentAs(canonicalRemote)

        return MergeOutcome.Merged(
            snapshot = mergedSnapshot,
            localChanged = localChanged,
            remoteNeedsWrite = remoteNeedsWrite,
        )
    }

    private sealed interface InfantMergeResult {
        data class Resolved(val record: SyncInfantRecord?) : InfantMergeResult
        data class Conflict(val local: SyncInfantRecord, val remote: SyncInfantRecord) : InfantMergeResult
    }

    private fun mergeInfant(
        local: SyncInfantRecord?,
        remote: SyncInfantRecord?,
        localDeviceId: String,
        tombstoneCutoffEpochMs: Long,
        profileResolution: ProfileConflictResolution?,
    ): InfantMergeResult {
        val activeLocal = local?.takeUnless { it.meta.isExpiredTombstone(tombstoneCutoffEpochMs) }
        val activeRemote = remote?.takeUnless { it.meta.isExpiredTombstone(tombstoneCutoffEpochMs) }

        if (activeLocal == null && activeRemote == null) return InfantMergeResult.Resolved(null)
        if (activeLocal == null) return InfantMergeResult.Resolved(activeRemote)
        if (activeRemote == null) return InfantMergeResult.Resolved(activeLocal)

        if (activeLocal.meta.uuid == activeRemote.meta.uuid) {
            val winner = if (remoteWins(activeLocal.meta, activeRemote.meta)) activeRemote else activeLocal
            return InfantMergeResult.Resolved(winner.takeUnless { it.meta.isExpiredTombstone(tombstoneCutoffEpochMs) })
        }

        // Distinct UUIDs: if both are active (non-deleted), require explicit user resolution.
        if (!activeLocal.meta.isDeleted && !activeRemote.meta.isDeleted) {
            return when (profileResolution) {
                null -> InfantMergeResult.Conflict(local = activeLocal, remote = activeRemote)
                ProfileConflictResolution.KEEP_LOCAL -> {
                    val bumpedRevision = maxOf(activeLocal.meta.revision, activeRemote.meta.revision) + 1L
                    InfantMergeResult.Resolved(
                        activeLocal.copy(
                            meta = activeLocal.meta.copy(
                                revision = bumpedRevision,
                                deviceId = localDeviceId,
                                deletedAtEpochMs = null,
                            ),
                        ),
                    )
                }
                ProfileConflictResolution.KEEP_REMOTE -> InfantMergeResult.Resolved(activeRemote)
            }
        }

        // At least one side is deleted: fall back to deterministic winner selection.
        val winner = if (remoteWins(activeLocal.meta, activeRemote.meta)) activeRemote else activeLocal
        return InfantMergeResult.Resolved(winner.takeUnless { it.meta.isExpiredTombstone(tombstoneCutoffEpochMs) })
    }

    private fun <T> mergeCollection(
        local: List<T>,
        remote: List<T>,
        metaOf: (T) -> SyncRecordMeta,
        tombstoneCutoffEpochMs: Long,
    ): List<T> {
        val localByUuid = local.associateBy { metaOf(it).uuid }
        val remoteByUuid = remote.associateBy { metaOf(it).uuid }
        val allUuids = (localByUuid.keys + remoteByUuid.keys)
        val merged = ArrayList<T>(allUuids.size)
        for (uuid in allUuids) {
            val l = localByUuid[uuid]
            val r = remoteByUuid[uuid]
            val winner = when {
                l == null -> r!!
                r == null -> l
                remoteWins(metaOf(l), metaOf(r)) -> r
                else -> l
            }
            // Invariant: retain active tombstones for 90 days so deletions cannot resurrect;
            // prune only after deletedAtEpochMs <= tombstoneCutoffEpochMs.
            if (!metaOf(winner).isExpiredTombstone(tombstoneCutoffEpochMs)) {
                merged.add(winner)
            }
        }
        return merged
    }

    private fun SyncRecordMeta.isExpiredTombstone(cutoffEpochMs: Long): Boolean {
        val deletedAt = deletedAtEpochMs ?: return false
        return deletedAt <= cutoffEpochMs
    }

    private fun canonicalizeFeedings(items: List<SyncFeedingRecord>): List<SyncFeedingRecord> =
        items
            .map { slot ->
                // Invariant: exclusive breastfeeding (BREAST) must never persist positive supplement ml.
                slot.copy(
                    amountMl = if (slot.feedingType.allowsSupplementMl) slot.amountMl else null,
                    note = slot.note.trim(),
                )
            }
            .sortedWith(
                compareBy<SyncFeedingRecord>(
                    { it.dayDate },
                    { it.timeMinutesOfDay },
                    { it.orderIndex },
                    { it.meta.uuid },
                ),
            )

    private fun canonicalizeDiapers(items: List<SyncDiaperRecord>): List<SyncDiaperRecord> =
        items.sortedWith(compareBy<SyncDiaperRecord>({ it.date }, { it.meta.uuid }))

    private fun canonicalizeWeights(items: List<SyncWeightRecord>): List<SyncWeightRecord> =
        items.sortedWith(compareBy<SyncWeightRecord>({ it.date }, { it.meta.uuid }))

    private fun canonicalizeHeights(items: List<SyncHeightRecord>): List<SyncHeightRecord> =
        items.sortedWith(compareBy<SyncHeightRecord>({ it.date }, { it.meta.uuid }))
}
