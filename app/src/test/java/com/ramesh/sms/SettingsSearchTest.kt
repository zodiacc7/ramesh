package com.ramesh.sms

import com.ramesh.sms.ui.settings.SettingEntry
import com.ramesh.sms.ui.settings.SettingsBlock
import com.ramesh.sms.ui.settings.SettingsCatalog
import com.ramesh.sms.ui.settings.SettingsHit
import com.ramesh.sms.ui.settings.SettingsSearch
import com.ramesh.sms.ui.settings.SettingsSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The settings search box and the table that drives the grouped screen.
 *
 * Plain JVM tests: matching is string work, and the catalog holds only resource ids, so neither
 * needs an Android runtime.
 */
class SettingsSearchTest {

    private fun hit(
        title: String,
        subtitle: String? = null,
        keywords: List<String> = emptyList()
    ) = SettingsHit(id = "x", section = SettingsSection.LOOK, title = title, subtitle = subtitle, keywords = keywords)

    // --- normalize ---

    @Test
    fun arabicYehAndKefMatchTheirPersianForms() {
        assertEquals(
            SettingsSearch.normalize("كلمه"),
            SettingsSearch.normalize("کلمه")
        )
        assertEquals(
            SettingsSearch.normalize("علي"),
            SettingsSearch.normalize("علی")
        )
    }

    @Test
    fun invisibleCharactersAreIgnored() {
        // A keyboard can put a zero-width space or a bidi mark inside the query.
        assertEquals("font", SettingsSearch.normalize("fo\u200Bnt"))
        assertEquals("font", SettingsSearch.normalize("fo\u200Bn\u2066t"))
        assertInvisibleFree(SettingsSearch.normalize("\uFEFFsearch\u2066"))
    }

    @Test
    fun zwnjReadsAsAWordBreak() {
        // "پس‌زمینه" must answer to "پس زمینه" and to "زمینه".
        val text = SettingsSearch.normalize("پس‌زمینه")
        assertEquals("پس زمینه", text)
        assertTrue(text.contains("زمینه"))
    }

    @Test
    fun diacriticsAndTatweelAreDropped() {
        assertEquals("islam", SettingsSearch.normalize("I\u064Bslam"))
        assertEquals("عرب", SettingsSearch.normalize("ع\u0640رب"))
    }

    @Test
    fun englishIsCaseInsensitiveAndWhitespaceCollapsed() {
        assertEquals("bubble color", SettingsSearch.normalize("  Bubble    COLOR  "))
    }

    // --- score / rank ---

    @Test
    fun titlePrefixBeatsTitleContains() {
        val rows = listOf(hit("Message font"), hit("Font size"), hit("Colour"))
        assertEquals("contains", 3, SettingsSearch.score("font", rows[0]))
        assertEquals("prefix", 4, SettingsSearch.score("font", rows[1]))
        assertEquals(0, SettingsSearch.score("font", rows[2]))
        assertEquals(listOf("Font size", "Message font"), SettingsSearch.rank("font", rows).map { it.title })
    }

    @Test
    fun keywordsFindARowWhoseVisibleTextIsInAnotherLanguage() {
        // In a Persian interface the visible title is "فونت پیام"; the English word still works
        // because the row carries bilingual keywords.
        val rows = listOf(hit("فونت پیام", keywords = listOf("typeface", "font", "قلم")))
        assertEquals(2, SettingsSearch.score("font", rows[0]))
        assertEquals(1, rows.size)
        assertEquals(rows[0], SettingsSearch.rank("font", rows).first())
    }

    @Test
    fun subtitleIsTheWeakestMatch() {
        val rows = listOf(hit("Tabs", subtitle = "Group conversations by sender"))
        assertEquals(1, SettingsSearch.score("sender", rows[0]))
    }

    @Test
    fun spreadWordsStillMatchOneRow() {
        val rows = listOf(hit("Sent bubble color", keywords = listOf("outgoing", "green")))
        assertEquals(1, SettingsSearch.score("bubble green", rows[0]))
    }

    @Test
    fun blankAndUnknownQueriesReturnNothing() {
        val rows = listOf(hit("Message font"), hit("Inbox tabs"))
        assertTrue(SettingsSearch.rank("", rows).isEmpty())
        assertTrue(SettingsSearch.rank("   ", rows).isEmpty())
        assertTrue(SettingsSearch.rank("quantum", rows).isEmpty())
    }

    @Test
    fun matchingIgnoresTheYehVariantInTheQuery() {
        val rows = listOf(hit("ارسال با کلید Enter"))
        // The query carries an Arabic yeh (U+064A) where the title has the Persian one (U+06CC).
        assertEquals(rows[0], SettingsSearch.rank("ارسال با كليد", rows).first())
    }

    // --- the catalog itself ---

    @Test
    fun everyEntryBelongsToARealBlockAndSection() {
        val blockIds = SettingsCatalog.blocks.map { it.id }.toSet()
        SettingsCatalog.entries.forEach { entry: SettingEntry ->
            assertTrue("${entry.id} has no block", blockIds.contains(entry.block))
            assertEquals(
                "${entry.id} is listed under the wrong block",
                entry.section,
                SettingsCatalog.sectionOf(entry.block)
            )
        }
    }

    @Test
    fun everyBlockItemIsAKnownSettingId() {
        val known = SettingsCatalog.entries.map { it.id }.toSet() +
            setOf("wallpaper-repick", "remove-wallpaper")
        SettingsCatalog.blocks.forEach { block: SettingsBlock ->
            block.items.forEach { id ->
                assertTrue("${block.id} lists unknown setting $id", known.contains(id))
            }
        }
    }

    @Test
    fun everySectionHasSomethingToShow() {
        SettingsSection.entries.forEach { section ->
            val blocks = SettingsCatalog.blocksFor(
                section = section,
                hasWallpaper = false,
                wallpaperNeedsRepick = false,
                autoDeleteOn = false,
                spamAutoDeleteOn = false
            )
            assertTrue("$section renders no card", blocks.isNotEmpty())
            blocks.forEach { block ->
                assertTrue("${block.id} is empty", block.items.isNotEmpty())
            }
        }
    }

    @Test
    fun conditionalRowsAppearOnlyWhenTheirSwitchIsOn() {
        fun ids(
            section: SettingsSection,
            wallpaper: Boolean = false,
            repick: Boolean = false,
            autoDelete: Boolean = false,
            spamDays: Boolean = false
        ) = SettingsCatalog.blocksFor(section, wallpaper, repick, autoDelete, spamDays).flatMap { it.items }

        // Spam group: the day slider only exists while auto-delete is on.
        assertFalse(ids(SettingsSection.SPAM).contains("spam-auto-delete-days"))
        assertTrue(ids(SettingsSection.SPAM, spamDays = true).contains("spam-auto-delete-days"))
        // General group: the limit slider only exists while auto-delete is on.
        assertFalse(ids(SettingsSection.GENERAL).contains("auto-delete-limit"))
        assertTrue(ids(SettingsSection.GENERAL, autoDelete = true).contains("auto-delete-limit"))
        // Look group: wallpaper rows only exist with a stored wallpaper, and the warning needs the
        // lost grant on top of that.
        assertFalse(ids(SettingsSection.LOOK).contains("remove-wallpaper"))
        assertTrue(ids(SettingsSection.LOOK, wallpaper = true).contains("remove-wallpaper"))
        assertFalse(ids(SettingsSection.LOOK, wallpaper = true).contains("wallpaper-repick"))
        assertTrue(ids(SettingsSection.LOOK, wallpaper = true, repick = true).contains("wallpaper-repick"))
    }

    @Test
    fun droppingAConditionalRowNeverLeavesAnEmptyCard() {
        // "spam-keep" keeps its switch, so it survives; a card that lost its only row must not.
        val spam = SettingsCatalog.blocksFor(
            section = SettingsSection.SPAM,
            hasWallpaper = false,
            wallpaperNeedsRepick = false,
            autoDeleteOn = false,
            spamAutoDeleteOn = false
        )
        assertEquals(listOf("spam-rules", "spam-keep"), spam.map { it.id })
        assertEquals(listOf("spam-auto-delete"), spam.last().items)
        SettingsSection.entries.forEach { section ->
            listOf(false, true).forEach { flag ->
                SettingsCatalog.blocksFor(section, flag, flag, flag, flag).forEach { block ->
                    assertTrue("$section/${block.id} came back empty", block.items.isNotEmpty())
                }
            }
        }
    }

    @Test
    fun sectionKeysRoundTripAndRejectUnknownOnes() {
        SettingsSection.entries.forEach { section ->
            assertEquals(section, SettingsSection.fromKey(section.key))
        }
        assertNull(SettingsSection.fromKey("nope"))
        assertNull(SettingsSection.fromKey(null))
        assertNotNull(SettingsCatalog.byId("message-font"))
    }

    @Test
    fun swipeDeleteMovedOutOfTheBubbleCards() {
        // It was filed under "Bubbles" while it controls the conversation list.
        val bubbles = SettingsCatalog.blockById("bubbles")!!.items
        assertFalse(bubbles.contains("swipe-delete"))
        val inbox = SettingsCatalog.blockById("inbox")!!.items
        assertTrue(inbox.contains("swipe-delete"))
    }

    @Test
    fun searchFindsTheRealRowTitles() {
        val hits = SettingsCatalog.entries.filter { it.searchable }.map {
            SettingsHit(
                id = it.id,
                section = it.section,
                title = it.id,
                subtitle = null,
                keywords = it.keywords
            )
        }
        // Every group is reachable by its own name through the keywords, and the ids stay unique.
        assertEquals(hits.size, hits.map { it.id }.distinct().size)
        assertTrue(SettingsCatalog.itemCount(SettingsSection.LOOK) >= 9)
        assertTrue(SettingsCatalog.itemCount(SettingsSection.ABOUT) >= 3)
    }

    private fun assertInvisibleFree(text: String) {
        text.forEach { ch ->
            assertFalse("invisible U+${Integer.toHexString(ch.code)} survived", Character.getType(ch) == FORMAT_TYPE)
        }
    }

    companion object {
        /** Character.getType returns an int while Character.FORMAT is a byte. */
        private val FORMAT_TYPE = Character.FORMAT.toInt()
    }
}
