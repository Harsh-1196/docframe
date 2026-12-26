package com.docframe.gallery.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.docframe.gallery.data.local.prefs.PreferencesRepository
import com.docframe.gallery.data.local.prefs.UserPreferences
import com.docframe.gallery.data.repository.PhotoRepository
import com.docframe.gallery.domain.model.FolderConnection
import com.docframe.gallery.domain.model.PhotoSource
import com.docframe.gallery.domain.model.SyncMode
import com.docframe.gallery.worker.SyncNotificationHelper
import com.docframe.gallery.worker.SyncWorkScheduler
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val preferences: UserPreferences = UserPreferences(),
    val folderStates: Map<PhotoSource, FolderConnection> = emptyMap(),
    val cacheSizeBytes: Long = 0L,
    val isBusy: Boolean = false
)

class SettingsViewModel(
    private val photoRepository: PhotoRepository,
    private val preferencesRepository: PreferencesRepository,
    private val syncWorkScheduler: SyncWorkScheduler,
    private val notificationHelper: SyncNotificationHelper
) : ViewModel() {

    private val _cacheSizeBytes = MutableStateFlow(0L)
    private val _isBusy = MutableStateFlow(false)
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val uiState: StateFlow<SettingsUiState> = combine(
        preferencesRepository.preferencesFlow,
        photoRepository.folderStates,
        _cacheSizeBytes,
        _isBusy
    ) { prefs, folders, cacheBytes, busy ->
        SettingsUiState(
            preferences = prefs,
            folderStates = folders,
            cacheSizeBytes = cacheBytes,
            isBusy = busy
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState()
    )

    init {
        refreshCacheSize()
        viewModelScope.launch { photoRepository.refreshFolderConnectionStates() }
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            _cacheSizeBytes.value = photoRepository.computeThumbnailCacheBytes()
        }
    }

    fun connectFolder(source: PhotoSource, treeUri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                photoRepository.connectFolder(source, treeUri)
                syncWorkScheduler.applySchedule(preferencesRepository.getCurrent())
                _messages.tryEmit("${source.label} folder linked.")
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun disconnectFolder(source: PhotoSource) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                photoRepository.disconnectFolder(source)
                syncWorkScheduler.applySchedule(preferencesRepository.getCurrent())
                _messages.tryEmit("${source.label} folder disconnected.")
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun setSyncMode(mode: SyncMode) {
        viewModelScope.launch {
            preferencesRepository.setSyncMode(mode)
            val updated = preferencesRepository.getCurrent()
            syncWorkScheduler.applySchedule(updated)
            if (mode != SyncMode.QUICK_SAVE_NOTIFICATION) {
                notificationHelper.cancelQuickSaveNotification()
                preferencesRepository.setLastNotifiedSignature(null)
            }
            _messages.tryEmit("Sync mode updated to ${mode.title}.")
        }
    }

    fun triggerManualSync() {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val summary = photoRepository.syncConnectedFolders()
                if (summary.revokedSources.isNotEmpty()) {
                    _messages.tryEmit("Permission expired. Please reconnect your folder.")
                } else {
                    _messages.tryEmit(
                        if (summary.addedOrUpdated > 0) {
                            "Found ${summary.addedOrUpdated} new/updated photos."
                        } else {
                            "All linked folders are up to date."
                        }
                    )
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun clearThumbnailCache() {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                photoRepository.clearThumbnailCache()
                _cacheSizeBytes.value = photoRepository.computeThumbnailCacheBytes()
                _messages.tryEmit("Thumbnail cache cleared.")
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun toggleDemoMode(enabled: Boolean) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                if (enabled) {
                    photoRepository.enableDemoMode()
                    _messages.tryEmit("Sample photos added to your gallery.")
                } else {
                    photoRepository.disableDemoMode()
                    _messages.tryEmit("Sample photos removed.")
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    class Factory(
        private val photoRepository: PhotoRepository,
        private val preferencesRepository: PreferencesRepository,
        private val syncWorkScheduler: SyncWorkScheduler,
        private val notificationHelper: SyncNotificationHelper
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(
                photoRepository,
                preferencesRepository,
                syncWorkScheduler,
                notificationHelper
            ) as T
        }
    }
}
