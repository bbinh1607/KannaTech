package com.example.shared.cloud

import com.example.shared.data.repository.toReminderHabit
import com.example.shared.db.AppDatabase
import com.example.shared.domain.model.HabitType
import com.example.shared.domain.model.validate
import com.example.shared.domain.reminder.ReminderManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class HabitBackupFile(val version: Int, val habits: List<CloudPayload>)

class HabitBackup(private val db: AppDatabase, private val store: LocalCloudStore, private val reminders: ReminderManager) {
    private fun snapshot() = db.transactionWithResult {
        db.habitQueries.getAllHabits().executeAsList().mapNotNull { store.export(it.id) }
    }

    suspend fun exportJson() = withContext(Dispatchers.IO) {
        Json.encodeToString(HabitBackupFile(1, snapshot()))
    }

    suspend fun exportCsv() = withContext(Dispatchers.IO) {
        fun cell(value: String): String {
            val safe = if (value.trimStart().firstOrNull() in listOf('=', '+', '-', '@')) "'$value" else value
            return buildString { append('"'); append(safe.replace("\"", "\"\"")); append('"') }
        }
        buildString {
            appendLine("habit,type,goal,unit,date,value")
            snapshot().forEach { habit ->
                val prefix = listOf(cell(habit.name), habit.habitType, habit.goalValue.toString(), cell(habit.goalUnit)).joinToString(",")
                if (habit.completions.isEmpty()) appendLine("$prefix,,")
                habit.completions.forEach { appendLine("$prefix,${it.date},${it.value}") }
            }
        }
    }

    suspend fun preview(json: String) = withContext(Dispatchers.IO) {
        require(json.length <= 16 * 1024 * 1024)
        Json.decodeFromString<HabitBackupFile>(json).also { file ->
            require(file.version == 1)
            file.habits.forEach { habit ->
                require(habit.name.isNotBlank() && habit.icon.isNotBlank() && habit.createdAt >= 0)
                require(habit.habitType in listOf("BUILD", "QUIT"))
                habit.plan?.validate(HabitType.valueOf(habit.habitType))
                require(habit.goalValue >= if (habit.habitType == "BUILD") 1 else 0)
                require(habit.frequency in listOf("Hàng ngày", "Tùy chỉnh", "Ngày cụ thể"))
                val days = habit.repeatDays.orEmpty().split(',').filter { it.isNotEmpty() }
                when (habit.frequency) {
                    "Tùy chỉnh" -> require(days.isNotEmpty() && days.all { it.toIntOrNull() in 1..7 })
                    "Ngày cụ thể" -> { require(days.isNotEmpty()); days.forEach { LocalDate.parse(it) } }
                    else -> require(days.isEmpty())
                }
                listOfNotNull(habit.reminderTime, habit.startTime, habit.endTime).forEach { LocalTime.parse(it) }
                listOfNotNull(habit.pauseFrom, habit.pauseUntil, habit.archivedFrom).forEach { LocalDate.parse(it) }
                require((habit.pauseFrom == null) == (habit.pauseUntil == null))
                if (habit.pauseFrom != null && habit.pauseUntil != null) require(habit.pauseFrom <= habit.pauseUntil)
                require(habit.completions.distinctBy { it.date }.size == habit.completions.size)
                habit.completions.forEach { LocalDate.parse(it.date); require(it.value >= 0) }
                habit.logs.forEach { LocalDate.parse(it.targetDate); require(it.newValue >= 0 && it.actionTime >= 0) }
            }
        }
    }

    /** Imports independent copies and leaves the original habits and account binding intact. */
    suspend fun restore(file: HabitBackupFile) = withContext(Dispatchers.IO) {
        reminders.withReminderLock {
            val ids = db.transactionWithResult {
                file.habits.map { payload -> store.writePayload(null, payload).also { store.changed(it.toInt()) } }
            }
            ids.forEach { reminders.scheduleReminder(db.habitQueries.getHabitById(it).executeAsOne().toReminderHabit()) }
        }
    }
}
