package loli.kanna.monetization

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import loli.kanna.settings.rememberReminderAccess
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** Shared preference contract also used by the shared notification receiver. */
object WakeReminderPreferences {
    const val FILE = "kanna_wake_reminder"
    const val ENABLED = "wake_reminder_enabled"
    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(ENABLED, false)

    fun canUseFullScreen(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        return context.checkSelfPermission(Manifest.permission.USE_FULL_SCREEN_INTENT) == PackageManager.PERMISSION_GRANTED &&
            (Build.VERSION.SDK_INT < 34 || manager.canUseFullScreenIntent())
    }
}

@Composable
actual fun WakeReminderSettingsContent(modifier: Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val prefs = remember(context) { context.getSharedPreferences(WakeReminderPreferences.FILE, Context.MODE_PRIVATE) }
    var enabled by remember { mutableStateOf(WakeReminderPreferences.isEnabled(context)) }
    var permitted by remember { mutableStateOf(WakeReminderPreferences.canUseFullScreen(context)) }
    val notifications = rememberReminderAccess().notificationsAllowed
    var settingsError by remember { mutableStateOf(false) }
    fun refresh() {
        enabled = WakeReminderPreferences.isEnabled(context)
        permitted = WakeReminderPreferences.canUseFullScreen(context)
    }
    DisposableEffect(lifecycle, prefs) {
        refresh()
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh() }
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh() }
        lifecycle.addObserver(observer)
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            lifecycle.removeObserver(observer)
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    ElevatedCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(monetizationString(MonetizationText.WakeTitle), style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(monetizationString(MonetizationText.WakeToggle), modifier = Modifier.weight(1f))
                Switch(checked = enabled, onCheckedChange = {
                    prefs.edit().putBoolean(WakeReminderPreferences.ENABLED, it).apply()
                    enabled = it
                })
            }
            Text(monetizationString(MonetizationText.WakeExplanation))
            Text(if (permitted) monetizationString(MonetizationText.FullScreenAllowed) else monetizationString(MonetizationText.FullScreenDenied))
            Text(if (notifications) monetizationString(MonetizationText.NotificationsAllowed) else monetizationString(MonetizationText.NotificationsBlocked))
            if (enabled) OutlinedButton(onClick = {
                val intent = if (Build.VERSION.SDK_INT >= 34) {
                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}"))
                } else Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                settingsError = runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure
            }) { Text(monetizationString(MonetizationText.OpenPermissionSettings)) }
            if (settingsError) Text(monetizationString(MonetizationText.SettingsUnavailable))
        }
    }
}
