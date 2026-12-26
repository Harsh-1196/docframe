package com.docframe.gallery.ui.viewmodel

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.docframe.gallery.data.local.prefs.PreferencesRepository
import com.docframe.gallery.data.repository.PhotoRepository
import com.docframe.gallery.domain.model.ConnectionStatus
import com.docframe.gallery.domain.model.DocumentPhoto
import com.docframe.gallery.domain.model.ExportProgress
import com.docframe.gallery.domain.model.FolderConnection
import com.docframe.gallery.domain.model.PhotoSource
import com.docframe.gallery.domain.model.SaveStatusFilter
import com.docframe.gallery.domain.model.SourceFilter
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

@Immutable
data class GalleryUiState(
    val photos: List<DocumentPhoto> = emptyList(),
    val allPhotos: List<DocumentPhoto> = emptyList(),
    val statusFilter: SaveStatusFilter = SaveStatusFilter.ALL,
    val sourceFilter: SourceFilter = SourceFilter.ALL,
    val allCount: Int = 0,
    val unsavedCount: Int = 0,
    val savedCount: Int = 0,
    val isScanning: Boolean = false,
    val exportProgress: ExportProgress = ExportProgress(),
    val selectedKeys: Set<String> = emptySet(),
    val folderStates: Map<PhotoSource, FolderConnection> = emptyMap(),
    val demoModeEnabled: Boolean = false
) {
    val isMultiSelectActive: Boolean
        get() = selectedKeys.isNotEmpty()

    val revokedSources: List<PhotoSource>
        get() = folderStates.values
            .filter { it.status == ConnectionStatus.PERMISSION_REVOKED }
            .map { it.source }

    val hasAnyConnectedFolder: Boolean
        get() = folderStates.values.any { it.status == ConnectionStatus.CONNECTED }
}

private data class FilterSelection(
    val status: SaveStatusFilter = SaveStatusFilter.ALL,
    val source: SourceFilter = SourceFilter.ALL,
    val selectedKeys: Set<String> = emptySet(),
    val isScanning: Boolean = false,
    val exportProgress: ExportProgress = ExportProgress()
)

class GalleryViewModel(
    private val photoRepository: PhotoRepository,
    private val preferencesRepository: PreferencesRepository,
    private val syncWorkScheduler: SyncWorkScheduler,
    private val notificationHelper: SyncNotificationHelper
) : ViewModel() {

    private val _filterState = MutableStateFlow(FilterSelection())
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val uiState: StateFlow<GalleryUiState> = combine(
        photoRepository.observePhotos(),
        photoRepository.folderStates,
        preferencesRepository.preferencesFlow,
        _filterState
    ) { allPhotos, folderStates, prefs, filter ->
        val sourceFiltered = when (filter.source) {
            SourceFilter.ALL -> allPhotos
            SourceFilter.STANDARD -> allPhotos.filter { it.source == PhotoSource.STANDARD }
            SourceFilter.BUSINESS -> allPhotos.filter { it.source == PhotoSource.BUSINESS }
        }
        val filtered = when (filter.status) {
            SaveStatusFilter.ALL -> sourceFiltered
            SaveStatusFilter.UNSAVED -> sourceFiltered.filter { !it.isSaved }
            SaveStatusFilter.SAVED -> sourceFiltered.filter { it.isSaved }
        }
        val unsavedCount = allPhotos.count { !it.isSaved }
        val savedCount = allPhotos.size - unsavedCount

        // Prune any selection keys whose photo was removed
        val validKeys = allPhotos.mapTo(HashSet(allPhotos.size)) { it.stableKey }
        val cleanedSelection = filter.selectedKeys.intersect(validKeys)

        GalleryUiState(
            photos = filtered,
            allPhotos = allPhotos,
            statusFilter = filter.status,
            sourceFilter = filter.source,
            allCount = allPhotos.size,
            unsavedCount = unsavedCount,
            savedCount = savedCount,
            isScanning = filter.isScanning,
            exportProgress = filter.exportProgress,
            selectedKeys = cleanedSelection,
            folderStates = folderStates,
            demoModeEnabled = prefs.demoModeEnabled
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = GalleryUiState()
    )

    init {
        // Render Room cache immediately; run background SAF diff scan without blocking UI
        refreshFolders(silentIfNoFolders = true)
    }

    fun refreshFolders(silentIfNoFolders: Boolean = false) {
        if (_filterState.value.isScanning) return
        viewModelScope.launch {
            _filterState.value = _filterState.value.copy(isScanning = true)
            try {
                photoRepository.refreshFolderConnectionStates()
                val summary = photoRepository.syncConnectedFolders()
                if (summary.revokedSources.isNotEmpty()) {
                    val names = summary.revokedSources.joinToString(" & ") { it.label }
                    _messages.tryEmit("Folder access expired for $names. Tap Reconnect.")
                } else if (summary.errors.isNotEmpty()) {
                    _messages.tryEmit(summary.errors.first())
                } else if (!silentIfNoFolders && summary.scannedSources > 0) {
                    val changeMsg = if (summary.addedOrUpdated > 0) {
                        "Found ${summary.addedOrUpdated} new/updated photo${if (summary.addedOrUpdated == 1) "" else "s"}."
                    } else {
                        "Gallery is up to date."
                    }
                    _messages.tryEmit(changeMsg)
                }
            } finally {
                _filterState.value = _filterState.value.copy(isScanning = false)
            }
        }
    }

    fun setStatusFilter(filter: SaveStatusFilter) {
        _filterState.value = _filterState.value.copy(status = filter)
    }

    fun setSourceFilter(filter: SourceFilter) {
        _filterState.value = _filterState.value.copy(source = filter)
    }

    fun toggleSelection(stableKey: String) {
        val current = _filterState.value.selectedKeys
        val updated = if (stableKey in current) current - stableKey else current + stableKey
        _filterState.value = _filterState.value.copy(selectedKeys = updated)
    }

    fun selectAllVisible() {
        val keys = uiState.value.photos.map { it.stableKey }.toSet()
        _filterState.value = _filterState.value.copy(selectedKeys = keys)
    }

    fun clearSelection() {
        _filterState.value = _filterState.value.copy(selectedKeys = emptySet())
    }

    fun saveAllUnsaved() {
        if (_filterState.value.exportProgress.isRunning) return
        viewModelScope.launch {
            val result = photoRepository.exportAllUnsaved(
                includeDemo = true,
                onProgress = { progress ->
                    _filterState.value = _filterState.value.copy(exportProgress = progress)
                }
            )
            emitExportSummary(result.savedCount, result.skippedCount, result.failedCount, result.stoppedForLowStorage)
            if (!result.stoppedForLowStorage) {
                notificationHelper.cancelQuickSaveNotification()
                preferencesRepository.setLastNotifiedSignature(null)
            }
        }
    }

    fun saveSelected() {
        if (_filterState.value.exportProgress.isRunning) return
        val keys = _filterState.value.selectedKeys
        if (keys.isEmpty()) return
        val targetPhotos = uiState.value.allPhotos.filter { it.stableKey in keys && !it.isSaved }
        clearSelection()
        if (targetPhotos.isEmpty()) {
            _messages.tryEmit("Selected photos are already saved in your Gallery.")
            return
        }
        viewModelScope.launch {
            val result = photoRepository.exportPhotos(
                photos = targetPhotos,
                onProgress = { progress ->
                    _filterState.value = _filterState.value.copy(exportProgress = progress)
                }
            )
            emitExportSummary(result.savedCount, result.skippedCount, result.failedCount, result.stoppedForLowStorage)
        }
    }

    fun saveSinglePhoto(photo: DocumentPhoto) {
        if (_filterState.value.exportProgress.isRunning) return
        if (photo.isSaved) {
            _messages.tryEmit("Already saved in Pictures/DocPhotoGallery.")
            return
        }
        viewModelScope.launch {
            val result = photoRepository.exportPhotos(
                photos = listOf(photo),
                onProgress = { progress ->
                    _filterState.value = _filterState.value.copy(exportProgress = progress)
                }
            )
            when {
                result.stoppedForLowStorage ->
                    _messages.tryEmit("Storage is critically low. Free up space and retry.")
                result.savedCount > 0 ->
                    _messages.tryEmit("Saved to Pictures/DocPhotoGallery.")
                result.skippedCount > 0 ->
                    _messages.tryEmit("Already saved in Gallery.")
                else ->
                    _messages.tryEmit("Couldn't save photo. Check folder access.")
            }
        }
    }

    fun connectFolder(source: PhotoSource, treeUri: Uri) {
        viewModelScope.launch {
            _filterState.value = _filterState.value.copy(isScanning = true)
            try {
                photoRepository.connectFolder(source, treeUri)
                syncWorkScheduler.applySchedule(preferencesRepository.getCurrent())
                _messages.tryEmit("${source.label} folder connected.")
            } finally {
                _filterState.value = _filterState.value.copy(isScanning = false)
            }
        }
    }

    fun enableDemoMode() {
        viewModelScope.launch {
            photoRepository.enableDemoMode()
            _messages.tryEmit("Sample photos loaded. Try zooming, sharing, or saving.")
        }
    }

    fun disableDemoMode() {
        viewModelScope.launch {
            photoRepository.disableDemoMode()
            _messages.tryEmit("Sample photos removed.")
        }
    }

    private fun emitExportSummary(
        saved: Int,
        skipped: Int,
        failed: Int,
        lowStorage: Boolean
    ) {
        val message = when {
            lowStorage && saved > 0 ->
                "Saved $saved photos, paused due to low storage."
            lowStorage ->
                "Storage is critically low. Free up space before saving."
            saved > 0 && failed > 0 ->
                "Saved $saved photos ($failed couldn't be exported)."
            saved == 1 ->
                "Saved 1 photo to Pictures/DocPhotoGallery."
            saved > 1 ->
                "Saved $saved photos to Pictures/DocPhotoGallery."
            skipped > 0 ->
                "All selected photos were already saved."
            failed > 0 ->
                "Could not save $failed photo${if (failed == 1) "" else "s"}."
            else -> "No unsaved photos found."
        }
        _messages.tryEmit(message)
    }

    class Factory(
        private val photoRepository: PhotoRepository,
        private val preferencesRepository: PreferencesRepository,
        private val syncWorkScheduler: SyncWorkScheduler,
        private val notificationHelper: SyncNotificationHelper
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return GalleryViewModel(
                photoRepository,
                preferencesRepository,
                syncWorkScheduler,
                notificationHelper
            ) as T
        }
    }
}
