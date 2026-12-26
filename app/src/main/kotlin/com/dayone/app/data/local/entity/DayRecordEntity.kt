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
)
