package loli.kanna.jobtracker.presentation.habit.library

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.example.shared.domain.model.Habit
import com.example.shared.domain.model.isPausedOn
import com.example.shared.domain.repository.HabitRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.datetime.*
import kotlin.time.Clock
import loli.kanna.jobtracker.presentation.habit.detail.HabitDetailScreen
import loli.kanna.jobtracker.presentation.habit.habitExtra
import org.koin.compose.koinInject

class HabitLibraryScreen : Screen {
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val repository = koinInject<HabitRepository>()
        val flow = remember(repository) { repository.getHabits() }
        val habits by flow.collectAsState(emptyList())
        val scope = rememberCoroutineScope()
        val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
        var archived by rememberSaveable { mutableStateOf(false) }
        var fileActionsOpen by rememberSaveable { mutableStateOf(false) }
        var pausedHabit by remember { mutableStateOf<Habit?>(null) }
        var archiveHabit by remember { mutableStateOf<Habit?>(null) }
        var busy by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }

        fun save(habit: Habit, from: String?, until: String?, archive: String?) {
            if (busy) return
            busy = true
            failed = false
            scope.launch {
                try { repository.setHabitScheduleStatus(habit.id, from, until, archive) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { failed = true }
                finally { busy = false }
            }
        }

        Scaffold(topBar = {
            TopAppBar(
                title = { Text(habitExtra("Thư viện", "Library")) },
                navigationIcon = { IconButton(onClick = { navigator.pop() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, habitExtra("Quay lại", "Back"))
                } },
            )
        }) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                            TextButton(modifier = Modifier.fillMaxWidth(), onClick = { fileActionsOpen = !fileActionsOpen }) {
                                Text(habitExtra("Sao lưu và khôi phục bằng tệp", "File backup and restore"), Modifier.weight(1f))
                                Icon(if (fileActionsOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                            }
                            if (fileActionsOpen) Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                HabitBackupActions()
                            }
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!archived, { archived = false }, { Text(habitExtra("Đang dùng", "Active")) })
                        FilterChip(archived, { archived = true }, { Text(habitExtra("Đã lưu trữ", "Archived")) })
                    }
                    if (failed) Text(habitExtra("Không lưu được thay đổi.", "Could not save the change."))
                }
                val visible = habits.filter { (it.archivedFrom != null) == archived }
                if (visible.isEmpty()) item {
                    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Text(
                            if (archived) habitExtra("Chưa có thói quen đã lưu trữ.", "No archived habits yet.")
                            else habitExtra("Chưa có thói quen đang dùng.", "No active habits yet."),
                            Modifier.padding(20.dp),
                        )
                    }
                }
                items(visible, key = { it.id }) { habit ->
                    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
                        Column(Modifier.padding(12.dp)) {
                            TextButton(onClick = { navigator.push(HabitDetailScreen(habit.id)) }) {
                                Text("${habit.icon} ${habit.name}")
                            }
                            val paused = habit.isPausedOn(today)
                            val planned = habit.pauseFrom?.let { it > today.toString() } == true
                            if (paused) Text(habitExtra("Tạm dừng đến ${habit.pauseUntil}", "Paused until ${habit.pauseUntil}"))
                            if (planned) Text(habitExtra("Sẽ tạm dừng từ ${habit.pauseFrom} đến ${habit.pauseUntil}",
                                "Pause scheduled from ${habit.pauseFrom} to ${habit.pauseUntil}"))
                            Row {
                                if (archived) {
                                    TextButton(enabled = !busy, onClick = { save(habit, habit.pauseFrom, habit.pauseUntil, null) }) {
                                        Text(habitExtra("Khôi phục", "Restore"))
                                    }
                                } else {
                                    TextButton(enabled = !busy, onClick = {
                                        when {
                                            planned -> save(habit, null, null, null)
                                            paused -> {
                                                val previousStart = habit.pauseFrom?.takeIf { it < today.toString() }
                                                val previousEnd = previousStart?.let { today.minus(1, DateTimeUnit.DAY).toString() }
                                                save(habit, previousStart, previousEnd, null)
                                            }
                                            else -> pausedHabit = habit
                                        }
                                    }) { Text(when {
                                        planned -> habitExtra("Hủy lịch tạm dừng", "Cancel planned pause")
                                        paused -> habitExtra("Tiếp tục", "Resume")
                                        else -> habitExtra("Tạm dừng", "Pause")
                                    }) }
                                    TextButton(enabled = !busy, onClick = { archiveHabit = habit }) {
                                        Text(habitExtra("Lưu trữ", "Archive"))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        pausedHabit?.let { habit ->
            val picker = rememberDateRangePickerState(
                initialSelectedStartDateMillis = today.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds(),
            )
            val from = picker.selectedStartDateMillis?.let { Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.UTC).date }
            val until = picker.selectedEndDateMillis?.let { Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.UTC).date }
            DatePickerDialog(onDismissRequest = { pausedHabit = null }, confirmButton = {
                TextButton(enabled = from != null && until != null && until >= today, onClick = {
                    save(habit, maxOf(today, requireNotNull(from)).toString(), requireNotNull(until).toString(), null)
                    pausedHabit = null
                }) { Text(habitExtra("Lưu", "Save")) }
            }, dismissButton = { TextButton(onClick = { pausedHabit = null }) { Text(habitExtra("Hủy", "Cancel")) } }) {
                DateRangePicker(state = picker, modifier = Modifier.height(400.dp))
            }
        }
        archiveHabit?.let { habit ->
            AlertDialog(onDismissRequest = { archiveHabit = null },
                title = { Text(habitExtra("Lưu trữ thói quen?", "Archive habit?")) },
                text = { Text(habitExtra("Lịch sử được giữ lại và lời nhắc sẽ dừng.", "History is kept and reminders stop.")) },
                confirmButton = { TextButton(onClick = {
                    save(habit, habit.pauseFrom, habit.pauseUntil, today.toString())
                    archiveHabit = null
                }) { Text(habitExtra("Lưu trữ", "Archive")) } },
                dismissButton = { TextButton(onClick = { archiveHabit = null }) { Text(habitExtra("Hủy", "Cancel")) } })
        }
    }
}

@Composable
internal expect fun HabitBackupActions()
