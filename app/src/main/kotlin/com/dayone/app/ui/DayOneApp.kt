package com.dayone.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dayone.app.di.AppContainer
import com.dayone.app.domain.formatter.BabyTitleFormatter
import com.dayone.app.domain.formatter.LastFeedingFormatter
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.sync.CloudSyncCoordinator
import com.dayone.app.ui.calendar.CalendarScreen
import com.dayone.app.ui.calendar.CalendarViewModel
import com.dayone.app.ui.components.clearBabyAvatarCache
import com.dayone.app.ui.datamanagement.DataManagementScreen
import com.dayone.app.ui.datamanagement.DataManagementViewModel
import com.dayone.app.ui.datamanagement.ProfileConflictDialog
import com.dayone.app.ui.dayentry.DayEntryScreen
import com.dayone.app.ui.dayentry.DayEntryViewModel
import com.dayone.app.ui.navigation.DayOneBackStackSaver
import com.dayone.app.ui.navigation.DayOneRoute
import com.dayone.app.ui.profile.BabyProfileScreen
import com.dayone.app.ui.profile.BabyProfileViewModel
import com.dayone.app.ui.share.SummaryClipboardHelper
import com.dayone.app.ui.theme.DayOneMotion
import com.dayone.app.ui.theme.DayOneTheme
import com.dayone.app.ui.timeseries.TimeSeriesScreen
import com.dayone.app.ui.timeseries.TimeSeriesViewModel
import com.dayone.app.ui.welcome.WelcomeScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime

private sealed interface InitialAppLoadState {
    data object Loading : InitialAppLoadState
    data class Loaded(
        val profile: BabyProfile?,
        val darkThemeOverride: Boolean?,
    ) : InitialAppLoadState
}

/**
 * Root Compose entry point observing initial baby profile completion and persisted theme
 * preference before mounting navigation.
 *
 * Persists the light/dark theme toggle via [AppContainer.themePreferenceStore] (cold-start
 * safe) and the navigation `backStack` via `rememberSaveable` ([DayOneBackStackSaver]) so
 * configuration changes and `ActivityScenario.recreate()` keep the user on the active screen
 * with the mandatory DOB guard intact.
 */
@Composable
fun DayOneApp(container: AppContainer) {
    val systemDark = isSystemInDarkTheme()
    var optimisticDarkThemeOverride by rememberSaveable { mutableStateOf<Boolean?>(null) }

    val savedBackStack = rememberSaveable(saver = DayOneBackStackSaver) {
        mutableStateListOf<DayOneRoute>()
    }

    val initialLoadFlow = remember(container) {
        combine(
            container.repository.observeBabyProfile(),
            container.themePreferenceStore.observeDarkThemeOverride(),
        ) { profile, darkThemeOverride ->
            InitialAppLoadState.Loaded(
                profile = profile,
                darkThemeOverride = darkThemeOverride,
            )
        }
    }
    val initialLoadState by initialLoadFlow.collectAsStateWithLifecycle(
        initialValue = InitialAppLoadState.Loading,
    )
    val persistedDarkThemeOverride = (initialLoadState as? InitialAppLoadState.Loaded)?.darkThemeOverride
    LaunchedEffect(persistedDarkThemeOverride) {
        if (persistedDarkThemeOverride != null) {
            optimisticDarkThemeOverride = persistedDarkThemeOverride
        }
    }
    val isDarkTheme = optimisticDarkThemeOverride ?: persistedDarkThemeOverride ?: systemDark

    val latestFeedingFlow = remember(container) {
        container.repository.observeLatestFeedingSlot()
    }
    val latestFeedingSlot by latestFeedingFlow.collectAsStateWithLifecycle(initialValue = null)
    var resumeRefreshTick by remember { mutableIntStateOf(0) }
    val lastFeedingLabel = remember(latestFeedingSlot, resumeRefreshTick) {
        LastFeedingFormatter.formatRelativeToNow(
            latestSlot = latestFeedingSlot,
            now = LocalDateTime.now(container.clock),
        )
    }

    val syncRuntimeState by container.cloudSyncCoordinator.state.collectAsStateWithLifecycle()
    val appCoroutineScope = rememberCoroutineScope()

    CloudSyncOnResumeEffect(
        coordinator = container.cloudSyncCoordinator,
        onResume = { resumeRefreshTick++ },
    )

    DayOneTheme(darkTheme = isDarkTheme) {
        when (val loadedState = initialLoadState) {
            InitialAppLoadState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                )
            }

            is InitialAppLoadState.Loaded -> {
                DayOneNavHost(
                    container = container,
                    babyProfile = loadedState.profile,
                    backStack = savedBackStack,
                    isDarkTheme = isDarkTheme,
                    lastFeedingLabel = lastFeedingLabel,
                    onToggleTheme = {
                        val nextDark = !isDarkTheme
                        optimisticDarkThemeOverride = nextDark
                        appCoroutineScope.launch {
                            container.themePreferenceStore.setDarkThemeOverride(nextDark)
                        }
                    },
                )
            }
        }

        val currentConflict = syncRuntimeState.pendingProfileConflict
        val isSyncScreenVisible = savedBackStack.lastOrNull() is DayOneRoute.DataManagement
        if (currentConflict != null && !isSyncScreenVisible) {
            ProfileConflictDialog(
                conflict = currentConflict,
                onResolve = { resolution ->
                    appCoroutineScope.launch {
                        val _ = container.cloudSyncCoordinator.syncNow(profileResolution = resolution)
                    }
                },
                onDismiss = { container.cloudSyncCoordinator.dismissProfileConflict() },
            )
        }
    }
}

/**
 * Observes [LocalLifecycleOwner] and invokes [CloudSyncCoordinator.triggerEntrySyncIfEligible]
 * on every [Lifecycle.Event.ON_RESUME] (both initial launch and returning from background
 * without `Activity.recreate()`), relying on the coordinator's shared cooldown and single-flight
 * guard to suppress duplicate syncs on `Activity.recreate()`.
 */
@Composable
internal fun CloudSyncOnResumeEffect(
    coordinator: CloudSyncCoordinator,
    onResume: () -> Unit = {},
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, coordinator) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onResume()
                coordinator.triggerEntrySyncIfEligible()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
}

private fun resolveInitialRoute(babyProfile: BabyProfile?): DayOneRoute = when {
    babyProfile?.isOnboardingCompleted == true && babyProfile.birthDate != null ->
        DayOneRoute.Welcome
    babyProfile?.isOnboardingCompleted == true && babyProfile.birthDate == null ->
        DayOneRoute.BabyProfile(isOnboarding = false, requiresBirthDateCompletion = true)
    else ->
        DayOneRoute.BabyProfile(isOnboarding = true, requiresBirthDateCompletion = true)
}

/**
 * Hosts the in-app back stack with [CalendarScreen] kept mounted as a persistent base layer
 * whenever [DayOneRoute.Calendar] is in the back stack, so popping back from overlays like
 * [DayEntryScreen] reveals the already-rendered calendar immediately with a crisp exit fade.
 * Reuses a single [DayEntryViewModel] keyed by `DayOneRoute.DayEntry.sessionId`.
 */
@Composable
private fun DayOneNavHost(
    container: AppContainer,
    babyProfile: BabyProfile?,
    backStack: SnapshotStateList<DayOneRoute>,
    isDarkTheme: Boolean,
    lastFeedingLabel: String,
    onToggleTheme: () -> Unit,
) {
    var pendingQuickAddFeedingSessionId by rememberSaveable { mutableStateOf<Long?>(null) }
    val initialRoute = resolveInitialRoute(babyProfile)
    SideEffect {
        if (backStack.isEmpty()) {
            backStack.add(initialRoute)
        }
    }
    val effectiveBackStack: List<DayOneRoute> =
        if (backStack.isEmpty()) listOf(initialRoute) else backStack
    val currentRoute = effectiveBackStack.last()
    val calendarSubtitle = remember(babyProfile) {
        BabyTitleFormatter.formatCalendarTitle(babyProfile)
    }

    LaunchedEffect(babyProfile, currentRoute) {
        if (
            babyProfile?.isOnboardingCompleted == true &&
            babyProfile.birthDate == null &&
            currentRoute !is DayOneRoute.BabyProfile &&
            currentRoute !is DayOneRoute.DataManagement
        ) {
            backStack.clear()
            backStack.add(
                DayOneRoute.BabyProfile(
                    isOnboarding = false,
                    requiresBirthDateCompletion = true,
                ),
            )
        }
    }

    fun pushRoute(route: DayOneRoute) {
        if (backStack.isEmpty()) {
            backStack.add(initialRoute)
        }
        backStack.add(route)
    }

    fun popBackStack() {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    fun popRoute(expectedRoute: DayOneRoute) {
        if (backStack.size > 1 && backStack.lastOrNull() == expectedRoute) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    fun openCalendarAsRoot(vararg extraRoutes: DayOneRoute) {
        backStack.clear()
        backStack.add(DayOneRoute.Calendar)
        backStack.addAll(extraRoutes)
    }

    fun openWelcomeAsRoot() {
        backStack.clear()
        backStack.add(DayOneRoute.Welcome)
    }

    BackHandler(enabled = effectiveBackStack.size > 1) {
        popBackStack()
    }

    val isCalendarInBackStack = effectiveBackStack.any { it is DayOneRoute.Calendar }
    val isCalendarActive = currentRoute is DayOneRoute.Calendar
    var hasCalendarBeenMounted by rememberSaveable { mutableStateOf(false) }
    if (isCalendarActive) {
        hasCalendarBeenMounted = true
    } else if (!isCalendarInBackStack) {
        hasCalendarBeenMounted = false
    }

    // Pre-warm CalendarScreen behind DayEntryScreen after the entry transition settles so the
    // first pop from Welcome -> TodayEntry -> Back is also instant.
    LaunchedEffect(isCalendarInBackStack, hasCalendarBeenMounted) {
        if (isCalendarInBackStack && !hasCalendarBeenMounted) {
            delay(DayOneMotion.DURATION_ROUTE_ENTER_MS.toLong() + 40L)
            hasCalendarBeenMounted = true
        }
    }

    val overlayRoute = currentRoute.takeUnless { it is DayOneRoute.Calendar }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        if (isCalendarInBackStack && hasCalendarBeenMounted) {
            val vm: CalendarViewModel = viewModel(
                factory = CalendarViewModel.factory(
                    repository = container.repository,
                    resolveWeightCarryForward = container.resolveWeightCarryForwardUseCase,
                    computeWeightDelta = container.computeWeightDeltaUseCase,
                    buildSelectedDatesSummary = container.buildSelectedDatesSummaryUseCase,
                    todayProvider = { LocalDate.now(container.clock) },
                    backupSettingsStore = container.backupSettingsStore,
                    resolveHeightCarryForward = container.resolveHeightCarryForwardUseCase,
                    computeHeightDelta = container.computeHeightDeltaUseCase,
                    syncSettingsStore = container.syncSettingsStore,
                ),
            )
            val uiState by vm.uiState.collectAsStateWithLifecycle()

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (!isCalendarActive) Modifier.clearAndSetSemantics {} else Modifier,
                    ),
            ) {
                CalendarScreen(
                    uiState = uiState,
                    isDarkTheme = isDarkTheme,
                    onToggleTheme = onToggleTheme,
                    onPreviousMonth = vm::onPreviousMonth,
                    onNextMonth = vm::onNextMonth,
                    onGoToToday = vm::onGoToToday,
                    onDayClick = { date ->
                        pushRoute(DayOneRoute.DayEntry(date))
                    },
                    onToggleSelectionMode = vm::onToggleSelectionMode,
                    onStartSelectionWithDate = vm::onStartSelectionWithDate,
                    onToggleDateSelection = vm::onToggleDateSelection,
                    onSetDateSelected = vm::onSetDateSelected,
                    onClearSelection = vm::onClearSelection,
                    onOpenTimeSeries = { month ->
                        pushRoute(DayOneRoute.TimeSeries(month))
                    },
                    onOpenBabyProfile = {
                        pushRoute(DayOneRoute.BabyProfile(isOnboarding = false))
                    },
                    onOpenDataManagement = {
                        pushRoute(DayOneRoute.DataManagement)
                    },
                    onSnoozeBackupReminder = vm::onSnoozeBackupReminder,
                    isActive = isCalendarActive,
                    onOpenWelcome = { openWelcomeAsRoot() },
                )
            }
        }

        AnimatedContent(
            targetState = overlayRoute,
            transitionSpec = {
                when {
                    targetState == null ->
                        EnterTransition.None togetherWith
                            fadeOut(animationSpec = DayOneMotion.routeExitTween()) using
                            null
                    initialState == null ->
                        fadeIn(animationSpec = DayOneMotion.routeEnterTween()) togetherWith
                            ExitTransition.None using
                            null
                    else ->
                        fadeIn(animationSpec = DayOneMotion.routeEnterTween()) togetherWith
                            fadeOut(animationSpec = DayOneMotion.routeExitTween()) using
                            null
                }
            },
            label = "dayone_route_transition",
        ) { route ->
            if (route == null) return@AnimatedContent

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (route == currentRoute) Modifier.pointerInput(Unit) {} else Modifier,
                    ),
            ) {
                when (route) {
                    is DayOneRoute.Welcome -> {
                        WelcomeScreen(
                            isDarkTheme = isDarkTheme,
                            calendarSubtitle = calendarSubtitle,
                            lastFeedingLabel = lastFeedingLabel,
                            onQuickAddFeedingNow = {
                                val quickRoute = DayOneRoute.DayEntry(LocalDate.now(container.clock))
                                pendingQuickAddFeedingSessionId = quickRoute.sessionId
                                openCalendarAsRoot(quickRoute)
                            },
                            onOpenCalendar = { openCalendarAsRoot() },
                            onOpenTodayEntry = {
                                openCalendarAsRoot(DayOneRoute.DayEntry(LocalDate.now(container.clock)))
                            },
                            onOpenBabyProfile = {
                                pushRoute(DayOneRoute.BabyProfile(isOnboarding = false))
                            },
                            onOpenDataManagement = {
                                pushRoute(DayOneRoute.DataManagement)
                            },
                        )
                    }

                    is DayOneRoute.BabyProfile -> {
                        val vm: BabyProfileViewModel = viewModel(
                            key = "baby_profile_${route.sessionId}",
                            factory = BabyProfileViewModel.factory(
                                isOnboarding = route.isOnboarding,
                                repository = container.repository,
                                photoStore = container.babyPhotoStore,
                                requiresBirthDateCompletion = route.requiresBirthDateCompletion,
                                clock = container.clock,
                            ),
                        )
                        val uiState by vm.uiState.collectAsStateWithLifecycle()

                        LaunchedEffect(Unit) {
                            vm.refreshIfPersistedProfileChanged()
                        }

                        BabyProfileScreen(
                            uiState = uiState,
                            isDarkTheme = isDarkTheme,
                            onBack = {
                                vm.onDiscardTemporaryPhotos()
                                popRoute(route)
                            },
                            onNameChange = vm::onNameChange,
                            onGenderSelect = vm::onGenderSelect,
                            onBirthDateSelect = vm::onBirthDateSelect,
                            onClearBirthDate = vm::onClearBirthDate,
                            onPhotoPicked = vm::onPhotoPicked,
                            onRemovePhoto = vm::onRemovePhoto,
                            onToggleRecordAlerts = vm::onToggleRecordAlerts,
                            onSave = {
                                vm.onSave {
                                    if (route.isOnboarding || route.requiresBirthDateCompletion) {
                                        openCalendarAsRoot()
                                    } else {
                                        popRoute(route)
                                    }
                                }
                            },
                            onSkipOnboarding = {
                                vm.onSkipOnboarding {
                                    openCalendarAsRoot()
                                }
                            },
                            onOpenDataManagement = {
                                pushRoute(DayOneRoute.DataManagement)
                            },
                        )
                    }

                    is DayOneRoute.Calendar -> Unit

                    is DayOneRoute.DataManagement -> {
                        val vm: DataManagementViewModel = viewModel(
                            factory = DataManagementViewModel.factory(
                                spreadsheetHistoryUseCase = container.spreadsheetHistoryUseCase,
                                archiveBackupManager = container.archiveBackupManager,
                                resetAllDataUseCase = container.resetAllDataUseCase,
                                backupSettingsStore = container.backupSettingsStore,
                                backupZipUseCase = container.backupZipUseCase,
                                safBackupStorage = container.safBackupStorage,
                                autoBackupExecutor = container.autoBackupExecutor,
                                backupScheduler = container.backupScheduler,
                                backupMutex = container.backupMutex,
                                cloudSyncCoordinator = container.cloudSyncCoordinator,
                                syncSettingsStore = container.syncSettingsStore,
                                safSyncFileStorage = container.safSyncFileStorage,
                            ),
                        )
                        val uiState by vm.uiState.collectAsStateWithLifecycle()
                        val appContext = LocalContext.current
                        val completeResetNavigation: () -> Unit = {
                            clearBabyAvatarCache()
                            SummaryClipboardHelper.clearIfAppSummary(appContext)
                            backStack.clear()
                            backStack.add(DayOneRoute.BabyProfile(isOnboarding = true))
                        }

                        LaunchedEffect(Unit) {
                            vm.refreshSummary()
                        }

                        DataManagementScreen(
                            uiState = uiState,
                            onBack = { popRoute(route) },
                            onExport = vm::onExport,
                            onSaveFullBackupZipToUri = vm::onSaveFullBackupZipToUri,
                            onFullBackupZipSaveCancelled = vm::onFullBackupZipSaveCancelled,
                            buildShareIntent = container.archiveBackupManager::buildShareIntent,
                            onImportFileSelected = vm::onImportFileSelected,
                            onSelectStrategy = vm::onSelectStrategy,
                            onToggleRestoreProfileAndSettings = vm::onToggleRestoreProfileAndSettings,
                            onConfirmImport = {
                                vm.onConfirmImport(onProfilePhotoRestored = ::clearBabyAvatarCache)
                            },
                            onCancelPendingImport = vm::onCancelPendingImport,
                            onToggleReminder = vm::onToggleReminder,
                            onSelectReminderInterval = vm::onSelectReminderInterval,
                            onSnoozeReminder = vm::onSnoozeReminder,
                            onToggleAutoBackup = vm::onToggleAutoBackup,
                            onSelectAutoBackupInterval = vm::onSelectAutoBackupInterval,
                            onAutoBackupFolderSelected = vm::onAutoBackupFolderSelected,
                            onRunAutoBackupNow = vm::onRunAutoBackupNow,
                            onDismissAutoBackupError = vm::onDismissAutoBackupError,
                            onDismissMessages = vm::onDismissMessages,
                            onResetAllData = { deleteExternalAutoBackups ->
                                vm.onResetAllData(
                                    deleteExternalAutoBackups = deleteExternalAutoBackups,
                                    onResetCompleted = completeResetNavigation,
                                )
                            },
                            onRetryExternalBackupCleanup = {
                                vm.onRetryExternalBackupCleanup(
                                    onResetCompleted = completeResetNavigation,
                                )
                            },
                            onAcknowledgeExternalBackupCleanupWarning = {
                                vm.onAcknowledgeExternalBackupCleanupWarning(
                                    onContinue = completeResetNavigation,
                                )
                            },
                            onDriveSyncFileSelected = vm::onDriveSyncFileSelected,
                            onToggleDriveSync = vm::onToggleDriveSync,
                            onRunDriveSyncNow = vm::onRunDriveSyncNow,
                            onDismissDriveSyncError = vm::onDismissDriveSyncError,
                            onDismissProfileConflict = vm::onDismissProfileConflict,
                        )
                    }

                    is DayOneRoute.DayEntry -> {
                        val vm: DayEntryViewModel = viewModel(
                            key = "day_entry_shared",
                            factory = DayEntryViewModel.factory(
                                initialDate = route.date,
                                repository = container.repository,
                                manageFeedingSlot = container.manageFeedingSlotUseCase,
                                saveDayRecord = container.saveDayRecordUseCase,
                                resolveWeightCarryForward = container.resolveWeightCarryForwardUseCase,
                                detectHistoricalRecords = container.detectHistoricalRecordsUseCase,
                                computeWeightDelta = container.computeWeightDeltaUseCase,
                                clock = container.clock,
                                resolveHeightCarryForward = container.resolveHeightCarryForwardUseCase,
                                computeHeightDelta = container.computeHeightDeltaUseCase,
                                computeStoolGap = container.computeStoolGapUseCase,
                            ),
                        )
                        LaunchedEffect(route.sessionId, route.date) {
                            val shouldQuickOpenDialog = pendingQuickAddFeedingSessionId == route.sessionId
                            if (shouldQuickOpenDialog) {
                                pendingQuickAddFeedingSessionId = null
                            }
                            vm.openSession(
                                sessionId = route.sessionId,
                                date = route.date,
                                openAddSlotDialog = shouldQuickOpenDialog,
                            )
                        }
                        val uiState by vm.uiState.collectAsStateWithLifecycle()

                        DayEntryScreen(
                            uiState = uiState,
                            onBack = { popRoute(route) },
                            onSelectDate = vm::onSelectDate,
                            onOpenAddSlot = vm::onOpenAddSlotDialog,
                            onOpenEditSlot = vm::onOpenEditSlotDialog,
                            onDismissSlotDialog = vm::onDismissSlotDialog,
                            onSaveSlot = vm::onSaveSlot,
                            onDeleteSlot = vm::onDeleteSlot,
                            onUrineCountChange = vm::onUrineCountChange,
                            onStoolCountChange = vm::onStoolCountChange,
                            onWeightGramsChange = vm::onWeightGramsChange,
                            onClearTodayWeight = vm::onClearTodayWeight,
                            onHeightCmChange = vm::onHeightCmChange,
                            onClearTodayHeight = vm::onClearTodayHeight,
                            onSaveRecord = vm::onSaveRecord,
                            onDismissFeedback = vm::onDismissFeedback,
                            onDismissRecordAlerts = vm::onDismissRecordAlerts,
                            onUndoDeleteSlot = vm::onUndoDeleteSlot,
                            onDismissUndoDeleteSlot = vm::onDismissUndoDeleteSlot,
                            onClearSlotDialogError = vm::onClearSlotDialogError,
                            onToggleViewOnly = vm::onToggleViewOnly,
                        )
                    }

                    is DayOneRoute.TimeSeries -> {
                        val vm: TimeSeriesViewModel = viewModel(
                            key = "time_series_${route.referenceMonth}",
                            factory = TimeSeriesViewModel.factory(
                                initialReferenceMonth = route.referenceMonth,
                                repository = container.repository,
                                buildTimeSeries = container.buildTimeSeriesUseCase,
                                clock = container.clock,
                            ),
                        )
                        val uiState by vm.uiState.collectAsStateWithLifecycle()

                        TimeSeriesScreen(
                            uiState = uiState,
                            onBack = { popRoute(route) },
                            onSelectMetric = vm::onSelectMetric,
                            onSelectRange = vm::onSelectRange,
                            onShiftMonth = vm::onShiftReferenceMonth,
                            onSelectPointIndex = vm::onSelectPointIndex,
                            onOpenDayEntry = { date ->
                                pushRoute(DayOneRoute.DayEntry(date))
                            },
                        )
                    }
                }
            }
        }
    }
}
