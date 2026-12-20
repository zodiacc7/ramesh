package com.ramesh.sms

import com.ramesh.sms.data.model.ConversationThread
import com.ramesh.sms.data.model.FilterAction
import com.ramesh.sms.data.model.SenderTab
import com.ramesh.sms.data.util.PhoneNumberKeys
import com.ramesh.sms.data.util.badgeCountForTab
import com.ramesh.sms.data.util.countableThreadsForTab
import com.ramesh.sms.data.util.visibleThreadsForTab
import com.ramesh.sms.ui.components.isThreadInTab
import com.ramesh.sms.data.model.GroupWord
import com.ramesh.sms.data.model.WordScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SenderTabTest {

    private fun dummyThread(
        threadId: Long,
        address: String,
        contactName: String? = null,
        snippet: String = "Hello"
    ) = ConversationThread(
        threadId = threadId,
        address = address,
        contactName = contactName,
        snippet = snippet,
        date = 1000L,
        messageCount = 1,
        unreadCount = 0,
        lastMessageAction = FilterAction.NORMAL
    )

    @Test
    fun isThreadInTabMatchesExactAndCanonicalAddresses() {
        val tab = SenderTab(
            id = 1L,
            name = "Family",
            senderAddresses = setOf(PhoneNumberKeys.canonical("09121234567"))
        )

        val threadPlus = dummyThread(1L, "+989121234567", "Dad")
        val threadZero = dummyThread(2L, "09121234567", "Dad")
        val threadNational = dummyThread(3L, "9121234567", "Dad")
        val threadOther = dummyThread(4L, "09351234567", "Friend")

        assertTrue(isThreadInTab(threadPlus, tab))
        assertTrue(isThreadInTab(threadZero, tab))
        assertTrue(isThreadInTab(threadNational, tab))
        assertFalse(isThreadInTab(threadOther, tab))
    }

    @Test
    fun isThreadInTabMatchesAlphanumericSenders() {
        val tab = SenderTab(
            id = 2L,
            name = "Services",
            senderAddresses = setOf("Digikala", "Snapp")
        )

        val threadDigikala = dummyThread(1L, "Digikala")
        val threadSnapp = dummyThread(2L, "Snapp")
        val threadBank = dummyThread(3L, "BankMellat")

        assertTrue(isThreadInTab(threadDigikala, tab))
        assertTrue(isThreadInTab(threadSnapp, tab))
        assertFalse(isThreadInTab(threadBank, tab))
    }

    @Test
    fun emptyTabMatchesNothing() {
        val emptyTab = SenderTab(id = 3L, name = "Empty", senderAddresses = emptySet())
        val thread = dummyThread(1L, "09121234567", "Mom")
        assertFalse(isThreadInTab(thread, emptyTab))
    }

    @Test
    fun tabFilteringSeparatesDifferentGroups() {
        val familyTab = SenderTab(
            id = 1L,
            name = "Family",
            senderAddresses = setOf(PhoneNumberKeys.canonical("09121111111"), PhoneNumberKeys.canonical("09122222222"))
        )
        val friendsTab = SenderTab(
            id = 2L,
            name = "Friends",
            senderAddresses = setOf(PhoneNumberKeys.canonical("09353333333"))
        )

        val dad = dummyThread(1L, "09121111111", "Dad")
        val mom = dummyThread(2L, "+989122222222", "Mom")
        val friend = dummyThread(3L, "09353333333", "Ali")
        val coworker = dummyThread(4L, "09194444444", "Reza")

        val allThreads = listOf(dad, mom, friend, coworker)

        val familyThreads = allThreads.filter { isThreadInTab(it, familyTab) }
        val friendsThreads = allThreads.filter { isThreadInTab(it, friendsTab) }

        assertEquals(listOf(dad, mom), familyThreads)
        assertEquals(listOf(friend), friendsThreads)
    }

    @Test
    fun tabsSortBySortOrderAscendingThenIdAscending() {
        val tab1 = SenderTab(id = 10L, name = "Tab 10", sortOrder = 2)
        val tab2 = SenderTab(id = 5L, name = "Tab 5", sortOrder = 0)
        val tab3 = SenderTab(id = 7L, name = "Tab 7", sortOrder = 1)
        val tab4 = SenderTab(id = 2L, name = "Tab 2", sortOrder = 1)

        val unsorted = listOf(tab1, tab2, tab3, tab4)
        val sorted = unsorted.sortedWith(compareBy<SenderTab> { it.sortOrder }.thenBy { it.id })

        assertEquals(listOf(tab2, tab4, tab3, tab1), sorted)
    }

    @Test
    fun reorderingTabsUpdatesSortOrderIndices() {
        val tabA = SenderTab(id = 1L, name = "A", sortOrder = 0)
        val tabB = SenderTab(id = 2L, name = "B", sortOrder = 1)
        val tabC = SenderTab(id = 3L, name = "C", sortOrder = 2)

        val initialList = listOf(tabA, tabB, tabC)
        // User moves C to the first position
        val reordered = listOf(tabC, tabA, tabB)
        val updatedWithOrder = reordered.mapIndexed { index, tab -> tab.copy(sortOrder = index) }

        assertEquals(0, updatedWithOrder[0].sortOrder)
        assertEquals("C", updatedWithOrder[0].name)
        assertEquals(1, updatedWithOrder[1].sortOrder)
        assertEquals("A", updatedWithOrder[1].name)
        assertEquals(2, updatedWithOrder[2].sortOrder)
        assertEquals("B", updatedWithOrder[2].name)
    }

    // --- Silent spam badge counting -------------------------------------------------------------
    // Spam never notifies, so a badge that only looked at normal unread messages would stay at zero
    // and the arrival would be invisible. These tests pin the rule that the badge counts the normal
    // unread part plus the spam part exactly once, and that a "not spam" tab counts no spam at all.

    private fun unreadThread(
        threadId: Long,
        address: String,
        unreadCount: Int = 0,
        newSpamCount: Int = 0,
        spamOnly: Boolean = false
    ) = dummyThread(threadId, address).copy(
        unreadCount = unreadCount,
        newSpamCount = newSpamCount,
        spamOnly = spamOnly,
        hasSpam = spamOnly || newSpamCount > 0
    )

    @Test
    fun badgeAddsUnreadMessagesAndUnseenSpam() {
        val threads = listOf(
            unreadThread(1L, "09121234567", unreadCount = 3),
            unreadThread(2L, "09127654321", newSpamCount = 2)
        )

        assertEquals(5, badgeCountForTab(threads, null))
    }

    @Test
    fun aSpamOnlyConversationIsBothCountedAndShownInAll() {
        val spamOnly = unreadThread(1L, "09120000000", newSpamCount = 1, spamOnly = true)

        // The badge, the list and the spam chip have to agree: a number with no row behind it was
        // exactly the bug where the tab said 1 and nothing on screen explained it.
        assertEquals(listOf(spamOnly), visibleThreadsForTab(listOf(spamOnly), null))
        assertEquals(1, badgeCountForTab(listOf(spamOnly), null))
        assertEquals(listOf(spamOnly), countableThreadsForTab(listOf(spamOnly), null))
    }

    @Test
    fun aCustomTabStillDropsSpamOnlyConversations() {
        val spamOnly = unreadThread(1L, "09120000000", newSpamCount = 1, spamOnly = true)
        val tab = SenderTab(
            id = 1L,
            name = "Everything",
            filterMask = SenderTab.MASK_NON_SPAM_ONLY
        )

        // Inside a "not spam" tab such a row would be empty, so it stays out - and it does not
        // count there either. All shows and counts it.
        assertTrue(visibleThreadsForTab(listOf(spamOnly), tab).isEmpty())
        assertEquals(0, badgeCountForTab(listOf(spamOnly), tab))
        assertEquals(1, badgeCountForTab(listOf(spamOnly), null))
    }

    @Test
    fun badgeIgnoresEmptyThreadsAndOtherTabs() {
        val tab = SenderTab(
            id = 1L,
            name = "Work",
            senderAddresses = setOf(PhoneNumberKeys.canonical("09121112222"))
        )
        val inTab = unreadThread(1L, "09121112222", unreadCount = 1)
        val otherTab = unreadThread(2L, "09129998888", newSpamCount = 4)
        val empty = unreadThread(3L, "09121112222").copy(messageCount = 0)

        val threads = listOf(inTab, otherTab, empty)

        assertEquals(1, badgeCountForTab(threads, tab))
        assertEquals(5, badgeCountForTab(threads, null))
    }

    @Test
    fun `one spam arrival counts once, not once per badge`() {
        // The reported bug: a conversation holding normal messages plus one new spam message.
        // The provider stored that spam message unread and the database also flagged it on arrival,
        // so the old badge - `unreadCount + newSpamCount` - said 2 for a single message, and the
        // extra one landed on tabs that never show it.
        val mixed = unreadThread(1L, "09120000000", unreadCount = 1, newSpamCount = 1).copy(
            normalUnreadCount = 0
        )
        val notSpamTab = SenderTab(
            id = 1L,
            name = "Not spam",
            filterMask = SenderTab.MASK_NON_SPAM_ONLY
        )

        // One message, one count - on every tab.
        assertEquals(1, badgeCountForTab(listOf(mixed), null))
        assertEquals(0, badgeCountForTab(listOf(mixed), notSpamTab))
        // The row keeps the arrival visible: the chip shows it, the normal badge does not.
        assertEquals(1, mixed.unseenSpamCount)
        assertEquals(0, mixed.normalUnreadCount)
    }

    @Test
    fun `a normal unread message and a spam arrival are counted once each`() {
        val thread = unreadThread(1L, "09120000000", unreadCount = 2, newSpamCount = 1).copy(
            normalUnreadCount = 2,
            hasSpam = true
        )

        // Two normal unread plus one unopened spam: three, not two plus one counted twice.
        assertEquals(3, badgeCountForTab(listOf(thread), null))
    }

    // --- rule groups (Filter Studio -> Groups) ---

    @Test
    fun groupMatchesKeywordInSavedContactName() {
        val bank = SenderTab(id = 11L, name = "Bank", keywords = setOf("bank"))
        assertTrue(isThreadInTab(dummyThread(1L, "91000123", contactName = "Bank Mellat"), bank))
        assertFalse(isThreadInTab(dummyThread(2L, "09121234567", contactName = "Dad"), bank))
    }

    @Test
    fun groupKeywordIsCaseInsensitiveAndWorksForPersian() {
        val bank = SenderTab(id = 12L, name = "Bank", keywords = setOf("BANK", "بانک"))
        assertTrue(isThreadInTab(dummyThread(1L, "BANK-MELLI", snippet = "hi"), bank))
        assertTrue(isThreadInTab(dummyThread(2L, "91000123", snippet = "بانک سامان: برداشت ۱۰۰"), bank))
    }

    @Test
    fun groupCanMatchOnTheLastMessageAlone() {
        // Most bank senders are short codes nobody has in contacts: the message is all there is.
        val bank = SenderTab(id = 13L, name = "Bank", keywords = setOf("تراکنش"))
        assertTrue(isThreadInTab(dummyThread(1L, "91000123", snippet = "تراکنش شما موفق بود"), bank))
    }

    @Test
    fun groupAndSenderListCombineAsAnd() {
        // A tab with both: it must be this sender *and* say this word, otherwise adding a keyword
        // to an existing tab would silently widen it.
        val tab = SenderTab(
            id = 14L,
            name = "Work",
            senderAddresses = setOf(PhoneNumberKeys.canonical("09121234567")),
            keywords = setOf("project")
        )
        assertTrue(isThreadInTab(dummyThread(1L, "+989121234567", snippet = "Project alpha"), tab))
        assertFalse(isThreadInTab(dummyThread(2L, "+989121234567", snippet = "Lunch?"), tab))
        assertFalse(isThreadInTab(dummyThread(3L, "+989351234567", snippet = "Project beta"), tab))
    }

    @Test
    fun emptyGroupMatchesNothing() {
        val empty = SenderTab(id = 15L, name = "Empty", senderAddresses = emptySet(), keywords = emptySet())
        assertFalse(isThreadInTab(dummyThread(1L, "09121234567", contactName = "Bank X"), empty))
    }

    @Test
    fun ruleGroupAcceptsAnAllowWordAndRefusesADenyWord() {
        val group = com.ramesh.sms.data.model.RuleGroup(
            id = 20L,
            name = "Bank",
            allow = setOf(GroupWord("بانک"), GroupWord("bank")),
            deny = setOf(GroupWord("تبلیغ"))
        )
        assertTrue(group.accepts(contactName = "Bank Melli", address = "1000", snippet = "hello"))
        assertFalse(group.accepts(contactName = "Shop", address = "1000", snippet = "hello"))
        assertFalse(group.accepts(contactName = "Bank", address = "1000", snippet = "تبلیغ بانک"))
    }

    @Test
    fun ruleGroupWithEmptyAllowListAcceptsEverythingButDeny() {
        val group = com.ramesh.sms.data.model.RuleGroup(
            id = 21L,
            name = "Not spam",
            deny = setOf(GroupWord("spam"))
        )
        assertTrue(group.accepts(contactName = "Shop", address = "1000", snippet = "hello"))
        assertFalse(group.accepts(contactName = "Shop", address = "1000", snippet = "SPAM offer"))
    }

    @Test
    fun aTabNarrowedByAGroupOnlyKeepsWhatTheGroupAccepts() {
        val group = com.ramesh.sms.data.model.RuleGroup(
            id = 22L,
            name = "Bank",
            allow = setOf(GroupWord("bank"))
        )
        val tab = SenderTab(id = 23L, name = "Money", groups = listOf(group))
        assertTrue(isThreadInTab(dummyThread(1L, "09121234567", contactName = "Bank X"), tab))
        assertFalse(isThreadInTab(dummyThread(2L, "09121234567", contactName = "Pizza"), tab))
    }

    @Test
    fun aScopedGroupWordOnlyLooksAtItsOwnField() {
        // "بانک" in the message text must not put a conversation into a group that is limited to
        // contact names; the same word in the saved name still does.
        val byContact = com.ramesh.sms.data.model.RuleGroup(
            id = 24L,
            name = "Bank by name",
            allow = setOf(GroupWord("بانک", WordScope.CONTACT))
        )
        assertTrue(byContact.accepts(contactName = "بانک ملی", address = "1000", snippet = "hi"))
        assertFalse(byContact.accepts(contactName = "Shop", address = "1000", snippet = "بانک"))
        assertFalse(byContact.accepts(contactName = null, address = "1000", snippet = "بانک"))

        val byNumber = com.ramesh.sms.data.model.RuleGroup(
            id = 25L,
            name = "Number",
            deny = setOf(GroupWord("9812", WordScope.NUMBER))
        )
        assertFalse(byNumber.accepts(contactName = "Shop", address = "9812345", snippet = "hi"))
        assertTrue(byNumber.accepts(contactName = "Shop", address = "1000", snippet = "9812"))
    }
}
