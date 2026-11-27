package jp.co.deltana.hitoset.model

import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

// Text that is resolved against resources at display time, so domain/ViewModel code stays free of
// Context and a language change is reflected without recreating state. Args may be nested UiText.
sealed interface UiText {
    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText
    data class Plural(
        @PluralsRes val id: Int,
        val count: Int,
        val args: List<Any> = listOf(count)
    ) : UiText
    data class Raw(val text: String) : UiText
    fun resolve(res: Resources): String = when (this) {
        is Res -> if (args.isEmpty()) {
            res.getString(id)
        } else {
            res.getString(id, *resolveArgs(args, res))
        }

        is Plural -> res.getQuantityString(id, count, *resolveArgs(args, res))

        is Raw -> text
    }
}

private fun resolveArgs(args: List<Any>, res: Resources) =
    args.map { if (it is UiText) it.resolve(res) else it }.toTypedArray()

fun text(@StringRes id: Int, vararg args: Any): UiText = UiText.Res(id, args.toList())

fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): UiText =
    UiText.Plural(id, count, if (args.isEmpty()) listOf(count) else args.toList())
