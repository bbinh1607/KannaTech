package loli.kanna.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import loli.kanna.localization.appStringResource as stringResource
import loli.kanna.resources.*

@Composable
actual fun ReminderSettingsContent() {
    val context = LocalContext.current
    val access = rememberReminderAccess()
    var settingsError by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
    ) {
        Column {
            PermissionRow(
                icon = Icons.Default.Notifications,
                title = stringResource(Res.string.reminder_notification_title),
                status = stringResource(if (access.notificationsAllowed) Res.string.reminder_permission_allowed else Res.string.reminder_permission_denied),
                action = stringResource(Res.string.reminder_open_settings),
                onClick = { settingsError = !context.openReminderSettings() },
            )
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            PermissionRow(
                icon = Icons.Default.Schedule,
                title = stringResource(Res.string.reminder_exact_title),
                status = stringResource(if (access.exactAlarms) Res.string.reminder_exact_allowed else Res.string.reminder_inexact_hint),
                action = if (access.exactAlarms) null else stringResource(Res.string.reminder_exact_settings),
                onClick = { settingsError = !context.openReminderSettings(exactAlarms = true) },
            )
            if (settingsError) {
                Text(
                    stringResource(Res.string.reminder_settings_unavailable),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    status: String,
    action: String?,
    onClick: () -> Unit,
) {
    ListItem(
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        leadingContent = { Icon(icon, contentDescription = null) },
        headlineContent = { Text(title) },
        supportingContent = {
            Column {
                Text(status)
                if (action != null) TextButton(onClick = onClick) { Text(action) }
            }
        },
    )
}
