package com.ramesh.sms.data.repository

import com.ramesh.sms.data.model.ConversationThread
import com.ramesh.sms.data.util.PhoneNumberKeys

/**
 * Combines provider threads that represent the same canonical sender.
 *
 * Empty addresses are deliberately kept independent: they do not identify a sender, so merging
 * them would combine unrelated unresolved conversations into one row.
 */
internal object ConversationMerger {

    fun merge(threads: List<ConversationThread>): List<ConversationThread> {
        if (threads.isEmpty()) return emptyList()

        val groups = LinkedHashMap<String, MutableList<ConversationThread>>()
        val unresolved = ArrayList<ConversationThread>()

        for (thread in threads) {
            val key = PhoneNumberKeys.canonical(thread.address)
            if (key.isBlank()) {
                unresolved += thread
            } else {
                groups.getOrPut(key) { ArrayList() }.add(thread)
            }
        }

        val merged = ArrayList<ConversationThread>(groups.size + unresolved.size)
        for (group in groups.values) {
            merged += if (group.size == 1) group.single() else mergeGroup(group)
        }
        merged += unresolved

        return merged.sortedByDescending { it.date }
    }

    private fun mergeGroup(group: List<ConversationThread>): ConversationThread {
        val newest = group.maxByOrNull { it.date } ?: return group.first()

        return newest.copy(
            // The oldest provider thread keeps the row identity, pin and selection stable.
            threadId = group.minOf { it.threadId },
            messageCount = group.sumOf { it.messageCount },
            unreadCount = group.sumOf { it.unreadCount },
            normalUnreadCount = group.sumOf { it.normalUnreadCount },
            // This counter is already aggregated by canonical address, so summing duplicates it.
            newSpamCount = group.maxOf { it.newSpamCount },
            hasSpam = group.any { it.hasSpam },
            isUnreadSpam = group.any { it.isUnreadSpam },
            spamOnly = group.all { it.spamOnly },
            isPinned = group.any { it.isPinned },
            contactName = newest.contactName ?: group.firstNotNullOfOrNull { it.contactName },
            photoUri = newest.photoUri ?: group.firstNotNullOfOrNull { it.photoUri },
            contactLookupUri = newest.contactLookupUri
                ?: group.firstNotNullOfOrNull { it.contactLookupUri }
        )
    }
}
