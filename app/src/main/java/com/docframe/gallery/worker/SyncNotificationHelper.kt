package com.docframe.gallery.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.docframe.gallery.MainActivity
import com.docframe.gallery.R

class SyncNotificationHelper(private val context: Context) {

    companion object {
        const val CHANNEL_QUICK_SAVE = "quick_save_channel"
        const val CHANNEL_EXPORT_STATUS = "export_status_channel"

        const val NOTIFICATION_ID_QUICK_SAVE = 4001
        const val NOTIFICATION_ID_EXPORT_STATUS = 4002

        const val ACTION_QUICK_SAVE_ALL = "com.docframe.gallery.ACTION_QUICK_SAVE_ALL"
    }

    private val notificationManager: NotificationManagerCompat
        get() = NotificationManagerCompat.from(context)

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val systemManager = context.getSystemService(NotificationManager::class.java) ?: return

        val quickSaveChannel = NotificationChannel(
            CHANNEL_QUICK_SAVE,
            context.getString(R.string.notification_channel_quick_save_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notification_channel_quick_save_desc)
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            setShowBadge(true)
        }

        val statusChannel = NotificationChannel(
            CHANNEL_EXPORT_STATUS,
            context.getString(R.string.notification_channel_export_status_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notification_channel_export_status_desc)
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            setShowBadge(false)
        }

        systemManager.createNotificationChannel(quickSaveChannel)
        systemManager.createNotificationChannel(statusChannel)
    }

    fun canPostNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            notificationManager.areNotificationsEnabled()
        }
    }

    fun showQuickSaveNotification(unsavedCount: Int) {
        if (unsavedCount <= 0 || !canPostNotifications()) return
        ensureChannels()

        val title = if (unsavedCount == 1) {
            "1 new document photo found"
        } else {
            "$unsavedCount new document photos found"
        }

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            100,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val saveAllIntent = Intent(context, QuickSaveActionReceiver::class.java).apply {
            action = ACTION_QUICK_SAVE_ALL
        }
        val saveAllPendingIntent = PendingIntent.getBroadcast(
            context,
            101,
            saveAllIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_QUICK_SAVE)
            .setSmallIcon(R.drawable.ic_notification_photo)
            .setContentTitle(title)
            .setContentText("Tap Save All to copy straight to Gallery.")
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .addAction(
                0,
                context.getString(R.string.notification_action_save_all),
                saveAllPendingIntent
            )
            .build()

        runCatching {
            notificationManager.notify(NOTIFICATION_ID_QUICK_SAVE, notification)
        }
    }

    fun showSavingProgressNotification(count: Int) {
        if (!canPostNotifications()) return
        ensureChannels()

        val text = if (count > 0) {
            "Saving $count document photo${if (count == 1) "" else "s"} to Gallery…"
        } else {
            "Saving new document photos to Gallery…"
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_EXPORT_STATUS)
            .setSmallIcon(R.drawable.ic_notification_photo)
            .setContentTitle("DocFrame")
            .setContentText(text)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setProgress(0, 0, true)
            .build()

        runCatching {
            notificationManager.notify(NOTIFICATION_ID_QUICK_SAVE, notification)
        }
    }

    fun showSaveCompleteNotification(savedCount: Int, lowStorage: Boolean = false) {
        if (!canPostNotifications()) return
        ensureChannels()

        val title = when {
            lowStorage && savedCount > 0 ->
                "Saved $savedCount photos (paused: low storage)"
            lowStorage ->
                "Paused saving: storage is running low"
            savedCount == 1 ->
                "Saved 1 photo to Gallery"
            else ->
                "Saved $savedCount photos to Gallery"
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_EXPORT_STATUS)
            .setSmallIcon(R.drawable.ic_notification_photo)
            .setContentTitle(title)
            .setContentText("Stored in Pictures/DocPhotoGallery")
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)
            .build()

        runCatching {
            notificationManager.notify(NOTIFICATION_ID_QUICK_SAVE, notification)
        }
    }

    fun cancelQuickSaveNotification() {
        runCatching {
            notificationManager.cancel(NOTIFICATION_ID_QUICK_SAVE)
            notificationManager.cancel(NOTIFICATION_ID_EXPORT_STATUS)
        }
    }
}
