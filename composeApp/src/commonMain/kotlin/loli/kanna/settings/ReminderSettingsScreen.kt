package loli.kanna.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import loli.kanna.localization.appStringResource as stringResource
import loli.kanna.localization.LanguageSettingsContent
import loli.kanna.localization.LocalAppLanguage
import loli.kanna.jobtracker.presentation.habit.habitExtra
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import loli.kanna.reminderui.WakeReminderSettingsContent
import loli.kanna.resources.*

class ReminderSettingsScreen : Screen {
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        Scaffold(topBar = { TopAppBar(title = { Text(stringResource(Res.string.reminder_settings_title)) },
            navigationIcon = { IconButton(onClick = { navigator.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(Res.string.reminder_back)) } }) }) { padding ->
            Box(
                Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
                    .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    SettingsPanel {
                        Text(
                            stringResource(Res.string.reminder_settings_hint),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        ReminderSettingsContent()
                        WakeReminderSettingsContent()
                    }
                    SettingsPanel {
                        LanguageSettingsContent()
                        HorizontalDivider()
                        val preferences = LocalAppLanguage.current
                        Row(
                            Modifier.fillMaxWidth().toggleable(preferences.motionEnabled, role = Role.Switch, onValueChange = preferences::setMotion),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(habitExtra("Hiệu ứng chuyển động", "Motion effects"), style = MaterialTheme.typography.titleMedium)
                                Text(habitExtra("Vẫn áp dụng tùy chọn giảm chuyển động của hệ thống.", "Your system reduced-motion preference still applies."),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            Switch(checked = preferences.motionEnabled, onCheckedChange = null)
                        }
                    }
                    WidgetPinActions()
                }
            }
        }
    }
}

@Composable
private fun SettingsPanel(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
    }
}

@Composable
expect fun ReminderSettingsContent()
