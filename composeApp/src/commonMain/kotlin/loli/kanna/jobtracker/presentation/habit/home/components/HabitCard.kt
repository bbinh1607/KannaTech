package loli.kanna.jobtracker.presentation.habit.home.components

import loli.kanna.localization.appStringResource as stringResource
import loli.kanna.resources.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import loli.kanna.ui.motion.LocalMotionEnabled
import loli.kanna.ui.motion.HabitValueTransition
import loli.kanna.ui.motion.HabitCompletionBurst
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import loli.kanna.ui.motion.animatedHabitProgress
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.shared.domain.model.HabitItem
import com.example.shared.domain.model.HabitType
import com.example.shared.domain.model.goalOn
import loli.kanna.jobtracker.presentation.habit.habitExtra

@Composable
fun HabitCard(habitItem: HabitItem, onUpdateProgress: (Int) -> Unit, onClick: () -> Unit, modifier: Modifier = Modifier, onRecord: ((Int) -> Unit)? = null, onAddAmount: ((Int) -> Unit)? = null, onMeetGoal: (() -> Unit)? = null, onTogglePin: (() -> Unit)? = null, isSavingProgress: Boolean = false, onFocus: (() -> Unit)? = null) {
    val habit = habitItem.habit
    val quit = habit.habitType == HabitType.QUIT
    val goal = habitItem.date?.let(habit::goalOn) ?: com.example.shared.domain.model.HabitGoal(habit.goalValue)
    val displayedValue = if (goal.weekly) habitItem.weeklyTotal else habitItem.progress
    var editing by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    val animatedProgress by animatedHabitProgress(displayedValue.toFloat() / goal.value.coerceAtLeast(1))
    val motionEnabled = LocalMotionEnabled.current
    val completed = habitItem.isCompleted
    val colors = MaterialTheme.colorScheme
    val statusColor by animateColorAsState(
        targetValue = if (completed) colors.primaryContainer else colors.surfaceContainerHighest,
        animationSpec = if (motionEnabled) tween(180) else snap(),
        label = "habitStatusColor",
    )
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLowest),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(onClickLabel = stringResource(Res.string.habit_open_detail), role = Role.Button, onClick = onClick),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(color = Color(habit.color).copy(alpha = 0.16f), shape = MaterialTheme.shapes.medium) {
                    Text(habit.icon, Modifier.padding(12.dp), style = MaterialTheme.typography.headlineSmall)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(habit.name, style = MaterialTheme.typography.titleMedium)
                    val units = if (goal.countSessions) habitExtra("buổi/tuần", "sessions/week")
                        else habit.goalUnit + if (goal.weekly) habitExtra("/tuần", "/week") else ""
                    val progressLabel = when {
                        !quit -> "$displayedValue/${goal.value} $units"
                        !habitItem.recorded -> habitExtra("Chưa ghi nhận", "Not recorded")
                        else -> "${habitItem.progress} ${habit.goalUnit}"
                    }
                    HabitValueTransition(displayedValue to progressLabel, { before, after -> after.first >= before.first }) { (_, label) ->
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (quit) Text(habitExtra("Tối đa ${goal.value} ${habit.goalUnit}", "Max ${goal.value} ${habit.goalUnit}"))
                    if (habit.startTime != null || habit.endTime != null) {
                        Text("${habit.startTime ?: "—"} – ${habit.endTime ?: "—"}", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val group = habit.plan.group
                    if (habit.plan.pinned || group.isNotBlank()) {
                        val pin = if (habit.plan.pinned) habitExtra("Đã ghim", "Pinned") else ""
                        Text(listOf(pin, group).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.labelMedium)
                    }
                }
                Icon(Icons.Default.ChevronRight, contentDescription = null)
            }
            if (!quit) LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                trackColor = colors.surfaceContainerHigh,
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).padding(end = 8.dp)) {
                    Surface(color = statusColor, shape = CircleShape) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (motionEnabled) AnimatedVisibility(completed, enter = fadeIn(tween(150)), exit = fadeOut(tween(100))) {
                                Icon(Icons.Default.Check, null, Modifier.padding(end = 6.dp).size(18.dp))
                            }
                            HabitValueTransition(completed, { _, after -> after }) { met ->
                                Text(
                                    stringResource(if (met) Res.string.habit_completed else Res.string.habit_in_progress),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (met) colors.onPrimaryContainer else colors.onSurface,
                                )
                            }
                        }
                    }
                }
                if (onFocus != null) IconButton(onClick = onFocus) {
                    Icon(Icons.Default.Timer, habitExtra("Bấm giờ thói quen", "Time this habit"))
                }
                if (isSavingProgress) {
                    val savingLabel = habitExtra("Đang lưu tiến độ", "Saving progress")
                    CircularProgressIndicator(
                        modifier = Modifier.padding(end = 6.dp).size(14.dp).semantics { contentDescription = savingLabel },
                        strokeWidth = 2.dp,
                    )
                }
                Box(contentAlignment = Alignment.Center) {
                    val decrease = habitExtra("Giảm một đơn vị", "Decrease by one")
                    val step = habit.plan.quickStep
                    val increase = habitExtra("Tăng $step đơn vị", "Increase by $step")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(
                            onClick = { onUpdateProgress(-1) }, enabled = habitItem.progress > 0,
                            contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.widthIn(min = 48.dp).semantics { contentDescription = decrease },
                        ) { Text("−1") }
                        FilledTonalButton(
                            onClick = { onUpdateProgress(step) },
                            contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.widthIn(min = 48.dp).semantics { contentDescription = increase },
                        ) { Text("+$step") }
                    }
                HabitCompletionBurst(completed, colors.primary, Modifier.matchParentSize())
                }
            }
            if (onRecord != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(contentPadding = PaddingValues(horizontal = 8.dp), onClick = { input = if (quit) habitItem.progress.toString() else ""; editing = true }) {
                        Text(habitExtra("Nhập số", "Enter value"))
                    }
                    if (quit || !goal.weekly && !completed) TextButton(onClick = { if (quit) onRecord(0) else onMeetGoal?.invoke() }) {
                        Text(if (quit) habitExtra("Ghi 0", "Record zero") else habitExtra("Đạt mục tiêu", "Meet goal"))
                    }
                    if (onTogglePin != null) {
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = onTogglePin) {
                            Icon(
                                Icons.Default.PushPin,
                                if (habit.plan.pinned) habitExtra("Bỏ ghim", "Unpin") else habitExtra("Ghim", "Pin"),
                                tint = if (habit.plan.pinned) colors.primary else colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
    if (editing && onRecord != null) {
        val value = input.toIntOrNull()?.takeIf { it >= if (quit) 0 else 1 }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(if (quit) habitExtra("Ghi tổng theo ngày", "Record daily total") else habitExtra("Ghi số lượng thêm", "Add an amount")) },
            text = { OutlinedTextField(input, { input = it }, singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)) },
            confirmButton = { TextButton(enabled = value != null, onClick = { value?.let { if (quit) onRecord(it) else onAddAmount?.invoke(it) }; editing = false }) { Text(habitExtra("Lưu", "Save")) } },
            dismissButton = { TextButton(onClick = { editing = false }) { Text(habitExtra("Hủy", "Cancel")) } },
        )
    }
}
