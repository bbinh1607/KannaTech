package loli.kanna

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import com.example.shared.domain.model.HabitItem
import com.example.shared.domain.model.HabitType
import com.example.shared.domain.model.goalOn
import com.example.shared.domain.repository.HabitRepository
import com.russhwolf.settings.Settings
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import kotlinx.datetime.*
import org.koin.core.context.GlobalContext
import java.util.Locale
import kotlin.time.Clock

open class HabitWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(ADD, SUBTRACT, ZERO, RECORD) && intent.action != AppWidgetManager.ACTION_APPWIDGET_UPDATE &&
            intent.action != AppWidgetManager.ACTION_APPWIDGET_OPTIONS_CHANGED) {
            super.onReceive(context, intent)
            return
        }
        val token = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repository = GlobalContext.get().get<HabitRepository>()
                val day = today()
                if (intent.action in setOf(ADD, SUBTRACT, ZERO, RECORD) && intent.getStringExtra("day") == day.toString()) {
                    val id = intent.getIntExtra("habit", 0)
                    repository.getAllHabitItems(day).first().find { it.habit.id == id }?.let { item ->
                        when (intent.action) {
                            SUBTRACT -> if (item.progress > 0) repository.updateHabitProgress(id, day, -1)
                            ZERO -> if (item.habit.habitType == HabitType.QUIT) repository.recordHabitProgress(id, day, 0)
                            RECORD -> if (item.habit.habitType == HabitType.QUIT) repository.recordHabitProgress(id, day, 0)
                                else repository.updateHabitProgress(id, day, 1)
                            else -> repository.updateHabitProgress(id, day, item.habit.plan.quickStep)
                        }
                    }
                }
                refresh(context, repository.getAllHabitItems(day).first(), day)
            } catch (error: Exception) {
                android.util.Log.w("HabitWidget", "Widget update failed", error)
            } finally { token.finish() }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val settings = GlobalContext.get().get<Settings>()
        appWidgetIds.forEach { settings.remove(widgetHabitKey(it)) }
    }

    companion object {
        internal fun widgetHabitKey(widgetId: Int) = "widget.habit.$widgetId"
        private const val ADD = "loli.kanna.widget.ADD"
        private const val SUBTRACT = "loli.kanna.widget.SUBTRACT"
        private const val ZERO = "loli.kanna.widget.ZERO"
        private const val RECORD = "loli.kanna.widget.RECORD"
        private val rows = intArrayOf(R.id.widget_row_1, R.id.widget_row_2, R.id.widget_row_3)
        private val labels = intArrayOf(R.id.widget_text_1, R.id.widget_text_2, R.id.widget_text_3)
        private val buttons = intArrayOf(R.id.widget_button_1, R.id.widget_button_2, R.id.widget_button_3)
        private val subtractButtons = intArrayOf(R.id.widget_subtract_1, R.id.widget_subtract_2, R.id.widget_subtract_3)
        private val zeroButtons = intArrayOf(R.id.widget_zero_1, R.id.widget_zero_2, R.id.widget_zero_3)
        private fun today() = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date

        fun observe(context: Context) {
            val repository = GlobalContext.get().get<HabitRepository>()
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                var day = today()
                while (isActive) {
                    val manager = AppWidgetManager.getInstance(context)
                    if (manager.getAppWidgetIds(ComponentName(context, HabitWidget::class.java)).isNotEmpty() ||
                        manager.getAppWidgetIds(ComponentName(context, QuickHabitWidget::class.java)).isNotEmpty()) {
                        try {
                            withTimeoutOrNull(60_000) {
                                repository.getAllHabitItems(day).collect { refresh(context, it, day) }
                            }
                        } catch (cancelled: CancellationException) { throw cancelled }
                        catch (error: Exception) { android.util.Log.w("HabitWidget", "Could not load widget habits", error) }
                    } else delay(60_000)
                    day = today()
                }
            }
        }

        private fun refresh(context: Context, items: List<HabitItem>, day: LocalDate) {
            val manager = AppWidgetManager.getInstance(context)
            val settings = GlobalContext.get().get<Settings>()
            val language = settings.getStringOrNull("app.language") ?: "vi"
            val localized = context.createConfigurationContext(
                Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) },
            )
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val ordered = items.sortedWith(compareByDescending<HabitItem> { it.habit.plan.pinned }.thenBy { it.isCompleted })
            listOf(HabitWidget::class.java to 3, QuickHabitWidget::class.java to 1).forEach { (provider, limit) ->
                val ids = manager.getAppWidgetIds(ComponentName(context, provider))
                if (ids.isEmpty()) return@forEach
                ids.forEach { id ->
                    val height = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                    val fittingRows = if (height > 0) ((height - 40) / 48).coerceIn(1, limit) else limit
                    val views = RemoteViews(context.packageName, R.layout.habit_widget)
                    views.setTextViewText(R.id.widget_title, localized.getText(if (limit == 1) R.string.habit_widget_quick else R.string.habit_widget_title))
                    views.setTextViewText(R.id.widget_empty, localized.getText(R.string.habit_widget_empty))
                    val selected = settings.getIntOrNull(widgetHabitKey(id))
                    val matching = if (selected == null) ordered else ordered.filter { it.habit.id == selected }
                    views.setViewVisibility(R.id.widget_empty, if (matching.isEmpty()) View.VISIBLE else View.GONE)
                    val configuration = Intent(context, HabitWidgetConfigActivity::class.java)
                        .setData(Uri.parse("kanna://widget/config/$id"))
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    views.setOnClickPendingIntent(R.id.widget_settings,
                        PendingIntent.getActivity(context, id, configuration, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                    views.setOnClickPendingIntent(R.id.widget_title, open)
                    val visible = matching.take(fittingRows)
                    rows.forEachIndexed { index, row ->
                        val item = visible.getOrNull(index)
                        views.setViewVisibility(row, if (item == null) View.GONE else View.VISIBLE)
                        if (item != null) {
                            val habit = item.habit
                            val goal = habit.goalOn(day)
                            val progress = if (goal.weekly) item.weeklyTotal.toString() else if (item.recorded) item.progress.toString() else "—"
                            views.setTextViewText(labels[index], "${habit.icon} ${habit.name} · $progress/${goal.value}")
                            views.setOnClickPendingIntent(labels[index], open)
                            fun action(button: Int, kind: String, label: CharSequence, enabled: Boolean) {
                                views.setBoolean(button, "setEnabled", enabled)
                                views.setContentDescription(button, label)
                                val intent = Intent(context, provider).setAction(kind)
                                    .setData(Uri.parse("kanna://widget/${habit.id}/$day"))
                                    .putExtra("habit", habit.id).putExtra("day", day.toString())
                                views.setOnClickPendingIntent(button, PendingIntent.getBroadcast(context, habit.id, intent,
                                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                            }
                            val step = habit.plan.quickStep
                            views.setTextViewText(buttons[index], if (step <= 999) "+$step" else "+")
                            action(buttons[index], ADD, localized.getString(R.string.habit_widget_add, step), true)
                            action(subtractButtons[index], SUBTRACT, localized.getText(R.string.habit_widget_subtract), item.progress > 0)
                            val quit = habit.habitType == HabitType.QUIT
                            views.setViewVisibility(zeroButtons[index], if (quit) View.VISIBLE else View.GONE)
                            if (quit) action(zeroButtons[index], ZERO, localized.getText(R.string.habit_widget_zero), true)
                        }
                    }
                    manager.updateAppWidget(id, views)
                }
            }
        }
    }
}

class QuickHabitWidget : HabitWidget()
