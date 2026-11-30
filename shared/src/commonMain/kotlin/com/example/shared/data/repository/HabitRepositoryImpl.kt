package com.example.shared.data.repository

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import app.cash.sqldelight.coroutines.mapToOne
import kotlinx.coroutines.flow.distinctUntilChanged
import com.example.shared.cloud.LocalCloudStore
import com.example.shared.db.AppDatabase
import com.example.shared.db.Habit_entity
import com.example.shared.db.Habit_log
import com.example.shared.domain.model.*
import com.example.shared.domain.model.HabitItem
import com.example.shared.domain.model.HabitProgressEdit
import com.example.shared.domain.model.HabitLog
import com.example.shared.domain.model.HabitType
import com.example.shared.domain.model.isScheduledOn
import com.example.shared.domain.model.meetsGoal
import com.example.shared.domain.reminder.ReminderManager
import com.example.shared.domain.repository.HabitRepository
import com.example.shared.domain.repository.ReminderPhotoEdit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus

class HabitRepositoryImpl(
    private val db: AppDatabase,
    private val reminderManager: ReminderManager? = null,
    private val cloud: LocalCloudStore? = null,
) : HabitRepository {
    private val queries = db.habitQueries

    override fun getHabits() = queries.getAllHabits().asFlow().mapToList(Dispatchers.IO).map { rows -> rows.map { it.toReminderHabit() } }

    override fun hasHabits(): Flow<Boolean> = queries.countHabits().asFlow().mapToOne(Dispatchers.IO).map { it > 0 }.distinctUntilChanged()

    override fun getAllHabitItems(date: LocalDate): Flow<List<HabitItem>> {
        val habitsFlow = queries.getAllHabits().asFlow().mapToList(Dispatchers.IO)
        val completionsFlow =
            queries.getCompletionsBetween(date.weekStart().toString(), date.toString()).asFlow().mapToList(Dispatchers.IO)

        return combine(habitsFlow, completionsFlow) { habits, completions ->
            val byHabit = completions.groupBy { it.habitId }
            habits
                .filter { habitEntity ->
                    habitEntity.toReminderHabit().isScheduledOn(date)
                }.map { habitEntity ->
                    val habit = habitEntity.toReminderHabit()
                    val records = byHabit[habitEntity.id].orEmpty().associate { LocalDate.parse(it.completedDate) to it.progressValue.toInt() }
                    val completion = records[date]
                    val total = if (habit.goalOn(date).weekly) habit.weekValue(date, records) else 0
                    HabitItem(
                        habit = habit,
                        isCompleted = habit.meetsGoalOn(date, completion, total),
                        recorded = completion != null,
                        weeklyTotal = total,
                        progress = completion ?: 0,
                        date = date,
                    )
                }
        }
    }

    override fun getHabitByIdFlow(id: Int): Flow<Habit?> =
        queries.getHabitById(id.toLong())
            .asFlow()
            .mapToOneOrNull(Dispatchers.IO)
            .map { it?.toReminderHabit() }

    override fun getCompletionHistory(habitId: Int): Flow<List<HabitItem>> {
        val habitFlow =
            queries.getHabitById(habitId.toLong()).asFlow().mapToOneOrNull(Dispatchers.IO)
        val historyFlow =
            queries
                .getCompletionHistoryForHabit(habitId.toLong())
                .asFlow()
                .mapToList(Dispatchers.IO)

        return combine(habitFlow, historyFlow) { habitEntity, history ->
            if (habitEntity == null) return@combine emptyList()
            val habit = habitEntity.toReminderHabit()
            val records = history.associate { LocalDate.parse(it.completedDate) to it.progressValue.toInt() }
            records.map { (date, value) ->
                val total = if (habit.goalOn(date).weekly) habit.weekValue(date, records) else 0
                HabitItem(habit, habit.meetsGoalOn(date, value, total), value, date, weeklyTotal = total)
            }
        }
    }

    override suspend fun insertLog(log: HabitLog) {
        queries.transaction {
            val habitId = log.habitId.toLong()
            queries.insertLog(
                habitId = habitId,
                actionTime = log.actionTime.toEpochMilliseconds(),
                targetDate = log.targetDate.toString(),
                delta = log.delta.toLong(),
                newValue = log.newValue.toLong(),
            )
            if (cloud != null && queries.getHabitById(habitId).executeAsOneOrNull() != null) {
                cloud.changed(log.habitId)
            }
        }
    }

    override fun getLogsForHabit(habitId: Int): Flow<List<HabitLog>> =
        queries
            .getLogsForHabit(habitId.toLong())
            .asFlow()
            .mapToList(Dispatchers.IO)
            .map { logs ->
                logs.map { it.toDomain() }
            }

    override suspend fun getHabitById(id: Int): Habit? = queries.getHabitById(id.toLong()).executeAsOneOrNull()?.toReminderHabit()

    override suspend fun getReminderPhoto(habitId: Int): ByteArray? = kotlinx.coroutines.withContext(Dispatchers.IO) {
        db.reminderPhotoQueries.getPhoto(habitId.toLong()).executeAsOneOrNull()
    }

    override suspend fun upsertHabit(habit: Habit, reminderPhoto: ReminderPhotoEdit?, updatePlan: ((HabitPlan) -> HabitPlan)?) = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val save = {
            val savedId = queries.transactionWithResult {
                val existing = if (habit.id != 0) queries.getHabitById(habit.id.toLong()).executeAsOneOrNull() else null
                check(habit.id == 0 || existing != null) { "Habit no longer exists" }
                queries.insertHabit(
                    id = if (habit.id == 0) null else habit.id.toLong(),
                    name = habit.name,
                    icon = habit.icon,
                    color = habit.color,
                    goalValue = habit.goalValue.toLong(),
                    goalUnit = habit.goalUnit,
                    frequency = habit.frequency,
                    repeatDays = habit.repeatDays,
                    reminderTime = habit.reminderTime,
                    startTime = habit.startTime,
                    endTime = habit.endTime,
                    habitType = habit.habitType.name,
                    createdAt = existing?.createdAt ?: habit.createdAt.toEpochMilliseconds(),
                    pauseFrom = existing?.pauseFrom,
                    pauseUntil = existing?.pauseUntil,
                    archivedFrom = existing?.archivedFrom,
                    plan_json = HabitPlan.decode(existing?.plan_json).let { existingPlan ->
                        (updatePlan?.invoke(existingPlan) ?: existingPlan).validate(habit.habitType).encode()
                    },
                )
                val id = if (habit.id == 0) queries.lastInsertedHabitId().executeAsOne().toInt() else habit.id
                reminderPhoto?.let { edit ->
                    val bytes = edit.jpeg
                    if (bytes == null) db.reminderPhotoQueries.deletePhoto(id.toLong())
                    else {
                        require(bytes.isNotEmpty() && bytes.size <= ReminderPhotoEdit.MAX_BYTES)
                        db.reminderPhotoQueries.putPhoto(id.toLong(), bytes)
                    }
                }
                cloud?.changed(id)
                id
            }
            val savedHabit = queries.getHabitById(savedId.toLong()).executeAsOne().toReminderHabit()
            // scheduleReminder always replaces/cancels the previous alarm, including when disabled.
            reminderManager?.scheduleReminder(savedHabit)
            Unit
        }
        if (reminderManager != null) reminderManager.withReminderLock(save) else save()
    }

    override suspend fun editPlan(id: Int, transform: (Habit) -> HabitPlan) =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            val save = {
                val updated = queries.transactionWithResult {
                    val habit = checkNotNull(queries.getHabitById(id.toLong()).executeAsOneOrNull()).toReminderHabit()
                    val plan = transform(habit).validate(habit.habitType)
                    if (plan != habit.plan) {
                        queries.updateHabitPlan(plan.encode(), id.toLong())
                        cloud?.changed(id)
                    }
                    habit.copy(plan = plan)
                }
                reminderManager?.scheduleReminder(updated)
                Unit
            }
            if (reminderManager != null) reminderManager.withReminderLock(save) else save()
        }

    override suspend fun setHabitScheduleStatus(
        id: Int, pauseFrom: String?, pauseUntil: String?, archivedFrom: String?,
    ) = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val save = {
            queries.transaction {
                check(queries.getHabitById(id.toLong()).executeAsOneOrNull() != null)
                queries.updateScheduleStatus(pauseFrom, pauseUntil, archivedFrom, id.toLong())
                cloud?.changed(id)
            }
            reminderManager?.scheduleReminder(queries.getHabitById(id.toLong()).executeAsOne().toReminderHabit())
            Unit
        }
        if (reminderManager != null) reminderManager.withReminderLock(save) else save()
    }

    override suspend fun deleteHabit(id: Int) = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val remove = {
            queries.transaction {
                if (queries.getHabitById(id.toLong()).executeAsOneOrNull() != null) cloud?.changed(id, deleted = true)
                queries.deleteLogsForHabit(id.toLong())
                queries.deleteCompletionsForHabit(id.toLong())
                db.reminderPhotoQueries.deletePhoto(id.toLong())
                queries.deleteHabit(id.toLong())
            }
            reminderManager?.cancelReminder(id)
            Unit
        }
        if (reminderManager != null) reminderManager.withReminderLock(remove) else remove()
    }

    override suspend fun updateHabitProgress(habitId: Int, date: LocalDate, delta: Int): HabitItem =
        writeProgress(habitId, date) { _, current -> (current.toLong() + delta.toLong()).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt() }

    // Legacy absolute-value entry point uses the same transaction and log mechanism.
    override suspend fun toggleHabitCompletion(habitId: Int, date: LocalDate, value: Int) {
        writeProgress(habitId, date) { _, _ -> value.coerceAtLeast(0) }
    }

    override suspend fun meetBuildGoal(habitId: Int, date: LocalDate): HabitItem =
        writeProgress(habitId, date) { habit, current ->
            if (habit.habitType == HabitType.BUILD && habit.isScheduledOn(date) && !habit.goalOn(date).weekly) maxOf(habit.goalOn(date).value, current)
            else current
        }

    override suspend fun recordHabitProgress(habitId: Int, date: LocalDate, value: Int): HabitItem =
        writeProgress(habitId, date) { _, _ -> value.coerceAtLeast(0) }

    override suspend fun undoHabitProgress(habitId: Int, date: LocalDate, expected: Int, previous: Int?, logId: Long): Boolean =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            queries.transactionWithResult {
                val id = habitId.toLong()
                val day = date.toString()
                if (queries.getCompletionForHabitByDate(id, day).executeAsOneOrNull()?.progressValue != expected.toLong() ||
                    queries.lastHabitLogId(id, day).executeAsOneOrNull() != logId) {
                    return@transactionWithResult false
                }
                if (previous == null) queries.deleteCompletion(id, day)
                else queries.insertCompletion(id, day, previous.toLong())
                queries.insertLog(id, kotlin.time.Clock.System.now().toEpochMilliseconds(), day,
                    (previous ?: 0).toLong() - expected, (previous ?: 0).toLong())
                cloud?.changed(habitId)
                true
            }
        }

    private suspend fun writeProgress(habitId: Int, date: LocalDate, calculate: (Habit, Int) -> Int): HabitItem =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            queries.transactionWithResult {
                val habit = checkNotNull(queries.getHabitById(habitId.toLong()).executeAsOneOrNull()) { "Habit no longer exists" }.toReminderHabit()
                val recorded = queries.getCompletionForHabitByDate(habitId.toLong(), date.toString()).executeAsOneOrNull()?.progressValue?.toInt()
                val previous = recorded ?: 0
                val next = calculate(habit, previous)
                val shouldWrite = next != previous || (recorded == null && habit.habitType == HabitType.QUIT)
                if (shouldWrite) {
                    cloud?.changed(habitId)
                    queries.insertCompletion(habitId.toLong(), date.toString(), next.toLong())
                    queries.insertLog(
                        habitId = habitId.toLong(), actionTime = kotlin.time.Clock.System.now().toEpochMilliseconds(),
                        targetDate = date.toString(), delta = next.toLong() - previous.toLong(), newValue = next.toLong(),
                    )
                }
                val goal = habit.goalOn(date)
                val total = if (goal.weekly) {
                    val records = queries.getCompletionHistoryForHabit(habitId.toLong()).executeAsList()
                        .associate { LocalDate.parse(it.completedDate) to it.progressValue.toInt() }
                    habit.weekValue(date, records)
                } else 0
                HabitItem(
                    habit, habit.meetsGoalOn(date, next.takeIf { shouldWrite || recorded != null }, total), next, date,
                    weeklyTotal = total,
                    recorded = shouldWrite || recorded != null,
                    progressEdit = if (shouldWrite) HabitProgressEdit(recorded, queries.lastInsertedHabitId().executeAsOne()) else null,
                )
            }
        }

    private fun Habit_log.toDomain(): HabitLog =
        HabitLog(
            id = id.toInt(),
            habitId = habitId.toInt(),
            actionTime = Instant.fromEpochMilliseconds(actionTime),
            targetDate = LocalDate.parse(targetDate),
            delta = delta.toInt(),
            newValue = newValue.toInt(),
        )
}

internal fun Habit_entity.toReminderHabit(): Habit =
        Habit(
            id = id.toInt(),
            name = name,
            icon = icon,
            color = color,
            goalValue = goalValue.toInt(),
            goalUnit = goalUnit,
            frequency = frequency,
            repeatDays = repeatDays,
            reminderTime = reminderTime,
            startTime = startTime,
            endTime = endTime,
            habitType = HabitType.valueOf(habitType),
            createdAt = Instant.fromEpochMilliseconds(createdAt),
            pauseFrom = pauseFrom,
            pauseUntil = pauseUntil,
            archivedFrom = archivedFrom,
            plan = HabitPlan.decode(plan_json),
        )
