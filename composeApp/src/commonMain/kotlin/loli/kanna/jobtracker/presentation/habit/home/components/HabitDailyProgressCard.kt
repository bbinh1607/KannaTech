package loli.kanna.jobtracker.presentation.habit.home.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import loli.kanna.jobtracker.presentation.habit.habitExtra
import loli.kanna.ui.motion.HabitValueTransition
import loli.kanna.ui.motion.animatedHabitProgress

@Composable
fun HabitDailyProgressCard(
    completedCount: Int,
    totalCount: Int,
    reminder: String?,
    onOpenWeek: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val ratio = if (totalCount > 0) completedCount.toFloat() / totalCount else 0f
    val progress by animatedHabitProgress(ratio)
    val shape = MaterialTheme.shapes.extraLarge
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).clip(shape)
            .background(Brush.linearGradient(listOf(colors.primary, colors.primary.copy(alpha = 0.87f)))),
    ) {
        Canvas(Modifier.matchParentSize()) {
            val origin = Offset(size.width * 0.95f, size.height * 0.26f)
            repeat(3) { index ->
                drawCircle(colors.onPrimary.copy(alpha = 0.10f), radius = (48 + index * 32).dp.toPx(),
                    center = origin, style = Stroke(1.dp.toPx()))
            }
        }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(habitExtra("Tiến độ trong ngày", "Daily progress"), color = colors.onPrimary,
                        style = MaterialTheme.typography.titleMedium)
                    HabitValueTransition(completedCount, { before, after -> after > before }) { count ->
                        Text("$count/$totalCount", color = colors.onPrimary, style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.ExtraBold)
                    }
                    Text(
                        when {
                            totalCount == 0 -> habitExtra("Chưa có thói quen theo lịch", "Nothing scheduled")
                            completedCount == totalCount -> habitExtra("Đã đạt tất cả mục tiêu", "All targets met")
                            else -> habitExtra("Còn ${totalCount - completedCount} mục tiêu", "${totalCount - completedCount} targets left")
                        }, color = colors.onPrimary, style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize().padding(4.dp)) {
                        val line = 6.dp.toPx()
                        val inset = line / 2
                        val arc = Size(size.width - line, size.height - line)
                        drawArc(colors.onPrimary.copy(alpha = 0.24f), -90f, 360f, false, Offset(inset, inset), arc, style = Stroke(line))
                        if (progress > 0f) drawArc(colors.onPrimary, -90f, 360f * progress, false, Offset(inset, inset), arc,
                            style = Stroke(line, cap = StrokeCap.Round))
                    }
                    Text("${(ratio * 100).toInt()}%", color = colors.onPrimary,
                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
            }
            if (reminder != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.NotificationsNone, null, Modifier.size(18.dp), tint = colors.onPrimary)
                Text(reminder, color = colors.onPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            }
            TextButton(
                onClick = onOpenWeek,
                colors = ButtonDefaults.textButtonColors(contentColor = colors.onPrimary),
                contentPadding = PaddingValues(horizontal = 0.dp),
            ) {
                Text(habitExtra("Tổng quan tuần", "Weekly overview"))
                Spacer(Modifier.width(8.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(17.dp))
            }
        }
    }
}
