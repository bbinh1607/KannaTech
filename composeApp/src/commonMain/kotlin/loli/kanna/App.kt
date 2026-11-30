package loli.kanna

import androidx.compose.runtime.Composable
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.CurrentScreen
import loli.kanna.jobtracker.presentation.habit.home.HabitHomeScreen
import loli.kanna.ui.theme.AppTheme
import loli.kanna.localization.AppLanguageProvider
import cafe.adriel.voyager.transitions.SlideTransition
import loli.kanna.ui.motion.LocalMotionEnabled

@Composable
fun App() {
    AppLanguageProvider {
        AppTheme {
            Navigator(HabitHomeScreen()) { navigator ->
                if (LocalMotionEnabled.current) {
                    SlideTransition(navigator)
                } else {
                    CurrentScreen()
                }
            }
        }
    }
}
