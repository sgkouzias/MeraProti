package com.dayone.app

import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.storage.BabyPhotoStore
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.ui.calendar.buildCalendarUiState
import com.dayone.app.ui.profile.BabyProfileViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

@OptIn(ExperimentalCoroutinesApi::class)
class BabyProfilePhotoTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `picking and saving photo persists path and cleans up unused files`() = runTest {
        val repo = FakeDayOneRepository()
        val store = FakeBabyPhotoStore()
        val vm = BabyProfileViewModel(isOnboarding = true, repository = repo, photoStore = store)

        vm.onNameChange("Μαρία")
        vm.onGenderSelect(BabyGender.GIRL)
        vm.onBirthDateSelect(LocalDate.of(2026, 12, 1))
        vm.onPhotoPicked("content://gallery/first")
        vm.onPhotoPicked("content://gallery/second")

        val secondPath = vm.uiState.value.photoPath
        assertNotNull(secondPath)
        assertTrue(store.storedPaths.contains(secondPath))

        var savedCalled = false
        vm.onSave { savedCalled = true }

        assertTrue(savedCalled)
        assertEquals(secondPath, repo.getBabyProfile()?.photoPath)
        assertEquals(setOf(secondPath), store.storedPaths)
    }

    @Test
    fun `removing photo clears persisted path and cleans up stored photos`() = runTest {
        val repo = FakeDayOneRepository()
        val store = FakeBabyPhotoStore(storedPaths = mutableSetOf("/data/files/baby_photos/existing.jpg"))
        repo.saveBabyProfile(
            BabyProfile(
                name = "Νίκος",
                gender = BabyGender.BOY,
                birthDate = LocalDate.of(2026, 12, 1),
                isOnboardingCompleted = true,
                photoPath = "/data/files/baby_photos/existing.jpg",
            ),
        )

        val vm = BabyProfileViewModel(isOnboarding = false, repository = repo, photoStore = store)
        assertEquals("/data/files/baby_photos/existing.jpg", vm.uiState.value.photoPath)

        vm.onRemovePhoto()
        assertNull(vm.uiState.value.photoPath)

        var savedCalled = false
        vm.onSave { savedCalled = true }

        assertTrue(savedCalled)
        assertNull(repo.getBabyProfile()?.photoPath)
        assertTrue(store.storedPaths.isEmpty())
    }

    @Test
    fun `discarding temporary photos removes drafts without deleting persisted photo`() = runTest {
        val persistedPath = "/data/files/baby_photos/saved.jpg"
        val repo = FakeDayOneRepository()
        val store = FakeBabyPhotoStore(storedPaths = mutableSetOf(persistedPath))
        repo.saveBabyProfile(
            BabyProfile(
                name = "Ελένη",
                gender = BabyGender.GIRL,
                isOnboardingCompleted = true,
                photoPath = persistedPath,
            ),
        )

        val vm = BabyProfileViewModel(isOnboarding = false, repository = repo, photoStore = store)
        vm.onPhotoPicked("content://gallery/draft")
        val draftPath = vm.uiState.value.photoPath
        assertNotNull(draftPath)
        assertTrue(draftPath != persistedPath)
        assertEquals(setOf(persistedPath, draftPath), store.storedPaths)

        vm.onDiscardTemporaryPhotos()

        assertEquals(setOf(persistedPath), store.storedPaths)
        assertEquals(persistedPath, repo.getBabyProfile()?.photoPath)
    }

    @Test
    fun `failed photo import shows error message and preserves prior photo path`() = runTest {
        val persistedPath = "/data/files/baby_photos/saved.jpg"
        val repo = FakeDayOneRepository()
        val store = FakeBabyPhotoStore(
            storedPaths = mutableSetOf(persistedPath),
            shouldFailImport = true,
        )
        repo.saveBabyProfile(
            BabyProfile(
                name = "Γιάννης",
                gender = BabyGender.BOY,
                isOnboardingCompleted = true,
                photoPath = persistedPath,
            ),
        )

        val vm = BabyProfileViewModel(isOnboarding = false, repository = repo, photoStore = store)
        vm.onPhotoPicked("content://gallery/corrupt")

        assertFalse(vm.uiState.value.isProcessingPhoto)
        assertEquals(persistedPath, vm.uiState.value.photoPath)
        assertNotNull(vm.uiState.value.validationError)
    }

    @Test
    fun `calendar ui state exposes baby photoPath and resets to null when removed`() {
        val resolveWeight = ResolveWeightCarryForwardUseCase()
        val month = YearMonth.of(2026, 12)
        val birthDate = LocalDate.of(2026, 12, 10)
        val photoPath = "/data/files/baby_photos/baby.jpg"

        val withPhoto = buildCalendarUiState(
            month = month,
            today = LocalDate.of(2026, 12, 14),
            records = emptyList(),
            priorWeight = null,
            babyProfile = BabyProfile(
                name = "Μαρία",
                gender = BabyGender.GIRL,
                birthDate = birthDate,
                isOnboardingCompleted = true,
                photoPath = photoPath,
            ),
            resolveWeightCarryForward = resolveWeight,
        )

        assertEquals(photoPath, withPhoto.babyProfile?.photoPath)
        assertEquals("Ημερολόγιο της Μαρίας", withPhoto.calendarSubtitle)
        assertEquals(birthDate, withPhoto.cells.single { it.isDayOne }.date)

        val withoutPhoto = buildCalendarUiState(
            month = month,
            today = LocalDate.of(2026, 12, 14),
            records = emptyList(),
            priorWeight = null,
            babyProfile = BabyProfile(
                name = "Μαρία",
                gender = BabyGender.GIRL,
                birthDate = birthDate,
                isOnboardingCompleted = true,
                photoPath = null,
            ),
            resolveWeightCarryForward = resolveWeight,
        )

        assertNull(withoutPhoto.babyProfile?.photoPath)
    }

    @Test
    fun `saving baby profile rejects names over 80 chars or with control characters`() = runTest {
        val repo = FakeDayOneRepository()
        val store = FakeBabyPhotoStore()
        val vm = BabyProfileViewModel(isOnboarding = true, repository = repo, photoStore = store)

        vm.onGenderSelect(BabyGender.GIRL)
        vm.onBirthDateSelect(LocalDate.of(2026, 12, 1))
        vm.onNameChange("Μ".repeat(81))
        var saved = false
        vm.onSave { saved = true }
        assertFalse(saved)
        assertNotNull(vm.uiState.value.validationError)

        vm.onNameChange("Μαρία\nTest")
        vm.onSave { saved = true }
        assertFalse(saved)
        assertNotNull(vm.uiState.value.validationError)

        vm.onNameChange("Μ".repeat(80))
        vm.onSave { saved = true }
        assertTrue(saved)
        assertEquals("Μ".repeat(80), repo.getBabyProfile()?.name)
    }

    @Test
    fun `refreshIfPersistedProfileChanged reloads restored profile and preserves unsaved edits when unchanged`() = runTest {
        val originalPhoto = "/data/files/baby_photos/original.jpg"
        val restoredPhoto = "/data/files/baby_photos/restored.jpg"
        val repo = FakeDayOneRepository()
        val store = FakeBabyPhotoStore(storedPaths = mutableSetOf(originalPhoto, restoredPhoto))
        val originalProfile = BabyProfile(
            name = "Μαρία",
            gender = BabyGender.GIRL,
            birthDate = LocalDate.of(2026, 12, 1),
            isOnboardingCompleted = true,
            photoPath = originalPhoto,
            recordAlertsEnabled = true,
        )
        repo.saveBabyProfile(originalProfile)

        val vm = BabyProfileViewModel(isOnboarding = false, repository = repo, photoStore = store)
        vm.onNameChange("Μαρία Προσωρινό")
        vm.onPhotoPicked("content://gallery/draft")
        val draftPhoto = vm.uiState.value.photoPath
        assertNotNull(draftPhoto)
        assertTrue(vm.uiState.value.hasUnsavedChanges)

        // Unchanged persisted profile -> keep unsaved draft intact
        vm.refreshIfPersistedProfileChanged()
        assertEquals("Μαρία Προσωρινό", vm.uiState.value.nameInput)
        assertEquals(draftPhoto, vm.uiState.value.photoPath)
        assertTrue(vm.uiState.value.hasUnsavedChanges)
        assertTrue(store.storedPaths.contains(draftPhoto))

        // External restore modifies persisted profile -> reload restored values and clear temp draft
        val restoredProfile = BabyProfile(
            name = "Νίκος",
            gender = BabyGender.BOY,
            birthDate = LocalDate.of(2026, 11, 20),
            isOnboardingCompleted = true,
            photoPath = restoredPhoto,
            recordAlertsEnabled = false,
        )
        repo.saveBabyProfile(restoredProfile)

        vm.refreshIfPersistedProfileChanged()
        assertEquals("Νίκος", vm.uiState.value.nameInput)
        assertEquals(BabyGender.BOY, vm.uiState.value.selectedGender)
        assertEquals(LocalDate.of(2026, 11, 20), vm.uiState.value.birthDate)
        assertEquals(restoredPhoto, vm.uiState.value.photoPath)
        assertFalse(vm.uiState.value.recordAlertsEnabled)
        assertFalse(vm.uiState.value.hasUnsavedChanges)
        assertFalse(store.storedPaths.contains(draftPhoto))
        assertTrue(store.storedPaths.contains(restoredPhoto))
    }
}

private class FakeBabyPhotoStore(
    val storedPaths: MutableSet<String> = mutableSetOf(),
    private val shouldFailImport: Boolean = false,
) : BabyPhotoStore {

    private var counter = 1

    override suspend fun importPhoto(sourceUriString: String): Result<String> {
        if (shouldFailImport) {
            return Result.failure(IllegalStateException("Import failed"))
        }
        val path = "/data/files/baby_photos/imported_${counter++}.jpg"
        storedPaths.add(path)
        return Result.success(path)
    }

    override suspend fun deletePhoto(photoPath: String) {
        storedPaths.remove(photoPath)
    }

    override suspend fun cleanupUnusedPhotos(activePhotoPath: String?) {
        storedPaths.retainAll { it == activePhotoPath }
    }

    override suspend fun deleteAllPhotos() {
        storedPaths.clear()
    }
}
