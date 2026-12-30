package com.dayone.app

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dayone.app.data.local.DayOneDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies Room schema migrations from version 1 through version 7 using exported JSON schemas
 * and [MigrationTestHelper].
 */
@RunWith(AndroidJUnit4::class)
class DayOneMigrationTest {

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        DayOneDatabase::class.java,
    )

    @Test
    fun migrate1To2_createsBabyProfileTableAndPreservesRecords() {
        helper.createDatabase(TEST_DB_NAME, 1).apply {
            execSQL(
                """
                INSERT INTO `day_records`
                (`date`, `hasBreastMilk`, `supplementMl`, `urineCount`, `stoolCount`, `weightGrams`, `isActualWeightMeasurement`)
                VALUES ('2026-12-10', 1, 60, 5, 2, 3300.0, 1)
                """.trimIndent(),
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB_NAME, 2, true, DayOneDatabase.MIGRATION_1_2)
        db.query("SELECT date, supplementMl, urineCount, stoolCount, weightGrams FROM day_records").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("2026-12-10", cursor.getString(0))
            assertEquals(60, cursor.getInt(1))
            assertEquals(5, cursor.getInt(2))
            assertEquals(2, cursor.getInt(3))
            assertEquals(3300f, cursor.getFloat(4), 0.01f)
        }
        db.query("SELECT COUNT(*) FROM baby_profile").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
        db.close()
    }

    @Test
    fun migrate2To3_addsNullablePhotoPathColumn() {
        helper.createDatabase(TEST_DB_NAME, 2).apply {
            execSQL(
                """
                INSERT INTO `baby_profile`
                (`id`, `name`, `gender`, `birthDate`, `isOnboardingCompleted`)
                VALUES (1, 'Μαρία', 'GIRL', '2026-12-01', 1)
                """.trimIndent(),
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB_NAME, 3, true, DayOneDatabase.MIGRATION_2_3)
        db.query("SELECT name, photoPath FROM baby_profile WHERE id = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Μαρία", cursor.getString(0))
            assertTrue(cursor.isNull(1))
        }
        db.close()
    }

    @Test
    fun migrate3To4_addsRecordAlertsEnabledDefaultingToTrue() {
        helper.createDatabase(TEST_DB_NAME, 3).apply {
            execSQL(
                """
                INSERT INTO `baby_profile`
                (`id`, `name`, `gender`, `birthDate`, `isOnboardingCompleted`, `photoPath`)
                VALUES (1, 'Νίκος', 'BOY', '2026-12-02', 1, '/tmp/photo.jpg')
                """.trimIndent(),
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB_NAME, 4, true, DayOneDatabase.MIGRATION_3_4)
        db.query("SELECT name, photoPath, recordAlertsEnabled FROM baby_profile WHERE id = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Νίκος", cursor.getString(0))
            assertEquals("/tmp/photo.jpg", cursor.getString(1))
            assertEquals(1, cursor.getInt(2))
        }
        db.close()
    }

    @Test
    fun migrate4To5_backfillsSupplementPerFeedingKpi() {
        helper.createDatabase(TEST_DB_NAME, 4).apply {
            execSQL(
                """
                INSERT INTO `day_records`
                (`date`, `hasBreastMilk`, `supplementMl`, `urineCount`, `stoolCount`, `weightGrams`, `isActualWeightMeasurement`)
                VALUES ('2026-12-10', 1, 90, 5, 2, 3400.0, 1)
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO `day_records`
                (`date`, `hasBreastMilk`, `supplementMl`, `urineCount`, `stoolCount`, `weightGrams`, `isActualWeightMeasurement`)
                VALUES ('2026-12-11', 1, 0, 4, 1, NULL, 0)
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO `feeding_slots`
                (`dayDate`, `timeMinutesOfDay`, `feedingType`, `amountMl`, `note`, `orderIndex`)
                VALUES
                    ('2026-12-10', 480, 'BREAST', NULL, '', 0),
                    ('2026-12-10', 600, 'SUPPLEMENT', 90, '', 1),
                    ('2026-12-11', 480, 'BREAST', NULL, '', 0)
                """.trimIndent(),
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB_NAME, 5, true, DayOneDatabase.MIGRATION_4_5)
        db.query("SELECT date, supplementPerFeedingMl FROM day_records ORDER BY date ASC").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("2026-12-10", cursor.getString(0))
            assertEquals(45.0, cursor.getDouble(1), 0.01)

            assertTrue(cursor.moveToNext())
            assertEquals("2026-12-11", cursor.getString(0))
            assertTrue(cursor.isNull(1))
        }
        db.close()
    }

    @Test
    fun migrate5To6_addsHeightColumnsAndPreservesExistingData() {
        helper.createDatabase(TEST_DB_NAME, 5).apply {
            execSQL(
                """
                INSERT INTO `day_records`
                (`date`, `hasBreastMilk`, `supplementMl`, `supplementPerFeedingMl`, `urineCount`, `stoolCount`, `weightGrams`, `isActualWeightMeasurement`)
                VALUES ('2026-12-15', 1, 90, 45.0, 5, 2, 3450.0, 1)
                """.trimIndent(),
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB_NAME, 6, true, DayOneDatabase.MIGRATION_5_6)
        db.query(
            "SELECT date, weightGrams, isActualWeightMeasurement, heightMm, isActualHeightMeasurement FROM day_records WHERE date = '2026-12-15'",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("2026-12-15", cursor.getString(0))
            assertEquals(3450f, cursor.getFloat(1), 0.01f)
            assertEquals(1, cursor.getInt(2))
            assertTrue(cursor.isNull(3))
            assertEquals(0, cursor.getInt(4))
        }
        db.close()
    }

    @Test
    fun migrate6To7_backfillsSyncMetadataAndPreservesData() {
        helper.createDatabase(TEST_DB_NAME, 6).apply {
            execSQL(
                """
                INSERT INTO `baby_profile`
                (`id`, `name`, `gender`, `birthDate`, `isOnboardingCompleted`, `photoPath`, `recordAlertsEnabled`)
                VALUES (1, 'Ελένη', 'GIRL', '2026-12-01', 1, '/local/photo.jpg', 1)
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO `day_records`
                (`date`, `hasBreastMilk`, `supplementMl`, `supplementPerFeedingMl`, `urineCount`, `stoolCount`, `weightGrams`, `isActualWeightMeasurement`, `heightMm`, `isActualHeightMeasurement`)
                VALUES ('2026-12-16', 1, 90, 45.0, 4, 2, 3500.0, 1, 520, 1)
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO `feeding_slots`
                (`dayDate`, `timeMinutesOfDay`, `feedingType`, `amountMl`, `note`, `orderIndex`)
                VALUES
                    ('2026-12-16', 480, 'BREAST', NULL, 'πρωί', 0),
                    ('2026-12-16', 600, 'SUPPLEMENT', 90, 'δεύτερο', 1)
                """.trimIndent(),
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB_NAME, 7, true, DayOneDatabase.MIGRATION_6_7)
        db.query("SELECT name, photoPath, syncUuid, syncRevision FROM baby_profile WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Ελένη", c.getString(0))
            assertEquals("/local/photo.jpg", c.getString(1))
            assertTrue(c.getString(2).length == 36)
            assertEquals(1L, c.getLong(3))
        }
        db.query("SELECT syncUuid, syncRevision, weightSyncUuid, weightSyncRevision, heightSyncUuid, heightSyncRevision FROM day_records WHERE date = '2026-12-16'").use { c ->
            assertTrue(c.moveToFirst())
            assertTrue(c.getString(0).length == 36)
            assertEquals(1L, c.getLong(1))
            assertTrue(c.getString(2).length == 36)
            assertEquals(1L, c.getLong(3))
            assertTrue(c.getString(4).length == 36)
            assertEquals(1L, c.getLong(5))
        }
        val uuids = mutableSetOf<String>()
        db.query("SELECT syncUuid, syncRevision, deletedAtEpochMs FROM feeding_slots ORDER BY id ASC").use { c ->
            while (c.moveToNext()) {
                uuids.add(c.getString(0))
                assertEquals(1L, c.getLong(1))
                assertTrue(c.isNull(2))
            }
        }
        assertEquals(2, uuids.size)
        db.close()
    }

    @Test
    fun migrateAll_1To7_preservesDataAndOpensWithRoom() {
        helper.createDatabase(TEST_DB_NAME_ALL, 1).apply {
            execSQL(
                """
                INSERT INTO `day_records`
                (`date`, `hasBreastMilk`, `supplementMl`, `urineCount`, `stoolCount`, `weightGrams`, `isActualWeightMeasurement`)
                VALUES ('2026-12-12', 1, 120, 6, 3, 3500.0, 1)
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO `feeding_slots`
                (`dayDate`, `timeMinutesOfDay`, `feedingType`, `amountMl`, `note`, `orderIndex`)
                VALUES
                    ('2026-12-12', 360, 'MIXED', 60, 'πρωί', 0),
                    ('2026-12-12', 540, 'SUPPLEMENT', 60, 'μεσημέρι', 1)
                """.trimIndent(),
            )
            close()
        }

        Room.databaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            DayOneDatabase::class.java,
            TEST_DB_NAME_ALL,
        )
            .addMigrations(
                DayOneDatabase.MIGRATION_1_2,
                DayOneDatabase.MIGRATION_2_3,
                DayOneDatabase.MIGRATION_3_4,
                DayOneDatabase.MIGRATION_4_5,
                DayOneDatabase.MIGRATION_5_6,
                DayOneDatabase.MIGRATION_6_7,
            )
            .build()
            .apply {
                openHelper.writableDatabase.query(
                    "SELECT date, supplementMl, supplementPerFeedingMl, heightMm, isActualHeightMeasurement, syncUuid, weightSyncRevision FROM day_records WHERE date = '2026-12-12'",
                ).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("2026-12-12", cursor.getString(0))
                    assertEquals(120, cursor.getInt(1))
                    assertEquals(60.0, cursor.getDouble(2), 0.01)
                    assertTrue(cursor.isNull(3))
                    assertEquals(0, cursor.getInt(4))
                    assertTrue(cursor.getString(5).length == 36)
                    assertEquals(1L, cursor.getLong(6))
                }
                close()
            }
    }

    private companion object {
        const val TEST_DB_NAME = "meraproti-migration-test"
        const val TEST_DB_NAME_ALL = "meraproti-migration-all-test"
    }
}
