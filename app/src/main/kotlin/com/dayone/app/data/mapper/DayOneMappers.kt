package com.dayone.app.data.mapper

import com.dayone.app.data.local.entity.BabyProfileEntity
import com.dayone.app.data.local.entity.DayRecordEntity
import com.dayone.app.data.local.entity.DayRecordWithSlots
import com.dayone.app.data.local.entity.FeedingSlotEntity
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.HeightDisplay
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.domain.model.allowsSupplementMl
import java.time.LocalDate

/** Maps a joined [DayRecordWithSlots] database relation to a sorted domain [DayRecord]. */
fun DayRecordWithSlots.toDomain(): DayRecord {
    val sortedSlots = slots
        .map { it.toDomain() }
        .sortedWith(compareBy<FeedingSlot> { it.timeMinutesOfDay }.thenBy { it.orderIndex }.thenBy { it.id })

    return DayRecord(
        date = LocalDate.parse(dayRecord.date),
        urineCount = dayRecord.urineCount,
        stoolCount = dayRecord.stoolCount,
        weightGrams = dayRecord.weightGrams,
        isActualWeightMeasurement = dayRecord.isActualWeightMeasurement,
        feedingSlots = sortedSlots,
        heightMm = dayRecord.heightMm,
        isActualHeightMeasurement = dayRecord.isActualHeightMeasurement,
    )
}

/**
 * Maps a stored [FeedingSlotEntity] to a domain [FeedingSlot].
 *
 * Legacy rows stored with `feedingType = 'BREAST'` and a non-null `amountMl` are safely mapped
 * with `amountMl = null` so they display cleanly without crashing or blocking unrelated updates.
 */
fun FeedingSlotEntity.toDomain(): FeedingSlot {
    val resolvedType = runCatching { FeedingType.valueOf(feedingType) }.getOrDefault(FeedingType.BREAST)
    return FeedingSlot(
        id = id,
        dayDate = LocalDate.parse(dayDate),
        timeMinutesOfDay = timeMinutesOfDay,
        feedingType = resolvedType,
        amountMl = if (resolvedType.allowsSupplementMl) amountMl else null,
        note = note,
        orderIndex = orderIndex,
    )
}

fun DayRecord.toEntity(): DayRecordEntity = DayRecordEntity(
    date = date.toString(),
    hasBreastMilk = hasBreastMilk,
    supplementMl = supplementMl,
    supplementPerFeedingMl = supplementPerFeedingMl,
    urineCount = urineCount,
    stoolCount = stoolCount,
    weightGrams = weightGrams,
    isActualWeightMeasurement = isActualWeightMeasurement && weightGrams != null,
    heightMm = heightMm,
    isActualHeightMeasurement = isActualHeightMeasurement && heightMm != null,
)

fun FeedingSlot.toEntity(): FeedingSlotEntity = FeedingSlotEntity(
    id = id,
    dayDate = dayDate.toString(),
    timeMinutesOfDay = timeMinutesOfDay,
    feedingType = feedingType.name,
    amountMl = if (feedingType.allowsSupplementMl) amountMl else null,
    note = note,
    orderIndex = orderIndex,
)

fun DayRecordEntity.toActualWeightDisplay(): WeightDisplay? {
    val grams = weightGrams
    return if (isActualWeightMeasurement && grams != null) {
        WeightDisplay(
            grams = grams,
            isActual = true,
            measuredOnDate = LocalDate.parse(date),
        )
    } else {
        null
    }
}

fun DayRecordEntity.toActualHeightDisplay(): HeightDisplay? {
    val mm = heightMm
    return if (isActualHeightMeasurement && mm != null) {
        HeightDisplay(
            heightMm = mm,
            isActual = true,
            measuredOnDate = LocalDate.parse(date),
        )
    } else {
        null
    }
}

fun BabyProfileEntity.toDomain(): BabyProfile = BabyProfile(
    name = name,
    gender = gender?.let { raw -> runCatching { BabyGender.valueOf(raw) }.getOrNull() },
    birthDate = birthDate?.let { raw -> runCatching { LocalDate.parse(raw) }.getOrNull() },
    isOnboardingCompleted = isOnboardingCompleted,
    photoPath = photoPath?.takeIf { it.isNotBlank() },
    recordAlertsEnabled = recordAlertsEnabled,
)

fun BabyProfile.toEntity(): BabyProfileEntity = BabyProfileEntity(
    id = BabyProfileEntity.SINGLETON_ID,
    name = name,
    gender = gender?.name,
    birthDate = birthDate?.toString(),
    isOnboardingCompleted = isOnboardingCompleted,
    photoPath = photoPath?.takeIf { it.isNotBlank() },
    recordAlertsEnabled = recordAlertsEnabled,
)
