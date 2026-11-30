package loli.kanna.jobtracker.presentation.habit.detail

import com.example.shared.domain.model.Habit
import com.example.shared.domain.model.HabitItem
import com.example.shared.domain.model.HabitLog
import kotlinx.datetime.LocalDate

enum class LogFilterAction { ALL, PLUS, MINUS }

data class HabitDetailState(
    val habit: Habit? = null,
    val history: List<HabitItem> = emptyList(),
    val logs: List<HabitLog> = emptyList(),
    val selectedFilterAction: LogFilterAction = LogFilterAction.ALL,
    val selectedFilterDate: LocalDate? = null,
    val isDeleting: Boolean = false,
    val isDeleted: Boolean = false,
    val deleteError: String? = null,
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
) {
    val filteredLogs: List<HabitLog>
        get() = logs.filter { log ->
            (selectedFilterDate == null || log.targetDate == selectedFilterDate) &&
                when (selectedFilterAction) {
                    LogFilterAction.ALL -> true
                    LogFilterAction.PLUS -> log.delta > 0
                    LogFilterAction.MINUS -> log.delta < 0
                }
        }
}
