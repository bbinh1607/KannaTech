package loli.kanna.jobtracker.presentation.habit.home

import com.example.shared.domain.model.HabitItem
import kotlinx.datetime.*
import kotlin.time.Clock

data class HabitHomeState(
    val hasAnyHabits: Boolean = false,
    val habits: List<HabitItem> = emptyList(),
    val selectedDate: LocalDate = Clock.System
        .now()
        .toLocalDateTime(TimeZone.currentSystemDefault())
        .date,
    val isLoading: Boolean = false,
    val loadFailed: Boolean = false,
    internal val loadRevision: Long = 0,
    val error: String? = null,
)
