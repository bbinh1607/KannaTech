package com.example.shared.reminder

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.shared.data.repository.toReminderHabit
import com.example.shared.db.AppDatabase
import com.example.shared.domain.model.Habit
import com.example.shared.domain.model.isScheduledOn
import com.example.shared.domain.reminder.ReminderManager
import com.example.shared.domain.reminder.nextHabitReminder
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import com.example.shared.domain.model.isPausedOn
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant
import java.util.UUID
import kotlin.time.Clock

/** One PendingIntent per habit; persisted generation rejects stale/duplicate broadcasts. */
class AndroidReminderManager(private val context: Context, private val db: AppDatabase) : ReminderManager {
    private val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val state = context.getSharedPreferences("habit_alarm_generations", Context.MODE_PRIVATE)
    private val lock = Any()

    override fun <T> withReminderLock(block: () -> T): T = synchronized(lock) { block() }

    override fun scheduleReminder(habit: Habit) = withReminderLock {
        if (habit.reminderTime == null) {
            cancelReminder(habit.id)
            return@withReminderLock
        }
        cancelAlarm(habit.id)
        val next = nextHabitReminder(habit, Clock.System.now(), TimeZone.currentSystemDefault()) ?: run {
            cancelReminder(habit.id)
            return@withReminderLock
        }
        val token = UUID.randomUUID().toString()
        val intent = Intent(context, ReminderReceiver::class.java)
            .putExtra("HABIT_ID", habit.id).putExtra("GENERATION", token)
        val pending = PendingIntent.getBroadcast(context, habit.id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        check(state.edit().putString("token_${habit.id}", token).putLong("due_${habit.id}", next.toEpochMilliseconds()).commit())
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
                try {
                    alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toEpochMilliseconds(), pending)
                } catch (_: SecurityException) {
                    alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toEpochMilliseconds(), pending)
                }
            } else {
                // Exact alarm access is optional: reminders may be delayed by Android.
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toEpochMilliseconds(), pending)
            }
        } catch (e: RuntimeException) {
            cancelReminder(habit.id)
            Log.e("HabitReminder", "Unable to schedule habit ${habit.id}", e)
        }
    }

    fun snooze(habitId: Int, date: String, minutes: Int) = withReminderLock {
        val now = Clock.System.now()
        val zone = TimeZone.currentSystemDefault()
        if (now.toLocalDateTime(zone).date.toString() != date || minutes !in listOf(10, 60)) return@withReminderLock
        if (snoozedHabit(habitId, LocalDate.parse(date)) == null) return@withReminderLock
        val intent = Intent(context, ReminderReceiver::class.java).setAction("kanna.SNOOZE_DELIVER")
        val pending = PendingIntent.getBroadcast(context, habitId, intent.putExtra("HABIT_ID", habitId).putExtra("DAY", date),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val due = now.toEpochMilliseconds() + minutes * 60_000L
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            try { alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, pending) }
            catch (_: SecurityException) { alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, pending) }
        } else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, pending)
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(habitId)
    }

    fun deliverSnooze(habitId: Int, date: String?, notify: (Habit) -> Unit) = withReminderLock {
        val sourceDay = date?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return@withReminderLock
        snoozedHabit(habitId, sourceDay)?.let(notify)
    }

    private fun snoozedHabit(habitId: Int, sourceDay: LocalDate): Habit? {
        val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
        if (today < sourceDay || today > sourceDay.plus(1, DateTimeUnit.DAY)) return null
        return db.habitQueries.getHabitById(habitId.toLong()).executeAsOneOrNull()?.toReminderHabit()
            ?.takeIf { habit ->
                val archive = habit.archivedFrom
                habit.reminderTime != null && habit.isScheduledOn(sourceDay) && !habit.isPausedOn(today) &&
                    (archive == null || today.toString() < archive)
            }
    }

    override fun cancelReminder(habitId: Int) = withReminderLock {
        cancelAlarm(habitId)
        PendingIntent.getBroadcast(context, habitId, Intent(context, ReminderReceiver::class.java).setAction("kanna.SNOOZE_DELIVER"),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)?.let { alarms.cancel(it); it.cancel() }
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(habitId)
    }

    private fun cancelAlarm(habitId: Int) {
        check(state.edit().remove("token_$habitId").remove("due_$habitId").commit())
        PendingIntent.getBroadcast(context, habitId, Intent(context, ReminderReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)?.let {
            alarms.cancel(it)
            it.cancel()
        }
    }

    /** Rebuild alarms from DB on boot, clock/timezone changes, app update and foreground entry. */
    fun restoreReminders() = withReminderLock {
        db.habitQueries.getAllHabits().executeAsList().forEach { scheduleReminder(it.toReminderHabit()) }
    }

    /** Consume generation before notifying. Persisted state also survives process restarts. */
    fun deliver(habitId: Int, token: String?, notify: (Habit) -> Unit) = withReminderLock {
        if (token == null || token != state.getString("token_$habitId", null)) return@withReminderLock
        val now = Clock.System.now()
        val dueMillis = state.getLong("due_$habitId", Long.MAX_VALUE)
        if (now.toEpochMilliseconds() < dueMillis) return@withReminderLock
        val habit = db.habitQueries.getHabitById(habitId.toLong()).executeAsOneOrNull()?.toReminderHabit()
        check(state.edit().remove("token_$habitId").commit())
        if (habit == null || habit.reminderTime == null) {
            cancelReminder(habitId)
            return@withReminderLock
        }
        val zone = TimeZone.currentSystemDefault()
        val deliveryDay = now.toLocalDateTime(zone).date
        if (Instant.fromEpochMilliseconds(dueMillis).toLocalDateTime(zone).date != deliveryDay || !habit.isScheduledOn(deliveryDay)) {
            // Do not deliver yesterday's reminder on a non-selected day after a long OS delay.
            scheduleReminder(habit)
            return@withReminderLock
        }
        try { notify(habit) } finally {
            // Read persisted data again, never reschedule from Intent extras.
            db.habitQueries.getHabitById(habitId.toLong()).executeAsOneOrNull()?.toReminderHabit()?.let { scheduleReminder(it) }
        }
    }
}
