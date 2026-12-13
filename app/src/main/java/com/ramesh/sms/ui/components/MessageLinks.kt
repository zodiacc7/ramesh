package com.ramesh.sms.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import com.ramesh.sms.R
import com.ramesh.sms.data.util.MessageLinkScanner
import com.ramesh.sms.data.util.MessageSpan
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The underlined, tappable parts of a message body.
 *
 * [text] is the body with an underline over every span and nothing else: the spans themselves are
 * hit-tested in [MessageBodyText], because a tap that misses them has to reach the bubble (the
 * action strip) instead of being swallowed by the text.
 */
private class LinkedBody(
    val text: AnnotatedString,
    val spans: List<MessageSpan>
)

/**
 * Underlines one-time codes, links and phone numbers in [body].
 *
 * The underline follows the bubble's content colour rather than the theme's primary: on a coloured
 * bubble a primary underline is invisible. Nothing else is styled, so the text still reads as a
 * message and not as a web page.
 */
private fun linkedBody(body: String, underlineColor: androidx.compose.ui.graphics.Color): LinkedBody {
    // Dates are deliberately left alone: they are not underlined and keep the timestamp row's own
    // calendar switch, so a message never turns a date into a menu.
    //
    // The underline is drawn one character at a time, and a character that carries no underline is
    // pushed back with a `pop` before the next one is added. Adding a style over a range does not do
    // that: the composed line then starts at the underline and the bidi algorithm has nothing before
    // it to anchor the direction on, so a Persian sentence with a code in it came out with the code
    // and its punctuation on the wrong side.
    val spans = MessageLinkScanner.scan(body).filter { it.kind != MessageSpan.Kind.DATE }
    if (spans.isEmpty()) return LinkedBody(AnnotatedString(body), emptyList())
    val style = SpanStyle(
        textDecoration = TextDecoration.Underline,
        color = underlineColor
    )
    // Plain paragraph direction, so the bubble's own layout decides it. `pop` must never be the
    // first thing in the builder: an unbalanced pop is silently dropped, but starting with one
    // leaves an empty span behind.
    val annotated = buildAnnotatedString {
        var spanIndex = 0
        var underlined = false
        for (index in body.indices) {
            while (spanIndex < spans.size && index >= spans[spanIndex].end) spanIndex++
            val inSpan = spanIndex < spans.size &&
                index >= spans[spanIndex].start &&
                index < spans[spanIndex].end
            if (inSpan && !underlined) {
                pushStyle(style)
                underlined = true
            } else if (!inSpan && underlined) {
                pop()
                underlined = false
            }
            append(body[index])
        }
        if (underlined) pop()
    }
    return LinkedBody(annotated, spans)
}

/**
 * The message body: underlined codes, links and numbers, each with the action that fits it.
 *
 * A **code** is copied on tap - that is the only reason to underline one, so no menu is shown. A
 * **link** offers Copy and Open. A **number** offers Copy, Call and Message.
 *
 * Taps that do not land on a span, and every long press, are left alone so the bubble keeps its own
 * behaviour (open the action strip, select the message).
 */
@Composable
fun MessageBodyText(
    body: String,
    style: TextStyle,
    color: androidx.compose.ui.graphics.Color,
    onCopyText: (String) -> Unit,
    modifier: Modifier = Modifier,
    letterSpacing: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified
) {
    // Rebuilt only when the message or its colour changes: scanning runs regexes over the body and
    // must not happen on every recomposition of the bubble.
    val linked = remember(body, color) { linkedBody(body, color) }
    // Held in a state object rather than a plain variable: the gesture detector closes over it, and
    // the layout object is replaced on every layout pass.
    var layout by remember(body) { mutableStateOf<TextLayoutResult?>(null) }
    var menuSpan by remember(body) { mutableStateOf<MessageSpan?>(null) }
    val context = LocalContext.current

    val linkTaps = if (linked.spans.isEmpty()) {
        Modifier
    } else {
        // Keyed on the spans only: the layout is read through a state, so a fresh layout must not
        // restart the gesture detector (and drop a tap in flight).
        Modifier.pointerInput(linked.spans) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                // A hold longer than the long-press timeout belongs to the bubble (select the
                // message), so this gesture is abandoned and the parent gets it.
                val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    waitForUpOrCancellation()
                } ?: return@awaitEachGesture
                val position = layout?.getOffsetForPosition(up.position)
                    ?: return@awaitEachGesture
                val span = linked.spans.firstOrNull { position >= it.start && position < it.end }
                    ?: return@awaitEachGesture
                // Only a tap that hit a span is claimed; consuming the up keeps the bubble from
                // also treating it as a tap and opening the action strip over the menu.
                up.consume()
                if (span.kind == MessageSpan.Kind.OTP) {
                    onCopyText(span.value)
                } else {
                    menuSpan = span
                }
            }
        }
    }

    Box(modifier = modifier) {
        Text(
            text = linked.text,
            style = style,
            color = color,
            letterSpacing = letterSpacing,
            onTextLayout = { layout = it },
            modifier = linkTaps
        )

        val tapped = menuSpan
        if (tapped != null) {
            DropdownMenu(
                expanded = true,
                onDismissRequest = { menuSpan = null }
            ) {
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
                    // A USSD request is dialed, never copied into the composer: `Action.DIAL` shows it
                    // in the dialer's code field, which is the only place it can be run from.
                    MessageSpan.Kind.USSD -> {
                        LinkMenuItem(stringResource(R.string.chat_link_call)) {
                            menuSpan = null
                            dialUssd(context, tapped.value)
                        }
                    }
                    // A code is copied straight from the tap and a date keeps the timestamp row's
                    // own behaviour, so neither ever opens this menu.
                    MessageSpan.Kind.OTP, MessageSpan.Kind.CODE, MessageSpan.Kind.DATE -> Unit
                }
            }
        }
    }
}

@Composable
private fun LinkMenuItem(label: String, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        onClick = onClick
    )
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
    val encoded = code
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
