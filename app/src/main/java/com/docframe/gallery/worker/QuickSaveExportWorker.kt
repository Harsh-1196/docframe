package com.docframe.gallery.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.docframe.gallery.DocFrameApplication
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One-time background worker triggered directly from the Quick Save notification's
 * "Save All" action button. Saves all pending document photos with zero UI launch.
 */
class QuickSaveExportWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val container = (applicationContext as DocFrameApplication).container
        try {
            container.photoRepository.syncConnectedFolders()
            val unsaved = container.photoRepository.getUnsavedRealPhotos()
            if (unsaved.isEmpty()) {
                container.preferencesRepository.setLastNotifiedSignature(null)
                container.notificationHelper.cancelQuickSaveNotification()
                return@withContext Result.success()
            }

            container.notificationHelper.showSavingProgressNotification(unsaved.size)
            val exportResult = container.photoRepository.exportPhotos(unsaved)

            if (exportResult.savedCount > 0 || exportResult.stoppedForLowStorage) {
                container.notificationHelper.showSaveCompleteNotification(
                    savedCount = exportResult.savedCount,
                    lowStorage = exportResult.stoppedForLowStorage
                )
            } else {
                container.notificationHelper.cancelQuickSaveNotification()
            }

            if (!exportResult.stoppedForLowStorage) {
                container.preferencesRepository.setLastNotifiedSignature(null)
            }

            Result.success()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            container.notificationHelper.cancelQuickSaveNotification()
            if (runAttemptCount < 1) Result.retry() else Result.success()
        }
    }
}
