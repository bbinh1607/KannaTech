package loli.kanna

import android.app.*
import android.content.*
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.shared.domain.model.Habit
import com.example.shared.domain.repository.HabitRepository
import com.example.shared.domain.reminder.ReminderManager
import com.example.shared.reminder.AndroidReminderManager
import com.example.shared.reminder.ReminderReceiver
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.datetime.*
import kotlin.time.Clock
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class HabitReminderInstrumentedTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val repository get() = GlobalContext.get().get<HabitRepository>()
    private val reminders get() = GlobalContext.get().get<ReminderManager>() as AndroidReminderManager
    private val prefs get() = context.getSharedPreferences("habit_alarm_generations", Context.MODE_PRIVATE)
    private val notifications get() = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val ids = mutableListOf<Int>()
    @After fun cleanup() {
        ids.forEach { id -> runBlocking { repository.deleteHabit(id) } }
    }
    private fun create(time: String = "09:30"): Habit {
        val habit = Habit(name = "_KANNA_REMINDER_TEST_${UUID.randomUUID()}", icon = "⏰", color = 0L,
            goalValue = 1, goalUnit = "lần", frequency = "Hàng ngày", reminderTime = time, createdAt = kotlin.time.Instant.parse("2026-01-01T00:00:00Z"))
        runBlocking { repository.upsertHabit(habit) }
        val id = context.openOrCreateDatabase("jobs.db", Context.MODE_PRIVATE, null).use { db ->
            db.rawQuery("SELECT id FROM habit_entity WHERE name = ?", arrayOf(habit.name)).use { c -> check(c.moveToFirst()); c.getInt(0) }
        }
        ids += id
        return habit.copy(id = id)
    }
    private fun token(id: Int) = prefs.getString("token_$id", null)
    private fun pending(id: Int) = PendingIntent.getBroadcast(context, id, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
    private fun send(habit: Habit, generation: String?) {
        context.sendBroadcast(Intent(context, ReminderReceiver::class.java).putExtra("HABIT_ID", habit.id).putExtra("GENERATION", generation))
    }
    private fun await(timeout: Long = 10000, condition: () -> Boolean) {
        val end = android.os.SystemClock.elapsedRealtime() + timeout
        while (!condition() && android.os.SystemClock.elapsedRealtime() < end) Thread.sleep(100)
        assertTrue("Timed out waiting for reminder", condition())
    }
    @Test fun saveUsesActualIdsAndEditDisableDeleteRestoreReplaceAlarms() {
        val first = create()
        val second = create()
        assertNotEquals(first.id, second.id)
        assertNotNull(token(first.id)); assertNotNull(token(second.id))
        val old = token(first.id)
        runBlocking { repository.upsertHabit(first.copy(reminderTime = "22:15", frequency = "Tùy chỉnh", repeatDays = "1,3,5")) }
        assertNotEquals(old, token(first.id))
        val beforeRestore = token(first.id)
        reminders.restoreReminders()
        assertNotEquals(beforeRestore, token(first.id))
        runBlocking { repository.upsertHabit(first.copy(reminderTime = null, startTime = "18:00")) }
        assertNull(token(first.id)); assertNull(pending(first.id))
        runBlocking { repository.deleteHabit(second.id) }
        assertNull(token(second.id)); assertNull(pending(second.id))
    }
    @Test fun receiverNotifiesOnceAndReschedulesFromDatabase() {
        Assume.assumeTrue(androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled())
        val habit = create()
        val original = token(habit.id)
        prefs.edit().putLong("due_${habit.id}", Clock.System.now().toEpochMilliseconds() - 1000).commit() // Simulate a due broadcast, not a real alarm.
        send(habit, original)
        await { token(habit.id) != null && token(habit.id) != original && notifications.activeNotifications.any { it.id == habit.id } }
        val next = token(habit.id)
        val posted = notifications.activeNotifications.first { it.id == habit.id }.postTime
        send(habit, original)
        Thread.sleep(600)
        assertEquals(next, token(habit.id))
        assertEquals(posted, notifications.activeNotifications.first { it.id == habit.id }.postTime)
        assertTrue(prefs.getLong("due_${habit.id}", 0) > Clock.System.now().toEpochMilliseconds())
    }
    @Test fun deniedNotificationsStillSaveRescheduleAndOpenApp() {
        if (Build.VERSION.SDK_INT < 33) return
        Assume.assumeFalse(androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled())
        val habit = create()
        val original = token(habit.id)
        assertNotNull(original)
        prefs.edit().putLong("due_${habit.id}", Clock.System.now().toEpochMilliseconds() - 1000).commit()
        send(habit, original)
        await { token(habit.id) != null && token(habit.id) != original }
        assertFalse(notifications.activeNotifications.any { it.id == habit.id })
        val activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        instrumentation.waitForIdleSync()
        assertFalse(activity.isFinishing)
        instrumentation.runOnMainSync { activity.finish() }
    }
    @Test fun actualAlarmManagerPostsNotificationAtNextMinute() {
        Assume.assumeTrue(androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled())
        val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

            Assume.assumeTrue(Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms())
            val nextMinute = Clock.System.now().plus(kotlin.time.Duration.parse("61s")).toLocalDateTime(TimeZone.currentSystemDefault())
            val time = "${nextMinute.hour.toString().padStart(2, '0')}:${nextMinute.minute.toString().padStart(2, '0')}"
            val habit = create(time)
            val generation = token(habit.id)
            await(75000) { token(habit.id) != null && token(habit.id) != generation && notifications.activeNotifications.any { it.id == habit.id } }
            assertNotEquals(generation, token(habit.id))
    }
    @Test fun habitUiSmokeSelectDateProgressCreateEditDetail() {
        val tokens = GlobalContext.get().get<com.example.shared.data.dataSource.local.TokenLocalDataSource>()
        val oldToken = tokens.getAccessToken()?.takeUnless { it == "local-reminder-ui-test" }
        var activity: MainActivity? = null
        try {
            // Local emulator fixture only; restore previous token without calling the backend.
            tokens.saveAccessToken("local-reminder-ui-test")
            val habit = create()
            runBlocking { repository.upsertHabit(habit.copy(goalValue = 20, reminderTime = null)) }
            activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
            fun nodes(): List<android.view.accessibility.AccessibilityNodeInfo> {
                val result = mutableListOf<android.view.accessibility.AccessibilityNodeInfo>()
                fun visit(node: android.view.accessibility.AccessibilityNodeInfo) {
                    node.refresh()
                    result += node
                    for (index in 0 until node.childCount) node.getChild(index)?.let { visit(it) }
                }
                instrumentation.uiAutomation.rootInActiveWindow?.let { visit(it) }
                return result
            }
            fun click(label: String) {
                var found: android.view.accessibility.AccessibilityNodeInfo? = null
                try {
                    await { found = nodes().firstOrNull { it.text?.toString()?.contains(label) == true || it.contentDescription?.toString() == label }; found != null }
                } catch (e: AssertionError) {
                    val screenshot = instrumentation.uiAutomation.takeScreenshot()
                    java.io.File(context.getExternalFilesDir(null), "reminder-ui-failure.png").outputStream().use { screenshot?.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                    throw AssertionError("Cannot find $label; visible: " + nodes().mapNotNull { it.text ?: it.contentDescription }.joinToString(" | "), e)
                }
                var node = found!!
                while (!node.isClickable && node.parent != null) node = node.parent
                assertTrue("Cannot click $label", node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))
                instrumentation.waitForIdleSync()
            }
            fun name(value: String) {
                var editable: android.view.accessibility.AccessibilityNodeInfo? = null
                await { editable = nodes().firstOrNull { it.isEditable }; editable != null }
                val args = android.os.Bundle().apply { putCharSequence(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) }
                editable!!.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                instrumentation.waitForIdleSync()
                assertTrue(editable!!.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT, args))
            }
            click("Tăng tiến độ")
            val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
            await { runBlocking { repository.getAllHabitItems(today).first().first { it.habit.id == habit.id }.progress == 1 } }
            click("Giảm tiến độ")
            await { runBlocking { repository.getAllHabitItems(today).first().first { it.habit.id == habit.id }.progress == 0 } }
            val tomorrow = today.plus(1, DateTimeUnit.DAY)
            click(tomorrow.toString())
            Thread.sleep(500) // Date selection is also captured in the UI evidence screenshot.
            click(habit.name)
            instrumentation.waitForIdleSync()
            click("Chỉnh sửa")
            name(habit.name + "_edited")
            click("Lưu thói quen")
            await { runBlocking { repository.getHabitById(habit.id)?.name == habit.name + "_edited" } }
            await { nodes().any { it.text?.toString()?.contains("Chi tiết thói quen") == true } }
            instrumentation.runOnMainSync { activity!!.onBackPressedDispatcher.onBackPressed() }
            click("Thêm thói quen")
            val createdName = "_KANNA_UI_NEW_${UUID.randomUUID()}"
            name(createdName)
            click("Lưu thói quen")
            await { nodes().any { it.text?.toString()?.contains(createdName) == true } }
            val createdId = context.openOrCreateDatabase("jobs.db", Context.MODE_PRIVATE, null).use { db ->
                db.rawQuery("SELECT id FROM habit_entity WHERE name = ?", arrayOf(createdName)).use { c -> check(c.moveToFirst()); c.getInt(0) }
            }
            ids += createdId
        } finally {
            val screenshot = instrumentation.uiAutomation.takeScreenshot()
            java.io.File(context.getExternalFilesDir(null), "reminder-ui-last.png").outputStream().use { screenshot?.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            activity?.let { current -> instrumentation.runOnMainSync { current.finish() } }
            tokens.saveAccessToken(oldToken)
        }
    }

}
