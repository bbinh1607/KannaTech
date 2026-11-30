package loli.kanna

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import com.example.shared.domain.model.isScheduledOn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import loli.kanna.ui.theme.AppTheme
import loli.kanna.localization.AppLanguageProvider
import com.example.shared.domain.repository.HabitRepository
import loli.kanna.monetization.WakeReminderPreferences
import loli.kanna.reminderui.WakeReminderTaskContent
import org.koin.android.ext.android.inject

/** A notification destination, never a screen-on receiver destination. No ads. */
class LockScreenActivity : ComponentActivity() {
    private val repository: HabitRepository by inject()
    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable { finish() }
    private var validation: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Ignore legacy screen-on/service launches. Only the opt-in notification supplies this action.
        if (!isAllowedLaunch(intent)) {
            finish()
            return
        }
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        // Keep the system credential lock intact; no dismissKeyguard or KEEP_SCREEN_ON flags.
        validateHabit(intent)
        scheduleTimeout(intent)
        setContent {
            AppLanguageProvider { AppTheme {
                WakeReminderTaskContent(repository = repository, onClose = { finish() })
            } }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!isAllowedLaunch(intent)) finish()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!isAllowedLaunch(intent)) {
            finish()
        } else {
            setIntent(intent)
            validateHabit(intent)
            scheduleTimeout(intent)
        }
    }

    private fun isAllowedLaunch(candidate: Intent): Boolean {
        val age = System.currentTimeMillis() - candidate.getLongExtra("WAKE_DELIVERED_AT", 0L)
        return candidate.action == ACTION_WAKE_REMINDER && candidate.getIntExtra("HABIT_ID", 0) > 0 &&
            age in 0L until 60_000L && WakeReminderPreferences.isEnabled(this) &&
            WakeReminderPreferences.canUseFullScreen(this)
    }

    private fun scheduleTimeout(candidate: Intent) {
        handler.removeCallbacks(timeout)
        // Configuration changes must not renew a stale reminder's lifetime.
        val age = System.currentTimeMillis() - candidate.getLongExtra("WAKE_DELIVERED_AT", 0L)
        handler.postDelayed(timeout, (60_000L - age).coerceIn(0L, 60_000L))
    }

    private fun validateHabit(candidate: Intent) {
        validation?.cancel()
        validation = lifecycleScope.launch {
            try {
                val habit = withContext(Dispatchers.IO) { repository.getHabitById(candidate.getIntExtra("HABIT_ID", 0)) }
                val today = kotlin.time.Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
                if (!isAllowedLaunch(candidate) || habit == null || habit.reminderTime == null || !habit.isScheduledOn(today)) finish()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { finish() }
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(timeout)
        super.onDestroy()
    }

    companion object {
        const val ACTION_WAKE_REMINDER = "loli.kanna.action.WAKE_REMINDER"
    }
}
