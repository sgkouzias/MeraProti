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

/**
 * Room database storing [DayRecordEntity], [FeedingSlotEntity], and singleton [BabyProfileEntity]
 * rows with schema migrations from v1 through v6.
 */
@Database(
    entities = [
        DayRecordEntity::class,
        FeedingSlotEntity::class,
        BabyProfileEntity::class,
    ],
    version = 6,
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

        fun getInstance(context: Context): DayOneDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    DayOneDatabase::class.java,
                    "dayone.db",
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
