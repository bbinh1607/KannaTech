package loli.kanna

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.app.NotificationManagerCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.shared.data.dataSource.local.TokenLocalDataSource
import com.example.shared.domain.repository.HabitRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import java.util.UUID

/** Run after adb revokes POST_NOTIFICATIONS and clears user-set/user-fixed permission flags. */
@RunWith(AndroidJUnit4::class)
class ReminderPermissionUiTest {
    @Test fun denyDialogOpenSettingsAndSaveWithoutLosingForm() {
        Assume.assumeTrue(Build.VERSION.SDK_INT >= 33)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        Assume.assumeFalse(NotificationManagerCompat.from(context).areNotificationsEnabled())
        val tokens = GlobalContext.get().get<TokenLocalDataSource>()
        val oldToken = tokens.getAccessToken()
        var activity: Activity? = null
        var savedId = 0
        val name = "_KANNA_PERMISSION_UI_${UUID.randomUUID()}"
        fun nodes(): List<AccessibilityNodeInfo> {
            val result = mutableListOf<AccessibilityNodeInfo>()
            fun visit(node: AccessibilityNodeInfo) {
                node.refresh(); result += node
                for (index in 0 until node.childCount) node.getChild(index)?.let { visit(it) }
            }
            instrumentation.uiAutomation.rootInActiveWindow?.let { visit(it) }
            return result
        }
        fun find(scroll: Boolean = false, predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
            val end = android.os.SystemClock.elapsedRealtime() + 15000
            while (android.os.SystemClock.elapsedRealtime() < end) {
                val snapshot = nodes()
                snapshot.firstOrNull(predicate)?.let { return it }
                if (scroll) snapshot.firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                Thread.sleep(200)
            }
            error("UI node not found: " + nodes().mapNotNull { it.text ?: it.contentDescription }.joinToString(" | "))
        }
        fun click(node: AccessibilityNodeInfo) {
            node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)
            Thread.sleep(200)
            var current = node
            while (!current.isClickable && current.parent != null) current = current.parent
            current.refresh()
            if (!current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                val bounds = android.graphics.Rect()
                node.refresh(); node.getBoundsInScreen(bounds)
                check(!bounds.isEmpty) { "No visible click bounds" }
                val now = android.os.SystemClock.uptimeMillis()
                instrumentation.sendPointerSync(android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, bounds.exactCenterX(), bounds.exactCenterY(), 0))
                instrumentation.sendPointerSync(android.view.MotionEvent.obtain(now, now + 50, android.view.MotionEvent.ACTION_UP, bounds.exactCenterX(), bounds.exactCenterY(), 0))
            }
            instrumentation.waitForIdleSync()
        }
        fun clickText(label: String) = click(find(scroll = true) { it.text?.toString() == label || it.contentDescription?.toString() == label })
        try {
            tokens.saveAccessToken("local-permission-ui-test")
            activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            click(find { it.contentDescription?.toString() == "Mở menu" })
            clickText("Cài đặt")
            find { it.text?.toString() == "Cài đặt nhắc nhở" }
            find { it.text?.toString()?.contains("Thông báo đang bị chặn") == true }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            find { it.contentDescription?.toString() == "Mở menu" }
            clickText("Thêm thói quen")
            val field = find { it.isEditable }
            field.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, name) }
            assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args))
            instrumentation.runOnMainSync {
                (context.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                    .hideSoftInputFromWindow(activity!!.window.decorView.windowToken, 0)
            }
            instrumentation.waitForIdleSync()
            click(find(scroll = true) { it.contentDescription?.toString() == "Nhắc tôi" })
            click(find { it.viewIdResourceName?.endsWith("permission_deny_button") == true ||
                it.text?.toString()?.replace('’', '\'') == "Don't allow" })
            assertFalse(NotificationManagerCompat.from(context).areNotificationsEnabled())
            find(scroll = true) { it.text?.toString()?.contains("Thông báo đang bị chặn") == true }
            clickText("Mở cài đặt thông báo")
            find { it.packageName?.toString() == "com.android.settings" }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            find { it.packageName?.toString() == context.packageName }
            clickText("Lưu thói quen")
            var id = 0
            val end = android.os.SystemClock.elapsedRealtime() + 10000
            while (id == 0 && android.os.SystemClock.elapsedRealtime() < end) {
                id = context.openOrCreateDatabase("jobs.db", Context.MODE_PRIVATE, null).use { db ->
                    db.rawQuery("SELECT id, reminderTime FROM habit_entity WHERE name = ?", arrayOf(name)).use { c ->
                        if (c.moveToFirst()) { assertFalse(c.isNull(1)); c.getInt(0) } else 0
                    }
                }
                if (id == 0) Thread.sleep(100)
            }
            assertTrue("Habit was not saved after denying notifications", id != 0)
            savedId = id
            find { it.contentDescription?.toString() == "Mở menu" }
            clickText(name)
            click(find { it.contentDescription?.toString() == "Xóa" })
            val trigger = "test_abort_delete_$id"
            context.openOrCreateDatabase("jobs.db", Context.MODE_PRIVATE, null).use { db ->
                db.execSQL("CREATE TRIGGER $trigger BEFORE DELETE ON habit_entity WHEN OLD.id = $id BEGIN SELECT RAISE(ABORT, 'test delete failure'); END")
            }
            click(find { it.text?.toString() == "Xóa" })
            find { it.text?.toString()?.contains("Chưa xóa được thói quen") == true }
            assertNotNull(runBlocking { GlobalContext.get().get<HabitRepository>().getHabitById(id) })
            context.openOrCreateDatabase("jobs.db", Context.MODE_PRIVATE, null).use { db -> db.execSQL("DROP TRIGGER $trigger") }
            click(find { it.text?.toString() == "Xóa" })
            val deleteDeadline = android.os.SystemClock.elapsedRealtime() + 10000
            while (runBlocking { GlobalContext.get().get<HabitRepository>().getHabitById(id) } != null && android.os.SystemClock.elapsedRealtime() < deleteDeadline) Thread.sleep(100)
            assertNull(runBlocking { GlobalContext.get().get<HabitRepository>().getHabitById(id) })
            find { it.text?.toString()?.contains("Thêm thói quen") == true }
        } finally {
            if (savedId != 0) context.openOrCreateDatabase("jobs.db", Context.MODE_PRIVATE, null).use { it.execSQL("DROP TRIGGER IF EXISTS test_abort_delete_$savedId") }
            val bitmap = instrumentation.uiAutomation.takeScreenshot()
            java.io.File(context.getExternalFilesDir(null), "permission-ui-last.png").outputStream().use { bitmap?.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            activity?.let { current -> instrumentation.runOnMainSync { current.finish() } }
            tokens.saveAccessToken(oldToken)
            val id = context.openOrCreateDatabase("jobs.db", Context.MODE_PRIVATE, null).use { db ->
                db.rawQuery("SELECT id FROM habit_entity WHERE name = ?", arrayOf(name)).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
            }
            if (id != 0) runBlocking { GlobalContext.get().get<HabitRepository>().deleteHabit(id) }
        }
    }
}
