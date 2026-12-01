package loli.kanna.jobtracker.presentation.habit.agenda

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.example.shared.domain.model.HabitItem
import com.example.shared.domain.model.HabitType
import com.example.shared.domain.model.goalOn
import com.example.shared.domain.model.needsDailyCatchUp
import com.example.shared.domain.repository.HabitRepository
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.datetime.*
import loli.kanna.jobtracker.presentation.habit.detail.HabitDetailScreen
import loli.kanna.jobtracker.presentation.habit.detail.HabitProgressEditDialog
import loli.kanna.jobtracker.presentation.habit.habitExtra
import loli.kanna.localization.weekdayLabel
import org.koin.compose.koinInject
import kotlin.time.Clock

private sealed interface AgendaState {
    data object Loading : AgendaState
    data object Failed : AgendaState
    data class Ready(val days: List<List<HabitItem>>) : AgendaState
}

internal class HabitAgendaScreen : Screen {
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val repository = koinInject<HabitRepository>()
        val zone = TimeZone.currentSystemDefault()
        val today = Clock.System.todayIn(zone)
        var catchUp by rememberSaveable { mutableStateOf(false) }
        var editKey by rememberSaveable { mutableStateOf<String?>(null) }
        var retry by remember { mutableIntStateOf(0) }
        val start = if (catchUp) today.minus(1, DateTimeUnit.DAY) else today
        val dates = remember(start, catchUp) {
            List(7) { start.plus(if (catchUp) -it else it, DateTimeUnit.DAY) }
        }
        val flow = remember(repository, dates, retry) {
            combine<List<HabitItem>, AgendaState>(dates.map(repository::getAllHabitItems)) { days ->
                AgendaState.Ready(days.toList())
            }.catch { emit(AgendaState.Failed) }
        }
        val state by key(flow) { flow.collectAsStateWithLifecycle(AgendaState.Loading) }
        val days = (state as? AgendaState.Ready)?.days
        val rowsByDate = remember(days, dates, catchUp, zone) {
            days?.let { entries ->
                dates.zip(entries).map { (date, items) ->
                    date to items
                        .filter { item ->
                            date >= item.habit.createdAt.toLocalDateTime(zone).date &&
                                (!catchUp || item.needsDailyCatchUp(date))
                        }
                        .sortedWith(compareBy({ it.habit.startTime == null }, { it.habit.startTime }, { it.habit.name }))
                }.filter { (_, items) -> !catchUp || items.isNotEmpty() }
            }
        }
        val snackbar = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val savedLabel = habitExtra("Đã lưu tiến độ", "Progress saved")

        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(habitExtra("Lịch thói quen", "Habit agenda")) },
                    navigationIcon = {
                        IconButton(onClick = { navigator.pop() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, habitExtra("Quay lại", "Back"))
                        }
                    },
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Box(
                Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                        SegmentedButton(
                            selected = !catchUp,
                            onClick = { catchUp = false },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            icon = {},
                        ) { Text(habitExtra("Sắp tới", "Upcoming")) }
                        SegmentedButton(
                            selected = catchUp,
                            onClick = { catchUp = true },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            icon = {},
                        ) { Text(habitExtra("Ghi bù", "Catch up")) }
                    }
                    val first = if (catchUp) dates.last() else dates.first()
                    val last = if (catchUp) dates.first() else dates.last()
                    Text(
                        "$first – $last",
                        Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val listState = key(catchUp) { rememberLazyListState() }
                    when {
                        state == AgendaState.Failed -> {
                            TextButton(onClick = { retry++ }, modifier = Modifier.padding(horizontal = 20.dp)) {
                                Text(habitExtra("Không tải được lịch. Thử lại", "Could not load agenda. Retry"))
                            }
                        }
                        rowsByDate == null -> CircularProgressIndicator(
                            Modifier.align(Alignment.CenterHorizontally).padding(16.dp),
                        )
                        else -> LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (rowsByDate.isEmpty()) {
                                item {
                                    Text(habitExtra("Không có buổi nào cần ghi bù.", "No check-ins to catch up on."))
                                }
                            }
                            rowsByDate.forEach { (date, scheduled) ->
                                item(key = date.toString()) {
                                    val weekday = weekdayLabel(date.dayOfWeek.ordinal + 1)
                                    val day = if (date == today) habitExtra("Hôm nay", "Today") else weekday
                                    Text(
                                        "$day · ${date.day}/${date.month.ordinal + 1}",
                                        Modifier.padding(top = 8.dp),
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    if (scheduled.isEmpty()) {
                                        Text(
                                            habitExtra("Không có buổi theo lịch", "Nothing scheduled"),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                items(scheduled, key = { it.agendaKey(date) }) { item ->
                                    AgendaHabitRow(
                                        date = date,
                                        item = item,
                                        catchUp = catchUp,
                                        showCompleted = date == today && item.isCompleted,
                                        open = { navigator.push(HabitDetailScreen(item.habit.id, date, openPlan = date > today)) },
                                        edit = { editKey = item.agendaKey(date) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Keep the dialog attached through the database update that removes a completed row.
        val editing = days?.asSequence()?.flatten()?.firstOrNull { item ->
            item.date?.let { editKey == item.agendaKey(it) } == true
        }
        val editDate = editing?.date
        if (editing != null && editDate != null) {
            key(editKey) {
                HabitProgressEditDialog(
                    date = editDate,
                    old = editing.progress.takeIf { editing.recorded },
                    unit = editing.habit.goalUnit,
                    dismiss = { editKey = null },
                    habitName = editing.habit.name,
                    save = { value ->
                        repository.recordHabitProgress(editing.habit.id, editDate, value)
                        snackbar.currentSnackbarData?.dismiss()
                        scope.launch { snackbar.showSnackbar(savedLabel, duration = SnackbarDuration.Short) }
                    },
                )
            }
        }
    }
}

private fun HabitItem.agendaKey(date: LocalDate): String = "$date:${habit.id}"

@Composable
private fun AgendaHabitRow(
    date: LocalDate,
    item: HabitItem,
    catchUp: Boolean,
    showCompleted: Boolean,
    open: () -> Unit,
    edit: () -> Unit,
) {
    val habit = item.habit
    val goal = habit.goalOn(date)
    val unit = if (goal.countSessions) habitExtra("buổi", "sessions") else habit.goalUnit
    val target = when {
        habit.habitType == HabitType.QUIT -> habitExtra("Giới hạn ${goal.value} $unit", "Limit ${goal.value} $unit")
        goal.weekly -> habitExtra("${goal.value} $unit/tuần", "${goal.value} $unit/week")
        else -> habitExtra("Mục tiêu ${goal.value} $unit", "Target ${goal.value} $unit")
    }.trim()
    val detail = if (catchUp) {
        if (item.recorded) "${item.progress}/${goal.value} $unit".trim()
        else habitExtra("Chưa ghi nhận · $target", "No check-in · $target")
    } else {
        val time = listOfNotNull(habit.startTime, habit.endTime).joinToString("–").ifEmpty {
            habit.reminderTime?.let { habitExtra("Nhắc $it", "Reminder $it") }.orEmpty()
        }
        val status = if (showCompleted) habitExtra("Đã đạt", "Target met") else ""
        listOf(time, target, status).filter { it.isNotEmpty() }.joinToString(" · ")
    }
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                Modifier.weight(1f).clickable(onClick = open).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("${habit.icon} ${habit.name}", style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (catchUp) {
                TextButton(onClick = edit, modifier = Modifier.padding(end = 8.dp)) {
                    Text(habitExtra("Ghi tiến độ", "Log progress"))
                }
            }
        }
    }
}
