package com.ramesh.sms.data.util

/**
 * Builds equivalent phone-number keys so Iranian numbers like
 * `+98912…`, `0912…`, and `912…` can be matched without a
 * ContactsContract lookup per conversation.
 */
object PhoneNumberKeys {
    /**
     * Converts Persian (۰-۹) and Arabic-Indic (٠-٩) digits to standard ASCII (0-9).
     */
    fun toLatinDigits(input: String): String {
        val builder = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '۰'..'۹' -> builder.append(ch - '۰')
                in '٠'..'٩' -> builder.append(ch - '٠')
                else -> builder.append(ch)
            }
        }
        return builder.toString()
    }

    /**
     * Cleans an address for Telephony/Contacts operations:
     * - Normalizes Persian/Arabic digits
     * - Strips formatting whitespace and symbols while preserving '+' or alphanumeric characters.
     */
    fun sanitizeAddress(address: String): String {
        val latin = toLatinDigits(address.trim())
        val hasPlus = latin.startsWith("+")
        val stripped = latin.filter { it.isLetterOrDigit() || it == '+' }
        val withoutExtraPlus = if (hasPlus) "+" + stripped.replace("+", "") else stripped.replace("+", "")
        return withoutExtraPlus
    }

    fun digitsOnly(number: String): String = toLatinDigits(number).filter { it.isDigit() }

    /** ISO 3166 alpha-2 -> country dialling code. Only the countries we actually need. */
    private val CALLING_CODE_BY_ISO: Map<String, String> = mapOf(
        "ir" to "98", "tr" to "90", "de" to "49", "fr" to "33", "gb" to "44", "nl" to "31",
        "be" to "32", "at" to "43", "ch" to "41", "se" to "46", "no" to "47", "dk" to "45",
        "fi" to "358", "pl" to "48", "cz" to "420", "gr" to "30", "it" to "39", "es" to "34",
        "pt" to "351", "ru" to "7", "ua" to "380", "az" to "994", "am" to "374", "ge" to "995",
        "iq" to "964", "af" to "93", "pk" to "92", "in" to "91", "ca" to "1", "us" to "1",
        "ae" to "971", "sa" to "966", "qa" to "974", "om" to "968", "kw" to "965", "bh" to "973",
        "jo" to "962", "lb" to "961", "eg" to "20", "tk" to "993", "tm" to "993", "uz" to "998"
    )

    /** Dialling code for a SIM country, or "" when the country is unknown. */
    fun callingCode(countryIso: String?): String =
        CALLING_CODE_BY_ISO[countryIso?.trim()?.lowercase(java.util.Locale.ROOT)].orEmpty()

    /**
     * Rewrites a number to the national form of [countryDigits]: +989121112233 -> 09121112233.
     *
     * Anything that is not a plain phone number is returned untouched: alphanumeric sender ids
     * ("TAPSI"), short codes with letters, and foreign numbers - dropping the code of a foreign
     * number would leave something that cannot be dialled.
     */
    fun toDisplayNumber(address: String, countryDigits: String, showCountryCode: Boolean): String {
        if (showCountryCode || countryDigits.isEmpty()) return address
        val trimmed = address.trim()
        if (trimmed.isEmpty()) return address
        val numericOnly = trimmed.all { it.isDigit() || it in "+-(). " }
        if (!numericOnly) return address
        val digits = digitsOnly(trimmed)
        if (digits.isEmpty()) return address
        val national = when {
            trimmed.startsWith("+") -> digits.removePrefix(countryDigits).takeIf { it != digits }
            trimmed.startsWith("00") -> digits.removePrefix("00").removePrefix(countryDigits)
                .takeIf { it != digits }
            // Already written the local way (0912…): leave the sender's own formatting alone.
            else -> null
        }
        if (national.isNullOrEmpty() || national.length < 4) return address
        return if (national.startsWith("0")) national else "0$national"
    }

    /**
     * Forces left-to-right order for a number inside right-to-left text.
     *
     * Persian is written RTL, and a bidi paragraph reorders a leading "+" (and often the digits
     * around it), so "+98 912" landed on the far right of the row. LRI…PDI (U+2066…U+2069) isolates
     * the run instead of overriding it, which keeps the surrounding Persian text intact.
     */
    fun isolateDirection(text: String): String = if (text.isEmpty()) text else "\u2066$text\u2069"

    /**
     * Stable lookup key for sender prefs / sender-targeted rules.
     * Iranian mobiles (`+98912…` / `0912…` / `912…`) share `98` + 10-digit national.
     * Shortcodes stay digits-only; alphanumeric ids keep light punctuation stripping.
     */
    fun canonical(address: String): String {
        val latin = toLatinDigits(address).trim()
        val cleaned = latin
            .replace(" ", "")
            .replace("-", "")
            .replace("(", "")
            .replace(")", "")
        val digits = digitsOnly(cleaned)
        if (digits.isEmpty()) return cleaned

        val national = when {
            digits.startsWith("98") && digits.length > 2 -> digits.substring(2)
            digits.startsWith("0") && digits.length > 1 -> digits.substring(1)
            else -> digits
        }
        if (national.length == 10 && national.startsWith("9")) {
            return "98$national"
        }
        return digits
    }

    fun keys(number: String): Set<String> {
        val digits = digitsOnly(number)
        if (digits.isEmpty()) return emptySet()

        val keys = mutableSetOf(digits)
        if (digits.startsWith("98") && digits.length > 10) {
            val national = digits.substring(2)
            keys.add(national)
            keys.add("0$national")
        }
        if (digits.startsWith("0") && digits.length > 1) {
            val withoutTrunk = digits.substring(1)
            keys.add(withoutTrunk)
            keys.add("98$withoutTrunk")
        }
        if (digits.length >= 10) {
            keys.add(digits.takeLast(10))
        }
        return keys
    }

    fun lookup(map: Map<String, String>, number: String): String? {
        for (key in keys(number)) {
            val name = map[key]
            if (!name.isNullOrBlank()) return name
        }
        return null
    }

    fun <T> lookupValue(map: Map<String, T>, number: String): T? {
        for (key in keys(number)) {
            val value = map[key]
            if (value != null) return value
        }
        return null
    }

    fun redact(address: String): String {
        if (address.length <= 4) return "****"
        return address.take(2) + "****" + address.takeLast(2)
    }
}
