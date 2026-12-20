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
    val groups: List<RuleGroup> = emptyList()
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
 * A reusable rule group, made in Filter Studio and offered as a filter in the tab editor.
 *
 * A conversation passes when [allow] is empty or any allow word appears in its name, number or
 * last message, and no [deny] word appears there.
 */
@Immutable
data class RuleGroup(
    val id: Long,
    val name: String,
    val allow: Set<String> = emptySet(),
    val deny: Set<String> = emptySet()
) {
    fun accepts(texts: List<String>): Boolean {
        val allowed = allow.isEmpty() || allow.any { word ->
            texts.any { it.contains(word, ignoreCase = true) }
        }
        val denied = deny.any { word -> texts.any { it.contains(word, ignoreCase = true) } }
        return allowed && !denied
    }
}
