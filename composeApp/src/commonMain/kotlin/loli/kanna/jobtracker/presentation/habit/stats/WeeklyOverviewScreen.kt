package loli.kanna.jobtracker.presentation.habit.stats

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.example.shared.domain.model.goalOn
import com.example.shared.domain.model.weekStart
import com.example.shared.domain.repository.HabitRepository
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.datetime.*
import kotlin.time.Clock
import loli.kanna.jobtracker.presentation.habit.habitExtra
import loli.kanna.jobtracker.presentation.habit.detail.HabitDetailScreen
import loli.kanna.localization.weekdayLabel
import loli.kanna.ui.motion.HabitReveal
import loli.kanna.ui.motion.HabitValueTransition
import loli.kanna.ui.motion.animatedHabitProgress
import org.koin.compose.koinInject

private data class WeekProgress(val days: List<List<HabitItem>>? = null, val failed: Boolean = false)

class WeeklyOverviewScreen : Screen {
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val repository = koinInject<HabitRepository>()
        val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
        val currentWeek = today.weekStart()
        var weekOffset by rememberSaveable { mutableIntStateOf(0) }
        var showReview by rememberSaveable { mutableStateOf(false) }
        var retry by remember { mutableIntStateOf(0) }
        val monday = currentWeek.plus(7 * weekOffset, DateTimeUnit.DAY)
        val dates = remember(monday) { List(7) { monday.plus(it, DateTimeUnit.DAY) } }
        val flow = remember(repository, dates, retry) {
            repository.getHabitItems(dates)
                .map { WeekProgress(days = it) }
                .catch { emit(WeekProgress(failed = true)) }
        }
        val state by key(flow) { flow.collectAsStateWithLifecycle(WeekProgress()) }
        val back = habitExtra("Quay lại", "Back")
        Scaffold(topBar = {
            TopAppBar(
                title = { Text(habitExtra("Tổng quan tuần", "Weekly overview")) },
                navigationIcon = {
                    IconButton(onClick = { navigator.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, back) }
                },
            )
        }) { padding ->
            HabitReveal(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                Column(
                    Modifier.fillMaxWidth().widthIn(max = 720.dp).verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            HabitValueTransition(monday, { from, to -> to > from }) { start ->
                                val end = start.plus(6, DateTimeUnit.DAY)
                                Text("${start.dayOfMonth}/${start.monthNumber} – ${end.dayOfMonth}/${end.monthNumber}/${end.year}",
                                    style = MaterialTheme.typography.titleMedium)
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                TextButton(onClick = { weekOffset-- }) { Text(habitExtra("Tuần trước", "Previous")) }
                                TextButton(enabled = weekOffset < 0, onClick = { weekOffset++ }) { Text(habitExtra("Tuần sau", "Next")) }
                            }
                            if (weekOffset < 0) OutlinedButton(onClick = { weekOffset = 0 }) {
                                Text(habitExtra("Về tuần này", "This week"))
                            }
                        }
                    }
                    val days = state.days
                    when {
                        state.failed -> TextButton(onClick = { retry++ }) { Text(habitExtra("Không tải được. Thử lại", "Could not load. Retry")) }
                        days == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                        else -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(!showReview, { showReview = false }, { Text(habitExtra("Tổng quan", "Overview")) })
                                FilterChip(showReview, { showReview = true }, { Text(habitExtra("Xem lại tuần", "Review week")) })
                            }
                            if (showReview) WeekReview(dates, days, today) { item ->
                                navigator.push(HabitDetailScreen(item.habit.id, today, openPlan = true))
                            } else WeekTotals(dates, days, today)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekTotals(dates: List<LocalDate>, days: List<List<HabitItem>>, today: LocalDate) {
    val daily = dates.zip(days).map { (date, items) -> items.filterNot { it.habit.goalOn(date).weekly } }
    val completed = daily.sumOf { items -> items.count { it.isCompleted } }
    val scheduled = daily.sumOf { it.size }
    if (scheduled > 0) {
        Text(
            habitExtra("$completed/$scheduled lượt theo lịch đã đạt", "$completed/$scheduled scheduled check-ins met"),
            style = MaterialTheme.typography.headlineSmall,
        )
        dates.zip(daily).forEach { (date, items) ->
            key(date) {
                val done = items.count { it.isCompleted }
                val progress by animatedHabitProgress(if (items.isEmpty()) 0f else done.toFloat() / items.size)
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${weekdayLabel(date.dayOfWeek.ordinal + 1)} · ${date.dayOfMonth}/${date.monthNumber}")
                        Text(if (items.isEmpty()) habitExtra("Ngày nghỉ", "Rest day") else "$done/${items.size}")
                    }
                    if (items.isNotEmpty()) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }

    val recordedWeekly = dates.zip(days).filter { (date, _) -> date <= today }
        .flatMap { (date, items) -> items.filter { it.habit.goalOn(date).weekly } }
        .associateBy { it.habit.id }
    val plannedWeekly = dates.zip(days)
        .flatMap { (date, items) -> items.filter { it.habit.goalOn(date).weekly } }
        .distinctBy { it.habit.id }
    val weekly = plannedWeekly.map { recordedWeekly[it.habit.id] ?: it.copy(weeklyTotal = 0) }
    if (weekly.isNotEmpty()) {
        Text(habitExtra("Mục tiêu theo tuần", "Weekly targets"), style = MaterialTheme.typography.titleLarge)
        weekly.forEach { item ->
            val date = item.date ?: return@forEach
            val goal = item.habit.goalOn(date)
            val unit = if (goal.countSessions) habitExtra("buổi", "sessions") else item.habit.goalUnit
            val progress by animatedHabitProgress(item.weeklyTotal.toFloat() / goal.value.coerceAtLeast(1))
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("${item.habit.icon} ${item.habit.name} · ${item.weeklyTotal}/${goal.value} $unit")
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
    if (scheduled > 0 || weekly.isNotEmpty()) {
        HabitReportShare(
            title = habitExtra("Tổng quan tuần", "Weekly overview"),
            summary = listOf("${dates.first()} – ${dates.last()}",
                habitExtra("$completed/$scheduled lượt theo lịch đã đạt", "$completed/$scheduled scheduled check-ins met"),
                habitExtra("${weekly.count { it.isCompleted }}/${weekly.size} mục tiêu tuần đã đạt",
                    "${weekly.count { it.isCompleted }}/${weekly.size} weekly targets met")),
            details = days.flatten().distinctBy { it.habit.id }.map { "${it.habit.icon} ${it.habit.name}" },
        )
    }
    if (scheduled == 0 && weekly.isEmpty()) {
        Text(habitExtra("Chưa có thói quen theo lịch trong tuần này.", "No scheduled habits this week."))
    }
}

@Composable
private fun WeekReview(dates: List<LocalDate>, days: List<List<HabitItem>>, today: LocalDate, adjust: (HabitItem) -> Unit) {
    val past = dates.zip(days).filter { (date, _) -> date < today }
    val checkIns = past.flatMap { (date, items) -> items.filterNot { it.habit.goalOn(date).weekly } }
    val worst = past.map { (date, items) -> date to items.count { !it.habit.goalOn(date).weekly && !it.isCompleted } }
        .maxByOrNull { it.second }?.takeIf { it.second > 0 }
    if (worst != null) {
        val (day, missed) = worst
        val weekday = weekdayLabel(day.dayOfWeek.ordinal + 1)
        Text(habitExtra("Bỏ lỡ nhiều nhất: $weekday · $missed mục", "Most missed: $weekday · $missed"),
            style = MaterialTheme.typography.titleMedium)
    }
    val weeklyTargets = dates.zip(days).filter { (date, _) -> date <= today }
        .flatMap { (date, items) -> items.filter { it.habit.goalOn(date).weekly } }
        .associateBy { it.habit.id }.values
    if (checkIns.isEmpty() && weeklyTargets.isEmpty()) {
        Text(habitExtra("Chưa có buổi theo lịch đã qua để xem lại.", "No elapsed scheduled check-ins to review."))
    }
    checkIns.groupBy { it.habit.id }.values
        .sortedByDescending { records -> records.count { !it.isCompleted } }
        .forEach { records ->
            val item = records.first()
            val done = records.count { it.isCompleted }
            Card(shape = MaterialTheme.shapes.large) {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text("${item.habit.icon} ${item.habit.name}", style = MaterialTheme.typography.titleMedium)
                    Text(habitExtra("$done/${records.size} buổi đã đạt", "$done/${records.size} sessions met"))
                    TextButton(onClick = { adjust(item) }) { Text(habitExtra("Điều chỉnh kế hoạch", "Adjust plan")) }
                }
            }
        }
    if (weeklyTargets.isNotEmpty()) {
        Text(habitExtra("Mục tiêu tuần", "Weekly targets"), style = MaterialTheme.typography.titleMedium)
        weeklyTargets.forEach { item ->
            val target = item.date?.let(item.habit::goalOn)?.value ?: item.habit.goalValue
            Card(shape = MaterialTheme.shapes.large) {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text("${item.habit.icon} ${item.habit.name}", style = MaterialTheme.typography.titleMedium)
                    Text("${item.weeklyTotal}/$target")
                    TextButton(onClick = { adjust(item) }) { Text(habitExtra("Điều chỉnh kế hoạch", "Adjust plan")) }
                }
            }
        }
    }
}
