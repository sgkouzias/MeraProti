package com.dayone.app.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dayone.app.domain.formatter.BabyTitleFormatter
import com.dayone.app.domain.formatter.normalizeWhitespace
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.repository.DayOneRepository
import com.dayone.app.domain.storage.BabyPhotoStore
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.domain.validation.ValidationError
import com.dayone.app.domain.validation.ValidationResult
import com.dayone.app.ui.util.GreekFormatters
import com.dayone.app.ui.util.singleViewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate

/** Immutable UI state for [BabyProfileScreen], including draft validation and unsaved tracking. */
data class BabyProfileUiState(
    val nameInput: String = "",
    val selectedGender: BabyGender? = null,
    val birthDate: LocalDate? = null,
    val photoPath: String? = null,
    val recordAlertsEnabled: Boolean = true,
    val isOnboarding: Boolean = false,
    val requiresBirthDateCompletion: Boolean = isOnboarding,
    val maxSelectableDate: LocalDate = LocalDate.now(),
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isProcessingPhoto: Boolean = false,
    val hasUnsavedChanges: Boolean = false,
    val validationError: String? = null,
) {
    val previewTitle: String
        get() = BabyTitleFormatter.formatCalendarTitle(nameInput, selectedGender)
}

/**
 * Manages baby profile onboarding and editing, temporary photo imports, mandatory birth date
 * completion (including upgrade gate), and `hasUnsavedChanges`.
 */
class BabyProfileViewModel(
    isOnboarding: Boolean,
    private val repository: DayOneRepository,
    private val photoStore: BabyPhotoStore,
    private val requiresBirthDateCompletion: Boolean = isOnboarding,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModel() {

    private val validator = DayOneValidator(clock)

    private val _uiState = MutableStateFlow(
        BabyProfileUiState(
            isOnboarding = isOnboarding,
            requiresBirthDateCompletion = requiresBirthDateCompletion,
            maxSelectableDate = LocalDate.now(clock),
        ),
    )
    val uiState: StateFlow<BabyProfileUiState> = _uiState.asStateFlow()

    private data class ProfileSnapshot(
        val normalizedName: String,
        val gender: BabyGender?,
        val birthDate: LocalDate?,
        val photoPath: String?,
        val recordAlertsEnabled: Boolean,
    )

    private var persistedPhotoPath: String? = null
    private var persistedSnapshot: ProfileSnapshot? = null
    private var hasCompletedOnboardingSave: Boolean = !isOnboarding && !requiresBirthDateCompletion
    private val temporaryImportedPaths = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            val existing = repository.getBabyProfile()
            val normalizedName = normalizeWhitespace(existing?.name.orEmpty()).orEmpty()
            val cleanPhotoPath = existing?.photoPath?.takeIf { it.isNotBlank() }
            val alertsEnabled = existing?.recordAlertsEnabled ?: true
            persistedPhotoPath = cleanPhotoPath
            persistedSnapshot = ProfileSnapshot(
                normalizedName = normalizedName,
                gender = existing?.gender,
                birthDate = existing?.birthDate,
                photoPath = cleanPhotoPath,
                recordAlertsEnabled = alertsEnabled,
            )
            _uiState.update { current ->
                val updated = current.copy(
                    nameInput = existing?.name.orEmpty(),
                    selectedGender = existing?.gender,
                    birthDate = existing?.birthDate,
                    photoPath = cleanPhotoPath,
                    recordAlertsEnabled = alertsEnabled,
                    isLoading = false,
                )
                updated.copy(hasUnsavedChanges = computeHasUnsavedChanges(updated))
            }
        }
    }

    private fun computeHasUnsavedChanges(state: BabyProfileUiState): Boolean {
        if (!hasCompletedOnboardingSave) return true
        if (state.requiresBirthDateCompletion && state.birthDate == null) return true
        val snapshot = persistedSnapshot ?: return true
        return normalizeWhitespace(state.nameInput).orEmpty() != snapshot.normalizedName ||
            state.selectedGender != snapshot.gender ||
            state.birthDate != snapshot.birthDate ||
            state.photoPath?.takeIf { it.isNotBlank() } != snapshot.photoPath ||
            state.recordAlertsEnabled != snapshot.recordAlertsEnabled
    }

    private fun updateProfileDraft(transform: (BabyProfileUiState) -> BabyProfileUiState) {
        _uiState.update { current ->
            val updated = transform(current)
            updated.copy(hasUnsavedChanges = computeHasUnsavedChanges(updated))
        }
    }

    fun onNameChange(value: String) {
        updateProfileDraft { it.copy(nameInput = value, validationError = null) }
    }

    fun onGenderSelect(gender: BabyGender) {
        updateProfileDraft { it.copy(selectedGender = gender, validationError = null) }
    }

    fun onBirthDateSelect(date: LocalDate) {
        val today = LocalDate.now(clock)
        if (validator.isFutureDate(date, today)) {
            _uiState.update {
                it.copy(
                    maxSelectableDate = today,
                    validationError = GreekFormatters.validationErrorMessage(
                        ValidationError.FUTURE_BIRTH_DATE_NOT_ALLOWED,
                    ),
                )
            }
            return
        }
        updateProfileDraft {
            it.copy(
                birthDate = date,
                maxSelectableDate = today,
                validationError = null,
            )
        }
    }

    fun onClearBirthDate() {
        updateProfileDraft {
            it.copy(
                birthDate = null,
                validationError = GreekFormatters.validationErrorMessage(
                    ValidationError.BIRTH_DATE_REQUIRED,
                ),
            )
        }
    }

    fun onPhotoPicked(uriString: String) {
        if (_uiState.value.isProcessingPhoto || _uiState.value.isSaving) return

        _uiState.update { it.copy(isProcessingPhoto = true, validationError = null) }
        viewModelScope.launch {
            val result = photoStore.importPhoto(uriString)
            result.fold(
                onSuccess = { importedPath ->
                    temporaryImportedPaths.add(importedPath)
                    updateProfileDraft {
                        it.copy(
                            photoPath = importedPath,
                            isProcessingPhoto = false,
                            validationError = null,
                        )
                    }
                },
                onFailure = {
                    _uiState.update {
                        it.copy(
                            isProcessingPhoto = false,
                            validationError = "Δεν ήταν δυνατή η φόρτωση της φωτογραφίας. Δοκιμάστε άλλη εικόνα.",
                        )
                    }
                },
            )
        }
    }

    fun onRemovePhoto() {
        updateProfileDraft { it.copy(photoPath = null, validationError = null) }
    }

    fun onToggleRecordAlerts(enabled: Boolean) {
        if (!_uiState.value.isOnboarding) {
            persistedSnapshot = persistedSnapshot?.copy(recordAlertsEnabled = enabled)
            updateProfileDraft { it.copy(recordAlertsEnabled = enabled) }
            viewModelScope.launch {
                val existing = repository.getBabyProfile()
                val updated = (existing ?: BabyProfile(isOnboardingCompleted = true)).copy(
                    recordAlertsEnabled = enabled,
                )
                repository.saveBabyProfile(updated)
            }
        } else {
            updateProfileDraft { it.copy(recordAlertsEnabled = enabled) }
        }
    }

    fun refreshIfPersistedProfileChanged() {
        viewModelScope.launch {
            val existing = repository.getBabyProfile()
            val normalizedName = normalizeWhitespace(existing?.name.orEmpty()).orEmpty()
            val cleanPhotoPath = existing?.photoPath?.takeIf { it.isNotBlank() }
            val alertsEnabled = existing?.recordAlertsEnabled ?: true
            val latestSnapshot = ProfileSnapshot(
                normalizedName = normalizedName,
                gender = existing?.gender,
                birthDate = existing?.birthDate,
                photoPath = cleanPhotoPath,
                recordAlertsEnabled = alertsEnabled,
            )
            val previousSnapshot = persistedSnapshot ?: return@launch
            if (latestSnapshot == previousSnapshot) return@launch

            persistedPhotoPath = cleanPhotoPath
            persistedSnapshot = latestSnapshot
            deleteTemporaryPhotos()
            _uiState.update { current ->
                val updated = current.copy(
                    nameInput = existing?.name.orEmpty(),
                    selectedGender = existing?.gender,
                    birthDate = existing?.birthDate,
                    photoPath = cleanPhotoPath,
                    recordAlertsEnabled = alertsEnabled,
                    isLoading = false,
                    validationError = null,
                )
                updated.copy(hasUnsavedChanges = computeHasUnsavedChanges(updated))
            }
        }
    }

    fun onDiscardTemporaryPhotos() {
        if (temporaryImportedPaths.isEmpty()) return
        viewModelScope.launch {
            deleteTemporaryPhotos()
        }
    }

    private suspend fun deleteTemporaryPhotos() {
        val toDelete = temporaryImportedPaths.filter { it != persistedPhotoPath }
        temporaryImportedPaths.clear()
        toDelete.forEach { path ->
            photoStore.deletePhoto(path)
        }
    }

    fun onSave(onSaved: () -> Unit) {
        val current = _uiState.value
        if (current.isSaving || current.isProcessingPhoto) return

        val today = LocalDate.now(clock)
        val birthDateValidation = validator.validateBirthDate(current.birthDate, today)
        if (birthDateValidation is ValidationResult.Invalid) {
            _uiState.update {
                it.copy(
                    maxSelectableDate = today,
                    validationError = GreekFormatters.validationErrorMessage(birthDateValidation.reason),
                )
            }
            return
        }

        val nameValidation = validator.validateBabyName(current.nameInput)
        if (nameValidation is ValidationResult.Invalid) {
            _uiState.update {
                it.copy(
                    validationError = GreekFormatters.validationErrorMessage(nameValidation.reason),
                )
            }
            return
        }

        val trimmedName = normalizeWhitespace(current.nameInput).orEmpty()
        if (trimmedName.isNotBlank() && current.selectedGender == null) {
            _uiState.update {
                it.copy(
                    validationError = "Επιλέξτε φύλο (Αγόρι ή Κορίτσι) ώστε ο τίτλος να εμφανίζεται σωστά.",
                )
            }
            return
        }

        _uiState.update { it.copy(isSaving = true, validationError = null) }
        viewModelScope.launch {
            val savedPhotoPath = current.photoPath?.takeIf { it.isNotBlank() }
            repository.saveBabyProfile(
                BabyProfile(
                    name = trimmedName,
                    gender = current.selectedGender,
                    birthDate = current.birthDate,
                    isOnboardingCompleted = true,
                    photoPath = savedPhotoPath,
                    recordAlertsEnabled = current.recordAlertsEnabled,
                ),
            )
            photoStore.cleanupUnusedPhotos(savedPhotoPath)
            persistedPhotoPath = savedPhotoPath
            persistedSnapshot = ProfileSnapshot(
                normalizedName = trimmedName,
                gender = current.selectedGender,
                birthDate = current.birthDate,
                photoPath = savedPhotoPath,
                recordAlertsEnabled = current.recordAlertsEnabled,
            )
            hasCompletedOnboardingSave = true
            temporaryImportedPaths.clear()
            updateProfileDraft {
                it.copy(
                    isSaving = false,
                    requiresBirthDateCompletion = false,
                )
            }
            onSaved()
        }
    }

    fun onSkipOnboarding(onSkipped: () -> Unit) {
        val current = _uiState.value
        if (current.isSaving || current.isProcessingPhoto) return

        val birthDateValidation = validator.validateBirthDate(current.birthDate, LocalDate.now(clock))
        if (birthDateValidation is ValidationResult.Invalid) {
            _uiState.update {
                it.copy(
                    validationError = GreekFormatters.validationErrorMessage(birthDateValidation.reason),
                )
            }
            return
        }

        _uiState.update { it.copy(isSaving = true, validationError = null) }
        viewModelScope.launch {
            deleteTemporaryPhotos()

            val existing = repository.getBabyProfile()
            val profileToSave = (existing ?: BabyProfile()).copy(
                birthDate = current.birthDate,
                isOnboardingCompleted = true,
            )
            repository.saveBabyProfile(profileToSave)
            hasCompletedOnboardingSave = true
            _uiState.update {
                it.copy(
                    isSaving = false,
                    requiresBirthDateCompletion = false,
                )
            }
            onSkipped()
        }
    }

    companion object {
        fun factory(
            isOnboarding: Boolean,
            repository: DayOneRepository,
            photoStore: BabyPhotoStore,
            requiresBirthDateCompletion: Boolean = isOnboarding,
            clock: Clock = Clock.systemDefaultZone(),
        ): ViewModelProvider.Factory = singleViewModelFactory {
            BabyProfileViewModel(
                isOnboarding = isOnboarding,
                repository = repository,
                photoStore = photoStore,
                requiresBirthDateCompletion = requiresBirthDateCompletion,
                clock = clock,
            )
        }
    }
}
