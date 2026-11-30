package loli.kanna.jobtracker.presentation.habit.routine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.example.shared.domain.repository.HabitRepository
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import loli.kanna.jobtracker.presentation.habit.detail.HabitDetailScreen
import loli.kanna.jobtracker.presentation.habit.habitExtra
import org.koin.compose.koinInject

class HabitRoutinesScreen : Screen {
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val repository = koinInject<HabitRepository>()
        val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
        val planned by remember(today) { repository.getAllHabitItems(today) }.collectAsState(emptyList())
        val groups by remember { repository.getHabits() }.collectAsState(emptyList())
        var selectedGroup by rememberSaveable { mutableStateOf<String?>(null) }
        val visibleGroups = groups.filter { it.archivedFrom == null }.map { it.plan.group }.filter { it.isNotBlank() }.distinct().sorted()
        val visible = planned.filter { it.habit.plan.group == selectedGroup }
            .sortedWith(compareBy<com.example.shared.domain.model.HabitItem> { it.habit.startTime ?: it.habit.reminderTime ?: "99:99" }
                .thenBy { it.habit.name.lowercase() })
        Scaffold(topBar = {
            TopAppBar(title = { Text(habitExtra("Việc theo buổi", "Routines")) }, navigationIcon = {
                IconButton(onClick = { if (selectedGroup == null) navigator.pop() else selectedGroup = null }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, habitExtra("Quay lại", "Back"))
                }
            })
        }) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (selectedGroup == null) {
                    if (visibleGroups.isEmpty()) item { Text(habitExtra("Thêm nhóm tại Chi tiết → Kế hoạch, ví dụ Buổi sáng.", "Add a group in Details → Plan, such as Morning.")) }
                    items(visibleGroups) { group ->
                        val count = planned.count { it.habit.plan.group == group }
                        Card(onClick = { selectedGroup = group }, shape = MaterialTheme.shapes.large) {
                            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                Text(group, style = MaterialTheme.typography.titleLarge)
                                Text(habitExtra("$count việc hôm nay", "$count scheduled today"))
                            }
                        }
                    }
                } else {
                    item { Text(selectedGroup.orEmpty(), style = MaterialTheme.typography.headlineSmall) }
                    if (visible.isEmpty()) item { Text(habitExtra("Buổi này hôm nay chưa có lịch.", "Nothing scheduled for this routine today.")) }
                    items(visible, key = { it.habit.id }) { item ->
                        Card(onClick = { navigator.push(HabitDetailScreen(item.habit.id, today)) }, shape = MaterialTheme.shapes.large) {
                            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                Text("${item.habit.icon} ${item.habit.name}", style = MaterialTheme.typography.titleMedium)
                                val status = if (item.isCompleted) habitExtra("Đã đạt", "Met") else habitExtra("Chưa đạt", "Pending")
                                Text(listOf(item.habit.startTime ?: item.habit.reminderTime, status).filterNotNull().joinToString(" · "))
                            }
                        }
                    }
                }
            }
        }
    }
}
