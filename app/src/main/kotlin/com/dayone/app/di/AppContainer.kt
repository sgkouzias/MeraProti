package com.dayone.app.di

import android.content.Context
import android.util.Log
import com.dayone.app.data.backup.AutoBackupExecutor
import com.dayone.app.data.backup.DataStoreBackupSettingsStore
import com.dayone.app.data.backup.SafBackupStorage
import com.dayone.app.data.backup.WorkManagerBackupScheduler
import com.dayone.app.data.local.AndroidBabyPhotoStore
import com.dayone.app.data.local.DayOneDatabase
import com.dayone.app.data.local.ArchiveBackupManager
import com.dayone.app.data.repository.DayOneRepositoryImpl
import com.dayone.app.data.settings.DataStoreThemePreferenceStore
import com.dayone.app.data.sync.DataStoreSyncSettingsStore
import com.dayone.app.data.sync.SafSyncFileStorage
import com.dayone.app.domain.backup.BackupScheduler
import com.dayone.app.domain.backup.BackupSettingsStore
import com.dayone.app.domain.backup.BackupZipCodec
import com.dayone.app.domain.repository.DayOneRepository
import com.dayone.app.domain.settings.ThemePreferenceStore
import com.dayone.app.domain.spreadsheet.SpreadsheetExportFormatter
import com.dayone.app.domain.storage.BabyPhotoStore
import com.dayone.app.domain.sync.CloudSyncCoordinator
import com.dayone.app.domain.sync.SyncSettingsStore
import com.dayone.app.domain.usecase.BackupZipUseCase
import com.dayone.app.domain.usecase.BuildSelectedDatesSummaryUseCase
import com.dayone.app.domain.usecase.BuildTimeSeriesUseCase
import com.dayone.app.domain.usecase.ComputeHeightDeltaUseCase
import com.dayone.app.domain.usecase.ComputeStoolGapUseCase
import com.dayone.app.domain.usecase.ComputeWeightDeltaUseCase
import com.dayone.app.domain.usecase.DetectHistoricalRecordsUseCase
import com.dayone.app.domain.usecase.ManageFeedingSlotUseCase
import com.dayone.app.domain.usecase.ResolveHeightCarryForwardUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.usecase.ResetAllDataUseCase
import com.dayone.app.domain.usecase.SaveDayRecordUseCase
import com.dayone.app.domain.usecase.SpreadsheetHistoryUseCase
import com.dayone.app.domain.validation.DayOneValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock

/**
 * Manual dependency container wiring database DAOs, repositories, use cases, and file stores for the
 * application lifecycle.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val clock: Clock = Clock.systemDefaultZone()

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val database: DayOneDatabase by lazy {
        DayOneDatabase.getInstance(appContext)
    }

    val backupSettingsStore: BackupSettingsStore by lazy {
        DataStoreBackupSettingsStore(appContext)
    }

    val themePreferenceStore: ThemePreferenceStore by lazy {
        DataStoreThemePreferenceStore(appContext)
    }

    val syncSettingsStore: SyncSettingsStore by lazy {
        DataStoreSyncSettingsStore(appContext)
    }

    val safSyncFileStorage: SafSyncFileStorage by lazy {
        SafSyncFileStorage(appContext)
    }

    val repository: DayOneRepository by lazy {
        DayOneRepositoryImpl(
            dao = database.dayOneDao(),
            onDataChanged = { backupSettingsStore.recordDataChanged() },
            clock = clock,
            deviceIdProvider = { syncSettingsStore.getOrCreateDeviceId() },
            onLocalDataMutatedForSync = { cloudSyncCoordinator.onLocalDataMutated() },
        )
    }

    val cloudSyncCoordinator: CloudSyncCoordinator by lazy {
        CloudSyncCoordinator(
            repository = repository,
            settingsStore = syncSettingsStore,
            fileGateway = safSyncFileStorage,
            createPreSyncLocalBackup = { fileName ->
                val zipBytes = backupMutex.withLock {
                    backupZipUseCase.createBackupZip()
                }
                archiveBackupManager.writeBackupZipFile(bytes = zipBytes, fileName = fileName)
                    .map { it.displayName }
            },
            scope = appScope,
            clock = clock,
        )
    }

    val babyPhotoStore: BabyPhotoStore by lazy {
        AndroidBabyPhotoStore(appContext)
    }

    val validator: DayOneValidator = DayOneValidator(clock)

    val resolveWeightCarryForwardUseCase: ResolveWeightCarryForwardUseCase =
        ResolveWeightCarryForwardUseCase()

    val resolveHeightCarryForwardUseCase: ResolveHeightCarryForwardUseCase =
        ResolveHeightCarryForwardUseCase()

    val computeWeightDeltaUseCase: ComputeWeightDeltaUseCase =
        ComputeWeightDeltaUseCase()

    val computeHeightDeltaUseCase: ComputeHeightDeltaUseCase =
        ComputeHeightDeltaUseCase()

    val computeStoolGapUseCase: ComputeStoolGapUseCase =
        ComputeStoolGapUseCase()

    val buildSelectedDatesSummaryUseCase: BuildSelectedDatesSummaryUseCase =
        BuildSelectedDatesSummaryUseCase(computeWeightDeltaUseCase, computeHeightDeltaUseCase)

    val buildTimeSeriesUseCase: BuildTimeSeriesUseCase =
        BuildTimeSeriesUseCase(resolveWeightCarryForwardUseCase)

    val manageFeedingSlotUseCase: ManageFeedingSlotUseCase by lazy {
        ManageFeedingSlotUseCase(repository, validator)
    }

    val saveDayRecordUseCase: SaveDayRecordUseCase by lazy {
        SaveDayRecordUseCase(repository, validator)
    }

    val detectHistoricalRecordsUseCase: DetectHistoricalRecordsUseCase =
        DetectHistoricalRecordsUseCase()

    val spreadsheetExportFormatter: SpreadsheetExportFormatter =
        SpreadsheetExportFormatter(resolveWeightCarryForwardUseCase, validator, resolveHeightCarryForwardUseCase)

    val spreadsheetHistoryUseCase: SpreadsheetHistoryUseCase by lazy {
        SpreadsheetHistoryUseCase(repository, spreadsheetExportFormatter)
    }

    val archiveBackupManager: ArchiveBackupManager by lazy {
        ArchiveBackupManager(appContext)
    }

    val backupZipCodec: BackupZipCodec = BackupZipCodec()

    val backupZipUseCase: BackupZipUseCase by lazy {
        BackupZipUseCase(
            repository = repository,
            sheetsCodec = spreadsheetExportFormatter,
            photoStore = babyPhotoStore,
            settingsStore = backupSettingsStore,
            zipCodec = backupZipCodec,
        )
    }

    val safBackupStorage: SafBackupStorage by lazy {
        SafBackupStorage(appContext)
    }

    val backupMutex: Mutex = Mutex()

    val autoBackupExecutor: AutoBackupExecutor by lazy {
        AutoBackupExecutor(
            settingsStore = backupSettingsStore,
            backupZipUseCase = backupZipUseCase,
            safBackupStorage = safBackupStorage,
            backupMutex = backupMutex,
            onLog = { message -> Log.i("MeraProtiAutoBackup", message) },
        )
    }

    val backupScheduler: BackupScheduler by lazy {
        WorkManagerBackupScheduler(appContext)
    }

    val resetAllDataUseCase: ResetAllDataUseCase by lazy {
        ResetAllDataUseCase(
            repository = repository,
            photoStore = babyPhotoStore,
            exportFileCleaner = archiveBackupManager,
        )
    }
}
