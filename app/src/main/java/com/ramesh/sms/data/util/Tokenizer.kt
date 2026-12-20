package com.ramesh.sms.data.util

/** What a token is, from the point of view of the bubble. */
enum class TokenKind {
    /** A word or a number, nothing to underline. */
    PLAIN,

    /** The whole token is worth copying: `PAY-14332557-Y4C2P9`, `048920525655110690008221`, `SAVE20`. */
    COPYABLE,

    /** The copyable run inside a longer token, so only that part is copied. */
    EMBEDDED
}

/**
 * One word of a message body, as the bubble sees it.
 *
 * [start] is inclusive and [end] exclusive, into the string that was tokenised. For a [COPYABLE] or
 * [EMBEDDED] token that is the range of the code itself, never the punctuation around it.
 */
data class MessageToken(
    val start: Int,
    val end: Int,
    val kind: TokenKind,
    /** What to copy for a [COPYABLE] or [EMBEDDED] token; the word itself otherwise. */
    val value: String
)

/**
 * Splits a body into words and decides which of them are codes.
 *
 * SMS templates glue punctuation to codes ("کد: bf200acbnzGJLo5", "code is AB12CD."), and a code
 * that is underlined together with the colon, or that stops at the first dash, is exactly the
 * "half copied" problem this file exists for. So a word is not taken as it is:
 *
 *  * punctuation around it is dropped before it is looked at;
 *  * a dash or an underscore keeps two code characters together (`PAY-14332557-Y4C2P9` is one
 *    token, not three), but a dash between two words still ends the token;
 *  * the token is then classified as a whole, and only if that fails is a code-like piece searched
 *    for inside it.
 *
 * A token is a code when it has **letters and a real run of digits** (`PAY-14332557-Y4C2P9`), when
 * it is **a long digit run** (9 or more: a tracking or card number, too long to dial), or when it is
 * **code-shaped on its own**: at least one letter and one digit, five characters or more, or an
 * upper-case-only word with no vowels (`GIFTWINTWENTY`). Ordinary words, amounts (`500000`) and
 * clock times stay plain.
 *
 * Nothing here touches `android.*`, so it is a JVM unit test.
 */
object Tokenizer {

    /** Characters that end a word: anything a template glues to a code. */
    private const val SEPARATORS = " \t\n\r،؛؟«»\"'.:!؟…()[]{}<>«»"

    /** Characters a code may contain inside itself. */
    private const val INNER = "-_"

    private const val MIN_CODE_LENGTH = 5
    private const val DIGIT_RUN = 9
    private const val MIXED_MAX_LENGTH = 40
    private const val LETTER_CODE_MIN_LENGTH = 8
    private const val LETTER_CODE_MAX_LENGTH = 24

    /** How many digits make a token "a shipped code with a carrier prefix" rather than a word. */
    private const val PREFIXED_CODE_DIGITS = 5

    fun tokens(text: String): List<MessageToken> {
        if (text.isEmpty()) return emptyList()
        val tokens = ArrayList<MessageToken>(16)
        var index = 0
        while (index < text.length) {
            val ch = text[index]
            if (ch.isWhitespace() || ch in SEPARATORS) {
                index++
                continue
            }
            var end = index
            while (end < text.length) {
                val current = text[end]
                if (current.isWhitespace() || current in SEPARATORS) break
                // A dash or underscore only stays inside the token when it joins two code
                // characters; "کد - پیام" is two words with a dash between them.
                if (current in INNER) {
                    val joinsCode = end > index &&
                        end + 1 < text.length &&
                        text[end - 1].isLetterOrDigit() &&
                        text[end + 1].isLetterOrDigit()
                    if (!joinsCode) break
                }
                end++
            }
            if (end > index) {
                classify(text.substring(index, end), index)?.let(tokens::add)
            }
            index = if (end > index) end else index + 1
        }
        return tokens
    }

    /** Classifies one raw word that starts at [wordStart] in the body. */
    private fun classify(word: String, wordStart: Int): MessageToken? {
        var start = 0
        var end = word.length
        while (start < end && !isCodeChar(word[start])) start++
        while (end > start && !isCodeChar(word[end - 1])) end--
        if (start >= end) return null

        val core = word.substring(start, end)
        var innerStart = 0
        var innerEnd = core.length
        while (innerStart < innerEnd && core[innerStart] in INNER) innerStart++
        while (innerEnd > innerStart && core[innerEnd - 1] in INNER) innerEnd--
        if (innerStart >= innerEnd) return null
        val code = core.substring(innerStart, innerEnd)
        val codeStart = wordStart + start + innerStart

        val letters = code.count { it.isLetter() }
        val digits = code.count { it.isDigit() }

        // A code is written in ASCII. A token that mixes digits with letters of another script is
        // a number with a word glued to it - "2,000,000ریال", "100000تومان", "لغو11",
        // "مبلغ2563320", "30روزه" - and never a code. This is a rule, not a list of currency
        // words: a unit spelled with the Arabic yeh ("ريال") or any word not in a list is caught
        // the same way.
        if (hasNonAsciiLetter(code) && letters > 0) {
            // The one exception: a word in front of a long digit run and nothing after it
            // ("مرسوله123456789789665552215452", a shipment number with its label glued on). The
            // number is the code, so only it is copied. A unit after the digits, or a short run,
            // keeps the whole token as text.
            val digitStart = code.indexOfFirst { it.isDigit() }
            if (digitStart <= 0) return null
            if (!code.substring(0, digitStart).all { it.isLetter() }) return null
            val digitRun = code.substring(digitStart).takeWhile { it.isDigit() }
            if (digitRun.length < DIGIT_RUN || digitStart + digitRun.length != code.length) return null
            return MessageToken(
                codeStart + digitStart,
                codeStart + digitStart + digitRun.length,
                TokenKind.EMBEDDED,
                digitRun
            )
        }

        // Letters plus a real run of digits: the whole token belongs together, dashes included -
        // but only when the token starts like a code.
        if (letters > 0 && digits >= PREFIXED_CODE_DIGITS && startsLikeCode(code)) {
            return MessageToken(codeStart, codeStart + code.length, TokenKind.COPYABLE, code)
        }
        if (isCodeLike(code)) {
            return MessageToken(codeStart, codeStart + code.length, TokenKind.COPYABLE, code)
        }

        // Otherwise the token is prose that happens to contain a code. Take the longest code-shaped
        // piece of it, so "codeBF200ACBNZGJLO5" still yields the code on its own.
        var best: String? = null
        for (part in code.split('-', '_')) {
            if (hasNonAsciiLetter(part)) continue
            if (isCodeLike(part) && (best == null || part.length > best.length)) best = part
        }
        val found = best ?: return null
        val offset = code.indexOf(found)
        if (offset < 0) return null
        return MessageToken(codeStart + offset, codeStart + offset + found.length, TokenKind.EMBEDDED, found)
    }

    /**
     * True when the token carries a letter outside ASCII, such as a Persian or Arabic one.
     *
     * Such a token is never a code: codes are Latin. Whatever the message glues a number to - a
     * currency ("تومان", "ريال" with the Arabic yeh), a count ("روزه"), a keyword ("لغو") - the
     * token is text from the sentence and must stay plain.
     */
    private fun hasNonAsciiLetter(token: String): Boolean = token.any { it.isLetter() && it.code > 127 }

    /**
     * A code starts with an ASCII letter or a digit.
     *
     * `PAY-14332557-Y4C2P9` and `bf200acbnzGJLo5` do; `مبلغ2563320` does not, and that is the whole
     * difference between a code and a Persian word with a number glued to it.
     */
    private fun startsLikeCode(code: String): Boolean {
        val first = code.firstOrNull() ?: return false
        return first in '0'..'9' || first in 'A'..'Z' || first in 'a'..'z'
    }

    /**
     * A standalone piece that could be a code.
     *
     * The letters in a mixed code are always ASCII: a Persian word with a number glued to it
     * ("لغو11", "مبلغ2563320", "30روزه") is text from the sentence, not a code, and underlining it
     * was one of the reported mistakes.
     */
    private fun isCodeLike(part: String): Boolean {
        if (part.length < MIN_CODE_LENGTH) return false
        if (part.any { !it.isLetterOrDigit() }) return false
        val letters = part.count { it.isLetter() }
        val digits = part.count { it.isDigit() }
        val hasAsciiLetter = part.any { it in 'a'..'z' || it in 'A'..'Z' }
        if (letters > 0 && !hasAsciiLetter) return false
        if (digits >= DIGIT_RUN && letters == 0) return true
        if (digits > 0 && letters > 0) return part.length <= MIXED_MAX_LENGTH
        if (digits == 0) {
            if (part.length !in LETTER_CODE_MIN_LENGTH..LETTER_CODE_MAX_LENGTH) return false
            // A word of capitals with no vowels reads as a code; "SalamKhoshi" does not.
            return part.count { it.isUpperCase() } >= 2 && part.none { it in "aeiouAEIOU" }
        }
        return false
    }

    private fun isCodeChar(ch: Char): Boolean = ch.isLetterOrDigit() || ch in INNER
}
