package loli.kanna.jobtracker.presentation.habit.create

import androidx.compose.runtime.Composable

@Composable
internal expect fun ReminderPhotoControl(habitName: String, photo: ByteArray?, enabled: Boolean, onChange: (ByteArray?) -> Unit)
