package loli.kanna

import android.os.Bundle
import android.util.Log
import com.example.shared.domain.reminder.ReminderManager
import com.example.shared.reminder.AndroidReminderManager
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider

class MainActivity : ComponentActivity() {
    private val reminders: ReminderManager by inject()

    override fun onResume() {
        super.onResume()
        loli.kanna.cloud.CloudSyncCoordinator.enqueue(this)
        lifecycleScope.launch(Dispatchers.IO) {
            try { (reminders as AndroidReminderManager).restoreReminders() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { Log.e("HabitReminder", "Unable to restore reminders", e) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Permissions are optional and requested only when enabling a reminder.
        setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides this@MainActivity) {
                App()
            }
        }
    }
}
