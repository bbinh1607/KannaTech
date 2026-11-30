package loli.kanna.jobtracker.presentation.habit.detail

import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import com.example.shared.domain.repository.HabitRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.datetime.LocalDate

class HabitDetailViewModel(
    private val repository: HabitRepository,
    private val habitId: Int
) : ScreenModel {

    private val _state = MutableStateFlow(HabitDetailState())
    val state = _state.asStateFlow()
    private var loadJob: Job? = null

    init {
        loadHabitDetail()
    }

    fun loadHabitDetail() {
        loadJob?.cancel()
        _state.update { it.copy(isLoading = true, loadFailed = false) }
        loadJob = screenModelScope.launch {
            try {
                combine(
                    repository.getHabitByIdFlow(habitId),
                    repository.getCompletionHistory(habitId),
                    repository.getLogsForHabit(habitId),
                    ::Triple,
                ).collect { (habit, history, logs) ->
                    _state.update { it.copy(habit = habit, history = history, logs = logs, isLoading = false) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false, loadFailed = true) }
            }
        }
    }

    private val _planError = MutableStateFlow(false)
    val planError = _planError.asStateFlow()

    fun editPlan(transform: (com.example.shared.domain.model.Habit) -> com.example.shared.domain.model.HabitPlan) {
        screenModelScope.launch {
            _planError.value = false
            try { repository.editPlan(habitId, transform) }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { _planError.value = true }
        }
    }

    suspend fun changeProgress(date: LocalDate, value: Int) {
        repository.recordHabitProgress(habitId, date, value)
    }

    fun onFilterActionChange(action: LogFilterAction) {
        _state.update { it.copy(selectedFilterAction = action) }
    }

    fun onFilterDateChange(date: LocalDate?) {
        _state.update { it.copy(selectedFilterDate = date) }
    }

    fun deleteHabit() {
        if (_state.value.isDeleting || _state.value.isDeleted) return
        _state.update { it.copy(isDeleting = true, deleteError = null) }
        screenModelScope.launch {
            try {
                repository.deleteHabit(habitId)
                _state.update { it.copy(isDeleting = false, isDeleted = true) }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { _state.update { it.copy(isDeleting = false, deleteError = "Chưa xóa được thói quen. Vui lòng thử lại.") } }
        }
    }
}
