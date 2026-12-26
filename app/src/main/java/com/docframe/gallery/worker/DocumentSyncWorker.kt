package com.docframe.gallery.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.docframe.gallery.DocFrameApplication
import com.docframe.gallery.domain.model.SyncMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Periodic background worker respecting battery and storage constraints:
 * - [SyncMode.AUTO_SAVE]: silently copies unseen document photos to `Pictures/DocPhotoGallery`.
 * - [SyncMode.QUICK_SAVE_NOTIFICATION]: posts a silent notification with a one-tap Save All action.
 * - [SyncMode.MANUAL]: returns immediately without touching storage.
 */
class DocumentSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val container = (applicationContext as DocFrameApplication).container
        val preferences = container.preferencesRepository.getCurrent()

        if (preferences.syncMode == SyncMode.MANUAL || !preferences.hasConnectedRealFolder) {
            return@withContext Result.success()
        }

        try {
            container.photoRepository.syncConnectedFolders()
            val unsaved = container.photoRepository.getUnsavedRealPhotos()

            when (preferences.syncMode) {
                SyncMode.AUTO_SAVE -> {
                    if (unsaved.isNotEmpty()) {
                        container.photoRepository.exportPhotos(unsaved)
                    }
                    container.preferencesRepository.setLastNotifiedSignature(null)
                    container.notificationHelper.cancelQuickSaveNotification()
                }

                SyncMode.QUICK_SAVE_NOTIFICATION -> {
                    if (unsaved.isEmpty()) {
                        container.preferencesRepository.setLastNotifiedSignature(null)
                        container.notificationHelper.cancelQuickSaveNotification()
                    } else {
                        val latestTimestamp = unsaved.maxOfOrNull { it.lastModified } ?: 0L
                        val signature = "${unsaved.size}:$latestTimestamp"
                        if (signature != preferences.lastNotifiedSignature) {
                            container.notificationHelper.showQuickSaveNotification(unsaved.size)
                            container.preferencesRepository.setLastNotifiedSignature(signature)
                        }
                    }
                }

                SyncMode.MANUAL -> Unit
            }

            Result.success()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            if (runAttemptCount < 2) Result.retry() else Result.success()
        }
    }
}
