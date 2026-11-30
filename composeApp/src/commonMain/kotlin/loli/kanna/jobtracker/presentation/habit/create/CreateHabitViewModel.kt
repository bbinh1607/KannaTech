package loli.kanna.jobtracker.presentation.habit.create

import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import com.example.shared.domain.model.Habit
import com.example.shared.domain.model.HabitType
import com.example.shared.domain.repository.HabitRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

internal data class CreateHabitInput(
    val habitId: Int?,
    val copyFrom: Int?,
    val copySuffix: String,
)

class CreateHabitViewModel internal constructor(
    private val repository: HabitRepository,
    input: CreateHabitInput,
) : ScreenModel {
    private val habitId = input.habitId
    private val copyFrom = input.copyFrom
    private val copySuffix = input.copySuffix
    private val _state = MutableStateFlow(CreateHabitState())
    val state = _state.asStateFlow()

    val availableIcons = listOf(
        "🚶", "🏃", "💧", "📚", "🧘", "🍎", "💪", "🛌", "🚭", "💊",
        "🎸", "🌱", "☕", "🚴", "🏊", "🏀", "🥗", "⏰", "🧹", "💻", "🏛️"
    )

    val availableColors = listOf(
        0xFFFF5722, 0xFF4CAF50, 0xFF2196F3, 0xFFE91E63, 0xFF9C27B0,
        0xFFFFC107, 0xFF795548, 0xFF607D8B, 0xFF00BCD4, 0xFFFF9800,
        0xFF8BC34A, 0xFF009688
    )

    init {
        (habitId ?: copyFrom)?.let(::loadHabitForEdit)
    }

    private fun loadHabitForEdit(id: Int) {
        _state.update { it.copy(isLoading = true, loadFailed = false, saveError = null) }
        screenModelScope.launch {
            try {
                val habit = repository.getHabitById(id) ?: error("Habit not found")
                val photo = repository.getReminderPhoto(id)
                habit.let { habit ->
                    _state.update {
                        it.copy(
                            name = habit.name + if (copyFrom != null) copySuffix else "",
                            icon = habit.icon,
                            color = habit.color,
                            goalValue = habit.goalValue,
                            goalInput = habit.goalValue.toString(),
                            goalUnit = habit.goalUnit,
                            frequency = habit.frequency,
                            selectedDays = if (habit.frequency == "Tùy chỉnh") {
                                habit.repeatDays?.split(",")?.mapNotNull { day -> day.toIntOrNull() }?.toSet() ?: setOf(1, 2, 3, 4, 5, 6, 7)
                            } else {
                                setOf(1, 2, 3, 4, 5, 6, 7)
                            },
                            specificDates = if (habit.frequency == "Ngày cụ thể") {
                                habit.repeatDays?.split(",")?.mapNotNull { dateStr ->
                                    try {
                                        LocalDate.parse(dateStr)
                                    } catch (e: Exception) {
                                        null
                                    }
                                }?.toSet() ?: emptySet()
                            } else {
                                emptySet()
                            },
                            reminderTime = habit.reminderTime,
                            reminderPhoto = photo,
                            quickStep = habit.plan.quickStep.toString(),
                            remindOnlyIfIncomplete = habit.plan.remindOnlyIfIncomplete,
                            extraReminderTimes = habit.plan.extraReminderTimes,
                            duplicateGroup = if (copyFrom != null) habit.plan.group else "",
                            duplicateGoals = if (copyFrom != null) habit.plan.goals else emptyMap(),
                            startTime = habit.startTime,
                            endTime = habit.endTime,
                            habitType = habit.habitType,
                        )
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loadFailed = true, saveError = "Không tải được thói quen. Hãy quay lại và thử lại.") }
            } finally {
                _state.update { it.copy(isLoading = false) }
            }
        }
    }

    fun retryLoading() {
        val id = habitId ?: copyFrom ?: return
        if (!_state.value.isLoading) loadHabitForEdit(id)
    }

    fun onNameChange(name: String) {
        _state.update { it.copy(name = name, nameError = null) }
    }

    fun onIconChange(icon: String) {
        _state.update { it.copy(icon = icon, showIconPicker = false) }
    }

    fun onColorChange(color: Long) {
        _state.update { it.copy(color = color, showColorPicker = false) }
    }

    fun onGoalInputChange(value: String) {
        _state.update { it.copy(goalInput = value, goalValue = value.toIntOrNull() ?: 0, goalError = null) }
    }

    fun onGoalUnitChange(unit: String) {
        _state.update { it.copy(goalUnit = unit) }
    }

    fun onStartTimeChange(time: String?) {
        _state.update { it.copy(startTime = time) }
    }

    fun onEndTimeChange(time: String?) {
        _state.update { it.copy(endTime = time) }
    }

    fun toggleIconPicker(show: Boolean) {
        _state.update { it.copy(showIconPicker = show) }
    }

    fun toggleColorPicker(show: Boolean) {
        _state.update { it.copy(showColorPicker = show) }
    }

    fun toggleDatePicker(show: Boolean) {
        _state.update { it.copy(showDatePicker = show) }
    }

    fun onFrequencyChange(frequency: String) {
        _state.update {
            it.copy(
                frequency = frequency,
                scheduleError = null,
                selectedDays = if (frequency == "Hàng ngày") setOf(1, 2, 3, 4, 5, 6, 7) else it.selectedDays,
            )
        }
    }

    fun toggleDay(day: Int) {
        _state.update {
            val newDays =
                if (it.selectedDays.contains(day)) {
                    if (it.selectedDays.size > 1) it.selectedDays - day else it.selectedDays
                } else {
                    it.selectedDays + day
                }
            it.copy(selectedDays = newDays, frequency = "Tùy chỉnh")
        }
    }

    fun addSpecificDate(date: LocalDate) {
        _state.update {
            it.copy(
                specificDates = it.specificDates + date,
                scheduleError = null,
                frequency = "Ngày cụ thể",
                showDatePicker = false,
            )
        }
    }

    fun removeSpecificDate(date: LocalDate) {
        _state.update { it.copy(specificDates = it.specificDates - date, scheduleError = null) }
    }

    fun onReminderTimeChange(time: String) {
        _state.update { it.copy(reminderTime = time) }
    }

    fun onHabitTypeChange(type: HabitType) {
        _state.update {
            if (type == HabitType.BUILD && it.goalInput == "0") it.copy(habitType = type, goalValue = 1, goalInput = "1")
            else it.copy(habitType = type, goalError = null)
        }
    }

    fun applyTemplate(name: String, icon: String, goal: Int, unit: String, type: HabitType) {
        _state.update { it.copy(name = name, icon = icon, goalValue = goal, goalInput = goal.toString(),
            goalUnit = unit, habitType = type, nameError = null, goalError = null) }
    }

    fun setQuickStep(value: String) { _state.update { it.copy(quickStep = value.filter(Char::isDigit).take(6)) } }

    fun setRemindOnlyIfIncomplete(value: Boolean) { _state.update { it.copy(remindOnlyIfIncomplete = value) } }

    fun addReminderTime(value: String) {
        _state.update { current ->
            if (current.extraReminderTimes.size >= 7 || value == current.reminderTime) current
            else current.copy(extraReminderTimes = (current.extraReminderTimes + value).distinct().sorted())
        }
    }

    fun removeReminderTime(value: String) {
        _state.update { it.copy(extraReminderTimes = it.extraReminderTimes - value) }
    }

    private var photoEdited = false

    fun setReminderPhoto(bytes: ByteArray?) {
        photoEdited = true
        _state.update { it.copy(reminderPhoto = bytes) }
    }

    private var lastReminderTime = "09:30"

    fun toggleReminder(enabled: Boolean) {
        _state.value.reminderTime?.let { lastReminderTime = it }
        _state.update { it.copy(reminderTime = if (enabled) lastReminderTime else null) }
    }

    fun saveHabit() {
        val currentState = _state.value
        if (currentState.isSaving || currentState.isSaved || currentState.isLoading || currentState.loadFailed) return
        val quickStep = currentState.quickStep.toIntOrNull()?.takeIf { it in 1..100000 } ?: return
        val nameError = if (currentState.name.isBlank()) "Nhập tên thói quen" else null
        val minimum = if (currentState.habitType == HabitType.QUIT) 0 else 1
        val goalError = if ((currentState.goalInput.toIntOrNull() ?: -1) < minimum) "Mục tiêu phải là số nguyên lớn hơn 0" else null
        val scheduleError = when {
            currentState.frequency == "Tùy chỉnh" && currentState.selectedDays.isEmpty() -> "Chọn ít nhất một thứ"
            currentState.frequency == "Ngày cụ thể" && currentState.specificDates.isEmpty() -> "Chọn ít nhất một ngày"
            else -> null
        }
        _state.update { it.copy(nameError = nameError, goalError = goalError, scheduleError = scheduleError) }
        if (nameError != null || goalError != null || scheduleError != null) return
        val photoEdit = if (photoEdited || copyFrom != null) com.example.shared.domain.repository.ReminderPhotoEdit(currentState.reminderPhoto) else null
        _state.update { it.copy(isSaving = true, saveError = null) }

        screenModelScope.launch {
            val repeatDaysValue =
                when (currentState.frequency) {
                    "Hàng ngày" -> null
                    "Tùy chỉnh" -> currentState.selectedDays.sorted().joinToString(",")
                    "Ngày cụ thể" -> currentState.specificDates.map { it.toString() }.sorted().joinToString(",")
                    else -> null
                }

            val habit =
                Habit(
                    id = habitId ?: 0,
                    name = currentState.name.trim(),
                    icon = currentState.icon,
                    color = currentState.color,
                    goalValue = currentState.goalValue,
                    goalUnit = currentState.goalUnit.trim(),
                    frequency = currentState.frequency,
                    repeatDays = repeatDaysValue,
                    reminderTime = currentState.reminderTime,
                    startTime = currentState.startTime,
                    endTime = currentState.endTime,
                    habitType = currentState.habitType,
                    createdAt = kotlin.time.Clock.System.now(),
                )
            try {
                repository.upsertHabit(habit, photoEdit) { plan ->
                    plan.copy(
                        group = if (copyFrom != null) currentState.duplicateGroup else plan.group,
                        goals = if (copyFrom != null) currentState.duplicateGoals.filterValues { goal ->
                            habit.habitType == HabitType.BUILD && goal.value > 0 || habit.habitType == HabitType.QUIT && !goal.weekly
                        } else plan.goals,
                        quickStep = quickStep,
                        remindOnlyIfIncomplete = currentState.remindOnlyIfIncomplete,
                        extraReminderTimes = currentState.extraReminderTimes.filterNot { it == currentState.reminderTime },
                    )
                }
                _state.update { it.copy(isSaving = false, isSaved = true) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(isSaving = false, saveError = "Chưa lưu được. Vui lòng thử lại.") }
            }
        }
    }
}
