package com.example.shared.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.shared.domain.reminder.ReminderManager
import kotlinx.coroutines.*
import org.koin.core.context.GlobalContext

class ReminderRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_MY_PACKAGE_REPLACED,
                "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED")) return
        val result = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try { (GlobalContext.get().get<ReminderManager>() as AndroidReminderManager).restoreReminders() }
            catch (e: Exception) { Log.e("HabitReminder", "Restoring reminders failed", e) }
            finally { result.finish(); coroutineContext.cancel() }
        }
    }
}
