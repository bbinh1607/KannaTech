package loli.kanna.jobtracker.presentation.habit.detail

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.shared.domain.model.*
import kotlinx.datetime.*
import loli.kanna.jobtracker.presentation.habit.habitExtra
import loli.kanna.jobtracker.presentation.habit.stats.HabitReportShare
import loli.kanna.ui.motion.HabitValueTransition
import loli.kanna.ui.motion.LocalMotionEnabled
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue

@Composable
internal fun HabitMonthReport(habit: Habit, day: LocalDate, today: LocalDate, history: List<HabitItem>, select: (LocalDate) -> Unit) {
    val month = LocalDate(day.year, day.month, 1)
    val end = month.plus(1, DateTimeUnit.MONTH)
    val dates = (0 until (end.toEpochDays() - month.toEpochDays()).toInt()).map { month.plus(it, DateTimeUnit.DAY) }
    val records = history.mapNotNull { item -> item.date?.let { it to item.progress } }.toMap()
    val colors = MaterialTheme.colorScheme
    val created = habit.createdAt.toLocalDateTime(TimeZone.currentSystemDefault()).date
    val cells = List<LocalDate?>(month.dayOfWeek.ordinal) { null } + dates
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = { select(month.minus(1, DateTimeUnit.MONTH)) }) { Text("‹") }
        HabitValueTransition(month, { before, after -> after > before }) {
            Text(habitExtra("Tháng ${it.monthNumber}/${it.year}", "${it.year}/${it.monthNumber}"), Modifier.padding(top = 12.dp))
        }
        TextButton(onClick = { select(end) }) { Text("›") }
    }
    cells.chunked(7).forEach { week ->
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            (0..6).forEach { index ->
                val date = week.getOrNull(index)
                if (date == null) Spacer(Modifier.weight(1f))
                else {
                    val change = habit.plan.days[date.toString()]
                    val record = records[date]
                    val weekly = habit.goalOn(date).weekly
                    val total = if (weekly) habit.weekValue(date, records) else 0
                    val scheduled = date >= created && habit.isScheduledOn(date)
                    val met = scheduled && habit.meetsGoalOn(date, record, total)
                    val status = when {
                        change?.movedTo != null -> habitExtra("Đã dời", "Moved")
                        change != null -> habitExtra("Bỏ qua", "Skipped")
                        !scheduled -> habitExtra("Nghỉ", "Rest")
                        met -> habitExtra("Đạt", "Met")
                        record != null -> habitExtra("Chưa đạt", "Below target")
                        date <= today -> habitExtra("Chưa ghi", "Unrecorded")
                        else -> habitExtra("Sắp tới", "Upcoming")
                    }
                    val color = when {
                        change != null -> colors.tertiaryContainer
                        met -> colors.primaryContainer
                        scheduled && date <= today -> colors.secondaryContainer
                        else -> colors.surfaceContainer
                    }
                    val selected = animateColorAsState(
                        if (date == day) colors.primary else androidx.compose.ui.graphics.Color.Transparent,
                        if (LocalMotionEnabled.current) tween(180) else snap(),
                        label = "monthSelection",
                    )
                    Surface(
                        onClick = { select(date) },
                        modifier = Modifier.weight(1f).heightIn(min = 40.dp),
                        color = color,
                        shape = MaterialTheme.shapes.medium,
                        border = androidx.compose.foundation.BorderStroke(1.dp, selected.value),
                    ) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 9.dp).semantics { contentDescription = "${date.dayOfMonth} · $status" },
                            contentAlignment = androidx.compose.ui.Alignment.Center) { Text(date.dayOfMonth.toString()) }
                    }
                }
            }
        }
        Spacer(Modifier.height(3.dp))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((label, color) in listOf(
            habitExtra("Đạt", "Met") to colors.primaryContainer,
            habitExtra("Chưa đạt/ghi", "Pending") to colors.secondaryContainer,
            habitExtra("Bỏ qua/dời", "Skipped/moved") to colors.tertiaryContainer,
            habitExtra("Ngày nghỉ", "Rest") to colors.surfaceContainer,
        )) Surface(color = color, shape = MaterialTheme.shapes.small) {
            Text(label, Modifier.padding(4.dp), style = MaterialTheme.typography.labelSmall)
        }
    }
    val elapsed = dates.filter { it <= today && it >= created && habit.isScheduledOn(it) }
    val met = elapsed.count { date ->
        habit.meetsGoalOn(date, records[date], if (habit.goalOn(date).weekly) habit.weekValue(date, records) else 0)
    }
    HabitReportShare(
        title = habitExtra("Tổng kết tháng", "Monthly recap"),
        summary = listOf("${day.monthNumber}/${day.year}",
            habitExtra("$met/${elapsed.size} ngày theo lịch đạt mục tiêu", "$met/${elapsed.size} scheduled days met the target")),
        details = listOf("${habit.icon} ${habit.name}"),
    )
}
