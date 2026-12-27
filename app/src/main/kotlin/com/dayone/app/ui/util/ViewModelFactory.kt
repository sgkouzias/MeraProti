package com.dayone.app.ui.util

import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras

/**
 * Creates a [ViewModelProvider.Factory] that delegates instantiation to [create].
 */
fun <VM : ViewModel> singleViewModelFactory(
    create: () -> VM,
): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
}

/**
 * Creates a [ViewModelProvider.Factory] that supplies a [SavedStateHandle] from [CreationExtras],
 * falling back to an empty handle when invoked without SavedState owners (e.g. unit/instrumented tests).
 */
fun <VM : ViewModel> savedStateViewModelFactory(
    create: (SavedStateHandle) -> VM,
): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
        val handle = if (
            extras[SAVED_STATE_REGISTRY_OWNER_KEY] != null &&
            extras[VIEW_MODEL_STORE_OWNER_KEY] != null
        ) {
            extras.createSavedStateHandle()
        } else {
            SavedStateHandle()
        }
        return create(handle) as T
    }

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        create(SavedStateHandle()) as T
}
