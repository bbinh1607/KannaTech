package com.example.shared.domain.model

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate

data class Habit(
    val id: Int = 0,
    val name: String,
    val icon: String,
    val color: Long,
    val goalValue: Int,
    val goalUnit: String,
    val frequency: String, // Hàng ngày, Tùy chỉnh, Ngày cụ thể
    val repeatDays: String? = null, // "1,2,3,4,5,6,7" HOẶC "2024-03-01,2024-03-15"
    val reminderTime: String?,
    val startTime: String? = null,
    val endTime: String? = null,
    val habitType: HabitType = HabitType.BUILD,
    val createdAt: Instant,
    val pauseFrom: String? = null,
    val pauseUntil: String? = null,
    val archivedFrom: String? = null,
    val plan: HabitPlan = HabitPlan()
)

enum class HabitType {
    BUILD, QUIT
}

data class HabitItem(
    val habit: Habit,
    val isCompleted: Boolean,
    val progress: Int,
    val date: LocalDate? = null,
    val recorded: Boolean = true,
    val progressEdit: HabitProgressEdit? = null,
    val weeklyTotal: Int = 0
)

/** A scheduled past occurrence that still needs a daily check-in. */
fun HabitItem.needsDailyCatchUp(date: LocalDate): Boolean =
    !habit.goalOn(date).weekly && when (habit.habitType) {
        HabitType.BUILD -> !isCompleted
        HabitType.QUIT -> !recorded
    }

/** QUIT uses an inclusive limit and a recorded check-in, even when the value is zero. */
fun Habit.meetsGoal(value: Int?): Boolean = value != null && when (habitType) {
    HabitType.BUILD -> value >= goalValue
    HabitType.QUIT -> value <= goalValue
}

fun Habit.isPausedOn(date: LocalDate): Boolean =
    pauseFrom != null && pauseUntil != null && date.toString() in pauseFrom..pauseUntil

data class HabitProgressEdit(val previous: Int?, val logId: Long)
