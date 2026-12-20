package com.ramesh.sms.data.util

/**
 * A part of a message body that should behave like a link.
 *
 * [start] is inclusive and [end] exclusive, both indices into the *original* body, so a caller can
 * build an `AnnotatedString` from them without copying the text.
 */
data class MessageSpan(
    val start: Int,
    val end: Int,
    val kind: Kind,
    /**
     * What the action works on: the address to open for a URL, the digits for a number, the text to
     * copy for a code. Never empty - a span that has nothing to do is not reported at all.
     */
    val value: String
) {
    enum class Kind {
        URL,
        PHONE,

        /** `*100#`, `#21*1000*`, `*142*1234#`: a USSD request, dialed through `tel:`. */
        USSD,
        DATE,

        /** A one-time code, usually digits, copied straight from the bubble. */
        OTP,

        /** Any other standalone token worth copying: `PAY-14332557-Y4C2P9`, `SAVE20`, promo codes. */
        CODE
    }
}

/**
 * Finds the pieces of an SMS body that the bubble should make tappable.
 *
 * SMS arrive as flat text: a link, a phone number, a tracking number and a promo code look exactly
 * like the rest of the sentence. This scanner finds them so the bubble can underline them and give
 * each one the action that fits it.
 *
 * The work is done in two layers, because matching "digits near a word" and matching "anything that
 * looks like a code" against each other produces the half-copied codes and the phone numbers that
 * swallowed a date:
 *
 *  1. **Exclusive ranges are claimed first**, in this order: USSD requests, URLs, dates, then phone
 *     numbers. They must not overlap each other, and the order decides the overlaps: `10-09-1405`
 *     is a date before it can be a number, and a long tracking number is not a phone number.
 *  2. **Copyable tokens are found in whatever text is left**: the one-time code, then every other
 *     standalone code-like token ([Tokenizer]). A token can be a whole word, an alphanumeric code
 *     with dashes, or a long digit run - whichever covers it completely.
 *
 * Nothing here touches `android.*`, so the whole scanner is a JVM unit test.
 */
object MessageLinkScanner {

    /** `https://…`, `http://…`, `www.…`, or a bare host such as `l.snpp.link/ewpa3`. */
    private val URL = Regex(
        """(?i)\b(?:(?:https?://|www\.)[^\s<>"'\[\]()]+|(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\.)+[a-z]{2,}/[^\s<>"'\[\]()]*)"""
    )

    /**
     * `*100#`, `#21*1000*`, `*142*1234#`: asterisks, hashes and digits, at least one `*` **and** one
     * `#`. USSD strings are dialed, so they come before the phone pass - otherwise the digits inside
     * them would be offered as a normal number. The `#` is required because `*word*` is emphasis in
     * as many messages as it is a request.
     */
    private val USSD = Regex("""(?<![0-9*#])(?:[*#][0-9*#]*[*#])(?![0-9*#])""")

    /**
     * A Jalali or Gregorian date - `1404/03/23`, `1404-03-23`, `10-09-1405`, `2026/11/02` - with an
     * optional time after it (`10-09-1405 16:26`). The time belongs to the same span, so the clock
     * beside a date can never be read as a number to call.
     */
    private val DATE = Regex(
        """(?<![0-9])(?:(?:1[34][0-9]{2}|20[0-9]{2})[/-](?:0?[0-9]|1[0-2])[/-][0-3]?[0-9]|[0-3]?[0-9][/-](?:0?[0-9]|1[0-2])[/-](?:1[34][0-9]{2}|20[0-9]{2}))(?![0-9])(?:[ ,]+[0-2]?[0-9]:[0-5][0-9](?![0-9]))?"""
    )

    /**
     * A run of 7-15 digits that may carry the usual separators, optionally with a leading `+`.
     *
     * Seven digits is the minimum so short codes (`1000`) and amounts stay plain text, and fifteen
     * the maximum so a 16-digit card number, or the 24-digit tracking number a courier sends, does
     * not become dialable - those are copyable tokens instead.
     *
     * Length alone is not enough, which is why the reply below is filtered by [isDialable]: an
     * amount (`واریز30,000,000`), a countdown (`30روزه`) and a marketing tagline (`حتما 5 دقیقه`)
     * all look like numbers until the words beside them are read.
     */
    private val PHONE = Regex(
        """(?<![0-9])\+?[0-9][0-9\s\-()]{5,18}[0-9](?![0-9])"""
    )

    /**
     * A card or account number sent in groups: `6037 9977 1234 5678`, `6037-9977-1234-5678`.
     *
     * Twelve to nineteen digits is too long to dial, so these are copyable numbers; a phone number
     * never has three groups of four.
     */
    private val GROUPED_NUMBER = Regex("""(?<![0-9])[0-9]{3,4}(?:[ -][0-9]{3,4}){2,}(?![0-9])""")

    /** Punctuation a sentence glues to a URL: `…/page.` or `…/page,`. */
    private const val TRAILING_PUNCTUATION = ".,;:!?)]}»›…\"'"

    /** Persian and Arabic digit blocks, so a body typed on a Persian keyboard still dials. */
    private const val PERSIAN_ZERO = '\u06F0'
    private const val ARABIC_ZERO = '\u0660'

    fun scan(body: String): List<MessageSpan> {
        if (body.isBlank()) return emptyList()
        // Persian and Arabic digits are folded to Latin *before* matching, one character for one
        // character, so every index found here still points at the same place in the original body.
        // Without this a number typed on a Persian keyboard ("۰۹۱۲ …") was invisible to the patterns
        // while a card number in Latin digits was not.
        val searchable = toLatinDigits(body)
        val claimed = ArrayList<IntRange>(8)
        val spans = ArrayList<MessageSpan>(6)

        // 1. USSD: a request, not a number to call.
        for (match in USSD.findAll(searchable)) {
            if (claims(claimed, match.range)) continue
            // A request has digits and at least one `#`: "**" as emphasis is not a request.
            if (match.value.count { it.isDigit() } < 2 || '#' !in match.value) continue
            spans.add(MessageSpan(match.range.first, match.range.last + 1, MessageSpan.Kind.USSD, match.value))
            claimed.add(match.range)
        }

        // 2. URLs, including hosts written without a scheme.
        for (match in URL.findAll(searchable)) {
            if (claims(claimed, match.range)) continue
            var end = match.range.last + 1
            while (end > match.range.first && searchable[end - 1] in TRAILING_PUNCTUATION) end--
            if (end - match.range.first < 6) continue
            val raw = searchable.substring(match.range.first, end)
            if (!looksLikeHost(raw)) continue
            val value = if (raw.startsWith("http", ignoreCase = true)) raw else "https://$raw"
            spans.add(MessageSpan(match.range.first, end, MessageSpan.Kind.URL, value))
            claimed.add(match.range.first until end)
        }

        // 3. Dates, with their time. Claimed before the phone pass: "10-09-1405 16:26" is a date,
        //    and the clock beside it is part of it.
        for (match in DATE.findAll(searchable)) {
            if (claims(claimed, match.range)) continue
            spans.add(
                MessageSpan(
                    start = match.range.first,
                    end = match.range.last + 1,
                    kind = MessageSpan.Kind.DATE,
                    value = match.value
                )
            )
            claimed.add(match.range)
        }

        // 4. Numbers to call.
        for (match in PHONE.findAll(searchable)) {
            if (claims(claimed, match.range)) continue
            if (!isDialable(searchable, match.range)) continue
            spans.add(
                MessageSpan(
                    match.range.first,
                    match.range.last + 1,
                    MessageSpan.Kind.PHONE,
                    normalisePhone(match.value)
                )
            )
            claimed.add(match.range)
        }

        // 5. Grouped card and account numbers.
        for (match in GROUPED_NUMBER.findAll(searchable)) {
            if (claims(claimed, match.range)) continue
            val digits = match.value.filter { it.isDigit() }
            if (digits.length !in 12..19) continue
            spans.add(MessageSpan(match.range.first, match.range.last + 1, MessageSpan.Kind.CODE, digits))
            claimed.add(match.range)
        }

        // 6. The one-time code, then every other code-like token, in the text that is left.
        val otp = findOtpHighlight(body)?.takeIf { it.code.length <= MAX_OTP_DIGITS }
        otp?.let { code ->
            if (!claims(claimed, code.start until code.end)) {
                spans.add(MessageSpan(code.start, code.end, MessageSpan.Kind.OTP, code.code))
                claimed.add(code.start until code.end)
            }
        }
        for (token in Tokenizer.tokens(searchable)) {
            // EMBEDDED is the code inside a longer word: only the code part is underlined there.
            if (token.kind == TokenKind.PLAIN) continue
            if (claims(claimed, token.start until token.end)) continue
            // "لغو11" is a word with a count on it, not a code; a code never starts inside a word.
            // The exception is a long digit run after a Persian word ("مرسوله123456789789…"): the
            // number is the code even though a letter touches it.
            val numberAfterWord = token.kind == TokenKind.EMBEDDED &&
                token.value.length >= 9 && token.value.all { it.isDigit() }
            if (gluedToLetter(searchable, token.start) && !numberAfterWord) continue
            // "2563320تومان" is an amount; a number followed by a unit is never a code.
            if (followedByUnit(searchable, token.end)) continue
            spans.add(MessageSpan(token.start, token.end, MessageSpan.Kind.CODE, token.value))
            claimed.add(token.start until token.end)
        }

        // Sorted by position, because the caller walks the spans once to build an AnnotatedString.
        return spans.sortedBy { it.start }
    }

    /** Longer than this is not a one-time code, whatever the keyword beside it says. */
    private const val MAX_OTP_DIGITS = 8

    /** Words that turn the number before them into an amount rather than a code or a number. */
    private val MONEY_WORDS = listOf(
        "تومان", "تومن", "ریال", "درصد", "میلیون", "میلیارد", "هزار", "تخفیف", "کسر", "مانده"
    )

    /**
     * Whether a number-shaped match is really something to call.
     *
     * All of these are seven or more digits and all of them are copy-pasted out of real messages:
     * `واریز30,000,000` (an amount), `30روزه` (a count with a Persian suffix on it), `مبلغ2563320`,
     * `لغو11` (a reply keyword with a number), `حتما 5 دقیقه`. The rules that catch them:
     *
     *  * a leading `+`, `00` or `0` with 9+ digits is a real number - nothing else can be;
     *  * grouped digits (`30,000,000`, `2,563,320`) are an amount;
     *  * a number glued to a Persian letter is a count or a keyword, not a number;
     *  * a number followed by a unit word (تومان، ریال، دقیقه…) is an amount or a duration;
     *  * a bare digit run of 7+ that is not zero-prefixed is an amount or an id, not a number,
     *    while a zero-prefixed run of seven (`0219696`) is a landline.
     */
    private fun isDialable(text: String, range: IntRange): Boolean {
        val raw = text.substring(range.first, range.last + 1)
        val digits = raw.count { it.isDigit() }
        if (digits !in 7..15) return false
        val trimmed = raw.trim().trimStart('(')
        // A date that reached this far is a date; the date pass runs before this one, so anything
        // with two separators and a year is not a number.
        if (raw.count { it == '/' || it == '-' } >= 2 && Regex("""(?:1[34][0-9]{2}|20[0-9]{2})""").containsMatchIn(raw)) {
            return false
        }
        if (gluedToLetter(text, range.first)) return false
        if (followedByUnit(text, range.last + 1)) return false
        // Thousands separators: 30,000,000 and 2,563,320 are amounts.
        if (raw.any { it == ',' } || Regex("""[0-9][,،][0-9]{3}""").containsMatchIn(raw)) return false
        val international = trimmed.startsWith("+") || trimmed.startsWith("00")
        // A leading zero is what makes it a dialable number, and it does not need eight digits: a
        // Tehran landline such as 0219696 is seven.
        val mobileOrLandline = trimmed.startsWith("0")
        // A real Iranian number is seven to thirteen digits; anything longer without a country code
        // is an id (a tracking number, a card number) and belongs to Copy, not to Call.
        if (international) return digits in 8..15
        return mobileOrLandline && digits in 7..13
    }

    /** True when [start] sits inside a word: the character before it is a letter. */
    private fun gluedToLetter(text: String, start: Int): Boolean =
        start > 0 && text[start - 1].isLetter()

    /** True when the text at [from] begins a unit word, with no space: `2563320تومان`. */
    private fun followedByUnit(text: String, from: Int): Boolean {
        if (from >= text.length) return false
        val rest = text.substring(from, minOf(text.length, from + 12))
        return MONEY_WORDS.any { rest.startsWith(it) }
    }

    private fun claims(claimed: List<IntRange>, range: IntRange): Boolean =
        claimed.any { it.first <= range.last && range.first <= it.last }

    /**
     * Rejects a bare host that is really a file name or a decimal: `file.v2/3` and `1.5/2` pass the
     * URL shape but have nothing to open. A real host has at least two letters in its last label.
     */
    private fun looksLikeHost(raw: String): Boolean {
        val withoutScheme = raw
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("HTTPS://")
            .removePrefix("HTTP://")
        val slash = withoutScheme.indexOf('/')
        val host = if (slash >= 0) withoutScheme.substring(0, slash) else withoutScheme
        val tld = host.substringAfterLast('.', "")
        return tld.length >= 2 && tld.all { it.isLetter() }
    }

    /** Keeps a leading `+` and the digits; drops everything a dialer does not need. */
    private fun normalisePhone(raw: String): String {
        val builder = StringBuilder(raw.length)
        raw.forEachIndexed { index, ch ->
            when {
                ch.isDigit() -> builder.append(toLatinDigit(ch))
                ch == '+' && index == 0 -> builder.append('+')
            }
        }
        return builder.toString()
    }

    /** Same-length copy of [text] with Persian and Arabic digits replaced by Latin ones. */
    private fun toLatinDigits(text: String): String {
        var needsWork = false
        for (ch in text) {
            if (ch in PERSIAN_ZERO..'\u06F9' || ch in ARABIC_ZERO..'\u0669') {
                needsWork = true
                break
            }
        }
        if (!needsWork) return text
        val builder = StringBuilder(text.length)
        for (ch in text) builder.append(toLatinDigit(ch))
        return builder.toString()
    }

    private fun toLatinDigit(ch: Char): Char = when (ch) {
        in PERSIAN_ZERO..'\u06F9' -> '0' + (ch - PERSIAN_ZERO)
        in ARABIC_ZERO..'\u0669' -> '0' + (ch - ARABIC_ZERO)
        else -> ch
    }

    internal fun overlaps(range: IntRange, other: IntRange): Boolean =
        range.first <= other.last && other.first <= range.last
}

/**
 * The one-time code inside a body, with the range it occupies, so a menu can highlight it.
 *
 * Wraps [com.ramesh.sms.engine.OtpDetector] so the UI does not have to know the detection
 * heuristic - and so a test can pin "the highlighted range really is the code" without a device.
 */
data class OtpHighlight(val code: String, val start: Int, val end: Int)

fun findOtpHighlight(
    body: String,
    detector: (String) -> String? = com.ramesh.sms.engine.OtpDetector::findCode
): OtpHighlight? {
    val code = detector(body) ?: return null
    if (code.isBlank()) return null
    // The detector normalises Persian digits before matching, so the code may appear in the body in
    // either script; both forms are tried before giving up.
    val latinIndex = body.indexOf(code)
    if (latinIndex >= 0) return OtpHighlight(code, latinIndex, latinIndex + code.length)
    val persian = buildString { code.forEach { append(toPersian(it)) } }
    val persianIndex = body.indexOf(persian)
    if (persianIndex >= 0) return OtpHighlight(code, persianIndex, persianIndex + persian.length)
    return null
}

private fun toPersian(ch: Char): Char = if (ch in '0'..'9') PERSIAN_ZERO_FOR_CODE + (ch - '0') else ch

private const val PERSIAN_ZERO_FOR_CODE = '\u06F0'
