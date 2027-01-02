package com.dayone.app

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Process
import androidx.core.content.FileProvider
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dayone.app.data.backup.DataStoreBackupSettingsStore
import com.dayone.app.data.local.AndroidBabyPhotoStore
import com.dayone.app.data.local.DayOneDatabase
import com.dayone.app.data.local.ArchiveBackupManager
import com.dayone.app.data.repository.DayOneRepositoryImpl
import com.dayone.app.domain.backup.BackupAppSettingsSnapshot
import com.dayone.app.domain.backup.BackupMetadataPayload
import com.dayone.app.domain.backup.BackupProfileSnapshot
import com.dayone.app.domain.backup.BackupReminderPolicy
import com.dayone.app.domain.backup.BackupZipCodec
import com.dayone.app.domain.backup.BackupZipParseResult
import com.dayone.app.domain.backup.ParsedBackupZip
import com.dayone.app.domain.formatter.DayShareSummaryInput
import com.dayone.app.domain.formatter.PeriodShareSummaryInput
import com.dayone.app.domain.formatter.SelectedDatesShareSummaryInput
import com.dayone.app.domain.formatter.SummaryShareFormatter
import com.dayone.app.domain.formatter.SummarySharePrivacyOptions
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.SelectedDatesSummary
import com.dayone.app.domain.model.SummaryNoteEntry
import com.dayone.app.domain.model.TimeSeriesMetric
import com.dayone.app.domain.model.TimeSeriesPoint
import com.dayone.app.domain.model.TimeSeriesRange
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.domain.spreadsheet.SpreadsheetExportFormatter
import com.dayone.app.domain.spreadsheet.ImportStrategy
import com.dayone.app.domain.spreadsheet.SpreadsheetFileFormat
import com.dayone.app.domain.spreadsheet.SpreadsheetParseResult
import com.dayone.app.domain.usecase.BackupZipUseCase
import com.dayone.app.domain.usecase.ResetAllDataUseCase
import com.dayone.app.ui.share.ChartShareInput
import com.dayone.app.ui.share.DaySummaryShareManager
import com.dayone.app.ui.share.SummaryClipboardHelper
import com.dayone.app.ui.share.SummarySharePayload
import com.dayone.app.ui.timeseries.MetricSummaryStats
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

/**
 * Instrumented verification covering real Android Room + DataStore + `AndroidBabyPhotoStore`
 * full `.zip` backup/restore (including photo preservation and corrupt photo rejection), full
 * data reset, and offline PNG summary rendering + `FileProvider` share intents across Day, Month,
 * and Selected Dates.
 */
@RunWith(AndroidJUnit4::class)
class BackupResetAndShareInstrumentedTest {

    private lateinit var database: DayOneDatabase
    private lateinit var repository: DayOneRepositoryImpl
    private lateinit var photoStore: AndroidBabyPhotoStore
    private lateinit var fileManager: ArchiveBackupManager
    private lateinit var settingsStore: DataStoreBackupSettingsStore
    private lateinit var tempDataStoreDir: File
    private val sheetsCodec = SpreadsheetExportFormatter()
    private val zipCodec = BackupZipCodec()

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(context, DayOneDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = DayOneRepositoryImpl(database.dayOneDao())
        photoStore = AndroidBabyPhotoStore(context)
        fileManager = ArchiveBackupManager(context)
        tempDataStoreDir = File(context.cacheDir, "ds_test_${UUID.randomUUID()}").apply { mkdirs() }
        val dataStore = PreferenceDataStoreFactory.create(
            corruptionHandler = DataStoreBackupSettingsStore.createCorruptionHandler(),
            produceFile = { File(tempDataStoreDir, "backup_settings.preferences_pb") },
        )
        settingsStore = DataStoreBackupSettingsStore(dataStore)
    }

    @After
    fun tearDown() {
        database.close()
        tempDataStoreDir.deleteRecursively()
        val shareDir = File(context.cacheDir, DaySummaryShareManager.SHARE_CACHE_SUBDIR)
        DaySummaryShareManager.cleanAllSharePngs(shareDir)
    }

    private fun createValidJpegBytes(): ByteArray {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(246, 192, 77))
        return try {
            ByteArrayOutputStream().use { out ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out))
                out.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun sampleDay(date: LocalDate): DayRecord = DayRecord(
        date = date,
        urineCount = 5,
        stoolCount = 2,
        weightGrams = 3450f,
        isActualWeightMeasurement = true,
        feedingSlots = listOf(
            FeedingSlot(
                id = 0L,
                dayDate = date,
                timeMinutesOfDay = 9 * 60 + 15,
                feedingType = FeedingType.MIXED,
                amountMl = 45,
                note = "Πρωινό",
            ),
        ),
    )

    @Test
    fun fullZipBackupRestore_preservesPhotoWhenHasPhotoFalse_andRejectsCorruptPhoto() = runTest {
        val date = LocalDate.of(2026, 12, 16)
        val photoBytes = createValidJpegBytes()
        val savedPhotoPath = photoStore.importPhotoBytes(photoBytes).getOrThrow()

        repository.saveBabyProfile(
            BabyProfile(
                name = "Σοφία",
                gender = BabyGender.GIRL,
                birthDate = LocalDate.of(2026, 12, 1),
                isOnboardingCompleted = true,
                photoPath = savedPhotoPath,
            ),
        )
        repository.importDayRecords(listOf(sampleDay(date)), ImportStrategy.REPLACE_ALL)
        settingsStore.setReminderEnabled(true)
        settingsStore.setReminderIntervalDays(14)

        val useCase = BackupZipUseCase(repository, sheetsCodec, photoStore, settingsStore, zipCodec)
        val zipBytes = useCase.createBackupZip()
        val parsed = (useCase.parseBackupZip(zipBytes) as BackupZipParseResult.Success).data

        // Wipe and restore full backup including photo
        repository.clearAllData()
        photoStore.deleteAllPhotos()
        settingsStore.onAllDataReset()

        val photoChanged = useCase.restoreFromBackupZip(parsed, ImportStrategy.REPLACE_ALL, restoreProfileAndSettings = true)
        assertTrue(photoChanged)
        val restoredProfile = repository.getBabyProfile()
        assertNotNull(restoredProfile)
        assertEquals("Σοφία", restoredProfile?.name)
        val restoredPhotoPath = restoredProfile?.photoPath
        assertNotNull(restoredPhotoPath)
        assertTrue(File(restoredPhotoPath!!).exists())
        assertTrue(settingsStore.getSettings().reminderEnabled)
        assertEquals(14, settingsStore.getSettings().reminderIntervalDays)
        assertEquals(1, repository.getAllDayRecords().size)

        // Restore archive with hasPhoto=false -> existing local photo must stay intact
        val noPhotoZip = zipCodec.encode(
            historyXlsxBytes = sheetsCodec.exportToXlsx(listOf(sampleDay(date))),
            metadata = BackupMetadataPayload(
                exportedAtEpochMs = 1_000L,
                profile = BackupProfileSnapshot(name = "Σοφία 2", gender = BabyGender.GIRL, hasPhoto = false),
                settings = BackupAppSettingsSnapshot(reminderEnabled = true, reminderIntervalDays = 30),
            ),
            babyPhotoBytes = null,
        )
        val noPhotoParsed = (useCase.parseBackupZip(noPhotoZip) as BackupZipParseResult.Success).data
        assertFalse(useCase.restoreFromBackupZip(noPhotoParsed, ImportStrategy.REPLACE_ALL, restoreProfileAndSettings = true))
        assertEquals("Σοφία 2", repository.getBabyProfile()?.name)
        assertEquals(restoredPhotoPath, repository.getBabyProfile()?.photoPath)
        assertTrue(File(restoredPhotoPath).exists())

        // Attempt restore with undecodable baby_photo.jpg -> must fail without losing existing data/photo
        val corruptParsed = ParsedBackupZip(
            sheetsImport = (sheetsCodec.parse(sheetsCodec.exportToXlsx(listOf(sampleDay(date.plusDays(1))))) as SpreadsheetParseResult.Success).data,
            metadata = BackupMetadataPayload(
                exportedAtEpochMs = 2_000L,
                profile = BackupProfileSnapshot(name = "Κατεστραμμένο", hasPhoto = true),
                settings = BackupAppSettingsSnapshot(reminderEnabled = false, reminderIntervalDays = 7),
            ),
            babyPhotoBytes = byteArrayOf(0x00, 0x01, 0x02, 0x03),
        )
        val failed = runCatching {
            useCase.restoreFromBackupZip(corruptParsed, ImportStrategy.REPLACE_ALL, restoreProfileAndSettings = true)
        }
        assertTrue(failed.isFailure)
        assertEquals("Σοφία 2", repository.getBabyProfile()?.name)
        assertEquals(restoredPhotoPath, repository.getBabyProfile()?.photoPath)
        assertTrue(File(restoredPhotoPath).exists())
        assertEquals(listOf(date), repository.getAllDayRecords().map { it.date })
        assertEquals(30, settingsStore.getSettings().reminderIntervalDays)
    }

    @Test
    fun resetAllData_clearsDatabasePhotosExportsSharePngsAndReminderState() = runTest {
        val date = LocalDate.of(2026, 12, 16)
        val savedPhotoPath = photoStore.importPhotoBytes(createValidJpegBytes()).getOrThrow()
        repository.saveBabyProfile(BabyProfile(name = "Μαρία", photoPath = savedPhotoPath, isOnboardingCompleted = true))
        repository.importDayRecords(listOf(sampleDay(date)), ImportStrategy.REPLACE_ALL)
        settingsStore.setReminderEnabled(true)
        settingsStore.setAutoBackupFolder("content://tree/test", "Backups")

        val shareDir = File(context.cacheDir, DaySummaryShareManager.SHARE_CACHE_SUBDIR).apply { mkdirs() }
        val tempPng = File(shareDir, "summary_day_2026-12-16.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }

        ResetAllDataUseCase(repository, photoStore, fileManager)()
        settingsStore.onAllDataReset()

        assertTrue(repository.getAllDayRecords().isEmpty())
        assertNull(repository.getBabyProfile())
        assertFalse(File(savedPhotoPath).exists())
        assertFalse(tempPng.exists())
        val settingsAfterReset = settingsStore.getSettings()
        assertFalse(settingsAfterReset.reminderEnabled)
        assertFalse(settingsAfterReset.autoBackupEnabled)
        assertNull(settingsAfterReset.autoBackupTreeUri)
        assertFalse(BackupReminderPolicy.isReminderDue(settingsAfterReset, System.currentTimeMillis() + 100_000_000L))
    }

    @Test
    fun shareIntents_andOfflinePngCards_workForDayMonthAndSelectedWithFileProvider() = runTest {
        val d10 = LocalDate.of(2026, 12, 10)
        val d16 = LocalDate.of(2026, 12, 16)
        val dayInput = DayShareSummaryInput(
            babyName = "Μαρία",
            babyGender = BabyGender.GIRL,
            date = d16,
            feedingCount = 7,
            hasBreastMilk = true,
            totalSupplementMl = 210,
            urineCount = 5,
            stoolCount = 2,
            weightDisplay = WeightDisplay(3450f, isActual = true, measuredOnDate = d16),
            weightDelta = null,
            notes = listOf(SummaryNoteEntry(d16, 9 * 60, "Ήρεμο πρωί")),
        )

        val compactText = SummaryShareFormatter.formatDaySummaryCompactChat(dayInput)
        val textChooser = DaySummaryShareManager.buildCompactTextShareIntent(compactText)
        assertEquals(Intent.ACTION_CHOOSER, textChooser.action)
        @Suppress("DEPRECATION")
        val innerText = textChooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertNotNull(innerText)
        assertEquals(Intent.ACTION_SEND, innerText!!.action)
        assertEquals("text/plain", innerText.type)
        assertFalse(innerText.hasExtra(Intent.EXTRA_SUBJECT))
        assertEquals(compactText, innerText.getStringExtra(Intent.EXTRA_TEXT))
        assertFalse(compactText.contains("────"))

        val payloads = listOf(
            "summary_day_2026-12-16_" to SummarySharePayload.Day(dayInput),
            "summary_month_2026-12_" to SummarySharePayload.Month(
                input = PeriodShareSummaryInput(
                    babyName = "Μαρία",
                    babyGender = BabyGender.GIRL,
                    periodLabel = "Δεκέμβριος 2026",
                    loggedDaysCount = 6,
                    totalFeedings = 40,
                    totalSupplementMl = 800,
                    totalUrineCount = 30,
                    totalStoolCount = 12,
                    latestWeight = WeightDisplay(3450f, isActual = true, measuredOnDate = d16),
                    latestWeightDelta = null,
                ),
                yearMonth = YearMonth.of(2026, 12),
            ),
            "summary_selected_2026-12-10_to_2026-12-16_" to SummarySharePayload.SelectedDates(
                SelectedDatesShareSummaryInput(
                    babyName = "Μαρία",
                    babyGender = BabyGender.GIRL,
                    summary = SelectedDatesSummary(
                        selectedDates = listOf(d10, d16),
                        loggedDaysCount = 2,
                        totalFeedings = 14,
                        totalSupplementMl = 300,
                        totalUrineCount = 10,
                        totalStoolCount = 4,
                        latestWeight = WeightDisplay(3450f, isActual = true, measuredOnDate = d16),
                        latestWeightDelta = null,
                    ),
                ),
            ),
        )

        val generatedNames = mutableListOf<String>()
        payloads.forEach { (expectedPrefix, payload) ->
            val outFile = DaySummaryShareManager.renderAndWriteSummaryPng(
                context = context,
                payload = payload,
                privacyOptions = SummarySharePrivacyOptions(includeBabyName = false, includeNotes = false),
            ).getOrThrow()
            assertTrue("Expected prefix $expectedPrefix for ${outFile.name}", outFile.name.startsWith(expectedPrefix))
            assertTrue(outFile.name.endsWith(".png"))
            assertTrue(outFile.exists() && outFile.length() > 0L)
            generatedNames += outFile.name

            val decoded = BitmapFactory.decodeFile(outFile.absolutePath)
            assertNotNull("Expected valid PNG for ${outFile.name}", decoded)
            assertEquals(1080, decoded!!.width)
            assertTrue(decoded.height >= 640)
            decoded.recycle()

            val imgChooser = DaySummaryShareManager.buildImageShareIntent(context, outFile)
            @Suppress("DEPRECATION")
            val innerImg = imgChooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            assertNotNull(innerImg)
            assertEquals(Intent.ACTION_SEND, innerImg!!.action)
            assertEquals("image/png", innerImg.type)
            assertTrue((innerImg.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
            @Suppress("DEPRECATION")
            val streamUri = innerImg.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            assertNotNull(streamUri)
            val expectedUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            assertEquals(expectedUri, streamUri)
            assertEquals(DaySummaryShareManager.SHARE_CLIP_LABEL, innerImg.clipData?.description?.label)
        }

        // Rapid consecutive shares must produce unique files and keep all unread PNGs intact.
        assertEquals(3, generatedNames.distinct().size)
        val shareDir = File(context.cacheDir, DaySummaryShareManager.SHARE_CACHE_SUBDIR)
        generatedNames.forEach { name ->
            assertTrue("Expected rapid share file $name to remain readable", File(shareDir, name).exists())
        }
    }

    @Test
    fun fileProviderShareIntent_grantsReadableUriForChartPreviewSummaryAndSpreadsheet() = runTest {
        val d10 = LocalDate.of(2026, 12, 10)
        val d16 = LocalDate.of(2026, 12, 16)
        val pngMagic = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

        // 1. Summary PNG (rapid consecutive writes remain readable independently)
        val dayInput = DayShareSummaryInput(
            babyName = "Μαρία",
            babyGender = BabyGender.GIRL,
            date = d16,
            feedingCount = 5,
            hasBreastMilk = true,
            totalSupplementMl = 100,
            urineCount = 4,
            stoolCount = 2,
            weightDisplay = WeightDisplay(3450f, isActual = true, measuredOnDate = d16),
            weightDelta = null,
            notes = listOf(SummaryNoteEntry(d16, 10 * 60, "Ιδιωτική σημείωση")),
        )
        val summaryFile1 = DaySummaryShareManager.renderAndWriteSummaryPng(context, dayInput).getOrThrow()
        val summaryFile2 = DaySummaryShareManager.renderAndWriteSummaryPng(
            context = context,
            input = dayInput,
            privacyOptions = SummarySharePrivacyOptions(includeBabyName = false, includeNotes = false),
        ).getOrThrow()
        assertTrue(summaryFile1.name != summaryFile2.name)
        assertTrue(summaryFile1.exists() && summaryFile2.exists())
        val summaryChooser = DaySummaryShareManager.buildImageShareIntent(context, summaryFile2)
        assertFileProviderShareIntentGrantAndReadBack(
            chooserIntent = summaryChooser,
            expectedMimeType = "image/png",
            expectedBytes = summaryFile2.readBytes(),
            expectedHeaderPrefix = pngMagic,
            verifyMimeType = { resolved -> assertEquals("image/png", resolved) },
        )

        // 2. Chart preview -> exact written bytes (and does not delete summary PNGs)
        val chartInput = ChartShareInput(
            metric = TimeSeriesMetric.WEIGHT,
            range = TimeSeriesRange.DAYS_14,
            referenceMonth = YearMonth.of(2026, 12),
            startDate = d10,
            endDate = d16,
            points = listOf(
                TimeSeriesPoint(date = d10, value = 3200f, hasRecord = true),
                TimeSeriesPoint(date = d16, value = 25000f, hasRecord = true),
            ),
            summaryStats = MetricSummaryStats(
                minValue = 3200f,
                maxValue = 25000f,
                averageValue = 14100f,
                actualMeasurementsCount = 2,
            ),
        )
        val preview = DaySummaryShareManager.renderChartSharePreview(context, chartInput).getOrThrow()
        val chartFile = try {
            DaySummaryShareManager.writeChartPngBytes(
                context = context,
                pngBytes = preview.pngBytes,
                metric = chartInput.metric,
                date = chartInput.endDate,
            ).getOrThrow()
        } finally {
            if (!preview.bitmap.isRecycled) {
                preview.bitmap.recycle()
            }
        }
        assertTrue(summaryFile1.exists() && summaryFile2.exists())
        assertTrue(chartFile.readBytes().contentEquals(preview.pngBytes))

        val chartChooser = DaySummaryShareManager.buildImageShareIntent(context, chartFile, "Κοινοποίηση γραφήματος")
        assertFileProviderShareIntentGrantAndReadBack(
            chooserIntent = chartChooser,
            expectedMimeType = "image/png",
            expectedBytes = preview.pngBytes,
            expectedHeaderPrefix = pngMagic,
            verifyMimeType = { resolved -> assertEquals("image/png", resolved) },
        )

        // 3. Spreadsheet export share intent via FileProvider
        val csvBytes = sheetsCodec.exportToCsv(listOf(sampleDay(d16)))
        val exported = fileManager.writeExportFile(csvBytes, SpreadsheetFileFormat.CSV, d16).getOrThrow()
        val sheetChooser = fileManager.buildShareIntent(exported)
        assertFileProviderShareIntentGrantAndReadBack(
            chooserIntent = sheetChooser,
            expectedMimeType = "text/csv",
            expectedBytes = csvBytes,
            verifyMimeType = { resolved ->
                assertNotNull(resolved)
                assertTrue("Expected text/* MIME type for CSV, got $resolved", resolved!!.startsWith("text/"))
            },
        )
    }

    private fun resolveExternalGrantTarget(innerSendIntent: Intent): Pair<String, Int> {
        val myUid = Process.myUid()
        val pm = context.packageManager

        fun isDistinctNonSystemUid(uid: Int): Boolean =
            uid > 0 && uid != myUid && uid != Process.SYSTEM_UID

        // 1. Prefer the instrumentation test APK package (distinct UID from app under test).
        val testContext = InstrumentationRegistry.getInstrumentation().context
        val testPackage = testContext.packageName
        if (testPackage != context.packageName) {
            val testUid = runCatching {
                testContext.applicationInfo.uid
            }.getOrElse { -1 }
            if (isDistinctNonSystemUid(testUid)) {
                return testPackage to testUid
            }
        }

        // 2. Fallback to com.android.shell (always installed on AOSP emulators).
        val shellInfo = runCatching { pm.getApplicationInfo("com.android.shell", 0) }.getOrNull()
        if (shellInfo != null && isDistinctNonSystemUid(shellInfo.uid)) {
            return shellInfo.packageName to shellInfo.uid
        }

        // 3. Fallback to first resolved ACTION_SEND target with a distinct non-system UID.
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(innerSendIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(innerSendIntent, 0)
        }
        val candidate = resolved.firstOrNull { info ->
            val appInfo = info.activityInfo?.applicationInfo
            appInfo != null && isDistinctNonSystemUid(appInfo.uid)
        }
        if (candidate != null) {
            val appInfo = candidate.activityInfo.applicationInfo
            return appInfo.packageName to appInfo.uid
        }

        throw AssertionError("No distinct non-system package found to verify FileProvider URI grant")
    }

    private fun assertFileProviderShareIntentGrantAndReadBack(
        chooserIntent: Intent,
        expectedMimeType: String,
        expectedBytes: ByteArray,
        expectedHeaderPrefix: ByteArray? = null,
        verifyMimeType: (String?) -> Unit,
    ) {
        assertEquals(Intent.ACTION_CHOOSER, chooserIntent.action)
        assertTrue((chooserIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

        @Suppress("DEPRECATION")
        val innerIntent = chooserIntent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertNotNull(innerIntent)
        assertEquals(Intent.ACTION_SEND, innerIntent!!.action)
        assertEquals(expectedMimeType, innerIntent.type)
        assertTrue((innerIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

        @Suppress("DEPRECATION")
        val streamUri = innerIntent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        assertNotNull(streamUri)
        assertEquals("content", streamUri!!.scheme)
        assertEquals("${context.packageName}.fileprovider", streamUri.authority)

        assertNotNull(innerIntent.clipData)
        assertTrue(innerIntent.clipData!!.itemCount > 0)
        assertEquals(streamUri, innerIntent.clipData!!.getItemAt(0).uri)

        assertNotNull(chooserIntent.clipData)
        assertTrue(chooserIntent.clipData!!.itemCount > 0)
        assertEquals(streamUri, chooserIntent.clipData!!.getItemAt(0).uri)

        verifyMimeType(context.contentResolver.getType(streamUri))

        val readBytes = context.contentResolver.openInputStream(streamUri)?.use { it.readBytes() }
        assertNotNull(readBytes)
        if (expectedHeaderPrefix != null) {
            assertTrue(readBytes!!.size >= expectedHeaderPrefix.size)
            assertTrue(readBytes.take(expectedHeaderPrefix.size).toByteArray().contentEquals(expectedHeaderPrefix))
        }
        assertTrue(readBytes!!.contentEquals(expectedBytes))

        val (targetPackage, targetUid) = resolveExternalGrantTarget(innerIntent)
        context.revokeUriPermission(targetPackage, streamUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            context.grantUriPermission(targetPackage, streamUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            assertEquals(
                PackageManager.PERMISSION_GRANTED,
                context.checkUriPermission(streamUri, -1, targetUid, Intent.FLAG_GRANT_READ_URI_PERMISSION),
            )
            assertEquals(
                PackageManager.PERMISSION_DENIED,
                context.checkUriPermission(streamUri, -1, targetUid, Intent.FLAG_GRANT_WRITE_URI_PERMISSION),
            )
        } finally {
            context.revokeUriPermission(targetPackage, streamUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        assertEquals(
            PackageManager.PERMISSION_DENIED,
            context.checkUriPermission(streamUri, -1, targetUid, Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }

    @Test
    fun clipboardHelper_marksSensitiveExtra_andPhotoStoreRejectsNonJpegBytes() = runTest {
        val label = "Μέρα Πρώτη"
        val secretText = "Σύνοψη δοκιμής"
        val clipData = SummaryClipboardHelper.buildSensitiveClipData(label, secretText)
        val expectedKey = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ClipDescription.EXTRA_IS_SENSITIVE
        } else {
            SummaryClipboardHelper.EXTRA_IS_SENSITIVE_COMPAT
        }
        assertTrue(clipData.description.extras?.getBoolean(expectedKey, false) == true)

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            SummaryClipboardHelper.copySummary(context, label, secretText)
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val primary = cm.primaryClip
            if (primary != null && primary.itemCount > 0) {
                assertTrue(primary.description.extras?.getBoolean(expectedKey, false) == true)
            }
            SummaryClipboardHelper.clearIfAppSummary(context)
        }

        val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0)
        assertTrue(photoStore.importPhotoBytes(pngBytes).isFailure)
        assertTrue(photoStore.importPhotoBytes(byteArrayOf(1, 2, 3, 4)).isFailure)
    }

    @Test
    fun summaryPreview_rendersExactBytes_updatesWithPrivacy_writesOnlyOnConfirm_andGrantsFileProviderUri() = runTest {
        val shareDir = File(context.cacheDir, DaySummaryShareManager.SHARE_CACHE_SUBDIR)
        DaySummaryShareManager.cleanAllSharePngs(shareDir)

        val date = LocalDate.of(2026, 12, 16)
        val payload = SummarySharePayload.Day(
            DayShareSummaryInput(
                babyName = "Μαρία",
                babyGender = BabyGender.GIRL,
                date = date,
                feedingCount = 6,
                hasBreastMilk = true,
                totalSupplementMl = 150,
                urineCount = 5,
                stoolCount = 2,
                weightDisplay = WeightDisplay(3450f, isActual = true, measuredOnDate = date),
                weightDelta = null,
                notes = listOf(SummaryNoteEntry(date, 8 * 60 + 30, "Ιδιωτική σημείωση")),
            ),
        )
        val pngMagic = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

        val previewFull = DaySummaryShareManager.renderSummarySharePreview(
            context = context,
            payload = payload,
            privacyOptions = SummarySharePrivacyOptions(includeBabyName = true, includeNotes = true),
        ).getOrThrow()
        val previewAnon = DaySummaryShareManager.renderSummarySharePreview(
            context = context,
            payload = payload,
            privacyOptions = SummarySharePrivacyOptions(includeBabyName = false, includeNotes = false),
        ).getOrThrow()

        try {
            assertEquals(1080, previewFull.widthPx)
            assertTrue(previewFull.pngBytes.isNotEmpty())
            assertTrue(previewFull.model.headerTitle.contains("Μαρία"))
            assertEquals(1, previewFull.model.notes.size)

            assertEquals(1080, previewAnon.widthPx)
            assertEquals("Σύνοψη ημέρας", previewAnon.model.headerTitle)
            assertTrue(previewAnon.model.notes.isEmpty())
            assertFalse(previewAnon.pngBytes.contentEquals(previewFull.pngBytes))

            val filesBeforeConfirm = shareDir.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".png", ignoreCase = true) }
                .orEmpty()
            assertTrue("Expected zero PNG files before confirm", filesBeforeConfirm.isEmpty())

            val outFile = DaySummaryShareManager.writeSummaryPngBytes(
                context = context,
                pngBytes = previewAnon.pngBytes,
                payload = payload.applyPrivacy(SummarySharePrivacyOptions(includeBabyName = false, includeNotes = false)),
            ).getOrThrow()
            assertTrue(outFile.exists())
            assertTrue(outFile.readBytes().contentEquals(previewAnon.pngBytes))

            val chooser = DaySummaryShareManager.buildImageShareIntent(context, outFile)
            assertFileProviderShareIntentGrantAndReadBack(
                chooserIntent = chooser,
                expectedMimeType = "image/png",
                expectedBytes = previewAnon.pngBytes,
                expectedHeaderPrefix = pngMagic,
                verifyMimeType = { resolved -> assertEquals("image/png", resolved) },
            )
        } finally {
            if (!previewFull.bitmap.isRecycled) {
                previewFull.bitmap.recycle()
            }
            if (!previewAnon.bitmap.isRecycled) {
                previewAnon.bitmap.recycle()
            }
        }
    }
}
