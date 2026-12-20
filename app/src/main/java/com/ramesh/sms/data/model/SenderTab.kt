package com.ramesh.sms.data.model

import androidx.compose.runtime.Immutable

@Immutable
data class SenderTab(
    val id: Long,
    val name: String,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val senderAddresses: Set<String> = emptySet(),
    /**
     * Words that pull a conversation into this tab: a bank name, a service, a keyword. Matched
     * against the sender's saved name, the number and the last message, so a group made of rules
     * keeps working for senders nobody has in their contacts.
     */
    val keywords: Set<String> = emptySet(),
    /** Bit mask built from [MASK_SPAM_ONLY] and friends; 0 means "no extra filter". */
    val filterMask: Int = 0,
    /** Rule groups this tab is narrowed by. All of them have to accept a conversation. */
    val groups: List<RuleGroup> = emptyList(),
    /** Ids from [groups] that are used as a "Not" group: a conversation the group accepts is left out. */
    val negatedGroupIds: Set<Long> = emptySet()
) {
    val spamOnly: Boolean get() = filterMask and MASK_SPAM_ONLY != 0
    val nonSpamOnly: Boolean get() = filterMask and MASK_NON_SPAM_ONLY != 0
    val contactsOnly: Boolean get() = filterMask and MASK_CONTACTS_ONLY != 0
    val nonContactsOnly: Boolean get() = filterMask and MASK_NON_CONTACTS_ONLY != 0

    /** True when the tab narrows the inbox by spam state or contact state, not just senders. */
    val hasContentFilter: Boolean get() = filterMask != 0

    /** A group defined by rules rather than by a fixed list of senders. */
    val hasKeywords: Boolean get() = keywords.isNotEmpty()

    val hasGroups: Boolean get() = groups.isNotEmpty()

    fun withFlag(mask: Int, enabled: Boolean): SenderTab =
        copy(filterMask = if (enabled) filterMask or mask else filterMask and mask.inv())

    companion object {
        const val MASK_SPAM_ONLY = 1
        const val MASK_NON_SPAM_ONLY = 2
        const val MASK_CONTACTS_ONLY = 4
        const val MASK_NON_CONTACTS_ONLY = 8
    }
}

/**
 * Which part of a conversation a group word is looked for in.
 *
 * [ANY] keeps the old behaviour (name, number or last message). The others narrow the word to one
 * field, so a word such as "بانک" can match a sender's saved name without matching every message
 * that happens to mention a bank.
 */
enum class WordScope(val code: String, val label: String) {
    ANY("", "Anywhere"),
    NUMBER("n", "Number"),
    CONTACT("c", "Contact name"),
    MESSAGE("m", "Message text");

    companion object {
        fun fromCode(code: String): WordScope? = entries.firstOrNull { it.code == code }
    }
}

/** One allow or deny entry of a rule group: the text and the field it is looked for in. */
@Immutable
data class GroupWord(val text: String, val scope: WordScope = WordScope.ANY) {
    fun matches(contactName: String?, address: String, snippet: String?): Boolean {
        val fields: List<String> = when (scope) {
            WordScope.ANY -> listOfNotNull(contactName, address, snippet)
            WordScope.NUMBER -> listOf(address)
            WordScope.CONTACT -> listOfNotNull(contactName)
            WordScope.MESSAGE -> listOfNotNull(snippet)
        }
        return fields.any { it.contains(text, ignoreCase = true) }
    }
}

/**
 * A reusable rule group, made in Filter Studio and offered as a filter in the tab editor.
 *
 * A conversation passes when [allow] is empty or any allow word matches, and no [deny] word
 * matches. Each word is checked only in the field its [GroupWord.scope] names.
 */
@Immutable
data class RuleGroup(
    val id: Long,
    val name: String,
    val allow: Set<GroupWord> = emptySet(),
    val deny: Set<GroupWord> = emptySet()
) {
    fun accepts(contactName: String?, address: String, snippet: String?): Boolean {
        val allowed = allow.isEmpty() || allow.any { it.matches(contactName, address, snippet) }
        val denied = deny.any { it.matches(contactName, address, snippet) }
        return allowed && !denied
    }
}
