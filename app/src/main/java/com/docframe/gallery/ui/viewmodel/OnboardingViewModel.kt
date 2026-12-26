package com.docframe.gallery.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.docframe.gallery.data.local.prefs.PreferencesRepository
import com.docframe.gallery.data.repository.PhotoRepository
import com.docframe.gallery.domain.model.FolderConnection
import com.docframe.gallery.domain.model.PhotoSource
import com.docframe.gallery.domain.model.SyncMode
import com.docframe.gallery.worker.SyncWorkScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class OnboardingUiState(
    val step: Int = 0,
    val selectedSyncMode: SyncMode = SyncMode.AUTO_SAVE,
    val folderStates: Map<PhotoSource, FolderConnection> = emptyMap(),
    val isConnecting: Boolean = false
) {
    val hasConnectedFolder: Boolean
        get() = folderStates.values.any { it.isConnected }
}

class OnboardingViewModel(
    private val photoRepository: PhotoRepository,
    private val preferencesRepository: PreferencesRepository,
    private val syncWorkScheduler: SyncWorkScheduler
) : ViewModel() {

    private val _step = MutableStateFlow(0)
    private val _selectedSyncMode = MutableStateFlow(SyncMode.AUTO_SAVE)
    private val _isConnecting = MutableStateFlow(false)

    val uiState: StateFlow<OnboardingUiState> = combine(
        _step,
        _selectedSyncMode,
        photoRepository.folderStates,
        _isConnecting
    ) { step, mode, folders, connecting ->
        OnboardingUiState(
            step = step,
            selectedSyncMode = mode,
            folderStates = folders,
            isConnecting = connecting
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = OnboardingUiState()
    )

    fun goToStep(step: Int) {
        _step.value = step.coerceIn(0, 1)
    }

    fun selectSyncMode(mode: SyncMode) {
        _selectedSyncMode.value = mode
    }

    fun connectFolder(source: PhotoSource, treeUri: Uri) {
        viewModelScope.launch {
            _isConnecting.value = true
            try {
                photoRepository.connectFolder(source, treeUri)
            } finally {
                _isConnecting.value = false
            }
        }
    }

    fun startWithDemoPhotos(onComplete: () -> Unit) {
        viewModelScope.launch {
            _isConnecting.value = true
            try {
                photoRepository.enableDemoMode()
                preferencesRepository.setSyncMode(SyncMode.MANUAL)
                preferencesRepository.setOnboardingCompleted(true)
                onComplete()
            } finally {
                _isConnecting.value = false
            }
        }
    }

    fun completeOnboarding(onComplete: () -> Unit) {
        viewModelScope.launch {
            preferencesRepository.setSyncMode(_selectedSyncMode.value)
            preferencesRepository.setOnboardingCompleted(true)
            syncWorkScheduler.applySchedule(preferencesRepository.getCurrent())
            onComplete()
        }
    }

    class Factory(
        private val photoRepository: PhotoRepository,
        private val preferencesRepository: PreferencesRepository,
        private val syncWorkScheduler: SyncWorkScheduler
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return OnboardingViewModel(
                photoRepository,
                preferencesRepository,
                syncWorkScheduler
            ) as T
        }
    }
}
