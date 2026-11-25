package jp.co.deltana.hitoset.model

import androidx.annotation.StringRes
import jp.co.deltana.hitoset.R
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.contract

interface Localized {
    val text: UiText
}

class InvalidInputException(override val text: UiText) :
    IllegalArgumentException(text.toString()),
    Localized

class InvalidStateException(override val text: UiText) :
    IllegalStateException(text.toString()),
    Localized

@OptIn(ExperimentalContracts::class)
fun need(value: Boolean, @StringRes id: Int, vararg args: Any) {
    contract { returns() implies value }
    if (!value) throw InvalidInputException(text(id, *args))
}

fun fail(@StringRes id: Int, vararg args: Any): Nothing =
    throw InvalidStateException(text(id, *args))

fun Throwable.uiText(): UiText = (this as? Localized)?.text ?: UiText.Raw(message.orEmpty())

fun Throwable.inputText(): UiText =
    (this as? Localized)?.text ?: message?.let(UiText::Raw) ?: text(R.string.check_input)
