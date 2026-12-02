package com.example.shared.domain.repository

import com.example.shared.domain.model.Habit
import com.example.shared.domain.model.HabitItem
import com.example.shared.domain.model.HabitLog
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate

interface HabitRepository {
    suspend fun editPlan(id: Int, transform: (Habit) -> com.example.shared.domain.model.HabitPlan)
    fun getHabits(): Flow<List<Habit>>
    suspend fun setHabitScheduleStatus(id: Int, pauseFrom: String?, pauseUntil: String?, archivedFrom: String?)
    suspend fun meetBuildGoal(habitId: Int, date: LocalDate): HabitItem
    suspend fun recordHabitProgress(habitId: Int, date: LocalDate, value: Int): HabitItem
    suspend fun undoHabitProgress(habitId: Int, date: LocalDate, expected: Int, previous: Int?, logId: Long): Boolean
    fun hasHabits(): Flow<Boolean>
    fun getAllHabitItems(date: LocalDate): Flow<List<HabitItem>>
    /** Observes scheduled items for each requested date, in the same order as [dates]. */
    fun getHabitItems(dates: List<LocalDate>): Flow<List<List<HabitItem>>>
    fun getHabitByIdFlow(id: Int): Flow<Habit?>
    suspend fun getHabitById(id: Int): Habit?
    suspend fun getReminderPhoto(habitId: Int): ByteArray?
    suspend fun upsertHabit(
        habit: Habit,
        reminderPhoto: ReminderPhotoEdit? = null,
        updatePlan: ((com.example.shared.domain.model.HabitPlan) -> com.example.shared.domain.model.HabitPlan)? = null,
    )
    suspend fun deleteHabit(id: Int)
    /** Atomically increments current persisted progress and records the effective delta. */
    suspend fun updateHabitProgress(habitId: Int, date: LocalDate, delta: Int): HabitItem
    suspend fun toggleHabitCompletion(habitId: Int, date: LocalDate, value: Int)
    fun getCompletionHistory(habitId: Int): Flow<List<HabitItem>>
    
    // Logging
    suspend fun insertLog(log: HabitLog)
    fun getLogsForHabit(habitId: Int): Flow<List<HabitLog>>
}

/** A null edit leaves the attachment alone. An edit with no bytes removes it. */
class ReminderPhotoEdit(val jpeg: ByteArray?) {
    companion object {
        const val MAX_BYTES = 320 * 1024
    }
}
