package com.dayone.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.dayone.app.data.local.dao.DayOneDao
import com.dayone.app.data.local.entity.BabyProfileEntity
import com.dayone.app.data.local.entity.DayRecordEntity
import com.dayone.app.data.local.entity.FeedingSlotEntity
import com.dayone.app.domain.sync.SyncUuidGenerator
import java.time.LocalDate

/**
 * Room database storing [DayRecordEntity], [FeedingSlotEntity], and singleton [BabyProfileEntity]
 * rows with schema migrations from v1 through v7.
 */
@Database(
    entities = [
        DayRecordEntity::class,
        FeedingSlotEntity::class,
        BabyProfileEntity::class,
    ],
    version = 7,
    exportSchema = true,
)
abstract class DayOneDatabase : RoomDatabase() {
    abstract fun dayOneDao(): DayOneDao

    companion object {
        @Volatile
        private var instance: DayOneDatabase? = null

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `baby_profile` (
                        `id` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `gender` TEXT,
                        `birthDate` TEXT,
                        `isOnboardingCompleted` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `baby_profile` ADD COLUMN `photoPath` TEXT")
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `baby_profile` ADD COLUMN `recordAlertsEnabled` INTEGER NOT NULL DEFAULT 1")
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `day_records` ADD COLUMN `supplementPerFeedingMl` REAL")
                db.execSQL(
                    """
                    UPDATE `day_records`
                    SET `supplementPerFeedingMl` = (
                        SELECT CASE
                            WHEN COUNT(*) > 0
                             AND COALESCE(SUM(CASE WHEN amountMl > 0 THEN amountMl ELSE 0 END), 0) > 0
                            THEN CAST(COALESCE(SUM(CASE WHEN amountMl > 0 THEN amountMl ELSE 0 END), 0) AS REAL) / COUNT(*)
                            ELSE NULL
                        END
                        FROM `feeding_slots`
                        WHERE `feeding_slots`.`dayDate` = `day_records`.`date`
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `day_records` ADD COLUMN `heightMm` INTEGER")
                db.execSQL("ALTER TABLE `day_records` ADD COLUMN `isActualHeightMeasurement` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // baby_profile sync metadata
                db.execSQL("ALTER TABLE `baby_profile` ADD COLUMN `syncUuid` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `baby_profile` ADD COLUMN `syncRevision` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `baby_profile` ADD COLUMN `syncDeviceId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `baby_profile` ADD COLUMN `deletedAtEpochMs` INTEGER")

                val profileIds = mutableListOf<Int>()
                db.query("SELECT `id` FROM `baby_profile`").use { cursor ->
                    while (cursor.moveToNext()) {
                        profileIds.add(cursor.getInt(0))
                    }
                }
                for (id in profileIds) {
                    db.execSQL(
                        "UPDATE `baby_profile` SET `syncUuid` = ?, `syncRevision` = 1 WHERE `id` = ?",
                        arrayOf<Any>(SyncUuidGenerator.randomUuid(), id),
                    )
                }

                // feeding_slots sync metadata + index
                db.execSQL("ALTER TABLE `feeding_slots` ADD COLUMN `syncUuid` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `feeding_slots` ADD COLUMN `syncRevision` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `feeding_slots` ADD COLUMN `syncDeviceId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `feeding_slots` ADD COLUMN `deletedAtEpochMs` INTEGER")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_feeding_slots_syncUuid` ON `feeding_slots` (`syncUuid`)")

                val slotIds = mutableListOf<Long>()
                db.query("SELECT `id` FROM `feeding_slots`").use { cursor ->
                    while (cursor.moveToNext()) {
                        slotIds.add(cursor.getLong(0))
                    }
                }
                for (id in slotIds) {
                    db.execSQL(
                        "UPDATE `feeding_slots` SET `syncUuid` = ?, `syncRevision` = 1 WHERE `id` = ?",
                        arrayOf<Any>(SyncUuidGenerator.randomUuid(), id),
                    )
                }

                // day_records sync metadata for diapers, weight, and height
                db.execSQL("ALTER TABLE `day_records` ADD COLUMN `syncUuid` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `day_records` ADD COLUMN `syncRevision` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `day_records` ADD COLUMN `syncDeviceId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `day_records` ADD COLUMN `deletedAtEpochMs` INTEGER")
                db.execSQL("ALTER TABLE `day_records` ADD COLUMN `weightSyncUuid` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `day_records` ADD COLUMN `weightSyncRevision` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `day_records` ADD COLUMN `weightSyncDeviceId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `day_records` ADD COLUMN `weightDeletedAtEpochMs` INTEGER")
                db.execSQL("ALTER TABLE `day_records` ADD COLUMN `heightSyncUuid` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `day_records` ADD COLUMN `heightSyncRevision` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `day_records` ADD COLUMN `heightSyncDeviceId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `day_records` ADD COLUMN `heightDeletedAtEpochMs` INTEGER")

                data class LegacyDayRow(
                    val date: String,
                    val hasDiapers: Boolean,
                    val hasWeight: Boolean,
                    val hasHeight: Boolean,
                )
                val dayRows = mutableListOf<LegacyDayRow>()
                db.query(
                    "SELECT `date`, `urineCount`, `stoolCount`, `isActualWeightMeasurement`, `weightGrams`, `isActualHeightMeasurement`, `heightMm` FROM `day_records`",
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        val date = cursor.getString(0)
                        val hasDiapers = cursor.getInt(1) > 0 || cursor.getInt(2) > 0
                        val hasWeight = cursor.getInt(3) != 0 && !cursor.isNull(4)
                        val hasHeight = cursor.getInt(5) != 0 && !cursor.isNull(6)
                        dayRows.add(LegacyDayRow(date, hasDiapers, hasWeight, hasHeight))
                    }
                }
                for (row in dayRows) {
                    val parsedDate = runCatching { LocalDate.parse(row.date) }.getOrNull()
                    val diapersUuid = parsedDate?.let(SyncUuidGenerator::forDiapers) ?: SyncUuidGenerator.randomUuid()
                    val weightUuid = parsedDate?.let(SyncUuidGenerator::forWeight) ?: SyncUuidGenerator.randomUuid()
                    val heightUuid = parsedDate?.let(SyncUuidGenerator::forHeight) ?: SyncUuidGenerator.randomUuid()
                    db.execSQL(
                        """
                        UPDATE `day_records`
                        SET `syncUuid` = ?, `syncRevision` = ?,
                            `weightSyncUuid` = ?, `weightSyncRevision` = ?,
                            `heightSyncUuid` = ?, `heightSyncRevision` = ?
                        WHERE `date` = ?
                        """.trimIndent(),
                        arrayOf<Any>(
                            diapersUuid,
                            if (row.hasDiapers) 1L else 0L,
                            weightUuid,
                            if (row.hasWeight) 1L else 0L,
                            heightUuid,
                            if (row.hasHeight) 1L else 0L,
                            row.date,
                        ),
                    )
                }
            }
        }

        fun getInstance(context: Context): DayOneDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    DayOneDatabase::class.java,
                    "dayone.db",
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                    )
                    .build()
                    .also { instance = it }
            }
        }
    }
}
