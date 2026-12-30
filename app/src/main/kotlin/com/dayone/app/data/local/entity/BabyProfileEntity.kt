package com.dayone.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room entity storing the singleton baby profile row (`id = 1`).
 */
@Entity(tableName = "baby_profile")
data class BabyProfileEntity(
    @PrimaryKey
    val id: Int = SINGLETON_ID,
    val name: String = "",
    val gender: String? = null,
    val birthDate: String? = null,
    val isOnboardingCompleted: Boolean = false,
    val photoPath: String? = null,
    val recordAlertsEnabled: Boolean = true,
    val syncUuid: String = "",
    val syncRevision: Long = 0L,
    val syncDeviceId: String = "",
    val deletedAtEpochMs: Long? = null,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}
