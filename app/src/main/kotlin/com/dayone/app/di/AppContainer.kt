package com.dayone.app.di

import android.content.Context
import android.util.Log
import com.dayone.app.data.backup.AutoBackupExecutor
import com.dayone.app.data.backup.DataStoreBackupSettingsStore
import com.dayone.app.data.backup.SafBackupStorage
import com.dayone.app.data.backup.WorkManagerBackupScheduler
import com.dayone.app.data.local.AndroidBabyPhotoStore
import com.dayone.app.data.local.DayOneDatabase
import com.dayone.app.data.local.GoogleSheetsFileManager
import com.dayone.app.data.repository.DayOneRepositoryImpl
import com.dayone.app.domain.backup.BackupScheduler
import com.dayone.app.domain.backup.BackupSettingsStore
import com.dayone.app.domain.backup.BackupZipCodec
import com.dayone.app.domain.repository.DayOneRepository
import com.dayone.app.domain.sheets.GoogleSheetsCodec
import com.dayone.app.domain.storage.BabyPhotoStore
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
import com.dayone.app.domain.usecase.SyncGoogleSheetsUseCase
import com.dayone.app.domain.validation.DayOneValidator
import kotlinx.coroutines.sync.Mutex
import java.time.Clock

/**
 * Manual dependency container wiring database DAOs, repositories, use cases, and file stores for the
 * application lifecycle.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val clock: Clock = Clock.systemDefaultZone()

    private val database: DayOneDatabase by lazy {
        DayOneDatabase.getInstance(appContext)
    }

    val backupSettingsStore: BackupSettingsStore by lazy {
        DataStoreBackupSettingsStore(appContext)
    }

    val repository: DayOneRepository by lazy {
        DayOneRepositoryImpl(
            dao = database.dayOneDao(),
            onDataChanged = { backupSettingsStore.recordDataChanged() },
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

    val googleSheetsCodec: GoogleSheetsCodec =
        GoogleSheetsCodec(resolveWeightCarryForwardUseCase, validator, resolveHeightCarryForwardUseCase)

    val syncGoogleSheetsUseCase: SyncGoogleSheetsUseCase by lazy {
        SyncGoogleSheetsUseCase(repository, googleSheetsCodec)
    }

    val googleSheetsFileManager: GoogleSheetsFileManager by lazy {
        GoogleSheetsFileManager(appContext)
    }

    val backupZipCodec: BackupZipCodec = BackupZipCodec()

    val backupZipUseCase: BackupZipUseCase by lazy {
        BackupZipUseCase(
            repository = repository,
            sheetsCodec = googleSheetsCodec,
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
            exportFileCleaner = googleSheetsFileManager,
        )
    }
}
