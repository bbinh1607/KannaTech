package loli.kanna

import androidx.compose.ui.window.ComposeUIViewController
import loli.kanna.di.initKoin
import org.koin.core.context.GlobalContext

fun MainViewController(): platform.UIKit.UIViewController {
    if (GlobalContext.getOrNull() == null) initKoin()
    return ComposeUIViewController { App() }
}
