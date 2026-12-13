package com.ramesh.sms.util

/**
 * What a composed message will really cost in SMS segments.
 *
 * Two rules decide the number, and both were easy to get wrong:
 *
 * 1. **Encoding.** A message is GSM-7 only if *every* character is in the GSM 03.38 default
 *    alphabet (3GPP TS 23.038, with its extension table); one Persian letter anywhere switches the
 *    whole message to UCS-2, where every character costs two septets' worth of room. Characters
 *    that live in the extension table (`^ { } [ ] ~ | € \`) are sent as an escape plus the
 *    character, so they eat **two** septets instead of one.
 *
 * 2. **Header room.** A split message carries a User Data Header inside the 140-octet payload, so
 *    each later segment holds less than the first one: 153 septets for GSM-7 instead of 160, and
 *    67 characters for UCS-2 instead of 70. Counting with the single-segment numbers under-reports
 *    the cost of long messages — which is the number the user actually pays for.
 *
 * The platform does the real splitting; this only has to agree with it closely enough that the
 * counter never promises fewer messages than arrive.
 */
object SmsEncoding {

    /** GSM-7 payload of one unsegmented message: 160 septets. */
    const val GSM7_CAPACITY_SINGLE = 160

    /** GSM-7 payload once the message is concatenated and 6 bytes go to the UDH: 153 septets. */
    const val GSM7_CAPACITY_MULTI = 153

    /** UCS-2 payload of one unsegmented message: 70 characters (each two octets). */
    const val UCS2_CAPACITY_SINGLE = 70

    /** UCS-2 payload once the message is concatenated: 67 characters. */
    const val UCS2_CAPACITY_MULTI = 67

    /**
     * The GSM 03.38 default alphabet, indexed by septet value (0x00 to 0x7F). Index 0x1B is the
     * escape character itself, which is not a character a user can type, and is rejected below.
     */
    private const val GSM_BASIC_ALPHABET =
        "@£\$¥èéùìòÇ\nØø\rÅå" +
            "Δ_ΦΓΛΩΠΨΣΘΞ\u001BÆæßÉ" +
            " !\"#¤%&'()*+,-./0123456789:;<=>?" +
            "¡ABCDEFGHIJKLMNOPQRSTUVWXYZ" +
            "ÄÖÑÜ§" +
            "¿abcdefghijklmnopqrstuvwxyz" +
            "äöñüà"

    /** Characters that need an escape, so two septets instead of one. */
    private const val GSM_EXTENDED_ALPHABET = "\u000C^{}[]~|€\\"

    private val GSM_BASIC: Set<Char> = GSM_BASIC_ALPHABET.filter { it != '\u001B' }.toSet()
    private val GSM_EXTENDED: Set<Char> = GSM_EXTENDED_ALPHABET.toSet()

    /**
     * Septets the character costs while staying in GSM-7, or `null` when the character cannot be
     * encoded in GSM-7 at all and the message has to switch to UCS-2.
     */
    private fun gsmSeptets(char: Char): Int? = when {
        char == '\u001B' -> null
        char in GSM_BASIC -> 1
        char in GSM_EXTENDED -> 2
        else -> null
    }

    /** How many UTF-16 units a message uses once it is forced into UCS-2. */
    private fun ucs2Units(text: String): Int = text.length

    /**
     * @param characters the number of UTF-16 units typed — what the user counts as "length".
     * @param units what the modem counts: septets in GSM-7 (escapes included), UCS-2 units in Unicode.
     * @param isUnicode whether the message has to go out as UCS-2.
     * @param segments how many SMS messages this costs.
     */
    data class Plan(
        val characters: Int,
        val units: Int,
        val isUnicode: Boolean,
        val segments: Int,
    ) {
        /** Capacity of a message that fits in one segment. */
        val singleCapacity: Int = if (isUnicode) UCS2_CAPACITY_SINGLE else GSM7_CAPACITY_SINGLE

        /** Capacity of each segment once the message is concatenated and the header takes room. */
        val segmentCapacity: Int = if (segments > 1) {
            if (isUnicode) UCS2_CAPACITY_MULTI else GSM7_CAPACITY_MULTI
        } else {
            singleCapacity
        }

        /** Units that can still be typed before the message costs one segment more. */
        val remaining: Int = (segments.toLong() * segmentCapacity - units)
            .coerceIn(0L, Int.MAX_VALUE.toLong())
            .toInt()
    }

    /** Cost of [text], for the counter under the compose field. */
    fun plan(text: String): Plan {
        var units = 0
        for (char in text) {
            val septets = gsmSeptets(char)
            if (septets == null) {
                // One unsupported character and the whole message becomes UCS-2.
                val ucs2 = ucs2Units(text)
                return Plan(
                    characters = text.length,
                    units = ucs2,
                    isUnicode = true,
                    segments = segmentsFor(ucs2, UCS2_CAPACITY_SINGLE, UCS2_CAPACITY_MULTI),
                )
            }
            units += septets
        }
        return Plan(
            characters = text.length,
            units = units,
            isUnicode = false,
            segments = segmentsFor(units, GSM7_CAPACITY_SINGLE, GSM7_CAPACITY_MULTI),
        )
    }

    private fun segmentsFor(units: Int, singleCapacity: Int, multiCapacity: Int): Int = when {
        units == 0 -> 1
        units <= singleCapacity -> 1
        else -> (units + multiCapacity - 1) / multiCapacity
    }
}
