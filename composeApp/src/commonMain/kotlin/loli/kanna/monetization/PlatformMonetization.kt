package loli.kanna.monetization

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Place only on the regular home screen, never in reminder or lock-screen UI. */
@Composable
expect fun MonetizationBanner(modifier: Modifier = Modifier)

/** Android-only opt-in controls; other platforms render no controls. */
@Composable
expect fun WakeReminderSettingsContent(modifier: Modifier = Modifier)
