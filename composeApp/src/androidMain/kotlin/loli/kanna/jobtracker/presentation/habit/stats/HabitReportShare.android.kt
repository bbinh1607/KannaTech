package loli.kanna.jobtracker.presentation.habit.stats

import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import loli.kanna.jobtracker.presentation.habit.habitExtra

@Composable
internal actual fun HabitReportShare(title: String, summary: List<String>, details: List<String>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var hideNames by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var exported by remember { mutableStateOf(false) }
    var exportSnapshot by remember { mutableStateOf<List<String>>(emptyList()) }

    fun render(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        failed = false
        exported = false
        scope.launch {
            try { action() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { failed = true }
            finally { busy = false }
        }
    }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri != null) render {
            withContext(Dispatchers.IO) {
                checkNotNull(context.contentResolver.openOutputStream(uri)).use { renderReport(it, title, exportSnapshot) }
            }
            exported = true
        }
    }
    TextButton(enabled = !busy, onClick = { open = true }) { Text(habitExtra("Xuất ảnh tổng kết", "Export recap image")) }
    if (failed) Text(habitExtra("Không xuất được ảnh.", "Unable to export image."), color = MaterialTheme.colorScheme.error)
    if (exported) Text(habitExtra("Đã lưu ảnh.", "Image saved."))
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(habitExtra("Ảnh tổng kết", "Recap image")) },
        text = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(habitExtra("Ẩn tên thói quen", "Hide habit names"), Modifier.weight(1f))
                Switch(checked = hideNames, onCheckedChange = { hideNames = it })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val lines = summary + if (hideNames) emptyList() else details
                open = false
                render {
                    val file = withContext(Dispatchers.IO) {
                        val dir = File(context.cacheDir, "habit_reports").apply { mkdirs() }
                        val expiry = System.currentTimeMillis() - 24 * 60 * 60_000L
                        dir.listFiles()?.filter { it.lastModified() < expiry }?.forEach { it.delete() }
                        File.createTempFile("kanna-report-", ".png", dir).also { target ->
                            target.outputStream().use { renderReport(it, title, lines) }
                        }
                    }
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.reports", file)
                    val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    send.clipData = ClipData.newRawUri("Kanna", uri)
                    context.startActivity(Intent.createChooser(send, null))
                }
            }) { Text(habitExtra("Chia sẻ", "Share")) }
        },
        dismissButton = {
            TextButton(onClick = {
                exportSnapshot = summary + if (hideNames) emptyList() else details
                open = false
                save.launch("kanna-report.png")
            }) { Text(habitExtra("Lưu PNG", "Save PNG")) }
        },
    )
}

private fun renderReport(out: OutputStream, title: String, lines: List<String>) {
    val visible = lines.take(20)
    val bitmap = Bitmap.createBitmap(1000, (290 + visible.size * 64).coerceAtLeast(420), Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(Color.rgb(245, 250, 249))
        paint.color = Color.rgb(0, 91, 97)
        canvas.drawRoundRect(32f, 32f, 968f, 226f, 36f, 36f, paint)
        paint.color = Color.WHITE
        paint.textSize = 34f
        paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        canvas.drawText("KANNA", 76f, 100f, paint)
        paint.textSize = 52f
        canvas.drawText(fitLine(title, paint), 76f, 170f, paint)
        paint.color = Color.rgb(24, 44, 45)
        paint.textSize = 32f
        paint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        visible.forEachIndexed { index, line ->
            canvas.drawText(fitLine(line, paint), 76f, 277f + index * 64f, paint)
        }
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
    } finally { bitmap.recycle() }
}

private fun fitLine(text: String, paint: Paint): String {
    if (paint.measureText(text) <= 850f) return text
    val end = paint.breakText(text, true, 815f, null)
    val safeEnd = if (end in 1 until text.length && text[end - 1].isHighSurrogate()) end - 1 else end
    return text.take(safeEnd) + "…"
}
