package loli.kanna.localization

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.russhwolf.settings.Settings
import loli.kanna.resources.*
import loli.kanna.localization.appStringResource as stringResource
import org.koin.compose.koinInject
import loli.kanna.ui.motion.LocalMotionEnabled

/** The display language only; habit names, units and stored schedule tokens are preserved. */
enum class AppLanguage(val tag: String, val nativeName: String) {
    Vietnamese("vi", "Tiếng Việt"), English("en", "English")
}

@Stable
class AppLanguageState internal constructor(private val settings: Settings) {
    var language by mutableStateOf(AppLanguage.entries.firstOrNull {
        it.tag == settings.getStringOrNull("app.language")
    } ?: AppLanguage.Vietnamese)
        private set

    var motionEnabled by mutableStateOf(settings.getBoolean("app.motion.enabled", true))
        private set

    fun setMotion(enabled: Boolean) {
        settings.putBoolean("app.motion.enabled", enabled)
        motionEnabled = enabled
    }

    fun select(language: AppLanguage) {
        settings.putString("app.language", language.tag)
        this.language = language
    }
}

val LocalAppLanguageTag = staticCompositionLocalOf { "vi" }

val LocalAppLanguage = staticCompositionLocalOf<AppLanguageState> {
    error("Wrap the application in AppLanguageProvider")
}

/** Wrap the theme and Navigator once, after Koin has started. Defaults to Vietnamese. */
@Composable
fun AppLanguageProvider(settings: Settings = koinInject(), content: @Composable () -> Unit) {
    val state = remember(settings) { AppLanguageState(settings) }
    val platformMotion = rememberPlatformMotionEnabled()
    val motionEnabled = LocalMotionEnabled.current && platformMotion && state.motionEnabled
    CompositionLocalProvider(
        LocalAppLanguage provides state,
        LocalAppLanguageTag provides state.language.tag,
        LocalMotionEnabled provides motionEnabled,
    ) {
        PlatformLanguageProvider(state.language.tag, content)
    }
}

/** Reusable settings section. Language changes persist on this device. */
@Composable
fun LanguageSettingsContent(modifier: Modifier = Modifier) {
    val state = LocalAppLanguage.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(Res.string.habit_language), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(Res.string.habit_language_hint), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppLanguage.entries.forEach { language ->
                FilterChip(selected = state.language == language, onClick = { state.select(language) },
                    label = { Text(language.nativeName) })
            }
        }
    }
}

@Composable
internal expect fun PlatformLanguageProvider(language: String, content: @Composable () -> Unit)

@Composable
internal expect fun rememberPlatformMotionEnabled(): Boolean
