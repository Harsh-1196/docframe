package com.docframe.gallery.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.docframe.gallery.data.local.prefs.UserPreferences
import com.docframe.gallery.domain.model.SyncMode
import java.util.concurrent.TimeUnit

class SyncWorkScheduler(context: Context) {

    private val workManager: WorkManager = WorkManager.getInstance(context.applicationContext)

    companion object {
        const val PERIODIC_SYNC_WORK_NAME = "docframe_periodic_sync"
        const val QUICK_SAVE_EXPORT_WORK_NAME = "docframe_quick_save_export"
        private const val SYNC_INTERVAL_MINUTES = 15L
    }

    fun applySchedule(preferences: UserPreferences) {
        val shouldRun = preferences.hasConnectedRealFolder &&
            preferences.syncMode != SyncMode.MANUAL

        if (!shouldRun) {
            cancelPeriodicSync()
            return
        }

        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .setRequiresStorageNotLow(true)
            .build()

        val request = PeriodicWorkRequestBuilder<DocumentSyncWorker>(
            SYNC_INTERVAL_MINUTES,
            TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .build()

        workManager.enqueueUniquePeriodicWork(
            PERIODIC_SYNC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun cancelPeriodicSync() {
        workManager.cancelUniqueWork(PERIODIC_SYNC_WORK_NAME)
    }

    fun enqueueQuickSaveExport() {
        val request = OneTimeWorkRequestBuilder<QuickSaveExportWorker>().build()
        workManager.enqueueUniqueWork(
            QUICK_SAVE_EXPORT_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request
        )
    }
}
