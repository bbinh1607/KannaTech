package loli.kanna

import com.example.shared.domain.model.Habit
import com.example.shared.domain.model.HabitGoal
import com.example.shared.domain.model.HabitItem
import com.example.shared.domain.model.HabitPlan
import com.example.shared.domain.model.HabitType
import com.example.shared.domain.model.isScheduledOn
import com.example.shared.domain.model.needsDailyCatchUp
import kotlinx.datetime.LocalDate
import kotlin.time.Instant
import org.junit.Assert.*
import org.junit.Test

class HabitScheduleTest {
    private fun habit(frequency: String, repeat: String? = null) = Habit(name = "Test", icon = "", color = 0,
        goalValue = 1, goalUnit = "lần", frequency = frequency, repeatDays = repeat, reminderTime = null,
        createdAt = Instant.parse("2026-01-01T00:00:00Z"))
    @Test fun dailyIncludesAnyDate() { assertTrue(habit("Hàng ngày").isScheduledOn(LocalDate(2026, 11, 16))) }
    @Test fun weekdaySelectionMatchesMondayAndExcludesTuesday() {
        val habit = habit("Tùy chỉnh", "1, 3,5")
        assertTrue(habit.isScheduledOn(LocalDate(2026, 11, 16)))
        assertFalse(habit.isScheduledOn(LocalDate(2026, 11, 17)))
    }
    @Test fun emptyWeekdaySelectionIsNotEveryDay() { assertFalse(habit("Tùy chỉnh").isScheduledOn(LocalDate(2026, 11, 16))) }
    @Test fun specificDatesAreExactAndTrimWhitespace() {
        val habit = habit("Ngày cụ thể", "2026-11-16, 2026-11-20")
        assertTrue(habit.isScheduledOn(LocalDate(2026, 11, 20)))
        assertFalse(habit.isScheduledOn(LocalDate(2026, 11, 17)))
    }
    @Test fun malformedAndUnknownSchedulesDoNotInventDates() {
        assertFalse(habit("Tùy chỉnh", "0,8,no").isScheduledOn(LocalDate(2026, 11, 16)))
        assertFalse(habit("Unknown").isScheduledOn(LocalDate(2026, 11, 16)))
    }

    @Test fun catchUpIncludesPartialDailyProgressButExcludesWeeklyTargets() {
        val monday = LocalDate(2026, 11, 16)
        val habit = habit("Hàng ngày").copy(
            goalValue = 3,
            plan = HabitPlan(goals = mapOf(monday.toString() to HabitGoal(9, weekly = true))),
        )
        val partial = HabitItem(habit, isCompleted = false, progress = 1)
        val sunday = LocalDate(2026, 11, 15)
        assertTrue(partial.needsDailyCatchUp(sunday))
        assertFalse(partial.copy(isCompleted = true, progress = 3).needsDailyCatchUp(sunday))
        assertFalse(partial.needsDailyCatchUp(monday))
    }

    @Test fun catchUpDistinguishesUnloggedQuitHabitFromRecordedZeroOrOverLimit() {
        val date = LocalDate(2026, 11, 16)
        val habit = habit("Hàng ngày").copy(habitType = HabitType.QUIT, goalValue = 0)
        val missing = HabitItem(habit, isCompleted = false, progress = 0, recorded = false)
        assertTrue(missing.needsDailyCatchUp(date))
        assertFalse(missing.copy(recorded = true, isCompleted = true).needsDailyCatchUp(date))
        assertFalse(missing.copy(recorded = true, progress = 1).needsDailyCatchUp(date))
    }
}
