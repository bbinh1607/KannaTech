package loli.kanna.jobtracker.presentation.habit.create

import loli.kanna.localization.*
import loli.kanna.ui.motion.HabitReveal
import loli.kanna.localization.appStringResource as stringResource
import loli.kanna.resources.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.koin.getScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.example.shared.domain.model.HabitType
import loli.kanna.jobtracker.presentation.habit.habitExtra
import kotlinx.datetime.*
import org.koin.core.parameter.parametersOf

class CreateHabitScreen(
    private val habitId: Int? = null,
    private val copyFrom: Int? = null,
    private val copySuffix: String = "",
) : Screen {
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val model = getScreenModel<CreateHabitViewModel> { parametersOf(CreateHabitInput(habitId, copyFrom, copySuffix)) }
        val state by model.state.collectAsState()
        var timeTarget by rememberSaveable { mutableStateOf<String?>(null) }
        var submitAttempt by remember { mutableIntStateOf(0) }
        val nameField = remember { BringIntoViewRequester() }
        val goalField = remember { BringIntoViewRequester() }
        val scheduleField = remember { BringIntoViewRequester() }
        val nameFocus = remember { FocusRequester() }
        val goalFocus = remember { FocusRequester() }
        val focusManager = LocalFocusManager.current
        LaunchedEffect(state.isSaved) { if (state.isSaved) navigator.pop() }
        LaunchedEffect(submitAttempt) {
            if (submitAttempt > 0) {
                when {
                    state.nameError != null -> {
                        nameFocus.requestFocus()
                        nameField.bringIntoView()
                    }
                    state.goalError != null -> {
                        goalFocus.requestFocus()
                        goalField.bringIntoView()
                    }
                    state.scheduleError != null -> {
                        focusManager.clearFocus()
                        scheduleField.bringIntoView()
                    }
                }
            }
        }
        Scaffold(
            topBar = { TopAppBar(title = { Text(when {
                copyFrom != null -> habitExtra("Nhân bản thói quen", "Duplicate habit")
                habitId == null -> stringResource(Res.string.habit_add)
                else -> stringResource(Res.string.habit_edit)
            }) },
                navigationIcon = { IconButton(onClick = { navigator.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(Res.string.habit_back)) } }) },
            bottomBar = {
                Surface(tonalElevation = 3.dp) {
                    Column(Modifier.fillMaxWidth().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (!state.loadFailed) {
                            state.saveError?.let {
                                Text(
                                    localizedHabitError(it),
                                    modifier = Modifier.widthIn(max = 720.dp).padding(horizontal = 20.dp, vertical = 8.dp),
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                        Button(
                            onClick = {
                                model.saveHabit()
                                submitAttempt++
                            },
                            enabled = !state.isSaving && !state.isSaved && !state.isLoading && !state.loadFailed && (state.quickStep.toIntOrNull() ?: 0) in 1..100000,
                            modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                        ) {
                            if (state.isSaving) {
                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(stringResource(if (state.isSaving) Res.string.habit_saving else Res.string.habit_save))
                        }
                    }
                }
            },
            modifier = Modifier.imePadding(),
        ) { padding ->
            HabitReveal(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                Column(Modifier.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally)
                    .widthIn(max = 720.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (state.isLoading) {
                        CircularProgressIndicator()
                        return@Column
                    }
                    if (state.loadFailed) {
                        Text(localizedHabitError(state.saveError.orEmpty()), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = model::retryLoading) {
                            Text(stringResource(Res.string.habit_retry_loading))
                        }
                        return@Column
                    }
                    Text(stringResource(Res.string.habit_intro), style = MaterialTheme.typography.headlineSmall)
                    if (habitId == null && copyFrom == null) HabitTemplates(model::applyTemplate)
                    OutlinedTextField(state.name, model::onNameChange, label = { Text(stringResource(Res.string.habit_name)) },
                        placeholder = { Text(stringResource(Res.string.habit_name_hint)) },
                        modifier = Modifier.fillMaxWidth().bringIntoViewRequester(nameField).focusRequester(nameFocus),
                        singleLine = true, shape = MaterialTheme.shapes.medium,
                        isError = state.nameError != null, supportingText = { state.nameError?.let { Text(localizedHabitError(it)) } })
                    Text(stringResource(Res.string.habit_type), style = MaterialTheme.typography.titleMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(state.habitType == HabitType.BUILD, { model.onHabitTypeChange(HabitType.BUILD) }, { Text(stringResource(Res.string.habit_build)) })
                        FilterChip(state.habitType == HabitType.QUIT, { model.onHabitTypeChange(HabitType.QUIT) }, { Text(stringResource(Res.string.habit_quit)) })
                    }
                    if (state.habitType == HabitType.QUIT) Text(habitExtra("Nhập giới hạn tối đa. Nhập 0 để đặt mục tiêu không thực hiện.", "Enter the maximum. Enter 0 to abstain."), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(Res.string.habit_goal), style = MaterialTheme.typography.titleMedium)
                    Column(Modifier.bringIntoViewRequester(goalField)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(state.goalInput, model::onGoalInputChange, label = { Text(stringResource(Res.string.habit_quantity)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f).focusRequester(goalFocus),
                                isError = state.goalError != null, singleLine = true, shape = MaterialTheme.shapes.medium)
                            OutlinedTextField(state.goalUnit, model::onGoalUnitChange, label = { Text(stringResource(Res.string.habit_unit)) }, modifier = Modifier.weight(1f), singleLine = true, shape = MaterialTheme.shapes.medium)
                        }
                        state.goalError?.let {
                            val error = if (state.habitType == HabitType.QUIT) {
                                habitExtra("Nhập số nguyên từ 0 trở lên.", "Enter a whole number of zero or more.")
                            } else localizedHabitError(it)
                            Text(error, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    OutlinedTextField(
                        state.quickStep, model::setQuickStep, singleLine = true, shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(habitExtra("Bước cộng nhanh", "Quick increment")) },
                        supportingText = { Text(habitExtra("Từ 1 đến 100.000 · Áp dụng trên trang chính và widget", "1–100,000 · Used on Home and widgets")) },
                        isError = (state.quickStep.toIntOrNull() ?: 0) !in 1..100000,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    Text(stringResource(Res.string.habit_schedule), style = MaterialTheme.typography.titleMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Hàng ngày", "Tùy chỉnh", "Ngày cụ thể").forEach { frequency ->
                            FilterChip(state.frequency == frequency, { model.onFrequencyChange(frequency) }, { Text(frequencyLabel(frequency)) })
                        }
                    }
                    if (state.frequency == "Tùy chỉnh") {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            (1..7).forEach { day ->
                                FilterChip(day in state.selectedDays, { model.toggleDay(day) }, { Text(weekdayLabel(day)) })
                            }
                        }
                    }
                    if (state.frequency == "Ngày cụ thể") {
                        OutlinedButton(onClick = { model.toggleDatePicker(true) }) { Text(stringResource(Res.string.habit_pick_date)) }
                        state.specificDates.sorted().forEach { date ->
                            InputChip(true, { model.removeSpecificDate(date) }, { Text(stringResource(Res.string.habit_remove_date, date.toString())) })
                        }
                    }
                    state.scheduleError?.let {
                        Text(localizedHabitError(it), Modifier.bringIntoViewRequester(scheduleField), color = MaterialTheme.colorScheme.error)
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(Res.string.habit_reminder_section), style = MaterialTheme.typography.titleMedium)
                            ReminderPermissionControl(state.reminderTime != null, model::toggleReminder)
                            if (state.reminderTime != null) {
                                if (state.habitType == HabitType.BUILD) Row(
                                    Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(habitExtra("Chỉ nhắc khi còn thiếu mục tiêu", "Remind only when below target"),
                                        Modifier.weight(1f).padding(end = 8.dp))
                                    Switch(state.remindOnlyIfIncomplete, model::setRemindOnlyIfIncomplete)
                                }
                                state.extraReminderTimes.filterNot { it == state.reminderTime }.forEach { time ->
                                    InputChip(selected = true, onClick = { model.removeReminderTime(time) }, label = {
                                        Text(habitExtra("$time · Gỡ", "$time · Remove"))
                                    })
                                }
                                TextButton(enabled = state.extraReminderTimes.size < 7, onClick = { timeTarget = "extra" }) {
                                    Text(habitExtra("Thêm giờ nhắc", "Add reminder time"))
                                }
                            }
                            ReminderPhotoControl(state.name, state.reminderPhoto, !state.isSaving, model::setReminderPhoto)
                            OutlinedButton(onClick = { timeTarget = "reminder" }, enabled = state.reminderTime != null) { Text(stringResource(Res.string.habit_reminder_time, state.reminderTime ?: stringResource(Res.string.habit_unset))) }
                        }
                    }
                    Text(stringResource(Res.string.habit_time_window), style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = { timeTarget = "start" }) { Text(stringResource(Res.string.habit_start_time, state.startTime ?: stringResource(Res.string.habit_unset))) }
                    OutlinedButton(onClick = { timeTarget = "end" }) { Text(stringResource(Res.string.habit_end_time, state.endTime ?: stringResource(Res.string.habit_unset))) }
                    Text(stringResource(Res.string.habit_appearance), style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(onClick = { model.toggleIconPicker(true) }) { Text(stringResource(Res.string.habit_icon_label, state.icon)) }
                    OutlinedButton(onClick = { model.toggleColorPicker(true) }) {
                        Surface(color = Color(state.color), shape = MaterialTheme.shapes.small) { Spacer(Modifier.size(24.dp)) }
                        Spacer(Modifier.width(8.dp)); Text(stringResource(Res.string.habit_choose_color))
                    }
                }
            }
        }
        if (state.showDatePicker) {
            val picker = rememberDatePickerState()
            DatePickerDialog(onDismissRequest = { model.toggleDatePicker(false) }, confirmButton = {
                TextButton(enabled = picker.selectedDateMillis != null, onClick = {
                    picker.selectedDateMillis?.let { model.addSpecificDate(Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.UTC).date) }
                }) { Text(stringResource(Res.string.habit_choose)) }
            }, dismissButton = { TextButton(onClick = { model.toggleDatePicker(false) }) { Text(stringResource(Res.string.habit_cancel)) } }) { DatePicker(picker) }
        }
        timeTarget?.let { target ->
            val existing = when (target) { "start" -> state.startTime; "end" -> state.endTime; else -> state.reminderTime }
            val parts = existing?.split(":")
            val hour = parts?.getOrNull(0)?.toIntOrNull()?.takeIf { it in 0..23 } ?: 9
            val minute = parts?.getOrNull(1)?.toIntOrNull()?.takeIf { it in 0..59 } ?: 30
            val picker = rememberTimePickerState(hour, minute, true)
            AlertDialog(onDismissRequest = { timeTarget = null }, title = { Text(stringResource(Res.string.habit_choose_time)) },
                text = { Column(Modifier.verticalScroll(rememberScrollState())) { TimeInput(picker) } }, confirmButton = {
                    TextButton(onClick = {
                        val time = "${picker.hour.toString().padStart(2, '0')}:${picker.minute.toString().padStart(2, '0')}"
                        when (target) {
                            "start" -> model.onStartTimeChange(time)
                            "end" -> model.onEndTimeChange(time)
                            "extra" -> model.addReminderTime(time)
                            else -> model.onReminderTimeChange(time)
                        }
                        timeTarget = null
                    }) { Text(stringResource(Res.string.habit_save_time)) }
                }, dismissButton = {
                    Row {
                        if (target == "start" || target == "end") TextButton(onClick = {
                            if (target == "start") model.onStartTimeChange(null) else model.onEndTimeChange(null)
                            timeTarget = null
                        }) { Text(stringResource(Res.string.habit_clear_time)) }
                        TextButton(onClick = { timeTarget = null }) { Text(stringResource(Res.string.habit_cancel)) }
                    }
                })
        }
        if (state.showIconPicker || state.showColorPicker) {
            AlertDialog(onDismissRequest = { model.toggleIconPicker(false); model.toggleColorPicker(false) },
                title = { Text(if (state.showIconPicker) stringResource(Res.string.habit_choose_icon) else stringResource(Res.string.habit_choose_color)) },
                text = { Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    if (state.showIconPicker) model.availableIcons.chunked(4).forEach { row ->
                        Row { row.forEach { icon -> TextButton(onClick = { model.onIconChange(icon) }, modifier = Modifier.weight(1f)) { Text(icon) } } }
                    } else model.availableColors.chunked(4).forEach { row ->
                        Row { row.forEach { color -> IconButton(onClick = { model.onColorChange(color) }) {
                            Surface(color = Color(color), shape = MaterialTheme.shapes.small) { Text(if (state.color == color) "✓" else " ", Modifier.padding(8.dp), color = Color.Black) }
                        } } }
                    }
                } }, confirmButton = { TextButton(onClick = { model.toggleIconPicker(false); model.toggleColorPicker(false) }) { Text(stringResource(Res.string.habit_close)) } })
        }
    }
}

@Composable
private fun HabitTemplates(onChoose: (String, String, Int, String, HabitType) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val books = habitExtra("Đọc sách", "Read")
    val walk = habitExtra("Đi bộ", "Walk")
    val water = habitExtra("Uống nước", "Drink water")
    val sweets = habitExtra("Giảm đồ ngọt", "Limit sweets")
    val pages = habitExtra("trang", "pages")
    val minutes = habitExtra("phút", "minutes")
    val servings = habitExtra("phần", "servings")
    Box {
        TextButton(onClick = { open = true }) { Text(habitExtra("Chọn mẫu thói quen", "Choose a template")) }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            DropdownMenuItem({ Text(books) }, onClick = { open = false; onChoose(books, "📚", 10, pages, HabitType.BUILD) })
            DropdownMenuItem({ Text(walk) }, onClick = { open = false; onChoose(walk, "🚶", 20, minutes, HabitType.BUILD) })
            DropdownMenuItem({ Text(water) }, onClick = { open = false; onChoose(water, "💧", 1500, "ml", HabitType.BUILD) })
            DropdownMenuItem({ Text(sweets) }, onClick = { open = false; onChoose(sweets, "🍬", 1, servings, HabitType.QUIT) })
        }
    }
}
