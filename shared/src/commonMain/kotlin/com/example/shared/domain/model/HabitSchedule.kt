package com.example.shared.domain.model

import kotlinx.datetime.*

/** The recurring schedule before one-off changes. */
fun Habit.hasRegularSession(date: LocalDate): Boolean = when (frequency) {
    "Hàng ngày" -> true
    "Tùy chỉnh" -> date.dayOfWeek.ordinal + 1 in repeatDays.orEmpty().split(',').mapNotNull { it.trim().toIntOrNull() }
    "Ngày cụ thể" -> repeatDays.orEmpty().split(',').any { it.trim() == date.toString() }
    else -> false
}

fun Habit.isActiveOn(date: LocalDate): Boolean =
    !isPausedOn(date) && (archivedFrom == null || date.toString() < archivedFrom)

fun Habit.isScheduledOn(date: LocalDate): Boolean {
    val day = date.toString()
    return isActiveOn(date) && (plan.days.values.any { it.movedTo == day } ||
        hasRegularSession(date) && day !in plan.days)
}

fun Habit.nextScheduledOnOrAfter(date: LocalDate): LocalDate? {
    val moved = plan.days.values.mapNotNull { it.movedTo?.let(LocalDate::parse) }
        .filter { it >= date && isScheduledOn(it) }.minOrNull()
    if (frequency == "Ngày cụ thể") {
        val regular = repeatDays.orEmpty().split(',')
            .mapNotNull { runCatching { LocalDate.parse(it.trim()) }.getOrNull() }
            .filter { it >= date && isScheduledOn(it) }.minOrNull()
        return listOfNotNull(regular, moved).minOrNull()
    }
    val stride = when (frequency) {
        "Hàng ngày" -> 1
        "Tùy chỉnh" -> 7
        else -> return moved
    }
    if (stride == 7 && (1..7).none { day -> repeatDays.orEmpty().split(',').any { it.trim().toIntOrNull() == day } }) return moved
    var cursor = date
    // At most one missed occurrence per exception, plus one pass after a pause.
    repeat((plan.days.size + 2) * stride + 1) {
        if (moved != null && cursor >= moved) return moved
        if (archivedFrom != null && cursor.toString() >= archivedFrom) return moved
        if (isPausedOn(cursor)) cursor = LocalDate.parse(requireNotNull(pauseUntil)).plus(1, DateTimeUnit.DAY)
        else {
            if (isScheduledOn(cursor)) return cursor
            cursor = cursor.plus(1, DateTimeUnit.DAY)
        }
    }
    return moved
}
