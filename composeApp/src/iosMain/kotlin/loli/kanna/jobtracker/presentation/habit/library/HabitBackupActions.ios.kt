@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package loli.kanna.jobtracker.presentation.habit.library

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.example.shared.cloud.HabitBackup
import com.example.shared.cloud.HabitBackupFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import loli.kanna.jobtracker.presentation.habit.habitExtra
import org.koin.compose.koinInject
import platform.Foundation.*
import platform.UIKit.*
import platform.darwin.NSObject

private class BackupPickerDelegate(
    private val selected: (NSURL) -> Unit,
    private val dismissed: () -> Unit,
) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        (didPickDocumentsAtURLs.firstOrNull() as? NSURL)?.let(selected)
        dismissed()
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = dismissed()
}

@Composable
internal actual fun HabitBackupActions() {
    val backup = koinInject<HabitBackup>()
    val scope = rememberCoroutineScope()
    var delegate by remember { mutableStateOf<BackupPickerDelegate?>(null) }
    var pending by remember { mutableStateOf<HabitBackupFile?>(null) }
    var busy by remember { mutableStateOf(false) }
    var success by remember { mutableStateOf<Boolean?>(null) }

    fun perform(action: suspend () -> Unit) {
        busy = true
        success = null
        scope.launch {
            try { action() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { success = false }
            finally { busy = false }
        }
    }

    fun present(picker: UIDocumentPickerViewController, onSelected: (NSURL) -> Unit, onClose: () -> Unit = {}) {
        var controller = checkNotNull(UIApplication.sharedApplication.keyWindow?.rootViewController)
        while (controller.presentedViewController != null) controller = checkNotNull(controller.presentedViewController)
        delegate = BackupPickerDelegate(onSelected) { delegate = null; onClose() }
        picker.delegate = delegate
        controller.presentViewController(picker, animated = true, completion = null)
    }

    fun export(csv: Boolean) = perform {
        val content = if (csv) backup.exportCsv() else backup.exportJson()
        val name = if (csv) "kanna-progress.csv" else "kanna-backup.json"
        val directory = NSTemporaryDirectory() + NSUUID().UUIDString
        val files = NSFileManager.defaultManager
        check(files.createDirectoryAtPath(directory, withIntermediateDirectories = true, attributes = null, error = null))
        val url = NSURL.fileURLWithPath("$directory/$name")
        try {
            val written = withContext(Dispatchers.IO) {
                NSString.create(string = content).writeToURL(url, atomically = true, encoding = NSUTF8StringEncoding, error = null)
            }
            check(written)
            present(UIDocumentPickerViewController(URL = url, inMode = UIDocumentPickerModeExportToService), {
                success = true
            }, { files.removeItemAtPath(directory, error = null) })
        } catch (error: Exception) {
            files.removeItemAtPath(directory, error = null)
            throw error
        }
    }

    Column {
        val available = !busy && delegate == null
        TextButton(enabled = available, onClick = { export(false) }) { Text(habitExtra("Xuất JSON", "Export JSON")) }
        TextButton(enabled = available, onClick = { export(true) }) { Text(habitExtra("Xuất CSV", "Export CSV")) }
        TextButton(enabled = available, onClick = {
            runCatching {
                present(UIDocumentPickerViewController(documentTypes = listOf("public.json"), inMode = UIDocumentPickerModeImport), { url ->
                    perform {
                        val json = withContext(Dispatchers.IO) {
                            val access = url.startAccessingSecurityScopedResource()
                            try {
                                checkNotNull(NSString.create(contentsOfURL = url, encoding = NSUTF8StringEncoding, error = null)).toString()
                            } finally { if (access) url.stopAccessingSecurityScopedResource() }
                        }
                        pending = backup.preview(json)
                    }
                })
            }.onFailure { success = false }
        }) { Text(habitExtra("Nhập JSON", "Import JSON")) }
        if (busy) LinearProgressIndicator()
        success?.let { Text(if (it) habitExtra("Hoàn tất.", "Done.") else habitExtra("Không xử lý được tệp.", "Could not process the file.")) }
    }
    pending?.let { file ->
        AlertDialog(onDismissRequest = { pending = null },
            title = { Text(habitExtra("Nhập ${file.habits.size} thói quen?", "Import ${file.habits.size} habits?")) },
            text = { Text(habitExtra("Mỗi mục được nhập thành một bản mới.", "Each habit is imported as a new copy.")) },
            confirmButton = { TextButton(enabled = file.habits.isNotEmpty(), onClick = {
                pending = null
                perform { backup.restore(file); success = true }
            }) { Text(habitExtra("Nhập", "Import")) } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(habitExtra("Hủy", "Cancel")) } })
    }
}
