package loli.kanna.jobtracker.presentation.habit

import androidx.compose.runtime.Composable
import loli.kanna.localization.LocalAppLanguageTag

@Composable
internal fun habitExtra(vi: String, en: String): String =
    if (LocalAppLanguageTag.current == "en") en else vi
