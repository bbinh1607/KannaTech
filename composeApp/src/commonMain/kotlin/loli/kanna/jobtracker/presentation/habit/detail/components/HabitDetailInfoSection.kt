package loli.kanna.jobtracker.presentation.habit.detail.components

import loli.kanna.localization.*
import loli.kanna.localization.appStringResource as stringResource
import loli.kanna.resources.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.shared.domain.model.Habit
import kotlinx.datetime.LocalDate

@Composable
fun HabitDetailInfoSection(habit: Habit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(Res.string.habit_info), fontWeight = FontWeight.Bold, fontSize = 18.sp)

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HabitDetailInfoRow(
                icon = Icons.Default.Repeat,
                label = stringResource(Res.string.habit_frequency),
                value = formatFrequency(habit),
            )

            HabitDetailInfoRow(
                icon = Icons.Default.Flag,
                label = stringResource(Res.string.habit_goal),
                value = stringResource(Res.string.habit_daily_goal, habit.goalValue, habit.goalUnit),
            )

            HabitDetailInfoRow(
                icon = Icons.Default.Notifications,
                label = stringResource(Res.string.habit_reminder),
                value = habit.reminderTime ?: stringResource(Res.string.habit_none),
            )

            HabitDetailInfoRow(
                icon = Icons.Default.Info,
                label = stringResource(Res.string.habit_type),
                value = if (habit.habitType.name == "BUILD") stringResource(Res.string.habit_build) else stringResource(Res.string.habit_quit),
            )
        }
    }
}

@Composable
fun HabitDetailInfoRow(
    icon: ImageVector,
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column {
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            Text(value, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
    }
}

@Composable
private fun formatFrequency(habit: Habit): String {
    return when (habit.frequency) {
        "Hàng ngày" -> {
            stringResource(Res.string.habit_every_day)
        }

        "Tùy chỉnh" -> {
            val days = habit.repeatDays?.split(",")?.mapNotNull { it.toIntOrNull() } ?: emptyList()
            if (days.size == 7) return stringResource(Res.string.habit_every_day)

            val localizedDays = (1..7).map { weekdayLabel(it) }
            days.sorted().joinToString(", ") { localizedDays.getOrElse(it - 1) { "" } }
        }

        "Ngày cụ thể" -> {
            val dates =
                habit.repeatDays?.split(",")?.mapNotNull {
                    try {
                        LocalDate.parse(it)
                    } catch (e: Exception) {
                        null
                    }
                } ?: emptyList()

            dates.sorted().joinToString(", ") { "${it.dayOfMonth}/${it.monthNumber}" }
        }

        else -> {
            habit.frequency
        }
    }
}
