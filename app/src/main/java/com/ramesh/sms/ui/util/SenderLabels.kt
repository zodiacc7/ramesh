package com.ramesh.sms.ui.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.res.stringResource
import com.ramesh.sms.R
import com.ramesh.sms.data.util.PhoneNumberKeys
import com.ramesh.sms.engine.IncomingSmsPolicy

/**
 * How a raw sender address becomes text on screen.
 *
 * Provided once from the navigation host instead of being passed into every row, because the sender
 * is drawn in the inbox list, the chat bar, the search results, the participant sheet and the
 * contact dialog - and those five places must not be able to disagree about a phone number.
 */
@Immutable
data class NumberStyle(
    val showCountryCode: Boolean = true,
    val countryDigits: String = ""
)

val LocalNumberStyle = staticCompositionLocalOf { NumberStyle() }

@Composable
fun senderDisplayName(contactName: String?, address: String): String {
    val style = LocalNumberStyle.current
    val name = IncomingSmsPolicy.displayName(
        contactName = contactName,
        address = address,
        unknownLabel = stringResource(R.string.unknown_sender)
    )
    // Contact names and the "unknown sender" label are words and render normally; only a bare
    // number needs the country-code choice and the left-to-right isolation.
    if (name != address) return name
    val formatted = PhoneNumberKeys.toDisplayNumber(
        address = address,
        countryDigits = style.countryDigits,
        showCountryCode = style.showCountryCode
    )
    return PhoneNumberKeys.isolateDirection(formatted)
}
