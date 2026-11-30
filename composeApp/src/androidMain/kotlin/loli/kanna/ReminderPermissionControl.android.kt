package loli.kanna.jobtracker.presentation.habit.create

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import loli.kanna.localization.appStringResource as stringResource
import loli.kanna.resources.*
import loli.kanna.settings.openReminderSettings
import loli.kanna.settings.readReminderAccess
import loli.kanna.settings.rememberReminderAccess

@Composable
actual fun ReminderPermissionControl(enabled: Boolean, onEnabledChange: (Boolean) -> Unit) {
    val reminderLabel = stringResource(Res.string.habit_remind_me)
    val context = LocalContext.current
    val access = rememberReminderAccess()
    var dialogAccess by remember(access) { mutableStateOf(access) }
    var settingsError by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        dialogAccess = context.readReminderAccess()
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(reminderLabel, Modifier.weight(1f))
            Switch(
                checked = enabled,
                onCheckedChange = { checked ->
                    onEnabledChange(checked)
                    settingsError = false
                    if (checked && Build.VERSION.SDK_INT >= 33 &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                modifier = Modifier.semantics { contentDescription = reminderLabel },
            )
        }
        if (enabled) {
            Text(
                stringResource(if (dialogAccess.notificationsAllowed) Res.string.reminder_permission_allowed else Res.string.reminder_permission_denied),
                style = MaterialTheme.typography.bodySmall,
            )
            if (!dialogAccess.notificationsAllowed) {
                TextButton(onClick = { settingsError = !context.openReminderSettings() }) {
                    Text(stringResource(Res.string.reminder_open_settings))
                }
            } else if (!dialogAccess.exactAlarms) {
                Text(stringResource(Res.string.reminder_inexact_hint), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { settingsError = !context.openReminderSettings(exactAlarms = true) }) {
                    Text(stringResource(Res.string.reminder_exact_settings))
                }
            }
            if (settingsError) {
                Text(
                    stringResource(Res.string.reminder_settings_unavailable),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
