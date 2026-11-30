package loli.kanna

import com.example.shared.domain.model.*
import kotlinx.datetime.LocalDate
import com.example.shared.domain.reminder.nextHabitReminder
import kotlinx.datetime.TimeZone
import kotlin.time.Instant
import org.junit.Assert.*
import org.junit.Test

class NextHabitReminderTest {
    private val zone = TimeZone.of("Asia/Ho_Chi_Minh")
    private fun habit(frequency: String = "Hàng ngày", days: String? = null, reminder: String? = "18:00", start: String? = "09:00") =
        Habit(name = "Đi bộ", icon = "🚶", color = 0L, goalValue = 20, goalUnit = "phút", frequency = frequency,
            repeatDays = days, reminderTime = reminder, startTime = start, createdAt = Instant.parse("2026-01-01T00:00:00Z"))
    private fun next(habit: Habit, now: String) = nextHabitReminder(habit, Instant.parse(now), zone)?.toString()

    @Test fun dailyBeforeTimeUsesTodayAndIgnoresStartTime() {
        assertEquals("2026-11-16T11:00:00Z", next(habit(), "2026-11-16T10:00:00Z"))
    }
    @Test fun dailyAfterTimeUsesTomorrow() {
        assertEquals("2026-11-17T11:00:00Z", next(habit(), "2026-11-16T12:00:00Z"))
    }
    @Test fun exactTimeIsStrictlyAfterNow() {
        assertEquals("2026-11-17T11:00:00Z", next(habit(), "2026-11-16T11:00:00Z"))
    }
    @Test fun mondayWednesdayFridayAfterMondayUsesWednesday() {
        assertEquals("2026-11-18T11:00:00Z", next(habit("Tùy chỉnh", "1,3,5"), "2026-11-16T12:00:00Z"))
    }
    @Test fun selectedWeekdayBeforeTimeUsesSameDay() {
        assertEquals("2026-11-18T11:00:00Z", next(habit("Tùy chỉnh", "1,3,5"), "2026-11-18T10:00:00Z"))
    }
    @Test fun fridayAfterTimeCrossesWeekend() {
        assertEquals("2026-11-23T11:00:00Z", next(habit("Tùy chỉnh", "1,3,5"), "2026-11-20T12:00:00Z"))
    }
    @Test fun onlyMondayAfterTimeCrossesFullWeek() {
        assertEquals("2026-11-23T11:00:00Z", next(habit("Tùy chỉnh", "1"), "2026-11-16T12:00:00Z"))
    }
    @Test fun expiredSpecificDatesStop() {
        assertNull(next(habit("Ngày cụ thể", "2026-11-01,2026-11-16"), "2026-11-16T12:00:00Z"))
    }
    @Test fun specificDatesSortAndSkipPastTime() {
        assertEquals("2026-11-20T11:00:00Z", next(habit("Ngày cụ thể", "2026-11-25,2026-11-16,2026-11-20"), "2026-11-16T12:00:00Z"))
    }
    @Test fun disabledDoesNotFallBackToStartTime() {
        assertNull(next(habit(reminder = null), "2026-11-16T10:00:00Z"))
    }
    @Test fun malformedOrEmptySchedulesDoNotScheduleEveryDay() {
        assertNull(next(habit(reminder = "25:61"), "2026-11-16T10:00:00Z"))
        assertNull(next(habit("Tùy chỉnh", ""), "2026-11-16T10:00:00Z"))
        assertNull(next(habit("Ngày cụ thể", "bad"), "2026-11-16T10:00:00Z"))
    }
    @Test fun timezoneRecalculationKeepsLocalHour() {
        val now = Instant.parse("2026-11-16T10:00:00Z")
        assertEquals("2026-11-17T02:00:00Z", nextHabitReminder(habit(), now, TimeZone.of("America/Los_Angeles")).toString())
    }
    @Test fun calendarDaysAcrossDstDoNotAddFixed24Hours() {
        val now = Instant.parse("2026-03-07T15:00:00Z")
        val next = nextHabitReminder(habit(reminder = "09:00"), now, TimeZone.of("America/New_York"))
        assertEquals("2026-03-08T13:00:00Z", next.toString())
    }
    @Test fun aPauseStartingTomorrowResumesAfterTheEndDate() {
        val paused = habit().copy(pauseFrom = "2026-11-17", pauseUntil = "2026-11-30")
        assertEquals("2026-12-01T11:00:00Z", next(paused, "2026-11-16T12:00:00Z"))
    }

    @Test fun archivedHabitsKeepPastSchedulesAndStopFutureReminders() {
        val archived = habit().copy(archivedFrom = "2026-11-17")
        assertEquals("2026-11-16T11:00:00Z", next(archived, "2026-11-16T10:00:00Z"))
        assertNull(next(archived, "2026-11-16T12:00:00Z"))
    }

    @Test fun skippingAndMovingOnlyAffectSelectedSessions() {
        val plan = HabitPlan(days = mapOf(
            "2026-11-16" to HabitDayChange(reason = "Rest"),
            "2026-11-18" to HabitDayChange(movedTo = "2026-11-19"),
        ))
        val planned = habit("Tùy chỉnh", "1,3,5").copy(plan = plan)
        assertFalse(planned.isScheduledOn(LocalDate.parse("2026-11-16")))
        assertFalse(planned.isScheduledOn(LocalDate.parse("2026-11-18")))
        assertTrue(planned.isScheduledOn(LocalDate.parse("2026-11-19")))
        assertEquals("2026-11-19T11:00:00Z", next(planned, "2026-11-16T10:00:00Z"))
        assertEquals("2026-11-23T11:00:00Z", next(planned, "2026-11-20T12:00:00Z"))
    }

    @Test fun weeklySessionsCountEachDayOnceAndKeepEarlierTargets() {
        val planned = habit().copy(plan = HabitPlan(goals = mapOf(
            "2026-11-16" to HabitGoal(2, weekly = true, countSessions = true),
        )))
        val monday = LocalDate.parse("2026-11-16")
        val friday = LocalDate.parse("2026-11-20")
        val records = mapOf(monday to 20, friday to 15)
        assertEquals(HabitGoal(20), planned.goalOn(LocalDate.parse("2026-11-15")))
        assertEquals(1, planned.weekValue(monday, records))
        assertEquals(2, planned.weekValue(friday, records))
        assertTrue(planned.meetsGoalOn(friday, 15, planned.weekValue(friday, records)))
    }

    @Test fun multipleRemindersContinueOnTheSameScheduledDay() {
        val planned = habit().copy(plan = HabitPlan(extraReminderTimes = listOf("08:00", "21:00")))
        assertEquals("2026-11-16T01:00:00Z", next(planned, "2026-11-16T00:00:00Z"))
        assertEquals("2026-11-16T14:00:00Z", next(planned, "2026-11-16T11:00:00Z"))
        assertEquals("2026-11-17T01:00:00Z", next(planned, "2026-11-16T14:00:00Z"))
        assertNull(next(planned.copy(reminderTime = null), "2026-11-16T00:00:00Z"))
    }

    @Test fun incompleteOnlyRemindersRespectDailyAndWeeklyTargets() {
        val date = LocalDate.parse("2026-11-17")
        val original = habit().copy(goalValue = 20)
        val daily = original.copy(plan = HabitPlan(remindOnlyIfIncomplete = true))
        assertNull(original.remainingReminderTarget(date, emptyMap()))
        assertEquals(8, daily.remainingReminderTarget(date, mapOf(date to 12)))
        assertEquals(0, daily.remainingReminderTarget(date, mapOf(date to 21)))
        val monday = LocalDate.parse("2026-11-16")
        val weekly = daily.copy(plan = daily.plan.copy(goals = mapOf(monday.toString() to HabitGoal(30, weekly = true))))
        assertEquals(5, weekly.remainingReminderTarget(date, mapOf(monday to 20, date to 5)))
    }
}
