package com.dayone.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entity representing an individual feeding interval cascading from its parent [DayRecordEntity].
 */
@Entity(
    tableName = "feeding_slots",
    foreignKeys = [
        ForeignKey(
            entity = DayRecordEntity::class,
            parentColumns = ["date"],
            childColumns = ["dayDate"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["dayDate"]), Index(value = ["syncUuid"])],
)
data class FeedingSlotEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val dayDate: String,
    val timeMinutesOfDay: Int,
    val feedingType: String,
    val amountMl: Int? = null,
    val note: String = "",
    val orderIndex: Int = 0,
    val syncUuid: String = "",
    val syncRevision: Long = 0L,
    val syncDeviceId: String = "",
    val deletedAtEpochMs: Long? = null,
)
