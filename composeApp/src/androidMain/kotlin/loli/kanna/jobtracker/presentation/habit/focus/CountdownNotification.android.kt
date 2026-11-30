package loli.kanna.jobtracker.presentation.habit.focus

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.example.shared.reminder.FocusCountdownReceiver

@Composable
internal actual fun rememberCountdownNotification(): (String, Long?, String) -> Unit {
    val context = LocalContext.current.applicationContext
    return { key, delay, name ->
        runCatching { FocusCountdownReceiver.schedule(context, key, delay, name) }
            .onFailure { android.util.Log.w("FocusCountdown", "Unable to change countdown alarm", it) }
        Unit
    }
}
