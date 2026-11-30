package loli.kanna.monetization

import androidx.compose.runtime.Composable
import loli.kanna.localization.appStringResource
import loli.kanna.resources.*

/** Public string keys so Android app UI never needs the module-internal Res class. */
enum class MonetizationText {
    WakeTitle,
    WakeToggle,
    WakeExplanation,
    FullScreenAllowed,
    FullScreenDenied,
    NotificationsAllowed,
    NotificationsBlocked,
    OpenPermissionSettings,
    SettingsUnavailable,
    TodayTitle,
    TodayHint,
    SaveError,
    LoadError,
    Retry,
    EmptyToday,
    Close,
    Progress,
    PrivacyChoices,
    PrivacyError,
}

/** Reads the active app language on each composition, including immediate language changes. */
@Composable
fun monetizationString(text: MonetizationText, vararg args: Any): String = appStringResource(
    when (text) {
        MonetizationText.WakeTitle -> Res.string.monetization_wake_title
        MonetizationText.WakeToggle -> Res.string.monetization_wake_toggle
        MonetizationText.WakeExplanation -> Res.string.monetization_wake_explanation
        MonetizationText.FullScreenAllowed -> Res.string.monetization_fullscreen_allowed
        MonetizationText.FullScreenDenied -> Res.string.monetization_fullscreen_denied
        MonetizationText.NotificationsAllowed -> Res.string.monetization_notifications_allowed
        MonetizationText.NotificationsBlocked -> Res.string.monetization_notifications_blocked
        MonetizationText.OpenPermissionSettings -> Res.string.monetization_open_permission_settings
        MonetizationText.SettingsUnavailable -> Res.string.monetization_settings_unavailable
        MonetizationText.TodayTitle -> Res.string.monetization_today_title
        MonetizationText.TodayHint -> Res.string.monetization_today_hint
        MonetizationText.SaveError -> Res.string.monetization_save_error
        MonetizationText.LoadError -> Res.string.monetization_load_error
        MonetizationText.Retry -> Res.string.monetization_retry
        MonetizationText.EmptyToday -> Res.string.monetization_empty_today
        MonetizationText.Close -> Res.string.monetization_close
        MonetizationText.Progress -> Res.string.monetization_progress
        MonetizationText.PrivacyChoices -> Res.string.monetization_privacy_choices
        MonetizationText.PrivacyError -> Res.string.monetization_privacy_error
    },
    *args,
)
