package jp.aebash.workout

import androidx.annotation.StringRes
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.contract

/** An error whose user-facing message is a localized resource. */
interface Localized {
    val text: UiText
}

class InvalidInputException(override val text: UiText) :
    IllegalArgumentException(text.toString()),
    Localized

class InvalidStateException(override val text: UiText) :
    IllegalStateException(text.toString()),
    Localized

/** Like [require], but with a localized message. */
@OptIn(ExperimentalContracts::class)
fun need(value: Boolean, @StringRes id: Int, vararg args: Any) {
    contract { returns() implies value }
    if (!value) throw InvalidInputException(text(id, *args))
}

/** Like [error], but with a localized message. */
fun fail(@StringRes id: Int, vararg args: Any): Nothing =
    throw InvalidStateException(text(id, *args))

fun Throwable.uiText(): UiText = (this as? Localized)?.text ?: UiText.Raw(message.orEmpty())

// For an error in what the user typed: one without a message asks them to check their input.
fun Throwable.inputText(): UiText =
    (this as? Localized)?.text ?: message?.let(UiText::Raw) ?: text(R.string.check_input)
