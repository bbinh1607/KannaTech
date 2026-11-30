package loli.kanna.jobtracker.presentation.habit.home.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import loli.kanna.localization.appStringResource as stringResource
import loli.kanna.resources.*

import com.example.shared.domain.model.HabitType
import loli.kanna.jobtracker.presentation.habit.habitExtra
import loli.kanna.jobtracker.presentation.habit.home.HabitListOptions
import loli.kanna.jobtracker.presentation.habit.home.HabitSort
import loli.kanna.jobtracker.presentation.habit.home.HabitStatusFilter
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HabitSearchAndFilters(
    query: String,
    onQueryChange: (String) -> Unit,
    options: HabitListOptions,
    groups: List<String>,
    onOptionsChange: (HabitListOptions) -> Unit,
) {
    var sheetOpen by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.weight(1f),
            label = { Text(stringResource(Res.string.habit_search)) },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = if (query.isEmpty()) null else {
                { IconButton(onClick = { onQueryChange("") }) { Icon(Icons.Default.Close, stringResource(Res.string.habit_clear_search)) } }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
            shape = MaterialTheme.shapes.large,
        )
        val filterLabel = habitExtra("Lọc và sắp xếp", "Filter and sort")
        if (options.isDefault) {
            FilledTonalIconButton(onClick = { focusManager.clearFocus(); sheetOpen = true }) {
                Icon(Icons.Default.FilterList, filterLabel)
            }
        } else {
            FilledIconButton(onClick = { focusManager.clearFocus(); sheetOpen = true }) {
                Icon(Icons.Default.FilterList, habitExtra("Đang dùng bộ lọc hoặc thứ tự riêng", "Custom list options active"))
            }
        }
    }
    if (sheetOpen) ModalBottomSheet(
        onDismissRequest = { sheetOpen = false },
        shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Text(habitExtra("Lọc và sắp xếp", "Filter and sort"), style = MaterialTheme.typography.headlineSmall)
            SectionLabel(habitExtra("Trạng thái", "Status"))
            HabitStatusFilter.entries.forEach { status ->
                OptionRow(
                    when (status) {
                        HabitStatusFilter.ALL -> stringResource(Res.string.habit_all)
                        HabitStatusFilter.ACTIVE -> stringResource(Res.string.habit_in_progress)
                        HabitStatusFilter.COMPLETED -> stringResource(Res.string.habit_completed)
                    },
                    options.status == status, { onOptionsChange(options.copy(status = status)) },
                )
            }
            SectionLabel(habitExtra("Thứ tự", "Sort by"))
            HabitSort.entries.forEach { sort ->
                OptionRow(
                    when (sort) {
                        HabitSort.DEFAULT -> habitExtra("Mặc định", "Default")
                        HabitSort.NAME -> habitExtra("Tên A–Z", "Name A–Z")
                        HabitSort.REMINDER -> habitExtra("Giờ nhắc sớm nhất", "Earliest reminder time")
                        HabitSort.INCOMPLETE_FIRST -> habitExtra("Chưa đạt lên trước", "Incomplete first")
                    },
                    options.sort == sort, { onOptionsChange(options.copy(sort = sort)) },
                )
            }
            SectionLabel(habitExtra("Loại thói quen", "Habit type"))
            listOf(null, HabitType.BUILD, HabitType.QUIT).forEach { type ->
                OptionRow(
                    when (type) {
                        null -> stringResource(Res.string.habit_all)
                        HabitType.BUILD -> habitExtra("Xây dựng", "Build")
                        HabitType.QUIT -> habitExtra("Muốn bỏ", "Quit")
                    },
                    options.type == type, { onOptionsChange(options.copy(type = type)) },
                )
            }
            if (groups.isNotEmpty() || options.group.isNotEmpty()) {
                SectionLabel(habitExtra("Nhóm", "Group"))
                OptionRow(habitExtra("Tất cả nhóm", "All groups"), options.group.isEmpty()) { onOptionsChange(options.copy(group = "")) }
                (groups + listOf(options.group).filter { it.isNotEmpty() }).distinct().forEach { group ->
                    OptionRow(group, options.group == group) { onOptionsChange(options.copy(group = group)) }
                }
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(habitExtra("Chỉ mục đã ghim", "Pinned only"), modifier = Modifier.weight(1f))
                Switch(checked = options.pinnedOnly, onCheckedChange = { onOptionsChange(options.copy(pinnedOnly = it)) })
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(enabled = !options.isDefault, onClick = { onOptionsChange(HabitListOptions()) }) {
                Text(habitExtra("Đặt lại", "Reset"))
            }
            Button(onClick = { sheetOpen = false }) { Text(habitExtra("Xong", "Done")) }
        }
    }
}

@Composable
private fun SectionLabel(label: String) {
    Text(label, Modifier.padding(top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall)
}

@Composable
private fun OptionRow(label: String, selected: Boolean, pick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = pick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected, onClick = null)
        Text(label)
    }
}
