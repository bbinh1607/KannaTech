package com.example.shared.domain.reminder

import com.example.shared.domain.model.Habit

interface ReminderManager {
    /** Serialize persisted changes with delivery on platforms that need it. */
    fun <T> withReminderLock(block: () -> T): T = block()

    fun scheduleReminder(habit: Habit)
    fun cancelReminder(habitId: Int)
}
