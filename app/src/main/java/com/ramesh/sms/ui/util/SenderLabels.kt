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
 * A contact name or a word such as "unknown" is shown as written. A bare number is only isolated
 * from the surrounding text, so its digits stay in the left-to-right order a phone uses.
 */
@Composable
fun senderDisplayName(contactName: String?, address: String): String {
    val name = IncomingSmsPolicy.displayName(
        contactName = contactName,
        address = address,
        unknownLabel = stringResource(R.string.unknown_sender)
    )
    if (name != address) return name
    return PhoneNumberKeys.isolateDirection(address)
}
