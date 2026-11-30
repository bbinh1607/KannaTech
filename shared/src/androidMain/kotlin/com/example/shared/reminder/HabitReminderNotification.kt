package com.example.shared.reminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/** Uses the regular reminder channel, while keeping a preview independent of scheduled alarms. */
object HabitReminderNotification {
    private const val CHANNEL = "habit_reminder_channel"
    private const val PREVIEW_TAG = "habit-reminder-preview"

    internal fun managerIfEnabled(context: Context, channelName: String): NotificationManager? {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, channelName, NotificationManager.IMPORTANCE_HIGH))
        return manager.takeIf {
            NotificationManagerCompat.from(context).areNotificationsEnabled() &&
                it.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        }
    }

    internal fun builder(context: Context, title: String, body: String, image: Bitmap?): NotificationCompat.Builder =
        NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .apply {
                if (image != null) setStyle(NotificationCompat.BigPictureStyle().bigPicture(image).setSummaryText(body))
            }

    fun sendPreview(context: Context, channelName: String, title: String, body: String, image: Bitmap?): Boolean {
        val manager = managerIfEnabled(context, channelName) ?: return false
        return try {
            manager.notify(PREVIEW_TAG, 0, builder(context, title, body, image).setTimeoutAfter(120_000L).build())
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
