package loli.kanna.jobtracker.presentation.habit.create

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.shared.domain.repository.ReminderPhotoEdit
import com.example.shared.reminder.HabitReminderNotification
import android.content.Intent
import android.provider.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import loli.kanna.jobtracker.presentation.habit.habitExtra
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

@Composable
internal actual fun ReminderPhotoControl(habitName: String, photo: ByteArray?, enabled: Boolean, onChange: (ByteArray?) -> Unit) {
    val context = LocalContext.current
    val resolver = context.contentResolver
    var testResult by remember(photo, habitName) { mutableStateOf<Boolean?>(null) }
    val testTitle = habitExtra("Nhắc thử · Kanna", "Test reminder · Kanna")
    val defaultName = habitExtra("Thói quen của bạn", "Your habit")
    val testBody = habitExtra("Đã đến giờ: ${habitName.trim().ifBlank { defaultName }}",
        "Time for: ${habitName.trim().ifBlank { defaultName }}")
    val channel = habitExtra("Nhắc nhở thói quen", "Habit reminders")
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val latestChange by rememberUpdatedState(onChange)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            loading = true
            failed = false
            scope.launch {
                try { latestChange(withContext(Dispatchers.IO) { readReminderPhoto(resolver, uri) }) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { failed = true }
                finally { loading = false }
            }
        }
    }
    val preview by key(photo) {
        produceState<Bitmap?>(null) {
            value = photo?.let { bytes -> withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) } }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        preview?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = habitExtra("Ảnh đính kèm lời nhắc", "Reminder attachment"),
                modifier = Modifier.fillMaxWidth().height(140.dp).clip(MaterialTheme.shapes.large),
                contentScale = ContentScale.Fit,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = enabled && !loading, onClick = {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) {
                Text(if (photo == null) habitExtra("Thêm ảnh nhắc nhở", "Add reminder photo") else habitExtra("Đổi ảnh", "Replace photo"))
            }
            if (photo != null) TextButton(enabled = enabled && !loading, onClick = { failed = false; onChange(null) }) {
                Text(habitExtra("Gỡ ảnh", "Remove photo"))
            }
        }
        TextButton(enabled = enabled && !loading && (photo == null || preview != null), onClick = {
            testResult = HabitReminderNotification.sendPreview(context, channel, testTitle, testBody, if (photo != null) preview else null)
        }) { Text(habitExtra("Gửi nhắc thử", "Send test reminder")) }
        when (testResult) {
            true -> Text(
                if (photo == null) habitExtra("Đã gửi thông báo thử.", "Test notification sent.")
                else habitExtra("Đã gửi. Mở rộng thông báo để xem ảnh.", "Sent. Expand the notification to see the photo."),
                style = MaterialTheme.typography.bodySmall,
            )
            false -> {
                Text(habitExtra("Thông báo đang bị tắt.", "Notifications are disabled."), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                }) { Text(habitExtra("Mở cài đặt thông báo", "Open notification settings")) }
            }
            null -> Unit
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (failed) Text(habitExtra("Không đọc được ảnh. Hãy chọn ảnh khác.", "Couldn't read this image. Try another one."),
            color = MaterialTheme.colorScheme.error)
        Text(habitExtra("Ảnh hiện khi mở rộng thông báo và không đồng bộ qua Kanna Cloud.", "The photo appears in expanded notifications and is excluded from Kanna Cloud sync."),
            style = MaterialTheme.typography.bodySmall)
    }
}

private fun readReminderPhoto(resolver: ContentResolver, uri: Uri): ByteArray {
    val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
        val width = info.size.width
        val height = info.size.height
        val longest = maxOf(width, height)
        if (longest > 720) {
            val scale = 720f / longest
            decoder.setTargetSize((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
        }
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    return ByteArrayOutputStream().use { stream ->
        for (quality in listOf(88, 70, 50, 25)) {
            stream.reset()
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream))
            if (stream.size() <= ReminderPhotoEdit.MAX_BYTES) return@use stream.toByteArray()
        }
        error("Reminder photo exceeds size limit")
    }
}
