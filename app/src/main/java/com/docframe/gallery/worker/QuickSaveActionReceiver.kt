package com.docframe.gallery.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.docframe.gallery.DocFrameApplication

/**
 * Handles the silent notification's "Save All" action button without launching any UI.
 */
class QuickSaveActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != SyncNotificationHelper.ACTION_QUICK_SAVE_ALL) return
        val app = context.applicationContext as? DocFrameApplication ?: return
        app.container.notificationHelper.showSavingProgressNotification(count = 0)
        app.container.syncWorkScheduler.enqueueQuickSaveExport()
    }
}
