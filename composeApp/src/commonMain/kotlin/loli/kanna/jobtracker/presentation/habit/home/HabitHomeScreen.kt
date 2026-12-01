package loli.kanna.jobtracker.presentation.habit.home

import loli.kanna.localization.appStringResource as stringResource
import loli.kanna.resources.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.koin.getScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import loli.kanna.cloud.CloudSyncScreen
import loli.kanna.cloud.CloudSyncStatus
import loli.kanna.monetization.MonetizationBanner
import loli.kanna.ui.motion.*
import loli.kanna.localization.localizedHabitError
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.datetime.*
import com.example.shared.domain.reminder.nextHabitReminder
import loli.kanna.jobtracker.presentation.habit.habitExtra
import loli.kanna.jobtracker.presentation.habit.agenda.HabitAgendaScreen
import loli.kanna.jobtracker.presentation.habit.library.HabitLibraryScreen
import loli.kanna.jobtracker.presentation.habit.stats.WeeklyOverviewScreen
import androidx.compose.material.icons.filled.BarChart
import loli.kanna.jobtracker.presentation.habit.create.CreateHabitScreen
import loli.kanna.jobtracker.presentation.habit.detail.HabitDetailScreen
import loli.kanna.jobtracker.presentation.habit.home.components.*
import loli.kanna.settings.ReminderSettingsScreen
import loli.kanna.jobtracker.presentation.habit.routine.HabitRoutinesScreen
import loli.kanna.jobtracker.presentation.habit.focus.HabitFocusScreen

class HabitHomeScreen : Screen {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = getScreenModel<HabitHomeViewModel>()
        val state by viewModel.state.collectAsState()
        val scope = rememberCoroutineScope()

        val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
        val snackbarHost = remember { SnackbarHostState() }
        val listState = rememberLazyListState()
        var query by rememberSaveable { mutableStateOf("") }
        val options by viewModel.options.collectAsState()
        val groups by viewModel.groups.collectAsState()
        val pendingWrites by viewModel.pendingWrites.collectAsState()
        val visibleHabits = remember(state.habits, query, options) {
            options.applyTo(state.habits, query)
        }
        val atTop by remember(listState) {
            derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 }
        }
        val errorText = state.error?.let { localizedHabitError(it) }
        LaunchedEffect(errorText) {
            if (errorText != null) {
                snackbarHost.showSnackbar(errorText)
                viewModel.dismissError()
            }
        }
        val savedLabel = habitExtra("Đã lưu tiến độ", "Progress saved")
        val undoLabel = habitExtra("Hoàn tác", "Undo")
        LaunchedEffect(viewModel, savedLabel, undoLabel) {
            viewModel.edits.collectLatest { edit ->
                if (snackbarHost.showSnackbar(savedLabel, undoLabel, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) {
                    viewModel.undo(edit)
                }
            }
        }
        val completedCount = state.habits.count { it.isCompleted }
        val totalCount = state.habits.size
        val expandAddButton = !LocalMotionEnabled.current || atTop || state.habits.isEmpty()

        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(drawerShape = androidx.compose.foundation.shape.RoundedCornerShape(topEnd = 36.dp, bottomEnd = 36.dp)) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Kanna Habit",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    HorizontalDivider()
                    NavigationDrawerItem(
                        label = { Text(stringResource(Res.string.habit_home)) },
                        selected = true,
                        onClick = { scope.launch { drawerState.close() } },
                        icon = { Icon(Icons.Default.Home, null) },
                    )
                    NavigationDrawerItem(
                        label = { Text(stringResource(Res.string.habit_cloud)) },
                        selected = false,
                        onClick = { scope.launch { drawerState.close(); navigator.push(CloudSyncScreen()) } },
                        icon = { Icon(Icons.Default.CloudSync, null) },
                    )
                    NavigationDrawerItem(
                        label = { Text(stringResource(Res.string.habit_settings)) },
                        selected = false,
                        onClick = { scope.launch { drawerState.close(); navigator.push(ReminderSettingsScreen()) } },
                        icon = { Icon(Icons.Default.Settings, null) },
                    )
                    NavigationDrawerItem(
                        label = { Text(habitExtra("Thư viện thói quen", "Habit library")) },
                        selected = false,
                        onClick = { scope.launch { drawerState.close(); navigator.push(HabitLibraryScreen()) } },
                    )
                    NavigationDrawerItem(
                        label = { Text(habitExtra("Tổng quan tuần", "Weekly overview")) },
                        selected = false,
                        icon = { Icon(Icons.Default.BarChart, null) },
                        onClick = { scope.launch { drawerState.close(); navigator.push(WeeklyOverviewScreen()) } },
                    )
                    NavigationDrawerItem(
                        label = { Text(habitExtra("Việc theo buổi", "Routines")) },
                        selected = false,
                        onClick = { scope.launch { drawerState.close(); navigator.push(HabitRoutinesScreen()) } },
                    )
                    Spacer(Modifier.weight(1f))
                    Spacer(Modifier.height(12.dp))
                }
            },
        ) {
            BoxWithConstraints {
                val compactHeight = maxHeight < 600.dp
                val addHabit: () -> Unit = { navigator.push(CreateHabitScreen()) }
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.surface,
                    snackbarHost = { SnackbarHost(snackbarHost) },
                    bottomBar = {
                        MonetizationBanner(Modifier.fillMaxWidth().navigationBarsPadding())
                    },
                    topBar = {
                        HabitHomeTopBar(
                            selectedDate = state.selectedDate,
                            onMenuClick = { scope.launch { drawerState.open() } },
                            onAddClick = if (compactHeight) addHabit else null,
                            onTodayClick = {
                                viewModel.onDateSelected(it)
                                scope.launch { listState.scrollToItem(0) }
                            },
                        )
                    },
                    floatingActionButton = {
                        if (!compactHeight) {
                            val addLabel = stringResource(Res.string.habit_add)
                            ExtendedFloatingActionButton(
                                onClick = addHabit,
                                modifier = Modifier.semantics { contentDescription = addLabel },
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                shape = MaterialTheme.shapes.large,
                                expanded = expandAddButton,
                                icon = { Icon(Icons.Default.Add, null) },
                                text = { Text(addLabel, Modifier.clearAndSetSemantics {}) },
                            )
                        }
                    },
                ) { padding ->
                    Box(
                        modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.widthIn(max = 720.dp).fillMaxSize().imePadding(),
                            contentPadding = PaddingValues(top = 8.dp, bottom = if (compactHeight) 16.dp else 96.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (!state.isLoading && !state.loadFailed) {
                                item("summary") {
                                    val zone = TimeZone.currentSystemDefault()
                                    val now = kotlin.time.Clock.System.now()
                                    val next = state.habits.filterNot { it.isCompleted }.mapNotNull {
                                        nextHabitReminder(it.habit, now, zone)?.toLocalDateTime(zone)
                                            ?.takeIf { dateTime -> dateTime.date == state.selectedDate }
                                            ?.let { dateTime -> dateTime.time to it.habit.name }
                                    }.minByOrNull { it.first }
                                    HabitDailyProgressCard(
                                        completedCount, totalCount,
                                        next?.let { (time, name) -> habitExtra("Nhắc tiếp $time · $name", "Next reminder $time · $name") },
                                        onOpenWeek = { navigator.push(WeeklyOverviewScreen()) },
                                    )
                                }
                            }
                            item("calendar") {
                                HabitCalendarStrip(state.selectedDate, viewModel::onDateSelected)
                            }
                            if (state.hasAnyHabits) {
                                item("agenda") {
                                    OutlinedButton(
                                        onClick = { navigator.push(HabitAgendaScreen()) },
                                        modifier = Modifier.padding(horizontal = 20.dp),
                                    ) {
                                        Icon(Icons.Default.EventAvailable, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text(habitExtra("Lịch thói quen", "Habit agenda"))
                                    }
                                }
                            }
                            if (state.habits.isNotEmpty() || query.isNotEmpty() || !options.isDefault) {
                                item("search") {
                                    Column(
                                        Modifier.padding(horizontal = 20.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            stringResource(Res.string.habit_habits),
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        HabitSearchAndFilters(query, { query = it }, options, groups, viewModel::updateOptions)
                                    }
                                }
                            }
                            if (state.isLoading) {
                                item("loading") {
                                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator()
                                    }
                                }
                            } else if (state.loadFailed) {
                                item("error") {
                                    Column(
                                        Modifier.fillMaxWidth().padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text(stringResource(Res.string.habit_load_failed), textAlign = TextAlign.Center)
                                        TextButton(onClick = viewModel::retryLoading) {
                                            Text(stringResource(Res.string.habit_retry_loading))
                                        }
                                    }
                                }
                            } else if (visibleHabits.isEmpty()) {
                                item("empty") {
                                    val filtered = state.habits.isNotEmpty() && (query.isNotBlank() || !options.isDefault)
                                    Column(
                                        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Icon(
                                            if (filtered) Icons.Default.SearchOff else Icons.Default.EventAvailable,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(32.dp),
                                        )
                                        Text(
                                            stringResource(
                                                when {
                                                    filtered -> Res.string.habit_no_search_results
                                                    state.hasAnyHabits -> Res.string.habit_empty_day
                                                    else -> Res.string.habit_empty
                                                },
                                            ),
                                            textAlign = TextAlign.Center,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        if (filtered) {
                                            TextButton(onClick = {
                                                query = ""
                                                viewModel.updateOptions(HabitListOptions())
                                            }) {
                                                Text(stringResource(Res.string.habit_reset_filters))
                                            }
                                        } else if (!state.hasAnyHabits) {
                                            Button(onClick = addHabit) { Text(stringResource(Res.string.habit_add)) }
                                        }
                                    }
                                }
                            } else {
                                items(visibleHabits, key = { it.habit.id }) { habitItem ->
                                    val itemModifier = Modifier.padding(horizontal = 20.dp)
                                    HabitCard(
                                        modifier = if (LocalMotionEnabled.current) itemModifier.animateItem() else itemModifier,
                                        habitItem = habitItem,
                                        isSavingProgress = (habitItem.habit.id to (habitItem.date ?: state.selectedDate)) in pendingWrites,
                                        onRecord = { viewModel.recordProgress(habitItem, it) },
                                        onFocus = if (habitItem.habit.habitType == com.example.shared.domain.model.HabitType.BUILD) {
                                            { navigator.push(HabitFocusScreen(habitItem.habit.id, state.selectedDate.toString(), startOnOpen = true)) }
                                        } else null,
                                        onTogglePin = { viewModel.togglePinned(habitItem.habit.id) },
                                        onAddAmount = { viewModel.addAmount(habitItem, it) },
                                        onMeetGoal = { viewModel.meetGoal(habitItem) },
                                        onUpdateProgress = { delta ->
                                            viewModel.updateHabitProgress(habitItem, delta)
                                        },
                                        onClick = {
                                            navigator.push(HabitDetailScreen(habitItem.habit.id, state.selectedDate))
                                        },
                                    )
                                }
                            }
                            item("services") {
                                Box(Modifier.padding(horizontal = 20.dp)) {
                                    CloudSyncStatus(onClick = { navigator.push(CloudSyncScreen()) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
