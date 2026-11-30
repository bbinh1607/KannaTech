package loli.kanna.jobtracker.presentation.habit.detail

import loli.kanna.localization.*
import loli.kanna.ui.motion.HabitReveal
import loli.kanna.ui.motion.HabitValueTransition
import loli.kanna.localization.appStringResource as stringResource
import loli.kanna.resources.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Event
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.datetime.*
import com.example.shared.domain.model.isScheduledOn
import com.example.shared.domain.model.meetsGoalOn
import com.example.shared.domain.model.goalOn
import com.example.shared.domain.model.weekValue
import com.example.shared.domain.model.weekStart
import com.example.shared.domain.model.HabitType
import loli.kanna.jobtracker.presentation.habit.habitExtra
import kotlin.time.Clock
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.koin.getScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import loli.kanna.jobtracker.presentation.habit.create.CreateHabitScreen
import loli.kanna.jobtracker.presentation.habit.focus.HabitFocusScreen
import loli.kanna.jobtracker.presentation.habit.detail.components.HabitDetailHeader
import loli.kanna.jobtracker.presentation.habit.detail.components.HabitDetailInfoSection
import loli.kanna.jobtracker.presentation.habit.detail.components.HabitHistoryLogsSection
import loli.kanna.jobtracker.presentation.habit.detail.components.HabitWeeklyProgressChart
import org.koin.core.parameter.parametersOf

class HabitDetailScreen(
    private val habitId: Int,
    private val selectedDate: kotlinx.datetime.LocalDate? = null,
    private val openPlan: Boolean = false,
) : Screen {
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = getScreenModel<HabitDetailViewModel> { parametersOf(habitId) }
        val state by viewModel.state.collectAsState()
        val planError by viewModel.planError.collectAsState()

        var section by rememberSaveable { mutableIntStateOf(if (openPlan) 1 else 0) }
        var editProgressDay by rememberSaveable { mutableStateOf<String?>(null) }
        var showDatePicker by rememberSaveable { mutableStateOf(false) }
        var confirmDelete by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(state.isDeleted) { if (state.isDeleted) navigator.pop() }
        val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
        val initialDate = selectedDate ?: today
        var viewingEpochDay by rememberSaveable { mutableStateOf(initialDate.toEpochDays()) }
        val viewingDate = LocalDate.fromEpochDays(viewingEpochDay)
        val detailAvailable = state.habit != null && !state.isLoading && !state.loadFailed && !state.isDeleting

        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    title = { Text(stringResource(Res.string.habit_detail), fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = { navigator.pop() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.habit_back))
                        }
                    },
                    actions = {
                        val copySuffix = habitExtra(" (bản sao)", " (copy)")
                        IconButton(onClick = {
                            navigator.push(CreateHabitScreen(copyFrom = habitId, copySuffix = copySuffix))
                        }, enabled = detailAvailable) {
                            Icon(Icons.Default.ContentCopy, habitExtra("Nhân bản", "Duplicate"))
                        }
                        IconButton(onClick = { showDatePicker = true }, enabled = detailAvailable) {
                            Icon(Icons.Default.Event, contentDescription = stringResource(Res.string.habit_pick_date))
                        }
                        IconButton(onClick = {
                            navigator.push(CreateHabitScreen(habitId))
                        }, enabled = detailAvailable) {
                            Icon(Icons.Default.Edit, contentDescription = stringResource(Res.string.habit_edit_action))
                        }
                        IconButton(onClick = {
                            confirmDelete = true
                        }, enabled = detailAvailable) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(Res.string.habit_delete), tint = MaterialTheme.colorScheme.error)
                        }
                    },
                )
            },
        ) { padding ->
            if (state.isLoading) {
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else if (state.loadFailed) {
                Box(Modifier.fillMaxSize().padding(padding).padding(20.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(Res.string.habit_detail_load_failed))
                        TextButton(onClick = viewModel::loadHabitDetail) {
                            Text(stringResource(Res.string.habit_retry_loading))
                        }
                    }
                }
            } else if (state.habit == null) {
                Text(stringResource(Res.string.habit_not_found), Modifier.padding(padding).padding(20.dp))
            } else {
                val habit = state.habit ?: return@Scaffold
                HabitReveal(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .wrapContentWidth(Alignment.CenterHorizontally)
                                .widthIn(max = 720.dp)
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(20.dp),
                    ) {
                        HabitDetailHeader(habit)
                        Spacer(Modifier.height(12.dp))
                        val sections = listOf(
                            habitExtra("Tiến độ", "Progress"),
                            habitExtra("Kế hoạch", "Plan"),
                            habitExtra("Nhật ký", "Log"),
                        )
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            sections.forEachIndexed { index, label ->
                                SegmentedButton(
                                    selected = section == index,
                                    onClick = { section = index },
                                    shape = SegmentedButtonDefaults.itemShape(index, sections.size),
                                    icon = {},
                                ) { Text(label) }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        when (section) {
                            0 -> {
                                HabitValueTransition(viewingDate, { before, after -> after > before }) {
                                    Text(stringResource(Res.string.habit_date_label, it.toString()), style = MaterialTheme.typography.labelLarge)
                                }
                                val records = remember(state.history) { state.history.mapNotNull { item -> item.date?.let { it to item.progress } }.toMap() }
                                val progress = records[viewingDate]
                                val goal = habit.goalOn(viewingDate)
                                val weeklyTotal = if (goal.weekly) habit.weekValue(viewingDate, records) else 0
                                if (habit.habitType == HabitType.QUIT) {
                                    val limit = habitExtra("Tối đa ${goal.value}", "Max ${goal.value}")
                                    Text("${progress ?: "—"} / $limit ${habit.goalUnit}", style = MaterialTheme.typography.headlineSmall)
                                } else if (goal.weekly) {
                                    val unit = if (goal.countSessions) habitExtra("buổi/tuần", "sessions/week") else habit.goalUnit + habitExtra("/tuần", "/week")
                                    Text("$weeklyTotal/${goal.value} $unit", style = MaterialTheme.typography.headlineSmall)
                                } else Text("${progress ?: 0}/${goal.value} ${habit.goalUnit}", style = MaterialTheme.typography.headlineSmall)
                                Text(when {
                                    habit.meetsGoalOn(viewingDate, progress, weeklyTotal) -> stringResource(Res.string.habit_completed)
                                    progress != null -> stringResource(Res.string.habit_in_progress)
                                    !habit.isScheduledOn(viewingDate) -> stringResource(Res.string.habit_no_schedule)
                                    else -> stringResource(Res.string.habit_no_progress)
                                })
                                if (habit.startTime != null || habit.endTime != null) {
                                    Text("${habit.startTime ?: "—"} – ${habit.endTime ?: "—"}",
                                        style = MaterialTheme.typography.bodyMedium)
                                }

                                Spacer(modifier = Modifier.height(32.dp))

                                val stats = remember(habit, state.history, viewingDate, initialDate) {
                                    habitRecap(habit, state.history, viewingDate, Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date)
                                }
                                Text(habitExtra("Tổng kết tuần", "Weekly recap"), style = MaterialTheme.typography.titleLarge)
                                if (goal.weekly) {
                                    val sunday = viewingDate.weekStart().plus(6, DateTimeUnit.DAY)
                                    val total = habit.weekValue(minOf(sunday, maxOf(today, viewingDate)), records)
                                    Text(habitExtra("Tiến độ tuần: $total/${goal.value}", "Weekly progress: $total/${goal.value}"))
                                } else {
                                    Text(habitExtra("Đạt ${stats.completed}/${stats.scheduled} buổi theo lịch", "${stats.completed}/${stats.scheduled} scheduled sessions met"))
                                    Text(habitExtra("Chuỗi hiện tại: ${stats.current} · Tốt nhất: ${stats.best}", "Current streak: ${stats.current} · Best: ${stats.best}"))
                                }
                                Spacer(Modifier.height(12.dp))
                                HabitWeeklyProgressChart(
                                    habit = habit,
                                    history = state.history,
                                    endDate = viewingDate,
                                )

                                if (habit.habitType == HabitType.BUILD) {
                                    FilledTonalButton(onClick = { navigator.push(HabitFocusScreen(habitId, viewingDate.toString())) }) {
                                        Text(habitExtra("Chế độ tập trung", "Focus mode"))
                                    }
                                }
                                Spacer(Modifier.height(24.dp))
                                HabitDetailInfoSection(habit = habit)
                            }
                            1 -> {
                                Text(habitExtra("Lịch tháng", "Monthly calendar"), style = MaterialTheme.typography.titleLarge)
                                HabitMonthReport(habit, viewingDate, today, state.history) { viewingEpochDay = it.toEpochDays() }
                                val existing = state.history.firstOrNull { it.date == viewingDate }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(viewingDate.toString(), style = MaterialTheme.typography.labelLarge)
                                        Text(existing?.let { "${it.progress} ${habit.goalUnit}" }
                                            ?: habitExtra("Chưa ghi nhận", "Not recorded"))
                                    }
                                    FilledTonalButton(
                                        enabled = viewingDate <= today && (existing != null || habit.isScheduledOn(viewingDate) &&
                                            viewingDate >= habit.createdAt.toLocalDateTime(TimeZone.currentSystemDefault()).date),
                                        onClick = { editProgressDay = viewingDate.toString() },
                                    ) { Text(habitExtra("Sửa tiến độ", "Edit progress")) }
                                }
                                Spacer(Modifier.height(24.dp))
                                HabitPlanSection(habit, viewingDate, today, viewModel::editPlan)
                                if (planError) Text(habitExtra("Không lưu được thay đổi. Kiểm tra lại lịch hoặc mục tiêu.", "Couldn't save the change. Check the schedule or target."),
                                    color = MaterialTheme.colorScheme.error)
                            }
                            else -> HabitHistoryLogsSection(
                            logs = remember(state.logs, state.selectedFilterAction, state.selectedFilterDate) { state.filteredLogs },
                            selectedAction = state.selectedFilterAction,
                            selectedDate = state.selectedFilterDate,
                            onActionFilterChange = { viewModel.onFilterActionChange(it) },
                            onDateFilterChange = { viewModel.onFilterDateChange(it) }
                        )
                        }
                    }
                }
            }
        }

        editProgressDay?.let { day ->
            val date = LocalDate.parse(day)
            HabitProgressEditDialog(date, state.history.firstOrNull { it.date == date }?.progress, state.habit?.goalUnit.orEmpty(),
                dismiss = { editProgressDay = null }, save = { viewModel.changeProgress(date, it) })
        }

        if (confirmDelete) {
            AlertDialog(onDismissRequest = { if (!state.isDeleting) confirmDelete = false }, title = { Text(stringResource(Res.string.habit_delete_title)) },
                text = { Column { Text(stringResource(Res.string.habit_delete_body, state.habit?.name.orEmpty()))
                    state.deleteError?.let { Text(localizedHabitError(it), color = MaterialTheme.colorScheme.error) }
                } },
                confirmButton = { TextButton(enabled = !state.isDeleting, onClick = viewModel::deleteHabit) { Text(stringResource(Res.string.habit_delete), color = MaterialTheme.colorScheme.error) } },
                dismissButton = { TextButton(enabled = !state.isDeleting, onClick = { confirmDelete = false }) { Text(stringResource(Res.string.habit_keep)) } })
        }
        // Date Picker Dialog
        if (showDatePicker) {
            val datePickerState = rememberDatePickerState(
                initialSelectedDateMillis = viewingDate.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds(),
            )
            DatePickerDialog(
                onDismissRequest = { showDatePicker = false },
                confirmButton = {
                    TextButton(enabled = datePickerState.selectedDateMillis != null, onClick = {
                        datePickerState.selectedDateMillis?.let {
                            viewingEpochDay = Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.UTC).date.toEpochDays()
                        }
                        showDatePicker = false
                    }) { Text(stringResource(Res.string.habit_pick_date)) }
                },
                dismissButton = {
                    TextButton(onClick = { showDatePicker = false }) { Text(stringResource(Res.string.habit_cancel)) }
                },
            ) {
                DatePicker(state = datePickerState)
            }
        }
    }
}
