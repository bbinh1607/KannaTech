package com.example.shared.reminder

import android.graphics.BitmapFactory
import com.example.shared.db.AppDatabase
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.shared.domain.model.Habit
import com.example.shared.domain.model.HabitType
import com.example.shared.domain.model.goalOn
import com.example.shared.domain.model.remainingReminderTarget
import kotlinx.datetime.LocalDate
import com.example.shared.domain.model.isScheduledOn
import com.example.shared.domain.repository.HabitRepository
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import com.example.shared.domain.reminder.ReminderManager
import com.russhwolf.settings.Settings
import kotlinx.coroutines.*
import org.koin.core.context.GlobalContext

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val manager = GlobalContext.get().get<ReminderManager>() as AndroidReminderManager
                val id = intent.getIntExtra("HABIT_ID", 0)
                val date = intent.getStringExtra("DAY")
                when (intent.action) {
                    "kanna.SNOOZE_10", "kanna.SNOOZE_60" -> if (date != null) {
                        manager.snooze(id, date, if (intent.action == "kanna.SNOOZE_10") 10 else 60)
                    }
                    "kanna.SNOOZE_DELIVER" -> manager.deliverSnooze(id, date) { showNotification(context, it) }
                    "kanna.COMPLETE" -> {
                        val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
                        val repository = GlobalContext.get().get<HabitRepository>()
                        val habit = repository.getHabitById(id)
                        if (date == today.toString() && habit?.habitType == HabitType.BUILD &&
                            habit.goalOn(today).let { !it.weekly && it.value == 1 } && habit.isScheduledOn(today)) {
                            repository.meetBuildGoal(id, today)
                            (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(id)
                        }
                    }
                    else -> manager.deliver(id, intent.getStringExtra("GENERATION")) { showNotification(context, it) }
                }
            } catch (e: Exception) {
                Log.e("HabitReminder", "Reminder delivery failed", e)
            } finally { result.finish(); coroutineContext.cancel() }
        }
    }

    private fun showNotification(context: Context, habit: Habit) {
        // An explicit app selection wins over the device locale during background delivery.
        val languageOverride = GlobalContext.getOrNull()?.getOrNull<Settings>()?.getStringOrNull("app.language")
        val language = languageOverride?.takeIf { it == "vi" || it == "en" }
            ?: context.resources.configuration.locales.get(0)?.language
        val vietnamese = language == "vi"
        val channelName = if (vietnamese) "Nhắc nhở thói quen" else "Habit reminders"
        val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
        val goals = habit.goalOn(today)
        val database = GlobalContext.get().get<AppDatabase>()
        val remaining = if (habit.habitType == HabitType.BUILD && habit.plan.remindOnlyIfIncomplete && habit.isScheduledOn(today)) {
            val id = habit.id.toLong()
            val queries = database.habitQueries
            val records = if (goals.weekly) {
                queries.getCompletionHistoryForHabit(id).executeAsList().associate {
                    LocalDate.parse(it.completedDate) to it.progressValue.toInt()
                }
            } else {
                val value = queries.getCompletionForHabitByDate(id, today.toString()).executeAsOneOrNull()?.progressValue?.toInt()
                if (value == null) emptyMap() else mapOf(today to value)
            }
            habit.remainingReminderTarget(today, records)
        } else null
        if (remaining == 0) return
        val normalBody = if (vietnamese) "Đã đến lúc thực hiện thói quen: ${habit.name}"
            else "Time for your habit: ${habit.name}"
        val unit = if (goals.countSessions) if (vietnamese) "buổi" else "sessions" else habit.goalUnit
        val body = if (remaining == null) normalBody else if (vietnamese) "Còn $remaining $unit" else "$remaining $unit left"
        val manager = HabitReminderNotification.managerIfEnabled(context, channelName) ?: return
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val pending = launch?.let { PendingIntent.getActivity(context, habit.id, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE) }
        val image = runCatching {
            database.reminderPhotoQueries.getPhoto(habit.id.toLong())
                .executeAsOneOrNull()?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        }.getOrNull()
        val builder = HabitReminderNotification.builder(context, "${habit.icon} ${habit.name}", body, image)
            .setContentIntent(pending)
        val day = today.toString()
        fun action(name: String, title: String) {
            val action = Intent(context, ReminderReceiver::class.java).setAction(name)
                .setData(android.net.Uri.parse("kanna://reminder/${habit.id}/$day"))
                .putExtra("HABIT_ID", habit.id).putExtra("DAY", day)
            val request = PendingIntent.getBroadcast(context, habit.id, action,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            builder.addAction(0, title, request)
        }
        action("kanna.SNOOZE_10", if (vietnamese) "Sau 10 phút" else "In 10 min")
        action("kanna.SNOOZE_60", if (vietnamese) "Sau 1 giờ" else "In 1 hour")
        if (habit.habitType == HabitType.BUILD && habit.goalOn(today).let { !it.weekly && it.value == 1 }) {
            action("kanna.COMPLETE", if (vietnamese) "Hoàn thành" else "Complete")
        }
        // Shared cannot depend on androidApp/composeApp. Keep this preference/action contract
        // aligned with WakeReminderPreferences and LockScreenActivity.ACTION_WAKE_REMINDER.
        val wakeEnabled = context.getSharedPreferences("kanna_wake_reminder", Context.MODE_PRIVATE)
            .getBoolean("wake_reminder_enabled", false)
        val fullScreenAllowed = context.checkSelfPermission(android.Manifest.permission.USE_FULL_SCREEN_INTENT) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED &&
            (android.os.Build.VERSION.SDK_INT < 34 || manager.canUseFullScreenIntent())
        if (wakeEnabled && fullScreenAllowed) {
            val wakeIntent = Intent("loli.kanna.action.WAKE_REMINDER")
                .setClassName(context.packageName, "loli.kanna.LockScreenActivity")
                .putExtra("HABIT_ID", habit.id)
                .putExtra("WAKE_DELIVERED_AT", System.currentTimeMillis())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val wakePending = PendingIntent.getActivity(context, habit.id, wakeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            builder.setFullScreenIntent(wakePending, true)
        }
        try {
            manager.notify(habit.id, builder.build())
        } catch (e: SecurityException) {
            // Permission may change between the check and notify. Retry once as a plain reminder.
            builder.setFullScreenIntent(null, false)
            try { manager.notify(habit.id, builder.build()) }
            catch (denied: SecurityException) { Log.w("HabitReminder", "Notifications denied", denied) }
        }
    }
}
