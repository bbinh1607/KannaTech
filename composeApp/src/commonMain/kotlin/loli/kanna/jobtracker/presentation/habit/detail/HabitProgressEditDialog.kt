package loli.kanna.jobtracker.presentation.habit.detail

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import loli.kanna.jobtracker.presentation.habit.habitExtra

@Composable
internal fun HabitProgressEditDialog(
    date: LocalDate,
    old: Int?,
    unit: String,
    dismiss: () -> Unit,
    habitName: String? = null,
    save: suspend (Int) -> Unit,
) {
    var input by rememberSaveable(date.toString()) { mutableStateOf(old?.toString().orEmpty()) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val value = input.toIntOrNull()?.takeIf { it >= 0 }
    AlertDialog(
        onDismissRequest = { if (!saving) dismiss() },
        title = { Text(habitExtra("Sửa tiến độ ngày $date", "Edit progress for $date")) },
        text = {
            Column {
                habitName?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
                OutlinedTextField(input, { input = it.take(10) }, singleLine = true, enabled = !saving,
                    label = { Text(unit.ifBlank { habitExtra("Số lượng", "Amount") }) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = MaterialTheme.shapes.medium)
                if (failed) Text(habitExtra("Chưa lưu được. Hãy thử lại.", "Could not save. Try again."), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = value != null && !saving, onClick = {
                val next = value ?: return@TextButton
                saving = true
                failed = false
                scope.launch {
                    try { save(next); dismiss() }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { failed = true }
                    finally { saving = false }
                }
            }) { Text(habitExtra("Lưu", "Save")) }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = dismiss) { Text(habitExtra("Hủy", "Cancel")) } },
    )
}
