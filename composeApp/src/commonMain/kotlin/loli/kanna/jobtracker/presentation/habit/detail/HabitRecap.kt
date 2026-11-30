package loli.kanna.jobtracker.presentation.habit.detail

import com.example.shared.domain.model.Habit
import com.example.shared.domain.model.HabitItem
import com.example.shared.domain.model.isScheduledOn
import com.example.shared.domain.model.nextScheduledOnOrAfter
import kotlinx.datetime.*

internal data class HabitRecap(val completed: Int, val scheduled: Int, val current: Int, val best: Int)

internal fun habitRecap(habit: Habit, history: List<HabitItem>, viewing: LocalDate, today: LocalDate): HabitRecap {
    val created = habit.createdAt.toLocalDateTime(TimeZone.currentSystemDefault()).date
    val done = history.filter { it.isCompleted }.mapNotNull { it.date }.toHashSet()
    val weekStart = viewing.minus(viewing.dayOfWeek.ordinal, DateTimeUnit.DAY)
    val week = (0..6).map { weekStart.plus(it, DateTimeUnit.DAY) }
        .filter { it >= created && habit.isScheduledOn(it) }
    var run = 0
    var best = 0
    var previous: LocalDate? = null
    for (date in done.filter { it >= created && it <= today && habit.isScheduledOn(it) }.sorted()) {
        val next = previous?.let { habit.nextScheduledOnOrAfter(it.plus(1, DateTimeUnit.DAY)) }
        run = if (next == date) run + 1 else 1
        best = maxOf(best, run)
        previous = date
    }
    val next = previous?.let { habit.nextScheduledOnOrAfter(it.plus(1, DateTimeUnit.DAY)) }
    if (next != null && (next < today || next == today && history.any { it.date == today })) run = 0
    return HabitRecap(week.count { it in done }, week.size, run, best)
}
