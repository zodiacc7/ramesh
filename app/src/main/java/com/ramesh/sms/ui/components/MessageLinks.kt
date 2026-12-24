package com.ramesh.sms.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.withLink
import com.ramesh.sms.R
import com.ramesh.sms.data.util.PhoneNumberKeys
import com.ramesh.sms.data.util.MessageLinkScanner
import com.ramesh.sms.data.util.MessageSpan

/**
 * Underlines the one-time codes, codes, links and phone numbers of a message body and makes each of
 * them act when tapped.
 *
 * The links are Compose `LinkAnnotation.Clickable`s, not a hand-written gesture detector: Compose's
 * own text handling claims the tap on the annotated range and runs the listener. A `pointerInput`
 * that hit-tested `TextLayoutResult` itself fought the bubble's `combinedClickable` for the same
 * pointer, which is what made most taps do nothing at all.
 *
 * A **code** (one-time code, promo code, tracking number) is copied on tap - the only reason to
 * underline one. A **link** offers Copy and Open. A **number** offers Copy, Call and Message. A
 * **USSD request** is dialed. A **date** is not underlined at all.
 */
@Composable
fun MessageBodyText(
    body: String,
    style: TextStyle,
    color: androidx.compose.ui.graphics.Color,
    onCopyText: (String) -> Unit,
    modifier: Modifier = Modifier,
    letterSpacing: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
    /** Contact names by canonical number; a number found here is followed by its name. */
    numberNames: Map<String, String> = emptyMap()
) {
    val context = LocalContext.current
    // A tap on a link or a number opens this menu. A code is copied straight away and never gets
    // here; the menu is anchored to the body, so it appears beside the message that was tapped.
    var menuSpan by remember(body) { mutableStateOf<MessageSpan?>(null) }

    // Rebuilt only when the message or its colour changes: scanning runs regexes over the body and
    // must not happen on every recomposition of the bubble.
    val annotated = remember(body, color, numberNames) {
        linkedBody(body, color, numberNames) { span ->
            when (span.kind) {
                MessageSpan.Kind.OTP, MessageSpan.Kind.CODE -> onCopyText(span.value)
                MessageSpan.Kind.DATE -> Unit
                else -> menuSpan = span
            }
        }
    }

    Box(modifier = modifier) {
        Text(
            text = annotated,
            style = style,
            color = color,
            letterSpacing = letterSpacing
        )

        val tapped = menuSpan
        if (tapped != null) {
            DropdownMenu(expanded = true, onDismissRequest = { menuSpan = null }) {
                when (tapped.kind) {
                    MessageSpan.Kind.URL -> {
                        LinkMenuItem(stringResource(R.string.chat_link_copy)) {
                            menuSpan = null
                            onCopyText(tapped.value)
                        }
                        LinkMenuItem(stringResource(R.string.chat_link_open)) {
                            menuSpan = null
                            openUrl(context, tapped.value)
                        }
                    }
                    MessageSpan.Kind.PHONE -> {
                        LinkMenuItem(stringResource(R.string.chat_link_copy)) {
                            menuSpan = null
                            onCopyText(tapped.value)
                        }
                        LinkMenuItem(stringResource(R.string.chat_link_call)) {
                            menuSpan = null
                            dial(context, tapped.value)
                        }
                        LinkMenuItem(stringResource(R.string.chat_link_message)) {
                            menuSpan = null
                            composeMessage(context, tapped.value)
                        }
                    }
                    MessageSpan.Kind.USSD -> {
                        // `Action.DIAL` is the only place a USSD request can be run from.
                        LinkMenuItem(stringResource(R.string.chat_link_call)) {
                            menuSpan = null
                            dialUssd(context, tapped.value)
                        }
                    }
                    // Never reached: both are handled above.
                    MessageSpan.Kind.OTP, MessageSpan.Kind.CODE, MessageSpan.Kind.DATE -> Unit
                }
            }
        }
    }
}

/**
 * The body as a link-carrying string.
 *
 * Only the spans become links; everything between them is appended as plain text, so the bidi
 * layout of a Persian sentence is unchanged by the underline. A date is left as plain text on
 * purpose: it keeps the timestamp row's calendar switch and must not become a menu.
 */
private fun linkedBody(
    body: String,
    underlineColor: androidx.compose.ui.graphics.Color,
    numberNames: Map<String, String>,
    onSpanTap: (MessageSpan) -> Unit
): AnnotatedString {
    val spans = MessageLinkScanner.scan(body)
        .filter { it.kind != MessageSpan.Kind.DATE && it.start < it.end }
    if (spans.isEmpty()) return AnnotatedString(body)
    val linkStyle = SpanStyle(
        textDecoration = TextDecoration.Underline,
        color = underlineColor
    )
    return buildAnnotatedString {
        var cursor = 0
        spans.forEachIndexed { index, span ->
            if (span.start > cursor) append(body.substring(cursor, span.start))
            val link = LinkAnnotation.Clickable(
                tag = index.toString(),
                styles = TextLinkStyles(style = linkStyle),
                linkInteractionListener = LinkInteractionListener { onSpanTap(span) }
            )
            // USSD syntax is directional data, not prose. Isolate it as LTR so Persian/Arabic
            // surrounding text cannot visually reverse the code or alter what the user taps.
            if (span.kind == MessageSpan.Kind.USSD) append("\\u2066")
            withLink(link) { append(body.substring(span.start, span.end)) }
            if (span.kind == MessageSpan.Kind.USSD) append("\\u2069")
            // The name goes after the number, isolated so a Persian name cannot reorder the digits.
            if (span.kind == MessageSpan.Kind.PHONE) {
                numberNames[PhoneNumberKeys.canonical(span.value)]?.let { name ->
                    append(" ")
                    withStyle(SpanStyle(color = underlineColor.copy(alpha = 0.8f))) {
                        append("\u2068$name\u2069")
                    }
                }
            }
            cursor = span.end
        }
        if (cursor < body.length) append(body.substring(cursor))
    }
}

@Composable
private fun LinkMenuItem(label: String, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(label) }, onClick = onClick)
}

/** `ACTION_VIEW` on the link, with a toast when no browser can take it. */
private fun openUrl(context: Context, url: String) {
    startSafely(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
}

/** The dialer with the number filled in; the user still presses call themselves. */
private fun dial(context: Context, number: String) {
    startSafely(context, Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
}

/**
 * A USSD request is dialed, not called: `*` and `#` are legal in a `tel:` URI only when they are
 * encoded, and leaving them raw made some dialers drop the request instead of opening it.
 */
private fun dialUssd(context: Context, code: String) {
    // Drop bidi formatting marks and any visual-only characters before creating the tel URI.
    // The value comes from the original message span, never from the rendered (RTL) text.
    val dialCode = code.filter { it in '0'..'9' || it == '*' || it == '#' }
    if (dialCode.isBlank()) return
    val encoded = dialCode
        .replace("*", Uri.encode("*"))
        .replace("#", Uri.encode("#"))
    startSafely(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$encoded")))
}

/** The composer addressed to the number - Ramesh itself answers to `smsto:`. */
private fun composeMessage(context: Context, number: String) {
    startSafely(context, Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)))
}

private fun startSafely(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.chat_link_no_app, Toast.LENGTH_SHORT).show()
    } catch (_: SecurityException) {
        Toast.makeText(context, R.string.chat_link_no_app, Toast.LENGTH_SHORT).show()
    }
}
