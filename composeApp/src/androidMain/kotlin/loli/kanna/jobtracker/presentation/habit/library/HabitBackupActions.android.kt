package loli.kanna.jobtracker.presentation.habit.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.example.shared.cloud.HabitBackup
import com.example.shared.cloud.HabitBackupFile
import kotlinx.coroutines.*
import loli.kanna.jobtracker.presentation.habit.habitExtra
import org.koin.compose.koinInject

@Composable
internal actual fun HabitBackupActions() {
    val backup = koinInject<HabitBackup>()
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<HabitBackupFile?>(null) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Boolean?>(null) }

    fun runFileAction(action: suspend () -> Unit) {
        busy = true
        result = null
        scope.launch {
            try { action() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { result = false }
            finally { busy = false }
        }
    }

    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runFileAction {
            val json = withContext(Dispatchers.IO) {
                checkNotNull(resolver.openInputStream(uri)).use {
                    val bytes = it.readNBytes(16 * 1024 * 1024 + 1)
                    require(bytes.size <= 16 * 1024 * 1024)
                    bytes.toString(Charsets.UTF_8)
                }
            }
            pending = backup.preview(json)
        }
    }
    val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runFileAction {
            val content = backup.exportJson()
            withContext(Dispatchers.IO) { checkNotNull(resolver.openOutputStream(uri)).use { it.write(content.toByteArray()) } }
            result = true
        }
    }
    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) runFileAction {
            val content = backup.exportCsv()
            withContext(Dispatchers.IO) { checkNotNull(resolver.openOutputStream(uri)).use { it.write(content.toByteArray()) } }
            result = true
        }
    }
    Column {
        TextButton(enabled = !busy, onClick = { exportJson.launch("kanna-backup.json") }) { Text(habitExtra("Xuất JSON", "Export JSON")) }
        TextButton(enabled = !busy, onClick = { exportCsv.launch("kanna-progress.csv") }) { Text(habitExtra("Xuất CSV", "Export CSV")) }
        TextButton(enabled = !busy, onClick = { importFile.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
            Text(habitExtra("Nhập JSON", "Import JSON"))
        }
        if (busy) LinearProgressIndicator()
        result?.let { success ->
            Text(if (success) habitExtra("Hoàn tất.", "Done.") else habitExtra("Không xử lý được tệp.", "Could not process the file."))
        }
    }
    pending?.let { file ->
        AlertDialog(onDismissRequest = { pending = null },
            title = { Text(habitExtra("Nhập ${file.habits.size} thói quen?", "Import ${file.habits.size} habits?")) },
            text = { Text(habitExtra("Mỗi mục được nhập thành một bản mới. Mục trùng được giữ dưới dạng bản sao.", "Each habit is imported as a new copy. Existing habits are kept.")) },
            confirmButton = { TextButton(enabled = file.habits.isNotEmpty(), onClick = {
                pending = null
                runFileAction { backup.restore(file); result = true }
            }) { Text(habitExtra("Nhập", "Import")) } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(habitExtra("Hủy", "Cancel")) } })
    }
}
