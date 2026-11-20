package jp.aebash.workout

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Locale

/** Supported UI languages. English is the default; anything that is not Japanese falls back to it. */
enum class Lang {
    JA,
    EN;

    companion object {
        fun of(locale: Locale?) = if (locale?.language == "ja") JA else EN
    }
}

@Composable @ReadOnlyComposable
fun currentLang() = Lang.of(LocalConfiguration.current.locales[0])

@Composable @ReadOnlyComposable
fun Exercise.label() = nameIn(currentLang())
