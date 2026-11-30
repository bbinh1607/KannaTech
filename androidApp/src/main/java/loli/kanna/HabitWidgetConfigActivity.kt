package loli.kanna

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.shared.domain.repository.HabitRepository
import com.russhwolf.settings.Settings
import loli.kanna.ui.theme.AppTheme
import loli.kanna.localization.AppLanguageProvider
import org.koin.android.ext.android.inject

class HabitWidgetConfigActivity : ComponentActivity() {
    private val repository: HabitRepository by inject()
    private val settings: Settings by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val manager = AppWidgetManager.getInstance(this)
        val provider = manager.getAppWidgetInfo(widgetId)?.provider
        if (provider == null || provider.packageName != packageName ||
            provider.className !in setOf(HabitWidget::class.java.name, QuickHabitWidget::class.java.name)) {
            finish()
            return
        }
        val key = HabitWidget.widgetHabitKey(widgetId)
        setContent {
            AppLanguageProvider { AppTheme {
                Surface {
                    val habits by remember { repository.getHabits() }.collectAsState(emptyList())
                    var selection by remember { mutableStateOf(settings.getIntOrNull(key)) }
                    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.habit_widget_settings), style = MaterialTheme.typography.headlineSmall)
                        LazyColumn(Modifier.weight(1f)) {
                            item { WidgetChoice(stringResource(R.string.habit_widget_auto), selection == null) { selection = null } }
                            items(habits.filter { it.archivedFrom == null }, key = { it.id }) { habit ->
                                WidgetChoice("${habit.icon} ${habit.name}", selection == habit.id) { selection = habit.id }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { finish() }) { Text(stringResource(R.string.habit_widget_cancel)) }
                            Button(onClick = {
                                val chosen = selection
                                if (chosen == null) settings.remove(key) else settings.putInt(key, chosen)
                                sendBroadcast(Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setComponent(provider)
                                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(widgetId)))
                                setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
                                finish()
                            }) { Text(stringResource(R.string.habit_widget_save)) }
                        }
                    }
                }
            } }
        }
    }
}

@Composable
private fun WidgetChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected, onClick = null)
        Text(label)
    }
}
