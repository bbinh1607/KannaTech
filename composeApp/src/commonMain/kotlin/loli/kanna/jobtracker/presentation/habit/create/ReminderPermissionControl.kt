package loli.kanna.jobtracker.presentation.habit.create

import androidx.compose.runtime.Composable

/** Platform notification permission is optional and never prevents saving a habit. */
@Composable
expect fun ReminderPermissionControl(enabled: Boolean, onEnabledChange: (Boolean) -> Unit)
