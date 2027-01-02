package com.dayone.app

import androidx.lifecycle.SavedStateHandle
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.TimeSeriesMetric
import com.dayone.app.domain.model.TimeSeriesRange
import com.dayone.app.domain.usecase.BuildTimeSeriesUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.ui.calendar.CalendarViewModel
import com.dayone.app.ui.calendar.clampNavigableMonth
import com.dayone.app.ui.calendar.resolveMinNavigableMonth
import com.dayone.app.ui.navigation.DayOneRoute
import com.dayone.app.ui.navigation.decodeDayOneBackStack
import com.dayone.app.ui.navigation.decodeDayOneRoute
import com.dayone.app.ui.navigation.encodeDayOneRoute
import com.dayone.app.ui.timeseries.TimeSeriesViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class PreBirthNavigationAndStateSaverTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val athensZone = ZoneId.of("Europe/Athens")
    private val fixedClock = Clock.fixed(Instant.parse("2026-12-27T08:00:00Z"), athensZone)
    private val today = LocalDate.of(2026, 12, 27)
    private val resolveWeight = ResolveWeightCarryForwardUseCase()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `resolveMinNavigableMonth and clampNavigableMonth enforce DOB lower bound`() {
        val dob = LocalDate.of(2026, 11, 14)
        val minMonth = resolveMinNavigableMonth(dob)
        assertEquals(YearMonth.of(2026, 11), minMonth)
        assertNull(resolveMinNavigableMonth(null))

        assertEquals(YearMonth.of(2026, 11), clampNavigableMonth(YearMonth.of(2026, 10), minMonth))
        assertEquals(YearMonth.of(2026, 11), clampNavigableMonth(YearMonth.of(2025, 1), minMonth))
        assertEquals(YearMonth.of(2026, 11), clampNavigableMonth(YearMonth.of(2026, 11), minMonth))
        assertEquals(YearMonth.of(2026, 12), clampNavigableMonth(YearMonth.of(2026, 12), minMonth))
        assertEquals(YearMonth.of(2026, 1), clampNavigableMonth(YearMonth.of(2026, 1), null))
    }

    @Test
    fun `CalendarViewModel blocks navigating before birth month and allows back down to birth month`() =
        runTest(testDispatcher) {
            val repo = FakeDayOneRepository()
            repo.saveBabyProfile(
                BabyProfile(
                    name = "Νίκος",
                    gender = BabyGender.BOY,
                    birthDate = LocalDate.of(2026, 11, 14),
                    isOnboardingCompleted = true,
                ),
            )
            val handle = SavedStateHandle()
            val vm = CalendarViewModel(
                repository = repo,
                resolveWeightCarryForward = resolveWeight,
                todayProvider = { today },
                savedStateHandle = handle,
            )
            val job = backgroundScope.launch { vm.uiState.collect() }

            assertEquals(YearMonth.of(2026, 12), vm.uiState.value.displayedMonth)
            assertEquals(YearMonth.of(2026, 11), vm.uiState.value.minNavigableMonth)
            assertTrue(vm.uiState.value.canNavigatePreviousMonth)

            vm.onPreviousMonth()
            assertEquals(YearMonth.of(2026, 11), vm.uiState.value.displayedMonth)
            assertFalse(vm.uiState.value.canNavigatePreviousMonth)

            // Repeated attempts to go earlier remain clamped at birth month
            vm.onPreviousMonth()
            vm.onPreviousMonth()
            assertEquals(YearMonth.of(2026, 11), vm.uiState.value.displayedMonth)
            assertFalse(vm.uiState.value.canNavigatePreviousMonth)

            // Direct jump/selector before DOB is also clamped
            vm.onSelectMonth(YearMonth.of(2026, 8))
            assertEquals(YearMonth.of(2026, 11), vm.uiState.value.displayedMonth)

            // Forward still works and re-enables back navigation
            vm.onNextMonth()
            assertEquals(YearMonth.of(2026, 12), vm.uiState.value.displayedMonth)
            assertTrue(vm.uiState.value.canNavigatePreviousMonth)
            assertEquals("2026-12", handle.get<String>(CalendarViewModel.KEY_DISPLAYED_MONTH))

            job.cancel()
        }

    @Test
    fun `CalendarViewModel handles extreme DOBs Jan 1, Dec 31, leap day Feb 29, and DOB equals today`() =
        runTest(testDispatcher) {
            // 1. DOB == Jan 1 -> blocks Dec of previous year
            val jan1Repo = FakeDayOneRepository()
            jan1Repo.saveBabyProfile(BabyProfile(birthDate = LocalDate.of(2026, 1, 1), isOnboardingCompleted = true))
            val jan1Vm = CalendarViewModel(jan1Repo, resolveWeight, todayProvider = { LocalDate.of(2026, 1, 20) })
            val jan1Job = backgroundScope.launch { jan1Vm.uiState.collect() }
            assertEquals(YearMonth.of(2026, 1), jan1Vm.uiState.value.displayedMonth)
            assertFalse(jan1Vm.uiState.value.canNavigatePreviousMonth)
            jan1Vm.onPreviousMonth()
            assertEquals(YearMonth.of(2026, 1), jan1Vm.uiState.value.displayedMonth)
            jan1Job.cancel()

            // 2. DOB == Dec 31 -> allows Jan 2027 -> Dec 2026, blocks Nov 2026
            val dec31Repo = FakeDayOneRepository()
            dec31Repo.saveBabyProfile(BabyProfile(birthDate = LocalDate.of(2026, 12, 31), isOnboardingCompleted = true))
            val dec31Vm = CalendarViewModel(dec31Repo, resolveWeight, todayProvider = { LocalDate.of(2027, 1, 10) })
            val dec31Job = backgroundScope.launch { dec31Vm.uiState.collect() }
            assertTrue(dec31Vm.uiState.value.canNavigatePreviousMonth)
            dec31Vm.onPreviousMonth()
            assertEquals(YearMonth.of(2026, 12), dec31Vm.uiState.value.displayedMonth)
            assertFalse(dec31Vm.uiState.value.canNavigatePreviousMonth)
            dec31Vm.onPreviousMonth()
            assertEquals(YearMonth.of(2026, 12), dec31Vm.uiState.value.displayedMonth)
            dec31Job.cancel()

            // 3. DOB == leap day 2024-02-29 -> blocks 2024-01
            val leapRepo = FakeDayOneRepository()
            leapRepo.saveBabyProfile(BabyProfile(birthDate = LocalDate.of(2024, 2, 29), isOnboardingCompleted = true))
            val leapVm = CalendarViewModel(leapRepo, resolveWeight, todayProvider = { LocalDate.of(2024, 3, 5) })
            val leapJob = backgroundScope.launch { leapVm.uiState.collect() }
            leapVm.onPreviousMonth()
            assertEquals(YearMonth.of(2024, 2), leapVm.uiState.value.displayedMonth)
            assertFalse(leapVm.uiState.value.canNavigatePreviousMonth)
            leapVm.onPreviousMonth()
            assertEquals(YearMonth.of(2024, 2), leapVm.uiState.value.displayedMonth)
            leapJob.cancel()

            // 4. DOB == today -> immediately locked on current month
            val todayRepo = FakeDayOneRepository()
            todayRepo.saveBabyProfile(BabyProfile(birthDate = today, isOnboardingCompleted = true))
            val todayVm = CalendarViewModel(todayRepo, resolveWeight, todayProvider = { today })
            val todayJob = backgroundScope.launch { todayVm.uiState.collect() }
            assertFalse(todayVm.uiState.value.canNavigatePreviousMonth)
            todayVm.onPreviousMonth()
            assertEquals(YearMonth.from(today), todayVm.uiState.value.displayedMonth)
            todayJob.cancel()
        }

    @Test
    fun `CalendarViewModel reacts to live DOB changes and clamps restored pre-birth month`() =
        runTest(testDispatcher) {
            val repo = FakeDayOneRepository()
            repo.saveBabyProfile(
                BabyProfile(birthDate = LocalDate.of(2026, 9, 10), isOnboardingCompleted = true),
            )
            val savedState = SavedStateHandle(
                mapOf(
                    CalendarViewModel.KEY_DISPLAYED_MONTH to "2026-07",
                    CalendarViewModel.KEY_SELECTION_MODE to true,
                    CalendarViewModel.KEY_SELECTED_DATES to arrayListOf("2026-12-20", "2026-12-30"),
                ),
            )
            val vm = CalendarViewModel(
                repository = repo,
                resolveWeightCarryForward = resolveWeight,
                todayProvider = { today },
                savedStateHandle = savedState,
            )
            val job = backgroundScope.launch { vm.uiState.collect() }

            // Restored pre-DOB month 2026-07 is clamped to 2026-09; future date 2026-12-30 filtered out
            assertEquals(YearMonth.of(2026, 9), vm.uiState.value.displayedMonth)
            assertFalse(vm.uiState.value.canNavigatePreviousMonth)
            assertTrue(vm.uiState.value.isSelectionMode)
            assertEquals(setOf(LocalDate.of(2026, 12, 20)), vm.uiState.value.selectedDates)

            // Moving DOB forward automatically clamps displayedMonth forward
            repo.saveBabyProfile(
                BabyProfile(birthDate = LocalDate.of(2026, 11, 5), isOnboardingCompleted = true),
            )
            assertEquals(YearMonth.of(2026, 11), vm.uiState.value.displayedMonth)
            assertFalse(vm.uiState.value.canNavigatePreviousMonth)

            // Moving DOB backward re-enables previous month navigation
            repo.saveBabyProfile(
                BabyProfile(birthDate = LocalDate.of(2026, 10, 5), isOnboardingCompleted = true),
            )
            assertTrue(vm.uiState.value.canNavigatePreviousMonth)
            vm.onPreviousMonth()
            assertEquals(YearMonth.of(2026, 10), vm.uiState.value.displayedMonth)
            assertFalse(vm.uiState.value.canNavigatePreviousMonth)

            job.cancel()
        }

    @Test
    fun `CalendarViewModel stays safe when DOB is missing during upgrade`() =
        runTest(testDispatcher) {
            val repo = FakeDayOneRepository()
            repo.saveBabyProfile(BabyProfile(birthDate = null, isOnboardingCompleted = true))
            val vm = CalendarViewModel(
                repository = repo,
                resolveWeightCarryForward = resolveWeight,
                todayProvider = { today },
            )
            val job = backgroundScope.launch { vm.uiState.collect() }

            assertNull(vm.uiState.value.minNavigableMonth)
            assertTrue(vm.uiState.value.canNavigatePreviousMonth)
            vm.onPreviousMonth()
            assertEquals(YearMonth.of(2026, 11), vm.uiState.value.displayedMonth)

            job.cancel()
        }

    @Test
    fun `TimeSeriesViewModel blocks pre-birth shift and restores state from SavedStateHandle`() =
        runTest(testDispatcher) {
            val repo = FakeDayOneRepository()
            repo.saveBabyProfile(
                BabyProfile(birthDate = LocalDate.of(2026, 11, 14), isOnboardingCompleted = true),
            )
            val savedState = SavedStateHandle(
                mapOf(
                    TimeSeriesViewModel.KEY_SELECTED_METRIC to TimeSeriesMetric.HEIGHT.name,
                    TimeSeriesViewModel.KEY_SELECTED_RANGE to TimeSeriesRange.SELECTED_MONTH.name,
                    TimeSeriesViewModel.KEY_REFERENCE_MONTH to "2026-09",
                ),
            )
            val vm = TimeSeriesViewModel(
                initialReferenceMonth = YearMonth.of(2026, 12),
                repository = repo,
                buildTimeSeries = BuildTimeSeriesUseCase(),
                clock = fixedClock,
                savedStateHandle = savedState,
            )
            val job = backgroundScope.launch { vm.uiState.collect() }

            assertEquals(TimeSeriesMetric.HEIGHT, vm.uiState.value.selectedMetric)
            assertEquals(TimeSeriesRange.SELECTED_MONTH, vm.uiState.value.selectedRange)
            assertEquals(YearMonth.of(2026, 11), vm.uiState.value.referenceMonth)
            assertFalse(vm.uiState.value.canShiftPreviousMonth)

            vm.onShiftReferenceMonth(-1)
            assertEquals(YearMonth.of(2026, 11), vm.uiState.value.referenceMonth)

            vm.onShiftReferenceMonth(1)
            assertEquals(YearMonth.of(2026, 12), vm.uiState.value.referenceMonth)
            assertTrue(vm.uiState.value.canShiftPreviousMonth)

            job.cancel()
        }

    @Test
    fun `DayOneRoute encoding and decoding round-trips all routes and ignores corrupt entries`() {
        val routes = listOf(
            DayOneRoute.Welcome,
            DayOneRoute.Calendar,
            DayOneRoute.BabyProfile(isOnboarding = false, requiresBirthDateCompletion = true, sessionId = 12345L),
            DayOneRoute.DayEntry(date = LocalDate.of(2026, 12, 20), sessionId = 98765L),
            DayOneRoute.TimeSeries(referenceMonth = YearMonth.of(2026, 11)),
            DayOneRoute.DataManagement,
        )

        routes.forEach { route ->
            assertEquals(route, decodeDayOneRoute(encodeDayOneRoute(route)))
        }
        // Compatibility shim: legacy token saved by <= v1.2.8 decodes cleanly to DataManagement.
        assertEquals(DayOneRoute.DataManagement, decodeDayOneRoute("google_sheets_sync"))

        val encoded = routes.map(::encodeDayOneRoute) + listOf(
            "unknown_route",
            "day_entry|not-a-date|123",
            "time_series|bad-month",
            "baby_profile|maybe|false|1",
            "calendar|extra",
        )
        assertEquals(routes, decodeDayOneBackStack(encoded))
    }
}
