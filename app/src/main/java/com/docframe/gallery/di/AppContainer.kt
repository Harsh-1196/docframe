package com.docframe.gallery.di

import android.content.Context
import com.docframe.gallery.data.demo.DemoPhotoManager
import com.docframe.gallery.data.export.MediaStoreExporter
import com.docframe.gallery.data.local.db.AppDatabase
import com.docframe.gallery.data.local.prefs.PreferencesRepository
import com.docframe.gallery.data.repository.PhotoRepository
import com.docframe.gallery.data.saf.SafDocumentScanner
import com.docframe.gallery.worker.SyncNotificationHelper
import com.docframe.gallery.worker.SyncWorkScheduler

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase by lazy { AppDatabase.create(appContext) }
    val preferencesRepository: PreferencesRepository by lazy { PreferencesRepository(appContext) }
    val safDocumentScanner: SafDocumentScanner by lazy {
        SafDocumentScanner(appContext.contentResolver)
    }
    val mediaStoreExporter: MediaStoreExporter by lazy { MediaStoreExporter(appContext) }
    val demoPhotoManager: DemoPhotoManager by lazy { DemoPhotoManager(appContext) }

    val photoRepository: PhotoRepository by lazy {
        PhotoRepository(
            context = appContext,
            database = database,
            preferencesRepository = preferencesRepository,
            scanner = safDocumentScanner,
            exporter = mediaStoreExporter,
            demoPhotoManager = demoPhotoManager
        )
    }

    val notificationHelper: SyncNotificationHelper by lazy { SyncNotificationHelper(appContext) }
    val syncWorkScheduler: SyncWorkScheduler by lazy { SyncWorkScheduler(appContext) }
}
