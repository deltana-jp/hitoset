package jp.aebash.workout

import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import java.util.Locale
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.contract

/** Supported UI languages. English is the default; anything that is not Japanese falls back to it. */
enum class Lang {
    JA, EN;
    companion object {
        fun of(locale: Locale?) = if (locale?.language == "ja") JA else EN
        fun of(res: Resources) = of(res.configuration.locales[0])
        fun current() = of(Locale.getDefault())
    }
}
@Composable @ReadOnlyComposable fun currentLang() = Lang.of(LocalConfiguration.current.locales[0])

/**
 * Text that is resolved against resources at display time, so domain/ViewModel code stays free of
 * Context and a language change is reflected without recreating state. Args may be nested UiText.
 */
sealed interface UiText {
    data class Res(@param:StringRes val id: Int, val args: List<Any> = emptyList()) : UiText
    data class Plural(@param:PluralsRes val id: Int, val count: Int, val args: List<Any> = listOf(count)) : UiText
    data class Raw(val text: String) : UiText
    fun resolve(res: Resources): String = when (this) {
        is Res -> if (args.isEmpty()) res.getString(id) else res.getString(id, *resolveArgs(args, res))
        is Plural -> res.getQuantityString(id, count, *resolveArgs(args, res))
        is Raw -> text
    }
}
private fun resolveArgs(args: List<Any>, res: Resources) = args.map { if (it is UiText) it.resolve(res) else it }.toTypedArray()
fun text(@StringRes id: Int, vararg args: Any): UiText = UiText.Res(id, args.toList())
fun plural(@PluralsRes id: Int, count: Int): UiText = UiText.Plural(id, count)

@Composable @ReadOnlyComposable fun UiText.str(): String {
    LocalConfiguration.current // recompose on configuration (locale) change
    return resolve(LocalContext.current.resources)
}

/** An error whose user-facing message is a localized resource. */
interface Localized { val text: UiText }
class InvalidInputException(override val text: UiText) : IllegalArgumentException(text.toString()), Localized
class InvalidStateException(override val text: UiText) : IllegalStateException(text.toString()), Localized

/** Like [require], but with a localized message. */
@OptIn(ExperimentalContracts::class)
fun need(value: Boolean, @StringRes id: Int, vararg args: Any) {
    contract { returns() implies value }
    if (!value) throw InvalidInputException(text(id, *args))
}
/** Like [requireNotNull], but with a localized message. */
fun <T : Any> needNotNull(value: T?, @StringRes id: Int, vararg args: Any): T = value ?: throw InvalidInputException(text(id, *args))
/** Like [check], but with a localized message. */
@OptIn(ExperimentalContracts::class)
fun ensure(value: Boolean, @StringRes id: Int, vararg args: Any) {
    contract { returns() implies value }
    if (!value) throw InvalidStateException(text(id, *args))
}
/** Like [error], but with a localized message. */
fun fail(@StringRes id: Int, vararg args: Any): Nothing = throw InvalidStateException(text(id, *args))

fun Throwable.uiText(): UiText = (this as? Localized)?.text ?: UiText.Raw(message.orEmpty())
