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
    if (!hasSenders && !tab.hasContentFilter) return false

    if (hasSenders) {
        val canonical = PhoneNumberKeys.canonical(thread.address)
        val inSenders = canonical in tab.senderAddresses ||
            PhoneNumberKeys.keys(thread.address).any { it in tab.senderAddresses }
        if (!inSenders) return false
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
 * The two are split, not added twice. A spam message the provider left unread is part of
 * [ConversationThread.unreadCount], and adding `newSpamCount` on top of a whole unread count is what
 * made one arrival show up on the "not spam" tab as well as on the spam one: the tab counted a
 * message it does not even list. [ConversationThread.normalUnreadCount] is the part of the unread
 * count the filter kept, so only that part reaches a badge that is not the spam one.
 */
fun badgeCountForTab(threads: List<ConversationThread>, tab: SenderTab?): Int =
    countableThreadsForTab(threads, tab).sumOf { thread ->
        if (tab?.spamOnly == true) {
            // A spam tab shows the filtered messages themselves, so nothing is stripped here.
            thread.unreadCount + thread.unseenSpamCount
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
