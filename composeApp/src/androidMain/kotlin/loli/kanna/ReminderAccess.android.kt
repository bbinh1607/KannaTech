package loli.kanna.settings

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect

private const val ReminderChannelId = "habit_reminder_channel"

internal data class ReminderAccess(
    val appNotifications: Boolean,
    val channelBlocked: Boolean,
    val exactAlarms: Boolean,
) {
    val notificationsAllowed: Boolean get() = appNotifications && !channelBlocked
}

internal fun Context.readReminderAccess(): ReminderAccess {
    val notifications = getSystemService(NotificationManager::class.java)
    return ReminderAccess(
        appNotifications = notifications.areNotificationsEnabled(),
        channelBlocked = notifications.getNotificationChannel(ReminderChannelId)
            ?.importance == NotificationManager.IMPORTANCE_NONE,
        exactAlarms = Build.VERSION.SDK_INT < 31 ||
            getSystemService(AlarmManager::class.java).canScheduleExactAlarms(),
    )
}

@Composable
internal fun rememberReminderAccess(): ReminderAccess {
    val context = LocalContext.current
    var access by remember(context) { mutableStateOf(context.readReminderAccess()) }
    LifecycleResumeEffect(context) {
        access = context.readReminderAccess()
        onPauseOrDispose {}
    }
    return access
}

internal fun Context.openReminderSettings(exactAlarms: Boolean = false): Boolean {
    val packageUri = Uri.fromParts("package", packageName, null)
    val access = readReminderAccess()
    val intent = when {
        exactAlarms -> Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri)
        access.appNotifications && access.channelBlocked ->
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, ReminderChannelId)
        else -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    }
    return tryStartSettings(intent) ||
        tryStartSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri))
}

private fun Context.tryStartSettings(intent: Intent): Boolean = try {
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}
