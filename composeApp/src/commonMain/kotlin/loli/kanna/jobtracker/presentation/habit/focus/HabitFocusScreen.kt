package loli.kanna.jobtracker.presentation.habit.focus

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.example.shared.domain.model.goalOn
import com.example.shared.domain.model.isScheduledOn
import com.example.shared.domain.repository.HabitRepository
import com.russhwolf.settings.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlin.time.Clock
import loli.kanna.jobtracker.presentation.habit.habitExtra
import org.koin.compose.koinInject

private data class TimerState(val elapsed: Long = 0L, val started: Long = 0L, val limitMillis: Long = 0L) {
    fun elapsedAt(now: Long): Long {
        val total = elapsed + if (started == 0L) 0L else (now - started).coerceAtLeast(0L)
        return if (limitMillis > 0) minOf(total, limitMillis) else total
    }
    fun persist(settings: Settings, key: String) {
        if (elapsed == 0L && started == 0L && limitMillis == 0L) settings.remove(key)
        else settings.putString(key, "$elapsed,$started,$limitMillis")
    }
}

private fun Settings.loadTimer(key: String): TimerState {
    val parts = getStringOrNull(key).orEmpty().split(',')
    return TimerState(parts.getOrNull(0)?.toLongOrNull() ?: 0, parts.getOrNull(1)?.toLongOrNull() ?: 0,
        parts.getOrNull(2)?.toLongOrNull() ?: 0)
}

class HabitFocusScreen(
    private val habitId: Int,
    private val dateString: String,
    private val startOnOpen: Boolean = false,
) : Screen {
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val settings = koinInject<Settings>()
        val repository = koinInject<HabitRepository>()
        val date = remember(dateString) { LocalDate.parse(dateString) }
        val timerKey = "focus.$habitId.$date"
        val habit by remember(repository) { repository.getHabitByIdFlow(habitId) }.collectAsState(null)
        var timer by remember(timerKey) { mutableStateOf(settings.loadTimer(timerKey)) }
        var now by remember { mutableLongStateOf(Clock.System.now().toEpochMilliseconds()) }
        var saving by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        var reset by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        LaunchedEffect(timerKey) {
            if (startOnOpen && timer == TimerState()) {
                val started = Clock.System.now().toEpochMilliseconds()
                now = started
                timer = TimerState(started = started).also { it.persist(settings, timerKey) }
            }
        }
        val alarm = rememberCountdownNotification()
        val finished = timer.limitMillis > 0 && timer.elapsedAt(now) >= timer.limitMillis
        val running = timer.started != 0L && !finished
        LaunchedEffect(running) {
            while (running) {
                now = Clock.System.now().toEpochMilliseconds()
                delay(250)
            }
        }

        fun change(value: TimerState) {
            timer = value
            value.persist(settings, timerKey)
            val remaining = (value.limitMillis - value.elapsedAt(Clock.System.now().toEpochMilliseconds())).coerceAtLeast(0)
            alarm(timerKey, if (value.started != 0L && remaining > 0) remaining else null, habit?.name.orEmpty())
        }

        Scaffold(topBar = {
            TopAppBar(title = { Text(habitExtra("Tập trung", "Focus")) }, navigationIcon = {
                IconButton(onClick = { navigator.pop() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, habitExtra("Quay lại", "Back"))
                }
            })
        }) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val current = habit
                if (current == null) {
                    Text(habitExtra("Thói quen chưa sẵn sàng.", "Habit unavailable."))
                    return@Column
                }
                val goal = current.goalOn(date)
                val minuteHabit = current.goalUnit.trim().lowercase() in setOf("phút", "phut", "min", "mins", "minute", "minutes")
                val canRecord = current.isScheduledOn(date)
                Text("${current.icon} ${current.name}", style = MaterialTheme.typography.headlineSmall)
                Text(habitExtra("Mục tiêu ${goal.value} ${current.goalUnit} · $date", "Target ${goal.value} ${current.goalUnit} · $date"))
                val seconds = timer.elapsedAt(now) / 1000
                if (timer.started == 0L && timer.elapsed == 0L) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0, 15, 25, 45).forEach { minutes ->
                            FilterChip(timer.limitMillis == minutes * 60_000L, onClick = { change(TimerState(limitMillis = minutes * 60_000L)) },
                                label = { Text(if (minutes == 0) habitExtra("Bấm giờ", "Stopwatch") else "$minutes′") })
                        }
                    }
                }
                val displayTime = if (timer.limitMillis > 0) (timer.limitMillis / 1000 - seconds).coerceAtLeast(0) else seconds
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.extraLarge) {
                    Text(
                        "${(displayTime / 3600).toString().padStart(2, '0')}:${(displayTime / 60 % 60).toString().padStart(2, '0')}:${(displayTime % 60).toString().padStart(2, '0')}",
                        Modifier.padding(horizontal = 24.dp, vertical = 30.dp),
                        style = MaterialTheme.typography.displaySmall,
                    )
                }
                if (finished) Text(habitExtra("Hết giờ. Xác nhận để ghi tiến độ.", "Time is up. Confirm to record progress."), style = MaterialTheme.typography.titleMedium)
                FilledTonalButton(enabled = !saving && !finished, onClick = {
                    now = Clock.System.now().toEpochMilliseconds()
                    change(if (running) timer.copy(elapsed = timer.elapsedAt(now), started = 0) else timer.copy(started = now))
                }) {
                    Text(when {
                        running -> habitExtra("Tạm dừng", "Pause")
                        seconds > 0 -> habitExtra("Tiếp tục", "Resume")
                        else -> habitExtra("Bắt đầu", "Start")
                    })
                }
                if (seconds > 0) {
                    Text(if (minuteHabit) habitExtra("Cộng số phút tròn vào tiến độ; dưới một phút sẽ tính một phút.", "Adds whole minutes; a session under one minute counts as one minute.")
                        else habitExtra("Hoàn thành sẽ ghi một lượt, hoặc đạt mục tiêu ngày.", "Finishing records one session or meets the daily goal."))
                }
                Button(enabled = canRecord && !saving && (!minuteHabit || seconds > 0) && (timer.limitMillis == 0L || finished), onClick = {
                    saving = true
                    failed = false
                    val duration = timer.elapsedAt(Clock.System.now().toEpochMilliseconds())
                    scope.launch {
                        try {
                            if (minuteHabit) repository.updateHabitProgress(habitId, date, (duration / 60_000L).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt())
                            else if (goal.weekly) repository.updateHabitProgress(habitId, date, 1)
                            else repository.meetBuildGoal(habitId, date)
                            change(TimerState())
                            navigator.pop()
                        } catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) { failed = true }
                        finally { saving = false }
                    }
                }) { Text(if (minuteHabit) habitExtra("Kết thúc và cộng phút", "Finish and add minutes") else habitExtra("Hoàn thành", "Finish")) }
                if (timer.elapsed > 0 || timer.started != 0L) TextButton(enabled = !saving, onClick = { reset = true }) {
                    Text(habitExtra("Đặt lại đồng hồ", "Reset timer"))
                }
                if (failed) Text(habitExtra("Chưa lưu được tiến độ. Hãy thử lại.", "Progress could not be saved. Try again."),
                    color = MaterialTheme.colorScheme.error)
            }
        }
        if (reset) AlertDialog(
            onDismissRequest = { reset = false },
            title = { Text(habitExtra("Đặt lại đồng hồ?", "Reset timer?")) },
            confirmButton = { TextButton(onClick = { change(TimerState()); reset = false }) { Text(habitExtra("Đặt lại", "Reset")) } },
            dismissButton = { TextButton(onClick = { reset = false }) { Text(habitExtra("Hủy", "Cancel")) } },
        )
    }
}

@Composable
internal expect fun rememberCountdownNotification(): (key: String, remainingMillis: Long?, habitName: String) -> Unit
