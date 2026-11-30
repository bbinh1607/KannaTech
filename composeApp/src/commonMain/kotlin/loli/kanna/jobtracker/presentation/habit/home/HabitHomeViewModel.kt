package loli.kanna.jobtracker.presentation.habit.home

import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import com.example.shared.domain.model.HabitItem
import com.example.shared.domain.model.HabitType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.example.shared.domain.repository.HabitRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.datetime.*

class HabitHomeViewModel(
    private val repository: HabitRepository,
    private val settings: com.russhwolf.settings.Settings,
) : ScreenModel {
    private val _state = MutableStateFlow(HabitHomeState())
    val state = _state.asStateFlow()

    private val _options = MutableStateFlow(HabitListOptions(
        status = HabitStatusFilter.entries.firstOrNull { it.name == settings.getStringOrNull("home.status") } ?: HabitStatusFilter.ALL,
        sort = HabitSort.entries.firstOrNull { it.name == settings.getStringOrNull("home.sort") } ?: HabitSort.DEFAULT,
        group = settings.getString("home.group", ""),
        type = HabitType.entries.firstOrNull { it.name == settings.getStringOrNull("home.type") },
        pinnedOnly = settings.getBoolean("home.pinnedOnly", false),
    ))
    internal val options = _options.asStateFlow()
    internal val groups = repository.getHabits()
        .map { habits -> habits.map { it.plan.group }.filter { it.isNotBlank() }.distinct().sorted() }
        .catch { emit(emptyList()) }
        .stateIn(screenModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    internal fun updateOptions(options: HabitListOptions) {
        _options.value = options
        settings.putString("home.status", options.status.name)
        settings.putString("home.sort", options.sort.name)
        settings.putString("home.group", options.group)
        settings.putString("home.type", options.type?.name.orEmpty())
        settings.putBoolean("home.pinnedOnly", options.pinnedOnly)
    }

    fun togglePinned(id: Int) {
        screenModelScope.launch {
            try {
                repository.editPlan(id) { it.plan.copy(pinned = !it.plan.pinned) }
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { progressError() }
        }
    }

    init {
        loadHabits()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun loadHabits() {
        _state.update { it.copy(isLoading = true) }
        state.map { it.selectedDate to it.loadRevision }
            .distinctUntilChanged()
            .flatMapLatest { (date, revision) ->
                flow {
                    emitAll(combine(repository.getAllHabitItems(date), repository.hasHabits()) { habits, hasAny ->
                        Triple(revision, habits, hasAny)
                    })
                }.catch {
                    _state.update { current ->
                        if (current.loadRevision == revision) current.copy(isLoading = false, loadFailed = true, habits = emptyList())
                        else current
                    }
                }
            }.onEach { (revision, habits, hasAny) ->
                _state.update {
                    if (it.loadRevision == revision) {
                        it.copy(habits = habits, hasAnyHabits = hasAny, isLoading = false, loadFailed = false)
                    } else it
                }
            }.launchIn(screenModelScope)
    }

    fun retryLoading() {
        _state.update { it.copy(isLoading = true, loadFailed = false, loadRevision = it.loadRevision + 1) }
    }

    fun onDateSelected(date: LocalDate) {
        _state.update {
            if (date == it.selectedDate) it
            else it.copy(
                selectedDate = date,
                isLoading = true,
                loadFailed = false,
                habits = emptyList(),
                loadRevision = it.loadRevision + 1,
            )
        }
    }

    data class ProgressEdit(val id: Int, val date: LocalDate, val value: Int, val previous: Int?, val logId: Long)

    private val writes = Mutex()
    private val _pendingWrites = MutableStateFlow<Map<Pair<Int, LocalDate>, Int>>(emptyMap())
    val pendingWrites = _pendingWrites.asStateFlow()
    private val _edits = MutableSharedFlow<ProgressEdit>(extraBufferCapacity = 16)
    val edits = _edits.asSharedFlow()

    fun updateHabitProgress(item: HabitItem, delta: Int) = changeProgress(item) { date ->
        repository.updateHabitProgress(item.habit.id, date, delta)
    }

    fun addAmount(item: HabitItem, value: Int) = changeProgress(item) { date ->
        repository.updateHabitProgress(item.habit.id, date, value)
    }

    fun meetGoal(item: HabitItem) = changeProgress(item) { date ->
        repository.meetBuildGoal(item.habit.id, date)
    }

    fun recordProgress(item: HabitItem, value: Int) = changeProgress(item) { date ->
        repository.recordHabitProgress(item.habit.id, date, value)
    }

    private fun changeProgress(item: HabitItem, write: suspend (LocalDate) -> HabitItem) {
        val date = item.date ?: _state.value.selectedDate
        val key = item.habit.id to date
        _pendingWrites.update { it + (key to ((it[key] ?: 0) + 1)) }
        screenModelScope.launch {
            try {
                writes.withLock {
                    val updated = write(date)
                    updated.progressEdit?.let { change ->
                        _edits.tryEmit(ProgressEdit(item.habit.id, date, updated.progress, change.previous, change.logId))
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { progressError() }
            finally {
                _pendingWrites.update { pending ->
                    val count = pending[key] ?: 0
                    if (count <= 1) pending - key else pending + (key to (count - 1))
                }
            }
        }
    }

    fun undo(edit: ProgressEdit) {
        screenModelScope.launch {
            try {
                writes.withLock {
                    if (!repository.undoHabitProgress(edit.id, edit.date, edit.value, edit.previous, edit.logId)) progressError()
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { progressError() }
        }
    }

    private fun progressError() {
        _state.update { it.copy(error = "Không cập nhật được tiến độ. Vui lòng thử lại.") }
    }

    fun dismissError() { _state.update { it.copy(error = null) } }

}
