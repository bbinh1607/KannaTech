package loli.kanna.reminderui

import com.example.shared.domain.model.goalOn
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.shared.domain.model.HabitItem
import com.example.shared.domain.model.isScheduledOn
import com.example.shared.domain.repository.HabitRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import loli.kanna.monetization.MonetizationText
import loli.kanna.monetization.monetizationString
import loli.kanna.ui.motion.LocalMotionEnabled
import kotlinx.datetime.TimeZone
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toLocalDateTime

/** Today's scheduled habits. Uses the repository's transactional absolute-value setter. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Composable
fun WakeReminderTaskContent(repository: HabitRepository, onClose: () -> Unit) {
    val motionEnabled = LocalMotionEnabled.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var tasks by remember { mutableStateOf<List<HabitItem>>(emptyList()) }
    var taskDate by remember { mutableStateOf<LocalDate?>(null) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var writeError by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(setOf<Int>()) }
    var retry by remember { mutableIntStateOf(0) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    LaunchedEffect(repository, lifecycle, retry) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            loading = true
            failed = false
            try {
                flow {
                    while (true) {
                        emit(kotlin.time.Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date)
                        delay(1_000)
                    }
                }.distinctUntilChanged().flatMapLatest { date ->
                    loading = true
                    tasks = emptyList()
                    taskDate = null
                    repository.getAllHabitItems(date).map { date to it }
                }.collect { (date, items) ->
                        // Never label yesterday's progress as today's during a date/timezone change.
                        if (date != kotlin.time.Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date) return@collect
                        taskDate = date
                        tasks = items.filter { it.habit.isScheduledOn(date) }
                        loading = false
                    }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                loading = false
                failed = true
            }
        }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(monetizationString(MonetizationText.TodayTitle), style = MaterialTheme.typography.headlineMedium)
            Text(monetizationString(MonetizationText.TodayHint))
            if (writeError) Text(monetizationString(MonetizationText.SaveError), color = MaterialTheme.colorScheme.error)
            when {
                loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                failed -> Column(Modifier.weight(1f)) {
                    Text(monetizationString(MonetizationText.LoadError))
                    TextButton(onClick = { retry++ }) { Text(monetizationString(MonetizationText.Retry)) }
                }
                tasks.isEmpty() -> Text(monetizationString(MonetizationText.EmptyToday), modifier = Modifier.weight(1f))
                else -> AnimatedVisibility(visible || !motionEnabled, modifier = Modifier.weight(1f),
                    enter = if (motionEnabled) fadeIn() + slideInVertically { it / 8 } else EnterTransition.None,
                    exit = if (motionEnabled) androidx.compose.animation.fadeOut() else ExitTransition.None) {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(tasks, key = { it.habit.id }) { item ->
                            val goal = (item.date ?: taskDate)?.let(item.habit::goalOn)
                                ?: com.example.shared.domain.model.HabitGoal(item.habit.goalValue)
                            val color by animateColorAsState(
                                if (item.isCompleted) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                animationSpec = if (motionEnabled) spring() else snap(),
                                label = "completion",
                            )
                            Card(Modifier.fillMaxWidth().then(if (motionEnabled) Modifier.animateContentSize() else Modifier), colors = CardDefaults.cardColors(containerColor = color)) {
                                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(item.habit.icon, style = MaterialTheme.typography.headlineMedium)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(item.habit.name, style = MaterialTheme.typography.titleMedium)
                                        Text(monetizationString(MonetizationText.Progress,
                                            if (goal.weekly) item.weeklyTotal else item.progress, goal.value, item.habit.goalUnit))
                                    }
                                    if (item.habit.habitType != com.example.shared.domain.model.HabitType.QUIT && !goal.weekly) Checkbox(checked = item.isCompleted, enabled = item.habit.id !in busy, onCheckedChange = { checked ->
                                        // Disable synchronously so rapid taps cannot enqueue duplicate writes.
                                        if (item.habit.id !in busy) {
                                            busy = busy + item.habit.id
                                            scope.launch {
                                                try {
                                                    val today = kotlin.time.Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
                                                    check(taskDate == today) { "Task date changed" }
                                                    // Read the current goal/schedule rather than writing stale card data.
                                                    val current = checkNotNull(repository.getHabitById(item.habit.id)) { "Habit removed" }
                                                    check(!current.goalOn(today).weekly && current.isScheduledOn(today)) { "Habit schedule changed" }
                                                    check(today == kotlin.time.Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date)
                                                    repository.toggleHabitCompletion(current.id, today, if (checked) current.goalOn(today).value else 0)
                                                    writeError = false
                                                } catch (cancelled: CancellationException) {
                                                    throw cancelled
                                                } catch (_: Exception) {
                                                    writeError = true
                                                } finally { busy = busy - item.habit.id }
                                            }
                                        }
                                    })
                                }
                            }
                        }
                    }
                }
            }
            Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text(monetizationString(MonetizationText.Close)) }
        }
    }
}
