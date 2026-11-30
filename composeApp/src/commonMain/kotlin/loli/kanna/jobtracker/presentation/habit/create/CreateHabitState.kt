package loli.kanna.jobtracker.presentation.habit.create

import com.example.shared.domain.model.HabitType
import kotlinx.datetime.LocalDate

data class CreateHabitState(
    val name: String = "",
    val icon: String = "🚶",
    val color: Long = 0xFFFF5722,
    val goalValue: Int = 1,
    val goalUnit: String = "lần",
    val frequency: String = "Hàng ngày",
    val selectedDays: Set<Int> = setOf(1, 2, 3, 4, 5, 6, 7), // 1=Thứ 2, 7=CN
    val specificDates: Set<LocalDate> = emptySet(),
    val reminderTime: String? = null,
    val quickStep: String = "1",
    val remindOnlyIfIncomplete: Boolean = false,
    val extraReminderTimes: List<String> = emptyList(),
    val duplicateGroup: String = "",
    val duplicateGoals: Map<String, com.example.shared.domain.model.HabitGoal> = emptyMap(),
    val reminderPhoto: ByteArray? = null,
    val startTime: String? = null,
    val endTime: String? = null,
    val habitType: HabitType = HabitType.BUILD,
    val goalInput: String = "1",
    val nameError: String? = null,
    val goalError: String? = null,
    val scheduleError: String? = null,
    val saveError: String? = null,
    val isLoading: Boolean = false,
    val loadFailed: Boolean = false,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val showIconPicker: Boolean = false,
    val showColorPicker: Boolean = false,
    val showDatePicker: Boolean = false,
)
