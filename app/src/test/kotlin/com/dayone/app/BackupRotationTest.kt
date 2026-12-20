package com.dayone.app

import com.dayone.app.domain.backup.BackupReminderPolicy
import com.dayone.app.domain.backup.BackupRotationEntry
import com.dayone.app.domain.backup.MAX_AUTO_BACKUP_FILES
import com.dayone.app.domain.backup.formatAutoBackupZipFileName
import com.dayone.app.domain.backup.formatBackupZipFileName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class BackupRotationTest {

    @Test
    fun `rotation keeps 5 most recent auto-backup zips and ignores manual and unrelated files`() {
        val files = listOf(
            BackupRotationEntry("1", "meraproti_autobackup_2026-12-01_090000_001.zip", 100L),
            BackupRotationEntry("2", "meraproti_autobackup_2026-12-02_090000_002.zip", 200L),
            BackupRotationEntry("3", "meraproti_autobackup_2026-12-03_090000_003.zip", 300L),
            BackupRotationEntry("4", "meraproti_autobackup_2026-12-04_090000_004.zip", 400L),
            BackupRotationEntry("5", "meraproti_autobackup_2026-12-05_090000_005.zip", 500L),
            BackupRotationEntry("6", "meraproti_autobackup_2026-12-06_090000_006.zip", 600L),
            BackupRotationEntry("7", "meraproti_autobackup_2026-12-07_090000_007.zip", 700L),
            BackupRotationEntry("m1", "meraproti_backup_2026-12-01_090000.zip", 10L),
            BackupRotationEntry("f1", "family_backup.zip", 5L),
            BackupRotationEntry("t1", "meraproti_autobackup_2026-12-01_090000_001.tmp", 1L),
            BackupRotationEntry("u1", "notes.txt", 10L),
            BackupRotationEntry("u2", "MeraProti_Export_2026-12-01.xlsx", 5L),
        )

        val toDelete = BackupReminderPolicy.selectBackupsToDelete(files, MAX_AUTO_BACKUP_FILES)
        assertEquals(
            listOf(
                "meraproti_autobackup_2026-12-02_090000_002.zip",
                "meraproti_autobackup_2026-12-01_090000_001.zip",
            ),
            toDelete.map { it.name },
        )
    }

    @Test
    fun `rotation uses filename descending order when timestamps tie`() {
        val files = (1..7).map { day ->
            val name = "meraproti_autobackup_2026-12-${day.toString().padStart(2, '0')}_120000_001.zip"
            BackupRotationEntry("id-$day", name, lastModifiedEpochMs = 500L)
        }

        val toDelete = BackupReminderPolicy.selectBackupsToDelete(files, maxKeep = 5)
        assertEquals(
            listOf(
                "meraproti_autobackup_2026-12-02_120000_001.zip",
                "meraproti_autobackup_2026-12-01_120000_001.zip",
            ),
            toDelete.map { it.name },
        )
    }

    @Test
    fun `rotation deletes nothing when 5 or fewer auto-backup zips exist`() {
        val files = (1..5).map { day ->
            BackupRotationEntry(
                id = "id-$day",
                name = "meraproti_autobackup_2026-12-0${day}_100000_001.zip",
                lastModifiedEpochMs = day * 1000L,
            )
        }
        assertTrue(BackupReminderPolicy.selectBackupsToDelete(files).isEmpty())
    }

    @Test
    fun `isAutoBackupZipFileName matches strictly auto-backup archives`() {
        assertTrue(BackupReminderPolicy.isAutoBackupZipFileName("meraproti_autobackup_2026-12-19_180542_123.zip"))
        assertTrue(BackupReminderPolicy.isAutoBackupZipFileName("meraproti_autobackup_2026-12-19_180542_123_2.zip"))
        assertTrue(BackupReminderPolicy.isAutoBackupZipFileName("meraproti_autobackup_2026-12-19_180542.zip"))
        assertFalse(BackupReminderPolicy.isAutoBackupZipFileName("meraproti_backup_2026-12-19_180542.zip"))
        assertFalse(BackupReminderPolicy.isAutoBackupZipFileName("meraproti_backup_2026-12-19_1805.zip"))
        assertFalse(BackupReminderPolicy.isAutoBackupZipFileName("meraproti_autobackup_2026-12-19_180542_123.tmp"))
        assertFalse(BackupReminderPolicy.isAutoBackupZipFileName("custom.zip"))
    }

    @Test
    fun `filename formatters include seconds and collision-resistant suffix`() {
        val epochMs = LocalDateTime.of(2026, 12, 19, 18, 5, 42)
            .toInstant(ZoneOffset.UTC)
            .toEpochMilli() + 739L
        assertEquals(
            "meraproti_backup_2026-12-19_180542.zip",
            formatBackupZipFileName(epochMs, ZoneOffset.UTC),
        )
        assertEquals(
            "meraproti_autobackup_2026-12-19_180542_739.zip",
            formatAutoBackupZipFileName(epochMs, ZoneOffset.UTC),
        )
        assertEquals(
            "meraproti_autobackup_2026-12-19_180542_ab2.zip",
            formatAutoBackupZipFileName(epochMs, ZoneOffset.UTC, uniqueSuffix = "A-B_2!"),
        )
    }
}
