package loli.kanna.jobtracker.presentation.habit.create

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import org.jetbrains.compose.resources.stringResource
import loli.kanna.resources.*

@Composable
actual fun ReminderPermissionControl(enabled: Boolean, onEnabledChange: (Boolean) -> Unit) {
    val reminderLabel = stringResource(Res.string.habit_remind_me)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.habit_remind_me), Modifier.weight(1f))
            Switch(enabled, onEnabledChange, modifier = Modifier.semantics { contentDescription = reminderLabel })
        }
        if (enabled) Text(stringResource(Res.string.reminder_ios_unavailable), style = MaterialTheme.typography.bodySmall)
    }
}
