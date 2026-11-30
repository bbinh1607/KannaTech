package loli.kanna.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import loli.kanna.jobtracker.presentation.habit.habitExtra

@Composable
internal actual fun WidgetPinActions() {
    val context = LocalContext.current
    val manager = remember(context) { AppWidgetManager.getInstance(context) }
    var requested by remember { mutableStateOf<Boolean?>(null) }
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(habitExtra("Widget màn hình chính", "Home screen widgets"), style = MaterialTheme.typography.titleMedium)
            Text(habitExtra("Bấm cộng hoặc trừ ngay trên widget để ghi tiến độ.", "Use add and subtract on the widget to log progress."),
                style = MaterialTheme.typography.bodyMedium)
            fun pin(className: String) {
                requested = manager.isRequestPinAppWidgetSupported && runCatching {
                    manager.requestPinAppWidget(ComponentName(context.packageName, className), null, null)
                }.getOrDefault(false)
            }
            FilledTonalButton(onClick = { pin("loli.kanna.HabitWidget") }) {
                Text(habitExtra("Thêm widget Hôm nay", "Add Today widget"))
            }
            OutlinedButton(onClick = { pin("loli.kanna.QuickHabitWidget") }) {
                Text(habitExtra("Thêm widget Ghi nhanh", "Add Quick habit widget"))
            }
            if (requested == true) Text(habitExtra("Xác nhận thêm widget trên màn hình điện thoại.", "Confirm adding the widget on your phone."))
            if (requested == false) Text(habitExtra("Nhấn giữ màn hình chính, chọn Widget rồi tìm Kanna.", "Long-press your Home screen, choose Widgets, then find Kanna."))
        }
    }
}
