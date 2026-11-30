package loli.kanna.jobtracker.presentation.habit.detail

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.shared.domain.model.*
import kotlinx.datetime.*
import loli.kanna.jobtracker.presentation.habit.habitExtra

private enum class PlanEdit { SKIP, MOVE, NOTE, GOAL, GROUP }

@Composable
internal fun HabitPlanSection(habit: Habit, day: LocalDate, today: LocalDate, edit: ((Habit) -> HabitPlan) -> Unit) {
    val key = day.toString()
    val origin = habit.plan.days.entries.firstOrNull { it.value.movedTo == key }?.key ?: key
    val exception = habit.plan.days[origin]
    var action by remember(habit.id, day) { mutableStateOf<PlanEdit?>(null) }
    var text by remember(habit.id, day) { mutableStateOf("") }
    var dateInput by remember(habit.id, day) { mutableStateOf("") }
    var weekly by remember(habit.id, day) { mutableStateOf(false) }
    var sessions by remember(habit.id, day) { mutableStateOf(false) }
    val plan = habit.plan
    val goal = habit.goalOn(day)

    fun open(value: PlanEdit) {
        action = value
        text = when (value) {
            PlanEdit.GROUP -> plan.group
            PlanEdit.GOAL -> goal.value.toString()
            else -> ""
        }
        dateInput = when (value) {
            PlanEdit.MOVE -> day.plus(1, DateTimeUnit.DAY).toString()
            else -> maxOf(today, day).toString()
        }
        weekly = value == PlanEdit.GOAL && goal.weekly
        sessions = value == PlanEdit.GOAL && goal.countSessions
    }

    Text(habitExtra("Kế hoạch và ghi chú", "Plan and notes"), style = MaterialTheme.typography.titleLarge)
    Row {
        TextButton(onClick = { open(PlanEdit.GROUP) }) {
            Text(plan.group.ifBlank { habitExtra("Chọn nhóm", "Set group") })
        }
        TextButton(onClick = { edit { it.plan.copy(pinned = !it.plan.pinned) } }) {
            Text(if (plan.pinned) habitExtra("Bỏ ghim", "Unpin") else habitExtra("Ghim", "Pin"))
        }
    }
    TextButton(onClick = { open(PlanEdit.GOAL) }) { Text(habitExtra("Đổi mục tiêu từ ngày…", "Change goal from…")) }
    if (plan.goals.isNotEmpty()) {
        plan.goals.entries.sortedBy { it.key }.forEach { (start, value) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val period = if (value.weekly) habitExtra("/ tuần", "/ week") else habitExtra("/ ngày", "/ day")
                val unit = if (value.countSessions) habitExtra("buổi", "sessions") else habit.goalUnit
                Text("$start · ${value.value} $unit $period", Modifier.weight(1f))
                if (start > today.toString()) TextButton(onClick = {
                    edit { it.plan.copy(goals = it.plan.goals - start) }
                }) { Text(habitExtra("Hủy lịch đổi", "Cancel change")) }
            }
        }
    }
    if (exception != null) {
        Text(when {
            exception.movedTo == key -> habitExtra("Buổi này được dời từ $origin", "Moved here from $origin")
            exception.movedTo != null -> habitExtra("Buổi này đã dời đến ${exception.movedTo}", "Moved to ${exception.movedTo}")
            else -> habitExtra("Đã bỏ qua · ${exception.reason}", "Skipped · ${exception.reason}")
        })
    }
    Row {
        if (habit.isScheduledOn(day) || exception != null) {
            TextButton(onClick = { open(PlanEdit.SKIP) }) { Text(habitExtra("Bỏ qua", "Skip")) }
            TextButton(onClick = { open(PlanEdit.MOVE) }) { Text(habitExtra("Dời buổi", "Move")) }
        }
        if (exception != null) TextButton(onClick = {
            edit { it.plan.copy(days = it.plan.days - origin) }
        }) { Text(habitExtra("Trả lịch gốc", "Reset date")) }
    }
    plan.notes[key].orEmpty().forEachIndexed { index, note ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(note, Modifier.weight(1f).padding(top = 12.dp))
            TextButton(onClick = {
                edit { current ->
                    val entries = current.plan.notes[key].orEmpty()
                    val remaining = entries.filterIndexed { position, value -> position != index || value != note }
                    val notes = if (remaining.isEmpty()) current.plan.notes - key else current.plan.notes + (key to remaining)
                    current.plan.copy(notes = notes)
                }
            }) { Text(habitExtra("Xóa", "Delete")) }
        }
    }
    TextButton(enabled = plan.notes[key].orEmpty().size < 20, onClick = { open(PlanEdit.NOTE) }) {
        Text(habitExtra("Thêm ghi chú ngày $key", "Add note for $key"))
    }

    val operation = action ?: return
    val parsed = runCatching { LocalDate.parse(dateInput) }.getOrNull()
    val value = text.toIntOrNull()
    fun canMove(current: Habit, destination: LocalDate): Boolean =
        destination >= today && destination.toString() != origin && destination != day &&
            current.isActiveOn(destination) && !current.isScheduledOn(destination)
    val enabled = when (operation) {
        PlanEdit.GROUP -> true
        PlanEdit.NOTE, PlanEdit.SKIP -> text.isNotBlank()
        PlanEdit.MOVE -> parsed != null && canMove(habit, parsed)
        PlanEdit.GOAL -> value != null && value >= if (habit.habitType == HabitType.QUIT) 0 else 1
    } && (operation != PlanEdit.GOAL || parsed != null && parsed >= today &&
        (!weekly || parsed.dayOfWeek == DayOfWeek.MONDAY) && (!sessions || (value ?: 0) <= 7))

    AlertDialog(
        onDismissRequest = { action = null },
        title = { Text(when (operation) {
            PlanEdit.SKIP -> habitExtra("Bỏ qua buổi này", "Skip this session")
            PlanEdit.MOVE -> habitExtra("Dời một buổi", "Move one session")
            PlanEdit.NOTE -> habitExtra("Ghi chú", "Note")
            PlanEdit.GOAL -> habitExtra("Mục tiêu mới", "New goal")
            PlanEdit.GROUP -> habitExtra("Nhóm thói quen", "Habit group")
        }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (operation == PlanEdit.MOVE || operation == PlanEdit.GOAL) {
                    OutlinedTextField(dateInput, { dateInput = it.take(10) }, singleLine = true, label = { Text("YYYY-MM-DD") })
                }
                if (operation != PlanEdit.MOVE) {
                    val limit = when (operation) {
                        PlanEdit.GROUP -> 60
                        PlanEdit.NOTE -> 500
                        PlanEdit.SKIP -> 240
                        else -> 10
                    }
                    OutlinedTextField(text, { text = it.take(limit) }, label = { Text(when (operation) {
                        PlanEdit.GROUP -> habitExtra("Tên nhóm", "Group name")
                        PlanEdit.NOTE -> habitExtra("Nội dung", "Note")
                        PlanEdit.SKIP -> habitExtra("Lý do", "Reason")
                        else -> habitExtra("Mục tiêu", "Target")
                    }) })
                }
                if (operation == PlanEdit.GROUP) {
                    val morning = habitExtra("Buổi sáng", "Morning")
                    val afterWork = habitExtra("Sau giờ làm", "After work")
                    val bedtime = habitExtra("Trước khi ngủ", "Before bed")
                    Column {
                        listOf(morning, afterWork, bedtime).forEach { preset ->
                            TextButton(onClick = { text = preset }) { Text(preset) }
                        }
                    }
                }
                if (operation == PlanEdit.MOVE) Text(habitExtra(
                    "Chọn một ngày trống từ hôm nay trở đi. Buổi cũ sẽ không còn lời nhắc.",
                    "Pick a free date from today onward. The original reminder will be moved."))
                if (operation == PlanEdit.GOAL && habit.habitType == HabitType.BUILD) {
                    FilterChip(weekly, {
                        weekly = !weekly
                        if (!weekly) sessions = false
                        else {
                            val start = maxOf(today, parsed ?: today)
                            val monday = start.weekStart()
                            dateInput = (if (monday < start) monday.plus(7, DateTimeUnit.DAY) else monday).toString()
                        }
                    }, { Text(habitExtra("Theo tuần", "Weekly")) })
                    if (weekly) {
                        FilterChip(sessions, { sessions = !sessions }, { Text(habitExtra("Đếm số buổi", "Count sessions")) })
                        Text(habitExtra("Mục tiêu tuần bắt đầu vào thứ Hai. Tắt đếm buổi để cộng theo đơn vị đã đặt.",
                            "Weekly goals start on Monday. Turn off session counting to add habit units."))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = enabled, onClick = {
                val destination = parsed
                val input = text.trim()
                val target = value
                val byWeek = weekly
                val countSessions = sessions
                action = null
                edit { current ->
                    val currentPlan = current.plan
                    when (operation) {
                        PlanEdit.GROUP -> currentPlan.copy(group = input)
                        PlanEdit.NOTE -> currentPlan.copy(notes = currentPlan.notes + (key to (currentPlan.notes[key].orEmpty() + input)))
                        PlanEdit.SKIP -> currentPlan.copy(days = currentPlan.days + (origin to HabitDayChange(reason = input)))
                        PlanEdit.MOVE -> {
                            val movedTo = requireNotNull(destination)
                            require(canMove(current, movedTo))
                            currentPlan.copy(days = currentPlan.days + (origin to HabitDayChange(movedTo.toString())))
                        }
                        PlanEdit.GOAL -> currentPlan.copy(goals = currentPlan.goals + (
                            requireNotNull(destination).toString() to HabitGoal(requireNotNull(target), byWeek, countSessions)))
                    }
                }
            }) { Text(habitExtra("Lưu", "Save")) }
        },
        dismissButton = { TextButton(onClick = { action = null }) { Text(habitExtra("Hủy", "Cancel")) } },
    )
}
