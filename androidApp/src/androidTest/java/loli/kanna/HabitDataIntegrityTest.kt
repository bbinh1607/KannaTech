package loli.kanna

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.shared.domain.model.*
import com.example.shared.domain.repository.HabitRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.produceIn
import kotlinx.datetime.LocalDate
import kotlin.time.Instant
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class HabitDataIntegrityTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val repository get() = GlobalContext.get().get<HabitRepository>()
    private val ids = mutableListOf<Int>()
    private val date = LocalDate(2026, 11, 16)
    private fun create(): Habit {
        val habit = Habit(name = "_KANNA_DATA_TEST_${UUID.randomUUID()}", icon = "⏰", color = 0L,
            goalValue = 20, goalUnit = "phút", frequency = "Hàng ngày", reminderTime = null,
            createdAt = Instant.parse("2026-01-01T00:00:00Z"))
        runBlocking { repository.upsertHabit(habit) }
        val id = context.openOrCreateDatabase("jobs.db", Context.MODE_PRIVATE, null).use { db ->
            db.rawQuery("SELECT id FROM habit_entity WHERE name = ?", arrayOf(habit.name)).use { c -> check(c.moveToFirst()); c.getInt(0) }
        }
        ids += id
        return habit.copy(id = id)
    }
    private fun count(table: String, id: Int): Int = context.openOrCreateDatabase("jobs.db", Context.MODE_PRIVATE, null).use { db ->
        db.rawQuery("SELECT COUNT(*) FROM $table WHERE habitId = ?", arrayOf(id.toString())).use { c -> c.moveToFirst(); c.getInt(0) }
    }
    @After fun cleanup() { ids.forEach { runBlocking { repository.deleteHabit(it) } } }

    @Test fun concurrentIncrementsDoNotLoseProgressOrLogs() = runBlocking {
        val habit = create()
        coroutineScope { (1..100).map { async(Dispatchers.Default) { repository.updateHabitProgress(habit.id, date, 1) } }.awaitAll() }
        val item = repository.getAllHabitItems(date).first().first { it.habit.id == habit.id }
        val logs = repository.getLogsForHabit(habit.id).first()
        assertEquals(100, item.progress)
        assertEquals(100, logs.size)
        assertEquals((1..100).toSet(), logs.map { it.newValue }.toSet())
        assertTrue(logs.all { it.delta == 1 && it.targetDate == date })
    }
    @Test fun logFailureRollsBackCompletionUpdate() = runBlocking {
        val habit = create()
        repository.updateHabitProgress(habit.id, date, 1)
        val trigger = "test_abort_log_${habit.id}"
        context.openOrCreateDatabase("jobs.db", Context.MODE_PRIVATE, null).use { db ->
            db.execSQL("CREATE TRIGGER $trigger BEFORE INSERT ON habit_log WHEN NEW.habitId = ${habit.id} BEGIN SELECT RAISE(ABORT, 'test log failure'); END")
        }
        try {
            var failed = false
            try { repository.updateHabitProgress(habit.id, date, 2) } catch (_: Exception) { failed = true }
            assertTrue("Expected the injected log write to fail", failed)
            assertEquals(1, repository.getCompletionHistory(habit.id).first().single().progress)
            assertEquals(1, repository.getLogsForHabit(habit.id).first().size)
        } finally {
            context.openOrCreateDatabase("jobs.db", Context.MODE_PRIVATE, null).use { it.execSQL("DROP TRIGGER IF EXISTS $trigger") }
        }
        assertEquals(3, repository.updateHabitProgress(habit.id, date, 2).progress)
    }
    @Test fun absoluteAndDeltaUpdatesShareLogsAndClampAtZero() = runBlocking {
        val habit = create()
        repository.toggleHabitCompletion(habit.id, date, 3)
        repository.toggleHabitCompletion(habit.id, date, 3) // Repeated checkbox/set actions are idempotent.
        assertEquals(0, repository.updateHabitProgress(habit.id, date, -5).progress)
        repository.updateHabitProgress(habit.id, date, -1)
        val logs = repository.getLogsForHabit(habit.id).first()
        assertEquals(2, logs.size)
        assertEquals(setOf(3, -3), logs.map { it.delta }.toSet())
        assertEquals(setOf(0, 3), logs.map { it.newValue }.toSet())
    }
    @Test fun progressForDifferentDatesIsIndependent() = runBlocking {
        val habit = create()
        repository.updateHabitProgress(habit.id, date, 4)
        repository.updateHabitProgress(habit.id, LocalDate(2026, 11, 17), 2)
        val history = repository.getCompletionHistory(habit.id).first().associate { it.date to it.progress }
        assertEquals(4, history[date]); assertEquals(2, history[LocalDate(2026, 11, 17)])
    }
    @Test fun deleteRemovesCompletionLogsAndRejectsLateProgressOrEdit() = runBlocking {
        val habit = create()
        repository.updateHabitProgress(habit.id, date, 5)
        repository.updateHabitProgress(habit.id, LocalDate(2026, 11, 17), 2)
        repository.deleteHabit(habit.id)
        assertNull(repository.getHabitById(habit.id))
        assertEquals(0, count("habit_completion", habit.id)); assertEquals(0, count("habit_log", habit.id))
        var progressFailed = false
        try { repository.updateHabitProgress(habit.id, date, 1) } catch (_: IllegalStateException) { progressFailed = true }
        assertTrue(progressFailed)
        var editFailed = false
        try { repository.upsertHabit(habit.copy(name = "Stale edit")) } catch (_: IllegalStateException) { editFailed = true }
        assertTrue(editFailed); assertNull(repository.getHabitById(habit.id))
    }
    @Test fun editKeepsOriginalCreationTime() = runBlocking {
        val habit = create()
        repository.upsertHabit(habit.copy(name = "Edited", createdAt = Instant.parse("2026-11-16T12:00:00Z")))
        assertEquals(habit.createdAt, repository.getHabitById(habit.id)?.createdAt)
    }
    @Test fun quitZeroIsDifferentFromMissingAndUndoRestoresMissing() = runBlocking {
        val habit = create()
        repository.upsertHabit(habit.copy(habitType = com.example.shared.domain.model.HabitType.QUIT, goalValue = 0))
        suspend fun item() = repository.getAllHabitItems(date).first().first { it.habit.id == habit.id }
        assertFalse(item().isCompleted)
        assertFalse(item().recorded)
        val edit = checkNotNull(repository.recordHabitProgress(habit.id, date, 0).progressEdit)
        assertTrue(item().isCompleted)
        assertTrue(item().recorded)
        assertTrue(repository.undoHabitProgress(habit.id, date, 0, edit.previous, edit.logId))
        assertFalse(item().recorded)
        assertFalse(item().isCompleted)
    }
    @Test fun backupRestoresCheckInsAndScheduleAsANewHabit() = runBlocking {
        val original = create()
        repository.upsertHabit(original.copy(habitType = com.example.shared.domain.model.HabitType.QUIT, goalValue = 0))
        repository.recordHabitProgress(original.id, date, 0)
        repository.setHabitScheduleStatus(original.id, "2026-11-17", "2026-11-20", null)
        val backup = GlobalContext.get().get<com.example.shared.cloud.HabitBackup>()
        val exported = backup.preview(backup.exportJson())
        val payload = exported.habits.single { it.name == original.name }
        backup.restore(exported.copy(habits = listOf(payload)))
        val restored = repository.getHabits().first().single { it.name == original.name && it.id != original.id }
        ids += restored.id
        assertEquals("2026-11-20", restored.pauseUntil)
        val checkIn = repository.getCompletionHistory(restored.id).first().single()
        assertTrue(checkIn.isCompleted)
        assertEquals(0, checkIn.progress)
        assertEquals(1, repository.getLogsForHabit(restored.id).first().size)
    }
    @Test fun planMovesOnlyOneDateAndPersistsWeeklyProgress() = runBlocking {
        val habit = create()
        val moved = LocalDate(2026, 11, 17)
        repository.upsertHabit(habit.copy(frequency = "Tùy chỉnh", repeatDays = "1,3,5"))
        repository.editPlan(habit.id) { current ->
            current.plan.copy(
                group = "Exercise",
                pinned = true,
                days = mapOf(date.toString() to HabitDayChange(movedTo = moved.toString())),
                goals = mapOf(date.toString() to HabitGoal(2, weekly = true, countSessions = true)),
                notes = mapOf(moved.toString() to listOf("Short walk")),
            )
        }
        assertFalse(repository.getAllHabitItems(date).first().any { it.habit.id == habit.id })
        assertTrue(repository.getAllHabitItems(moved).first().any { it.habit.id == habit.id })
        repository.recordHabitProgress(habit.id, moved, 20)
        val afterMove = repository.getAllHabitItems(moved).first().single { it.habit.id == habit.id }
        assertEquals(1, afterMove.weeklyTotal)
        assertFalse(afterMove.isCompleted)
        assertEquals(listOf("Short walk"), afterMove.habit.plan.notes[moved.toString()])
        assertTrue(afterMove.habit.plan.pinned)
        val wednesday = LocalDate(2026, 11, 18)
        repository.recordHabitProgress(habit.id, wednesday, 30)
        val afterWednesday = repository.getAllHabitItems(wednesday).first().single { it.habit.id == habit.id }
        assertTrue(afterWednesday.isCompleted)
        assertEquals(2, afterWednesday.weeklyTotal)
    }

    @Test fun multiDayProgressKeepsDateOrderAndUpdatesAfterUndo() = runBlocking {
        val habit = create()
        val tuesday = LocalDate(2026, 11, 17)
        val wednesday = LocalDate(2026, 11, 18)
        val nextMonday = LocalDate(2026, 11, 23)
        val dates = listOf(nextMonday, wednesday, tuesday)
        repository.editPlan(habit.id) {
            it.plan.copy(goals = mapOf(date.toString() to HabitGoal(10, weekly = true)))
        }
        repository.recordHabitProgress(habit.id, date, 4)
        repository.recordHabitProgress(habit.id, wednesday, 6)

        val updates = repository.getHabitItems(dates).produceIn(this)
        try {
            fun List<List<HabitItem>>.items() = map { day -> day.single { it.habit.id == habit.id } }
            val initial = withTimeout(5_000) { updates.receive().items() }
            assertEquals(dates, initial.map { it.date })
            assertEquals(listOf(0, 10, 4), initial.map { it.weeklyTotal })
            assertEquals(listOf(false, true, false), initial.map { it.isCompleted })

            val saved = repository.recordHabitProgress(habit.id, tuesday, 7)
            val change = checkNotNull(saved.progressEdit)
            val recorded = withTimeout(5_000) { updates.receive().items() }
            assertEquals(listOf(0, 17, 11), recorded.map { it.weeklyTotal })
            assertTrue(recorded.last().recorded)

            assertTrue(repository.undoHabitProgress(habit.id, tuesday, saved.progress, change.previous, change.logId))
            val restored = withTimeout(5_000) { updates.receive().items() }
            assertEquals(initial, restored)
        } finally {
            updates.cancel()
        }
    }
}
