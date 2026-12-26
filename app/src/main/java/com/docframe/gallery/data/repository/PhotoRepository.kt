package com.docframe.gallery.data.repository

import android.content.Context
import android.net.Uri
import coil3.SingletonImageLoader
import com.docframe.gallery.data.demo.DemoPhotoManager
import com.docframe.gallery.data.export.ExportResult
import com.docframe.gallery.data.export.MediaStoreExporter
import com.docframe.gallery.data.local.db.AppDatabase
import com.docframe.gallery.data.local.db.ExportedPhotoEntity
import com.docframe.gallery.data.local.db.PhotoEntity
import com.docframe.gallery.data.local.prefs.PreferencesRepository
import com.docframe.gallery.data.saf.SafConstants
import com.docframe.gallery.data.saf.SafDocumentScanner
import com.docframe.gallery.data.saf.ScanResult
import com.docframe.gallery.domain.model.BatchExportResult
import com.docframe.gallery.domain.model.ConnectionStatus
import com.docframe.gallery.domain.model.DocumentPhoto
import com.docframe.gallery.domain.model.ExportProgress
import com.docframe.gallery.domain.model.FolderConnection
import com.docframe.gallery.domain.model.PhotoSource
import com.docframe.gallery.domain.util.SyncDiffCalculator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

data class SyncSummary(
    val scannedSources: Int = 0,
    val addedOrUpdated: Int = 0,
    val removed: Int = 0,
    val revokedSources: List<PhotoSource> = emptyList(),
    val errors: List<String> = emptyList()
)

class PhotoRepository(
    private val context: Context,
    private val database: AppDatabase,
    private val preferencesRepository: PreferencesRepository,
    private val scanner: SafDocumentScanner,
    private val exporter: MediaStoreExporter,
    private val demoPhotoManager: DemoPhotoManager
) {
    private val photoDao = database.photoDao()
    private val exportedPhotoDao = database.exportedPhotoDao()
    private val exportMutex = Mutex()
    private val syncMutex = Mutex()

    private val _folderStates = MutableStateFlow(
        mapOf(
            PhotoSource.STANDARD to FolderConnection(PhotoSource.STANDARD),
            PhotoSource.BUSINESS to FolderConnection(PhotoSource.BUSINESS)
        )
    )
    val folderStates: StateFlow<Map<PhotoSource, FolderConnection>> = _folderStates.asStateFlow()

    companion object {
        // Stay comfortably below SQLite's 999 bind parameter limit
        private const val DELETE_CHUNK_SIZE = 500
        const val THUMB_CACHE_DIR_NAME = "docframe_thumbs"
    }

    /** Cold-start instant stream straight from Room cache. */
    fun observePhotos(): Flow<List<DocumentPhoto>> =
        photoDao.observeAllPhotos().map { rows -> rows.map { it.toDomain() } }

    suspend fun refreshFolderConnectionStates() = withContext(Dispatchers.IO) {
        val prefs = preferencesRepository.getCurrent()
        val updated = LinkedHashMap<PhotoSource, FolderConnection>()
        for (source in listOf(PhotoSource.STANDARD, PhotoSource.BUSINESS)) {
            val uriStr = prefs.treeUriFor(source)
            val status = if (uriStr.isNullOrBlank()) {
                ConnectionStatus.NOT_CONNECTED
            } else {
                val uri = Uri.parse(uriStr)
                if (SafConstants.hasPersistedReadPermission(context.contentResolver, uri)) {
                    ConnectionStatus.CONNECTED
                } else {
                    ConnectionStatus.PERMISSION_REVOKED
                }
            }
            updated[source] = FolderConnection(source = source, treeUri = uriStr, status = status)
        }
        _folderStates.value = updated
    }

    suspend fun connectFolder(source: PhotoSource, treeUri: Uri): Boolean =
        withContext(Dispatchers.IO) {
            if (!source.isRealFolder) return@withContext false
            val previousUriStr = preferencesRepository.getCurrent().treeUriFor(source)

            val savedUriStr = treeUri.toString()
            preferencesRepository.setFolderTreeUri(source, savedUriStr)

            // Release old URI permission if user switched to a different folder
            if (!previousUriStr.isNullOrBlank() && previousUriStr != savedUriStr) {
                SafConstants.releasePersistedReadPermissionSafely(
                    context.contentResolver,
                    Uri.parse(previousUriStr)
                )
                photoDao.deleteAllBySource(source.name)
            }

            refreshFolderConnectionStates()
            syncSingleFolder(source)
            true
        }

    suspend fun disconnectFolder(source: PhotoSource) = withContext(Dispatchers.IO) {
        if (!source.isRealFolder) return@withContext
        val uriStr = preferencesRepository.getCurrent().treeUriFor(source)
        if (!uriStr.isNullOrBlank()) {
            SafConstants.releasePersistedReadPermissionSafely(
                context.contentResolver,
                Uri.parse(uriStr)
            )
        }
        preferencesRepository.setFolderTreeUri(source, null)
        photoDao.deleteAllBySource(source.name)
        refreshFolderConnectionStates()
    }

    suspend fun syncConnectedFolders(): SyncSummary = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            refreshFolderConnectionStates()
            val prefs = preferencesRepository.getCurrent()

            var scannedSources = 0
            var totalUpserted = 0
            var totalRemoved = 0
            val revoked = ArrayList<PhotoSource>()
            val errors = ArrayList<String>()

            for (source in listOf(PhotoSource.STANDARD, PhotoSource.BUSINESS)) {
                val uriStr = prefs.treeUriFor(source) ?: continue
                scannedSources++
                val outcome = scanAndDiffSource(source, Uri.parse(uriStr))
                totalUpserted += outcome.addedOrUpdated
                totalRemoved += outcome.removed
                revoked.addAll(outcome.revokedSources)
                errors.addAll(outcome.errors)
            }

            if (scannedSources > 0) {
                preferencesRepository.setLastScanTimestamp(System.currentTimeMillis())
            }

            SyncSummary(
                scannedSources = scannedSources,
                addedOrUpdated = totalUpserted,
                removed = totalRemoved,
                revokedSources = revoked,
                errors = errors
            )
        }
    }

    private suspend fun syncSingleFolder(source: PhotoSource): SyncSummary = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val uriStr = preferencesRepository.getCurrent().treeUriFor(source)
                ?: return@withContext SyncSummary()
            scanAndDiffSource(source, Uri.parse(uriStr))
        }
    }

    private suspend fun scanAndDiffSource(source: PhotoSource, treeUri: Uri): SyncSummary {
        return when (val result = scanner.scanTree(source, treeUri)) {
            is ScanResult.PermissionRevoked -> {
                markSourceRevoked(source, treeUri.toString())
                SyncSummary(revokedSources = listOf(source))
            }

            is ScanResult.Failure -> {
                SyncSummary(errors = listOf("${source.label}: ${result.message}"))
            }

            is ScanResult.Success -> {
                val existingEntities = photoDao.getBySource(source.name)
                val diff = SyncDiffCalculator.calculate(
                    existing = existingEntities.map { it.toSnapshot() },
                    scanned = result.photos
                )

                if (diff.toUpsert.isNotEmpty()) {
                    photoDao.upsertAll(diff.toUpsert.map { PhotoEntity.fromSnapshot(it) })
                }

                if (diff.toDeleteIds.isNotEmpty()) {
                    diff.toDeleteIds.chunked(DELETE_CHUNK_SIZE).forEach { chunk ->
                        photoDao.deleteBySourceAndIds(source.name, chunk)
                    }
                }

                SyncSummary(
                    scannedSources = 1,
                    addedOrUpdated = diff.toUpsert.size,
                    removed = diff.toDeleteIds.size
                )
            }
        }
    }

    private fun markSourceRevoked(source: PhotoSource, treeUri: String) {
        val mutable = _folderStates.value.toMutableMap()
        mutable[source] = FolderConnection(
            source = source,
            treeUri = treeUri,
            status = ConnectionStatus.PERMISSION_REVOKED
        )
        _folderStates.value = mutable
    }

    suspend fun getUnsavedRealPhotos(): List<DocumentPhoto> = withContext(Dispatchers.IO) {
        photoDao.getAllUnsavedRealPhotos().map { it.toDomain() }
    }

    suspend fun exportAllUnsaved(
        includeDemo: Boolean,
        onProgress: ((ExportProgress) -> Unit)? = null
    ): BatchExportResult = withContext(Dispatchers.IO) {
        val candidates = if (includeDemo) {
            photoDao.getAllUnsavedPhotosIncludingDemo()
        } else {
            photoDao.getAllUnsavedRealPhotos()
        }.map { it.toDomain() }

        exportPhotos(candidates, onProgress)
    }

    suspend fun exportPhotos(
        photos: List<DocumentPhoto>,
        onProgress: ((ExportProgress) -> Unit)? = null
    ): BatchExportResult = exportMutex.withLock {
        withContext(Dispatchers.IO) {
            if (photos.isEmpty()) {
                return@withContext BatchExportResult(
                    savedCount = 0,
                    skippedCount = 0,
                    failedCount = 0,
                    stoppedForLowStorage = false
                )
            }

            var saved = 0
            var skipped = 0
            var failed = 0
            var lowStorage = false
            val total = photos.size

            onProgress?.invoke(ExportProgress(completed = 0, total = total, failed = 0, isRunning = true))

            for ((index, photo) in photos.withIndex()) {
                // Re-check deduplication under lock to guarantee zero duplicates
                val alreadySaved = exportedPhotoDao.isExported(photo.documentId, photo.lastModified)
                if (alreadySaved) {
                    skipped++
                    onProgress?.invoke(
                        ExportProgress(completed = index + 1, total = total, failed = failed, isRunning = true)
                    )
                    continue
                }

                when (val result = exporter.export(photo)) {
                    is ExportResult.Success -> {
                        exportedPhotoDao.insertIgnore(
                            ExportedPhotoEntity(
                                documentId = photo.documentId,
                                lastModified = photo.lastModified,
                                mediaStoreUri = result.mediaStoreUri,
                                exportedAt = System.currentTimeMillis(),
                                source = photo.source.name
                            )
                        )
                        saved++
                    }

                    is ExportResult.LowStorage -> {
                        lowStorage = true
                        onProgress?.invoke(
                            ExportProgress(
                                completed = index,
                                total = total,
                                failed = failed,
                                isRunning = false
                            )
                        )
                        break
                    }

                    is ExportResult.Failure -> {
                        failed++
                    }
                }

                onProgress?.invoke(
                    ExportProgress(
                        completed = index + 1,
                        total = total,
                        failed = failed,
                        isRunning = index + 1 < total
                    )
                )
            }

            onProgress?.invoke(
                ExportProgress(
                    completed = if (lowStorage) saved + skipped + failed else total,
                    total = total,
                    failed = failed,
                    isRunning = false
                )
            )

            BatchExportResult(
                savedCount = saved,
                skippedCount = skipped,
                failedCount = failed,
                stoppedForLowStorage = lowStorage
            )
        }
    }

    suspend fun enableDemoMode() = withContext(Dispatchers.IO) {
        val entities = demoPhotoManager.ensureDemoPhotos()
        photoDao.upsertAll(entities)
        preferencesRepository.setDemoModeEnabled(true)
    }

    suspend fun disableDemoMode() = withContext(Dispatchers.IO) {
        photoDao.deleteAllBySource(PhotoSource.DEMO.name)
        exportedPhotoDao.deleteBySource(PhotoSource.DEMO.name)
        demoPhotoManager.clearDemoFiles()
        preferencesRepository.setDemoModeEnabled(false)
    }

    suspend fun computeThumbnailCacheBytes(): Long = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, THUMB_CACHE_DIR_NAME)
        if (!dir.exists()) return@withContext 0L
        dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    suspend fun clearThumbnailCache() = withContext(Dispatchers.IO) {
        val loader = SingletonImageLoader.get(context)
        loader.memoryCache?.clear()
        loader.diskCache?.clear()
        val dir = File(context.cacheDir, THUMB_CACHE_DIR_NAME)
        if (dir.exists()) {
            runCatching { dir.deleteRecursively() }
        }
    }
}
