package loli.kanna.jobtracker.presentation.habit.home.components
import loli.kanna.localization.appStringResource as stringResource
import loli.kanna.resources.*
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.text.font.FontWeight
import loli.kanna.localization.weekdayLabel
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import kotlinx.datetime.*
import kotlin.time.Clock

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HabitHomeTopBar(
    selectedDate: LocalDate,
    onMenuClick: () -> Unit,
    onTodayClick: (LocalDate) -> Unit,
    onAddClick: (() -> Unit)? = null,
) {
    val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
    TopAppBar(title = { Column {
        Text("Kanna", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
        Text("${weekdayLabel(selectedDate.dayOfWeek.ordinal + 1)} · ${selectedDate.dayOfMonth}/${selectedDate.monthNumber}",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } }, navigationIcon = { IconButton(onClick = onMenuClick) { Icon(Icons.Default.Menu, stringResource(Res.string.habit_menu)) } },
        actions = {
            if (selectedDate != today) {
                TextButton(onClick = { onTodayClick(today) }) {
                    Text(stringResource(Res.string.habit_today))
                }
            }
            if (onAddClick != null) {
                IconButton(onClick = onAddClick) {
                    Icon(Icons.Default.Add, stringResource(Res.string.habit_add))
                }
            }
        },
    )
}
