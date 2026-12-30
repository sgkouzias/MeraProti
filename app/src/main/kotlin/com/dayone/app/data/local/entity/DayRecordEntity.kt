package com.dayone.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room entity storing daily diaper counts, weight and height measurements, and derived feeding totals keyed
 * by ISO-8601 [date].
 */
@Entity(tableName = "day_records")
data class DayRecordEntity(
    @PrimaryKey
    val date: String,
    val hasBreastMilk: Boolean = false,
    val supplementMl: Int = 0,
    val supplementPerFeedingMl: Float? = null,
    val urineCount: Int = 0,
    val stoolCount: Int = 0,
    val weightGrams: Float? = null,
    val isActualWeightMeasurement: Boolean = false,
    val heightMm: Int? = null,
    val isActualHeightMeasurement: Boolean = false,
    val syncUuid: String = "",
    val syncRevision: Long = 0L,
    val syncDeviceId: String = "",
    val deletedAtEpochMs: Long? = null,
    val weightSyncUuid: String = "",
    val weightSyncRevision: Long = 0L,
    val weightSyncDeviceId: String = "",
    val weightDeletedAtEpochMs: Long? = null,
    val heightSyncUuid: String = "",
    val heightSyncRevision: Long = 0L,
    val heightSyncDeviceId: String = "",
    val heightDeletedAtEpochMs: Long? = null,
)
