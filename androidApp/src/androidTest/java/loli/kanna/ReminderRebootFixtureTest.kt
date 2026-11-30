package loli.kanna

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.shared.domain.model.Habit
import com.example.shared.domain.repository.HabitRepository
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import kotlin.time.Clock

/** External adb test drives real reboot/time changes between prepare() and cleanup(). */
@RunWith(AndroidJUnit4::class)
class ReminderRebootFixtureTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val repository get() = GlobalContext.get().get<HabitRepository>()
    @Test fun prepare() {
        val name = "_KANNA_REBOOT_TEST"
        val habit = Habit(name = name, icon = "⏰", color = 0L, goalValue = 1, goalUnit = "lần",
            frequency = "Hàng ngày", reminderTime = "23:59", createdAt = Clock.System.now())
        runBlocking { repository.upsertHabit(habit) }
        val id = context.openOrCreateDatabase("jobs.db", Context.MODE_PRIVATE, null).use { db ->
            db.rawQuery("SELECT id FROM habit_entity WHERE name = ? ORDER BY id DESC LIMIT 1", arrayOf(name)).use { c -> check(c.moveToFirst()); c.getInt(0) }
        }
        check(context.getSharedPreferences("reminder_test_fixture", Context.MODE_PRIVATE).edit().putInt("id", id).commit())
    }
    @Test fun cleanup() {
        val prefs = context.getSharedPreferences("reminder_test_fixture", Context.MODE_PRIVATE)
        val id = prefs.getInt("id", 0)
        if (id != 0) runBlocking { repository.deleteHabit(id) }
        prefs.edit().clear().commit()
    }
}
