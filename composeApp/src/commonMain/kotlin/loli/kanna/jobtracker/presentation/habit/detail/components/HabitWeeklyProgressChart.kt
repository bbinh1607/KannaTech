package loli.kanna.jobtracker.presentation.habit.detail.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.shared.domain.model.Habit
import com.example.shared.domain.model.HabitItem
import com.example.shared.domain.model.goalOn
import com.example.shared.domain.model.weekValue
import kotlinx.datetime.*
import loli.kanna.localization.appStringResource as stringResource
import loli.kanna.resources.*
import loli.kanna.ui.motion.animatedHabitProgress

@Composable
fun HabitWeeklyProgressChart(
    habit: Habit,
    history: List<HabitItem>,
    endDate: LocalDate,
) {
    var isMonthlyView by rememberSaveable { mutableStateOf(false) }
    val daysCount = if (isMonthlyView) 30 else 7
    val displayDays = remember(daysCount, endDate) {
        (daysCount - 1 downTo 0).map { endDate.minus(it, DateTimeUnit.DAY) }
    }
    val historyByDate = remember(history) { history.associateBy { it.date } }
    val records = remember(history) { history.mapNotNull { item -> item.date?.let { it to item.progress } }.toMap() }
    val colors = MaterialTheme.colorScheme
    val barShape = MaterialTheme.shapes.extraSmall

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(if (isMonthlyView) Res.string.habit_progress_month else Res.string.habit_progress_week),
            style = MaterialTheme.typography.titleLarge,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !isMonthlyView,
                onClick = { isMonthlyView = false },
                label = { Text(stringResource(Res.string.habit_week)) },
            )
            FilterChip(
                selected = isMonthlyView,
                onClick = { isMonthlyView = true },
                label = { Text(stringResource(Res.string.habit_month)) },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (isMonthlyView) 2.dp else 8.dp),
        ) {
            displayDays.forEach { date ->
                key(date) {
                    val goal = habit.goalOn(date)
                    val progress = if (goal.weekly) habit.weekValue(date, records) else records[date] ?: 0
                    val fraction = if (habit.habitType == com.example.shared.domain.model.HabitType.QUIT) {
                        if (historyByDate[date]?.isCompleted == true) 1f else 0f
                    } else (progress.toFloat() / goal.value.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val animatedProgress by animatedHabitProgress(fraction)
                    val barLabel = stringResource(Res.string.habit_chart_day_progress, date.toString(), progress, goal.value)
                    Column(
                        modifier = Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = barLabel },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(120.dp)
                                .clip(barShape).background(colors.surfaceContainerHigh),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            Box(
                                Modifier.fillMaxWidth().fillMaxHeight(animatedProgress)
                                    .clip(barShape)
                                    .background(if (fraction >= 1f) colors.primary else colors.tertiary),
                            )
                        }
                        if (!isMonthlyView) {
                            Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
        if (isMonthlyView) {
            val startDate = displayDays.first()
            Text(
                stringResource(Res.string.habit_date_range, startDate.dayOfMonth, startDate.monthNumber, endDate.dayOfMonth, endDate.monthNumber),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}
