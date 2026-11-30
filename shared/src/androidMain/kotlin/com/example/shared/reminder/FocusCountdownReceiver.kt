package com.example.shared.reminder

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import com.russhwolf.settings.Settings
import org.koin.core.context.GlobalContext

class FocusCountdownReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getStringExtra("key") ?: return
        val expected = intent.getLongExtra("deadline", 0)
        val settings = GlobalContext.get().get<Settings>()
        if (expected == 0L || settings.getLongOrNull("focus-alarm.$key") != expected) return
        settings.remove("focus-alarm.$key")
        val vietnamese = (settings.getStringOrNull("app.language") ?: "vi") == "vi"
        val channel = if (vietnamese) "Nhắc nhở thói quen" else "Habit reminders"
        val manager = HabitReminderNotification.managerIfEnabled(context, channel) ?: return
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val title = if (vietnamese) "Đã hết giờ tập trung" else "Focus time is up"
        val name = intent.getStringExtra("habit").orEmpty()
        val body = if (vietnamese) "Mở Kanna để xác nhận tiến độ · $name" else "Open Kanna to confirm progress · $name"
        try {
            manager.notify(key, 0, HabitReminderNotification.builder(context, title, body, null).setContentIntent(open).build())
        } catch (_: SecurityException) {
            // Notification access changed after the availability check.
        }
    }

    companion object {
        fun schedule(context: Context, key: String, delay: Long?, habitName: String) {
            val receiver = Intent(context, FocusCountdownReceiver::class.java).setData(Uri.parse("kanna://countdown/$key"))
            val alarm = context.getSystemService(AlarmManager::class.java)
            val settings = GlobalContext.get().get<Settings>()
            if (delay == null || delay <= 0) {
                settings.remove("focus-alarm.$key")
                PendingIntent.getBroadcast(context, 0, receiver, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)?.let {
                    alarm.cancel(it)
                    it.cancel()
                }
                context.getSystemService(NotificationManager::class.java).cancel(key, 0)
                return
            }
            val deadline = SystemClock.elapsedRealtime() + delay
            settings.putLong("focus-alarm.$key", deadline)
            val pending = PendingIntent.getBroadcast(context, 0, receiver.putExtra("key", key).putExtra("deadline", deadline)
                .putExtra("habit", habitName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            if (Build.VERSION.SDK_INT < 31 || alarm.canScheduleExactAlarms()) {
                try { alarm.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline, pending) }
                catch (_: SecurityException) { alarm.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline, pending) }
            } else alarm.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline, pending)
        }
    }
}
