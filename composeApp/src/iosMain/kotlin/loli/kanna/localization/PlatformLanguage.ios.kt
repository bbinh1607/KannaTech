package loli.kanna.localization

import androidx.compose.runtime.*
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.UIAccessibilityReduceMotionStatusDidChangeNotification

@Composable
internal actual fun PlatformLanguageProvider(language: String, content: @Composable () -> Unit) {
    // Compose's iOS Locale.current reads the first preferred language. Do this before
    // composing resources; never key the Navigator, which would discard its back stack.
    remember(language) {
        NSUserDefaults.standardUserDefaults.setObject(listOf(language), forKey = "AppleLanguages")
        language
    }
    content()
}

@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
@Composable
internal actual fun rememberPlatformMotionEnabled(): Boolean {
    var enabled by remember { mutableStateOf(!UIAccessibilityIsReduceMotionEnabled()) }
    DisposableEffect(Unit) {
        val center = NSNotificationCenter.defaultCenter
        val observer = center.addObserverForName(
            UIAccessibilityReduceMotionStatusDidChangeNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
        ) { enabled = !UIAccessibilityIsReduceMotionEnabled() }
        onDispose { center.removeObserver(observer) }
    }
    return enabled
}
