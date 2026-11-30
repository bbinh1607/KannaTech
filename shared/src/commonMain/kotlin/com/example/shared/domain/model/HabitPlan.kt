package com.example.shared.domain.model

import kotlinx.datetime.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class HabitDayChange(val movedTo: String? = null, val reason: String = "")

@Serializable
data class HabitGoal(val value: Int, val weekly: Boolean = false, val countSessions: Boolean = false)

@Serializable
data class HabitPlan(
    val group: String = "",
    val pinned: Boolean = false,
    val quickStep: Int = 1,
    val remindOnlyIfIncomplete: Boolean = false,
    val extraReminderTimes: List<String> = emptyList(),
    val days: Map<String, HabitDayChange> = emptyMap(),
    val notes: Map<String, List<String>> = emptyMap(),
    val goals: Map<String, HabitGoal> = emptyMap(),
) {
    fun encode(): String? = if (this == HabitPlan()) null else Json.encodeToString(this)

    companion object {
        fun decode(value: String?): HabitPlan = value?.let { Json.decodeFromString<HabitPlan>(it) } ?: HabitPlan()
    }
}

fun Habit.goalOn(date: LocalDate): HabitGoal {
    val day = date.toString()
    return plan.goals.entries.filter { it.key <= day }.maxByOrNull { it.key }?.value ?: HabitGoal(goalValue)
}

fun LocalDate.weekStart(): LocalDate = minus(dayOfWeek.ordinal, DateTimeUnit.DAY)

/** Weekly goal changes start on Monday. Each day contributes its units or one recorded session. */
fun Habit.weekValue(date: LocalDate, records: Map<LocalDate, Int>): Int {
    val monday = date.weekStart()
    val goal = goalOn(date)
    return (0..6).map { monday.plus(it, DateTimeUnit.DAY) }
        .filter { it <= date && isScheduledOn(it) && goalOn(it) == goal }
        .sumOf { day ->
            val progress = records[day] ?: 0
            if (goal.countSessions) (if (progress > 0) 1L else 0L) else progress.toLong()
        }.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}

fun Habit.meetsGoalOn(date: LocalDate, value: Int?, weeklyTotal: Int = 0): Boolean {
    val target = goalOn(date)
    return if (target.weekly) weeklyTotal >= target.value
    else value != null && if (habitType == HabitType.QUIT) value <= target.value else value >= target.value
}

fun HabitPlan.validate(type: HabitType): HabitPlan = apply {
    require(quickStep in 1..100000 && extraReminderTimes.size <= 7 &&
        extraReminderTimes.distinct().size == extraReminderTimes.size)
    extraReminderTimes.forEach { require(it.matches(Regex("[0-9]{2}:[0-9]{2}"))); LocalTime.parse(it) }
    require(group.length <= 60 && days.size <= 365 && notes.size <= 365 && goals.size <= 100)
    (days.keys + notes.keys + goals.keys).forEach { require(LocalDate.parse(it).toString() == it) }
    val moved = days.values.mapNotNull { it.movedTo }
    require(moved.distinct().size == moved.size)
    days.forEach { (day, change) ->
        require(change.reason.length <= 240)
        change.movedTo?.let { require(LocalDate.parse(it).toString() == it && it != day) }
    }
    notes.values.forEach { entries ->
        require(entries.size <= 20 && entries.all { it.isNotBlank() && it.length <= 500 })
    }
    goals.forEach { (day, goal) ->
        require(goal.value >= if (type == HabitType.BUILD) 1 else 0)
        require(!goal.weekly || type == HabitType.BUILD && LocalDate.parse(day).dayOfWeek == DayOfWeek.MONDAY)
        require(!goal.countSessions || goal.weekly && goal.value <= 7)
    }
}

/** Returns null for ordinary reminders, zero to suppress a reminder, or the remaining target. */
fun Habit.remainingReminderTarget(date: LocalDate, records: Map<LocalDate, Int>): Int? {
    if (habitType != HabitType.BUILD || !plan.remindOnlyIfIncomplete || !isScheduledOn(date)) return null
    val goal = goalOn(date)
    val done = if (goal.weekly) weekValue(date, records) else records[date] ?: 0
    return (goal.value - done).coerceAtLeast(0)
}
