package loli.kanna.jobtracker.presentation.habit.detail.components

import loli.kanna.localization.appStringResource as stringResource
import loli.kanna.resources.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.shared.domain.model.HabitLog
import kotlinx.datetime.*
import loli.kanna.jobtracker.presentation.habit.detail.LogFilterAction

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HabitHistoryLogsSection(
    logs: List<HabitLog>,
    selectedAction: LogFilterAction,
    selectedDate: LocalDate?,
    onActionFilterChange: (LogFilterAction) -> Unit,
    onDateFilterChange: (LocalDate?) -> Unit
) {
    var showDatePicker by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(Res.string.habit_history), fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
            
            // Nút chọn ngày lọc
            IconButton(onClick = { showDatePicker = true }) {
                Icon(
                    Icons.Default.FilterList, 
                    contentDescription = stringResource(Res.string.habit_filter),
                    tint = if (selectedDate != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Thanh lọc loại hành động (+ / - / Tất cả)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FilterChipItem(
                label = stringResource(Res.string.habit_all),
                isSelected = selectedAction == LogFilterAction.ALL,
                modifier = Modifier.weight(1f)
            ) { onActionFilterChange(LogFilterAction.ALL) }
            
            FilterChipItem(
                label = stringResource(Res.string.habit_plus),
                isSelected = selectedAction == LogFilterAction.PLUS,
                modifier = Modifier.weight(1f)
            ) { onActionFilterChange(LogFilterAction.PLUS) }
            
            FilterChipItem(
                label = stringResource(Res.string.habit_minus),
                isSelected = selectedAction == LogFilterAction.MINUS,
                modifier = Modifier.weight(1f)
            ) { onActionFilterChange(LogFilterAction.MINUS) }
        }

        // Hiển thị tag ngày đang lọc (nếu có)
        if (selectedDate != null) {
            InputChip(
                selected = true,
                onClick = { onDateFilterChange(null) },
                label = { Text(stringResource(Res.string.habit_filter_date, selectedDate.dayOfMonth, selectedDate.monthNumber)) },
                trailingIcon = { Icon(Icons.Default.Close, null, Modifier.size(16.dp)) },
                colors = InputChipDefaults.inputChipColors(selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f))
            )
        }

        if (logs.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(stringResource(Res.string.habit_no_logs), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            }
        } else {
            key(selectedAction, selectedDate) {
                // Bound the nested viewport: the surrounding detail screen scrolls vertically.
                // All matching history remains available without composing it eagerly.
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(logs, key = { it.id }, contentType = { "habitLog" }) { log ->
                        LogItem(log)
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = selectedDate?.atStartOfDayIn(TimeZone.UTC)?.toEpochMilliseconds(),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(enabled = datePickerState.selectedDateMillis != null, onClick = {
                    datePickerState.selectedDateMillis?.let {
                        val date = Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.UTC).date
                        onDateFilterChange(date)
                    }
                    showDatePicker = false
                }) { Text(stringResource(Res.string.habit_filter)) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(Res.string.habit_cancel))
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
fun FilterChipItem(
    label: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent)
            .clickable { onClick() }
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun LogItem(log: HabitLog) {
    val timeZone = TimeZone.currentSystemDefault()
    val localDateTime = log.actionTime.toLocalDateTime(timeZone)
    val timeStr = "${localDateTime.hour.toString().padStart(2, '0')}:${localDateTime.minute.toString().padStart(2, '0')}"
    val dateStr = "${localDateTime.dayOfMonth}/${localDateTime.monthNumber}"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(if (log.delta > 0) Color(0xFFE8F5E9) else Color(0xFFFFEBEE)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (log.delta > 0) Icons.Default.Add else Icons.Default.Remove,
                contentDescription = null,
                tint = if (log.delta > 0) Color(0xFF4CAF50) else Color(0xFFF44336),
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(if (log.delta > 0) Res.string.habit_log_plus else Res.string.habit_log_minus, log.newValue),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = stringResource(Res.string.habit_log_date, log.targetDate.dayOfMonth, log.targetDate.monthNumber),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Column(horizontalAlignment = Alignment.End) {
            Text(timeStr, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(dateStr, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
