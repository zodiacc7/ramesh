package com.ramesh.sms.engine

import com.ramesh.sms.data.db.RameshDatabaseHelper
import com.ramesh.sms.data.model.FilterAction
import com.ramesh.sms.data.model.FilterRule
import com.ramesh.sms.data.util.PhoneNumberKeys
import com.ramesh.sms.data.util.UserPreferences
import com.google.re2j.Pattern
import java.util.LinkedHashMap

data class FilterResult(
    val action: FilterAction,
    val matchedRuleName: String? = null,
    val matchedPattern: String? = null,
    val isSenderBlocked: Boolean = false,
    val isAllowlisted: Boolean = false
)

data class RegexTestResult(
    val isValid: Boolean,
    val isMatch: Boolean,
    val matchedSubstrings: List<String> = emptyList(),
    val errorMessage: String? = null
)

class SmsFilterEngine(
    private val dbHelper: RameshDatabaseHelper,
    private val userPreferences: UserPreferences? = null
) {

    private val rulesCache = FilterRulesCache.getInstance(dbHelper)

    suspend fun evaluateMessage(
        sender: String,
        body: String,
        isContact: Boolean = false
    ): FilterResult {
        val prepared = rulesCache.preparedRules()
        val senderPref = rulesCache.senderPreference(sender)
        return evaluateMessage(
            sender = sender,
            body = body,
            prepared = prepared,
            senderPreference = senderPref,
            isContact = isContact,
            noSpamForContacts = userPreferences?.noSpamForContacts ?: false
        )
    }

    companion object {
        fun normalizeAddress(address: String): String {
            return PhoneNumberKeys.canonical(address)
        }

        fun evaluateMessage(
            sender: String,
            body: String,
            rules: List<FilterRule>,
            senderPreference: com.ramesh.sms.data.model.SenderPreference? = null,
            isContact: Boolean = false,
            noSpamForContacts: Boolean = false
        ): FilterResult {
            return evaluateMessage(sender, body, prepareRules(rules), senderPreference, isContact, noSpamForContacts)
        }

        fun prepareRules(rules: List<FilterRule>): PreparedFilterRules = PreparedFilterRules(rules)

        fun evaluateMessage(
            sender: String,
            body: String,
            prepared: PreparedFilterRules,
            senderPreference: com.ramesh.sms.data.model.SenderPreference? = null,
            isContact: Boolean = false,
            noSpamForContacts: Boolean = false
        ): FilterResult {
            val normalizedSender = normalizeAddress(sender)
            // Sender-pattern rules (commercial shortcodes, 021 landlines, PROMO_PREFIX presets) are
            // written against a phone number, so they see both the canonical key and the address as
            // the network delivered it: `+9810001234` canonicalises to `9810001234`, and a rule that
            // allows for a `+98` prefix has to be able to match that shape too.
            val sanitizedSender = PhoneNumberKeys.sanitizeAddress(sender)
            val normalizedBody = normalizePersianText(body.trim())

            // 1. HIGHEST PRIORITY: allowlist rules aimed at this sender (a bank's shortcode, say).
            // These outrank an explicit block: a code the user asked for is still a code.
            matchingSenderRules(prepared.senderAllow, sender, normalizedSender).forEach { compiled ->
                if (matchesRule(compiled, sanitizedSender, normalizedSender, normalizedBody)) {
                    return FilterResult(
                        action = FilterAction.NORMAL,
                        matchedRuleName = "${compiled.rule.name} (Allowlist)",
                        matchedPattern = compiled.rule.pattern,
                        isAllowlisted = true
                    )
                }
            }

            // 2. OTP and banking-code allowlist presets: these outrank a block on purpose.
            for (compiled in prepared.globalAllowOtp) {
                if (matchesRule(compiled, sanitizedSender, normalizedSender, normalizedBody)) {
                    return FilterResult(
                        action = FilterAction.NORMAL,
                        matchedRuleName = "${compiled.rule.name} (Allowlist)",
                        matchedPattern = compiled.rule.pattern,
                        isAllowlisted = true
                    )
                }
            }

            // 2b. Whitelisted sender: nothing that follows (block, spam tier, rules) can touch it.
            if (senderPreference?.isWhitelisted == true) {
                return FilterResult(
                    action = FilterAction.NORMAL,
                    matchedRuleName = "Contact Setting (Whitelist)",
                    matchedPattern = normalizedSender,
                    isAllowlisted = true
                )
            }

            // 3. Check Sender Preference / Block status
            if (senderPreference?.isBlocked == true) {
                return FilterResult(
                    action = FilterAction.SPAM,
                    matchedRuleName = "Sender Blocked",
                    matchedPattern = normalizedSender,
                    isSenderBlocked = true
                )
            }

            // 4. Service-notice allowlist presets. These sit *below* the block on purpose: a sender
            // the user blocked must stay blocked even when a word like `مرسوله` shows up.
            for (compiled in prepared.globalAllowService) {
                if (matchesRule(compiled, sanitizedSender, normalizedSender, normalizedBody)) {
                    return FilterResult(
                        action = FilterAction.NORMAL,
                        matchedRuleName = "${compiled.rule.name} (Allowlist)",
                        matchedPattern = compiled.rule.pattern,
                        isAllowlisted = true
                    )
                }
            }

            // 5. No Spam for Contacts: if sender is in contacts, blocklist rules cannot mark this message as spam
            if (noSpamForContacts && isContact) {
                return FilterResult(
                    action = FilterAction.NORMAL,
                    matchedRuleName = null,
                    matchedPattern = null
                )
            }

            // 6. Sender-specific custom blocklist rules
            matchingSenderRules(prepared.senderBlock, sender, normalizedSender).forEach { compiled ->
                if (matchesRule(compiled, sanitizedSender, normalizedSender, normalizedBody)) {
                    return FilterResult(
                        action = compiled.rule.action,
                        matchedRuleName = compiled.rule.name,
                        matchedPattern = compiled.rule.pattern
                    )
                }
            }

            // 7. Custom Global Blocklist Rules
            for (compiled in prepared.customGlobalBlock) {
                if (matchesRule(compiled, sanitizedSender, normalizedSender, normalizedBody)) {
                    return FilterResult(
                        action = compiled.rule.action,
                        matchedRuleName = compiled.rule.name,
                        matchedPattern = compiled.rule.pattern
                    )
                }
            }

            // 8. Predefined Iranian Spam Blocklist Rules
            for (compiled in prepared.predefinedBlock) {
                if (matchesRule(compiled, sanitizedSender, normalizedSender, normalizedBody)) {
                    return FilterResult(
                        action = compiled.rule.action,
                        matchedRuleName = compiled.rule.name,
                        matchedPattern = compiled.rule.pattern
                    )
                }
            }

            // 9. Sender Default Action Override (e.g. if user marked contact as Silent)
            if (senderPreference != null && senderPreference.defaultAction != FilterAction.NORMAL) {
                return FilterResult(
                    action = senderPreference.defaultAction,
                    matchedRuleName = "Contact Setting (${senderPreference.defaultAction.name})",
                    matchedPattern = normalizedSender
                )
            }

            // 10. Normal fallback
            return FilterResult(action = FilterAction.NORMAL)
        }

        private const val MAX_REGEX_PATTERN_LENGTH = 4096
        private const val MAX_REGEX_SAMPLE_LENGTH = 65_536
        private const val MAX_COMPILED_REGEXES = 512

        private val compiledPatterns = object : LinkedHashMap<String, Pattern>(128, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pattern>?): Boolean =
                size > MAX_COMPILED_REGEXES
        }

        private val javaUnicodeEscapes = Regex("""(?<!\\)\\u([0-9a-fA-F]{4})""")

        /** Translate Java's \\uXXXX escapes to the equivalent RE2 hexadecimal syntax. */
        private fun toRe2Syntax(pattern: String): String =
            javaUnicodeEscapes.replace(pattern) { match ->
                "\\x{${match.groupValues[1]}}"
            }
        private val arabicDiacritics = Regex("[\\u064B-\\u065F\\u0670\\u06D6-\\u06ED]")

        /**
         * Invisible BMP formatting characters: the ones a spammer slips between letters to smuggle a
         * blocked word past a keyword filter (ZWSP inside `loan`, ZWJ inside `لغو`, a BOM before
         * `وام`), the bidi controls that Persian traffic also carries legitimately, and soft hyphen.
         *
         * ZWNJ (U+200C) is deliberately NOT in here: it is real Persian orthography, and it is
         * mapped to a space further down - which is the shape every built-in preset was written and
         * tested against. Deleting it would silently change how words match.
         */
        private val invisibleControlChars = Regex(
            "[\\u00AD\\u0600-\\u0605\\u061C\\u06DD\\u070F\\u08E2" +
                "\\u200B\\u200D-\\u200F" +
                "\\u202A-\\u202E\\u2060-\\u2064\\u2066-\\u206F" +
                "\\uFEFF\\uFFF9-\\uFFFB]"
        )

        /**
         * The supplementary-plane controls, kept in their own pattern so the class stays
         * homogeneous: Java's regex engine handles a non-negated class of surrogate-pair code
         * points as whole characters, which is what the `\x{...}` escapes below are for. Unicode tag characters
         * (U+E0020..U+E007F) render a message empty to the reader while still carrying text.
         */
        private val invisibleTagChars = Regex(
            "[\\x{110BD}\\x{110CD}\\x{1BCA0}-\\x{1BCA3}\\x{1D173}-\\x{1D17A}" +
                "\\x{E0001}\\x{E0020}-\\x{E007F}]"
        )

        private fun compiledPattern(patternStr: String, flags: Int): Pattern {
            require(patternStr.length <= MAX_REGEX_PATTERN_LENGTH) {
                "Regex is too long (maximum $MAX_REGEX_PATTERN_LENGTH characters)"
            }
            val cacheKey = "$flags\u0000$patternStr"
            synchronized(compiledPatterns) {
                return compiledPatterns[cacheKey] ?: Pattern.compile(toRe2Syntax(patternStr), flags).also {
                    compiledPatterns[cacheKey] = it
                }
            }
        }

        /**
         * Finds the rules attached to [rawSender].
         *
         * A sender-targeted rule is stored under [normalizeAddress], but the address that arrives can
         * be any equivalent shape of the same number (`+98912…`, `0912…`, `912…`). Falling back to
         * [PhoneNumberKeys.keys] means a rule saved from the participant sheet still matches when the
         * thread later delivers the number in a different notation.
         */
        private fun matchingSenderRules(
            map: Map<String, List<CompiledFilterRule>>,
            rawSender: String,
            normalizedSender: String
        ): List<CompiledFilterRule> {
            if (map.isEmpty()) return emptyList()
            map[normalizedSender]?.let { return it }
            for (key in PhoneNumberKeys.keys(rawSender)) {
                map[key]?.let { return it }
            }
            return emptyList()
        }

        private fun matchesRule(
            compiled: CompiledFilterRule,
            sanitizedSender: String,
            normalizedSender: String,
            body: String
        ): Boolean {
            val rule = compiled.rule
            return try {
                if (rule.category == com.ramesh.sms.data.model.RuleCategory.PROMO_PREFIX) {
                    if (rule.isRegex) {
                        val pattern = compiledPattern(rule.pattern, Pattern.CASE_INSENSITIVE)
                        pattern.matcher(sanitizedSender).find() ||
                            (normalizedSender != sanitizedSender && pattern.matcher(normalizedSender).find())
                    } else {
                        sanitizedSender.contains(rule.pattern, ignoreCase = true) ||
                            normalizedSender.contains(rule.pattern, ignoreCase = true)
                    }
                } else {
                    if (rule.isRegex) {
                        compiledPattern(
                            compiled.normalizedPattern,
                            Pattern.CASE_INSENSITIVE or Pattern.DOTALL
                        ).matcher(body).find()
                    } else {
                        body.contains(compiled.normalizedPattern, ignoreCase = true)
                    }
                }
            } catch (e: Exception) {
                false
            }
        }

        /**
         * The comparison form of a message body or a rule pattern.
         *
         * Only the filter engine may use the result: it is not the text that gets stored or shown,
         * and character offsets do not survive it. Anything that highlights a span inside the
         * message (links, phone numbers, codes) runs on the raw body instead.
         */
        fun normalizePersianText(text: String): String {
            return text
                .replace(invisibleControlChars, "") // filter evasion: zero-width and bidi controls
                .replace(invisibleTagChars, "")     // ... and the invisible tag characters
                .replace('\u064A', '\u06CC') // Arabic Yeh -> Persian Yeh
                .replace('\u0643', '\u06A9') // Arabic Kaf -> Persian Kaf
                .replace('\u200C', ' ')       // ZWNJ -> space for flexible matching
                .replace('\u0649', '\u06CC') // Alef Maksura -> Persian Yeh
                .replace('\u06C0', '\u06C1') // Urdu Heh -> Standard Heh
                .replace("\u0640", "")       // Tatweel / kashida
                .replace(arabicDiacritics, "") // Shadda, fatha, etc. so معظّم == معظم
        }

        fun testPattern(patternStr: String, isRegex: Boolean, sampleText: String): RegexTestResult {
            if (patternStr.isBlank()) {
                return RegexTestResult(isValid = false, isMatch = false, errorMessage = "Pattern cannot be empty")
            }

            if (isRegex && patternStr.length > MAX_REGEX_PATTERN_LENGTH) {
                return RegexTestResult(false, false, errorMessage = "Regex is too long (maximum $MAX_REGEX_PATTERN_LENGTH characters)")
            }
            if (sampleText.length > MAX_REGEX_SAMPLE_LENGTH) {
                return RegexTestResult(false, false, errorMessage = "Sample text is too long (maximum $MAX_REGEX_SAMPLE_LENGTH characters)")
            }

            val normalizedSample = normalizePersianText(sampleText)
            val normalizedPattern = normalizePersianText(patternStr)

            if (!isRegex) {
                val matches = normalizedSample.contains(normalizedPattern, ignoreCase = true)
                val substrings = if (matches) listOf(patternStr) else emptyList()
                return RegexTestResult(isValid = true, isMatch = matches, matchedSubstrings = substrings)
            }

            return try {
                val pattern = Pattern.compile(toRe2Syntax(normalizedPattern), Pattern.CASE_INSENSITIVE or Pattern.DOTALL)
                val matcher = pattern.matcher(normalizedSample)
                val found = mutableListOf<String>()
                while (matcher.find()) {
                    found.add(matcher.group())
                }
                RegexTestResult(
                    isValid = true,
                    isMatch = found.isNotEmpty(),
                    matchedSubstrings = found
                )
            } catch (e: Exception) {
                RegexTestResult(
                    isValid = false,
                    isMatch = false,
                    errorMessage = e.message ?: "Invalid Regular Expression syntax"
                )
            }
        }
    }
}

data class CompiledFilterRule(
    val rule: FilterRule,
    val normalizedPattern: String
)

class PreparedFilterRules(rules: List<FilterRule>) {
    val senderAllow: Map<String, List<CompiledFilterRule>>
    /**
     * Global allowlist rules that outrank a blocked sender: login codes, banking second passwords.
     *
     * A code the account owner asked for is not something a block should swallow, and the block is
     * normally set on a shortcode that also sends adverts.
     */
    val globalAllowOtp: List<CompiledFilterRule>
    /**
     * Global allowlist rules that do *not* outrank a block: service notices such as `مرسوله` or
     * `مهلت استفاده`. These are ordinary words, so letting them run first meant a blocked sender
     * kept alerting whenever its message happened to contain one.
     */
    val globalAllowService: List<CompiledFilterRule>
    val senderBlock: Map<String, List<CompiledFilterRule>>
    val customGlobalBlock: List<CompiledFilterRule>
    val predefinedBlock: List<CompiledFilterRule>

    init {
        val senderAllowMut = LinkedHashMap<String, MutableList<CompiledFilterRule>>()
        val globalAllowOtpMut = mutableListOf<CompiledFilterRule>()
        val globalAllowServiceMut = mutableListOf<CompiledFilterRule>()
        val senderBlockMut = LinkedHashMap<String, MutableList<CompiledFilterRule>>()
        val customGlobalBlockMut = mutableListOf<CompiledFilterRule>()
        val predefinedBlockMut = mutableListOf<CompiledFilterRule>()

        for (rule in rules) {
            if (!rule.isEnabled) continue
            val compiled = CompiledFilterRule(
                rule = rule,
                normalizedPattern = SmsFilterEngine.normalizePersianText(rule.pattern)
            )
            val isAllow = rule.listType == com.ramesh.sms.data.model.RuleListType.ALLOWLIST
            val senderTarget = rule.senderTarget
            if (isAllow) {
                if (!senderTarget.isNullOrBlank()) {
                    val key = SmsFilterEngine.normalizeAddress(senderTarget)
                    senderAllowMut.getOrPut(key) { mutableListOf() }.add(compiled)
                } else if (rule.category == com.ramesh.sms.data.model.RuleCategory.OTP_ALLOWLIST) {
                    globalAllowOtpMut.add(compiled)
                } else {
                    globalAllowServiceMut.add(compiled)
                }
            } else if (!senderTarget.isNullOrBlank()) {
                val key = SmsFilterEngine.normalizeAddress(senderTarget)
                senderBlockMut.getOrPut(key) { mutableListOf() }.add(compiled)
            } else if (!rule.isPredefined) {
                customGlobalBlockMut.add(compiled)
            } else {
                predefinedBlockMut.add(compiled)
            }
        }

        senderAllow = senderAllowMut
        globalAllowOtp = globalAllowOtpMut
        globalAllowService = globalAllowServiceMut
        senderBlock = senderBlockMut
        customGlobalBlock = customGlobalBlockMut
        predefinedBlock = predefinedBlockMut
    }
}
