package com.ramesh.sms.data.repository

import com.ramesh.sms.data.model.ConversationThread
import com.ramesh.sms.data.model.FilterAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationMergerTest {

    @Test
    fun equivalentIranianNumberThreadsMergeIntoStableConversation() {
        val older = ConversationThread(
            threadId = 20L,
            address = "0912 123 4567",
            contactName = null,
            snippet = "older message",
            date = 100L,
            messageCount = 2,
            unreadCount = 1,
            newSpamCount = 4,
            hasSpam = true,
            normalUnreadCount = 1,
            isPinned = true
        )
        val newest = ConversationThread(
            threadId = 10L,
            address = "+98 912 123 4567",
            contactName = "Ali",
            snippet = "newest message",
            date = 200L,
            messageCount = 3,
            unreadCount = 2,
            newSpamCount = 5,
            hasSpam = false,
            normalUnreadCount = 2,
            lastMessageAction = FilterAction.SPAM,
            newestSpamMessageId = 77L
        )

        val result = ConversationMerger.merge(listOf(older, newest))

        assertEquals(1, result.size)
        val merged = result.single()
        assertEquals(10L, merged.threadId)
        assertEquals("+98 912 123 4567", merged.address)
        assertEquals("Ali", merged.contactName)
        assertEquals("newest message", merged.snippet)
        assertEquals(200L, merged.date)
        assertEquals(5, merged.messageCount)
        assertEquals(3, merged.unreadCount)
        assertEquals(3, merged.normalUnreadCount)
        assertEquals(5, merged.newSpamCount)
        assertTrue(merged.hasSpam)
        assertTrue(merged.isPinned)
        assertEquals(FilterAction.SPAM, merged.lastMessageAction)
        assertEquals(77L, merged.newestSpamMessageId)
    }

    @Test
    fun unresolvedAddressesRemainSeparate() {
        val first = thread(1L, "", 200L)
        val second = thread(2L, "   ", 100L)

        val result = ConversationMerger.merge(listOf(first, second))

        assertEquals(2, result.size)
        assertEquals(listOf(1L, 2L), result.map { it.threadId })
    }

    @Test
    fun unrelatedAddressesNeverMerge() {
        val first = thread(1L, "09121234567", 200L)
        val second = thread(2L, "09129876543", 100L)

        val result = ConversationMerger.merge(listOf(first, second))

        assertEquals(2, result.size)
        assertFalse(result[0].threadId == result[1].threadId)
    }

    private fun thread(id: Long, address: String, date: Long) = ConversationThread(
        threadId = id,
        address = address,
        contactName = null,
        snippet = "message $id",
        date = date,
        messageCount = 1,
        unreadCount = 0
    )
}
