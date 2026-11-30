package com.example.shared.domain.reminder

import com.example.shared.domain.model.Habit
import com.example.shared.domain.model.nextScheduledOnOrAfter
import kotlinx.datetime.*
import kotlin.time.Instant

/** Returns the next scheduled local date/time strictly after [now], or null when disabled/exhausted. */
fun nextHabitReminder(habit: Habit, now: Instant, zone: TimeZone): Instant? {
    val primary = habit.reminderTime ?: return null
    val times = (listOf(primary) + habit.plan.extraReminderTimes).distinct().mapNotNull {
        runCatching { LocalTime.parse(it) }.getOrNull()
    }.sorted()
    if (times.isEmpty()) return null
    val today = now.toLocalDateTime(zone).date
    val next = habit.nextScheduledOnOrAfter(today) ?: return null
    times.map { LocalDateTime(next, it).toInstant(zone) }.firstOrNull { it > now }?.let { return it }
    return habit.nextScheduledOnOrAfter(next.plus(1, DateTimeUnit.DAY))
        ?.let { LocalDateTime(it, times.first()).toInstant(zone) }
}
