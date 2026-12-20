package com.ramesh.sms.data.util

import com.ramesh.sms.data.model.ConversationThread
import com.ramesh.sms.data.model.SenderTab

/**
 * Single source of truth for "does this conversation belong to this tab".
 *
 * The inbox list, the per-tab badge counter and the selection actions all have to agree,
 * otherwise a tab shows rows while its badge stays at zero.
 */
fun threadMatchesTab(thread: ConversationThread, tab: SenderTab): Boolean {
    val hasSenders = tab.senderAddresses.isNotEmpty()
    val hasKeywords = tab.hasKeywords
    val hasGroups = tab.hasGroups
    if (!hasSenders && !hasKeywords && !hasGroups && !tab.hasContentFilter) return false

    if (hasSenders) {
        val canonical = PhoneNumberKeys.canonical(thread.address)
        val inSenders = canonical in tab.senderAddresses ||
            PhoneNumberKeys.keys(thread.address).any { it in tab.senderAddresses }
        if (!inSenders) return false
    }

    // Rule group: any keyword has to appear somewhere the user could recognise the topic by -
    // the saved name, the raw number, or what the last message said.
    if (hasKeywords) {
        val haystack = sequence {
            thread.contactName?.let { yield(it) }
            yield(thread.address)
            yield(thread.snippet)
        }
        val hit = tab.keywords.any { keyword ->
            haystack.any { it.contains(keyword, ignoreCase = true) }
        }
        if (!hit) return false
    }

    // Rule groups picked in the tab editor: each one narrows the tab, like the spam and contact
    // filters below, so two groups together keep only what both accept.
    if (hasGroups) {
        // A "Not" group inverts its verdict: it keeps the conversations the group would reject.
        val passes = tab.groups.all { group ->
            group.accepts(thread.contactName, thread.address, thread.snippet) != (group.id in tab.negatedGroupIds)
        }
        if (!passes) return false
    }

    // Spam state: the two flags cancel each other out (no restriction).
    val wantsSpam = tab.spamOnly && !tab.nonSpamOnly
    val wantsNonSpam = tab.nonSpamOnly && !tab.spamOnly
    val isSpamThread = thread.isLastReceivedSpam
    if (wantsSpam && !isSpamThread) return false
    if (wantsNonSpam && isSpamThread) return false

    // Contact state: same rule.
    val wantsContacts = tab.contactsOnly && !tab.nonContactsOnly
    val wantsNonContacts = tab.nonContactsOnly && !tab.contactsOnly
    if (wantsContacts && !thread.isContact) return false
    if (wantsNonContacts && thread.isContact) return false

    return true
}

/**
 * Threads whose messages the tab badge counts.
 *
 * The badge must include spam: it is filtered silently, without a notification, so the count is
 * the only signal that something arrived. Unlike [visibleThreadsForTab] this keeps spam-only
 * conversations in the "All" tab, which is exactly where the user expects to see the number.
 */
fun countableThreadsForTab(
    threads: List<ConversationThread>,
    tab: SenderTab?
): List<ConversationThread> {
    return threads.filter { thread ->
        if (thread.messageCount <= 0) return@filter false
        tab == null || threadMatchesTab(thread, tab)
    }
}

/**
 * The badge number for a tab: unread messages plus spam arrivals nobody has looked at yet.
 *
 * The two are split, not added twice. [ConversationThread.unreadCount] includes spam messages the
 * provider stored unread, and `newSpamCount` counts those same messages again, so adding the whole
 * unread count to `newSpamCount` made one arrival raise two badges. The parts now come from
 * [ConversationThread.normalUnreadCount] (what survived the filter) and
 * [ConversationThread.unseenSpamCount] (what the filter took), which are disjoint.
 *
 * A "not spam" tab counts only the normal part: the spam message is not a row there, and a badge
 * for content the tab does not show is precisely the complaint that started this.
 */
fun badgeCountForTab(threads: List<ConversationThread>, tab: SenderTab?): Int =
    countableThreadsForTab(threads, tab).sumOf { thread ->
        val wantsNonSpam = tab != null && tab.nonSpamOnly && !tab.spamOnly
        if (wantsNonSpam) {
            thread.normalUnreadCount
        } else {
            thread.normalUnreadCount + thread.unseenSpamCount
        }
    }

/**
 * Threads the inbox would actually show for [tab]; a null tab means the "All" pseudo tab.
 *
 * "All" now keeps spam-only conversations too. Leaving them out made the inbox disagree with its own
 * badge - the number counted a spam arrival that no row ever showed - and a message the user could
 * see in the notification shade looked missing from the list. They arrive flagged (the row carries a
 * spam chip), so nothing is hidden silently. A custom tab still drops them: there they would be an
 * empty row inside a filter that says "not spam".
 */
fun visibleThreadsForTab(
    threads: List<ConversationThread>,
    tab: SenderTab?
): List<ConversationThread> {
    return threads.filter { thread ->
        if (thread.messageCount <= 0) return@filter false
        if (tab == null) {
            true
        } else {
            (tab.spamOnly || !thread.spamOnly) && threadMatchesTab(thread, tab)
        }
    }
}
