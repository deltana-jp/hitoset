package jp.co.deltana.hitoset

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Locale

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
