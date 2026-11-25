package jp.co.deltana.hitoset.model

import java.util.Locale

enum class Lang {
    JA,
    EN;

    companion object {
        fun of(locale: Locale?) = if (locale?.language == "ja") JA else EN
    }
}
