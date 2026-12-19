package com.ramesh.sms.ui.settings

import com.ramesh.sms.R

/**
 * The top level of the settings screen.
 *
 * The old screen was one long column with eleven headers and forty rows, so finding a setting meant
 * scrolling past everything else. These seven groups are what the home screen shows; each opens its
 * own entry on the back stack, which also means the system back gesture animates out of it.
 *
 * [key] is what travels in the navigation key, so it is a stable string rather than the enum name:
 * a saved back stack must still decode after a rename.
 */
enum class SettingsSection(
    val key: String,
    val titleRes: Int,
    val subRes: Int
) {
    LOOK("look", R.string.settings_group_look, R.string.settings_group_look_sub),
    CHAT("chat", R.string.settings_group_chat, R.string.settings_group_chat_sub),
    INBOX("inbox", R.string.settings_group_inbox, R.string.settings_group_inbox_sub),
    NOTIFY("notify", R.string.settings_group_notify, R.string.settings_group_notify_sub),
    SPAM("spam", R.string.settings_group_spam, R.string.settings_group_spam_sub),
    GENERAL("general", R.string.settings_group_general, R.string.settings_group_general_sub),
    ABOUT("about", R.string.settings_group_about, R.string.settings_group_about_sub);

    companion object {
        fun fromKey(key: String?): SettingsSection? = entries.firstOrNull { it.key == key }
    }
}

/**
 * One card inside a group: a header plus the settings that belong under it.
 *
 * A setting is identified by its [items] id, never by an index, because some ids only exist while a
 * related switch is on (the auto-delete sliders, the "remove wallpaper" row).
 */
data class SettingsBlock(
    val id: String,
    val titleRes: Int,
    val subRes: Int,
    val items: List<String>
)

/**
 * A single row, described by what it is called and what it is grouped under.
 *
 * This table is the only place that knows the whole settings surface: the group screens and the
 * search box both read it, so a new setting only has to be added once to appear in both.
 *
 * [keywords] are deliberate extra words in both languages. Matching happens on the strings the user
 * can actually see, so in a Persian interface typing "font" would otherwise find nothing; the
 * keywords close that gap without resolving the other locale's resources.
 */
data class SettingEntry(
    val id: String,
    val section: SettingsSection,
    val block: String,
    val titleRes: Int,
    val subRes: Int = 0,
    val keywords: List<String> = emptyList(),
    /** False for rows that only exist as a side effect of another one, so search never opens a
     *  group looking for a row that is not there. */
    val searchable: Boolean = true
)

object SettingsCatalog {

    val sections: List<SettingsSection> = SettingsSection.entries

    val entries: List<SettingEntry> = listOf(
        // Look
        SettingEntry(
            "theme-mode", SettingsSection.LOOK, "theme",
            R.string.settings_theme_mode, R.string.settings_theme_mode_sub,
            listOf("dark", "light", "battery", "تم", "تاریک", "روشن", "حالت شب")
        ),
        SettingEntry(
            "accent", SettingsSection.LOOK, "theme",
            R.string.settings_accent, R.string.settings_accent_sub,
            listOf("color", "colour", "teal", "رنگ", "رنگ اصلی")
        ),
        SettingEntry(
            "bubble-style", SettingsSection.LOOK, "bubbles",
            R.string.settings_bubble_style, R.string.settings_bubble_style_sub,
            listOf("squircle", "rounded", "square", "shaped", "حباب", "شکل حباب")
        ),
        SettingEntry(
            "bubble-tail", SettingsSection.LOOK, "bubbles",
            R.string.settings_bubble_tail, R.string.settings_bubble_tail_sub,
            listOf("corner", "point", "دنباله", "زاویه")
        ),
        SettingEntry(
            "sent-color", SettingsSection.LOOK, "bubbles",
            R.string.settings_sent_color, keywords = listOf("outgoing", "green", "رنگ ارسال", "ارسالی")
        ),
        SettingEntry(
            "received-color", SettingsSection.LOOK, "bubbles",
            R.string.settings_received_color, keywords = listOf("incoming", "grey", "رنگ دریافت", "دریافتی")
        ),
        SettingEntry(
            "text-size", SettingsSection.LOOK, "bubbles",
            R.string.settings_text_size, keywords = listOf("font size", "small", "large", "اندازه متن", "بزرگ نمایی")
        ),
        SettingEntry(
            "message-font", SettingsSection.LOOK, "bubbles",
            R.string.settings_message_font, keywords = listOf("typeface", "font", "vazir", "قلم", "فونت")
        ),
        SettingEntry(
            "background", SettingsSection.LOOK, "background",
            R.string.settings_background, keywords = listOf("backdrop", "surface", "پس زمینه", "زمینه")
        ),
        SettingEntry(
            "wallpaper", SettingsSection.LOOK, "background",
            R.string.settings_choose_image, R.string.settings_pick_photo,
            listOf("photo", "image", "picture", "عکس", "تصویر", "والپپر")
        ),

        // Conversation
        SettingEntry(
            "show-photos", SettingsSection.CHAT, "chat",
            R.string.settings_show_photos, R.string.settings_show_photos_sub,
            listOf("avatar", "picture", "عکس مخاطب", "آواتار")
        ),
        SettingEntry(
            "date-dividers", SettingsSection.CHAT, "chat",
            R.string.settings_date_dividers, R.string.settings_date_dividers_sub,
            listOf("separator", "تاریخ", "جداکننده")
        ),
        SettingEntry(
            "enter-sends", SettingsSection.CHAT, "chat",
            R.string.settings_enter_sends, R.string.settings_enter_sends_sub,
            listOf("keyboard", "return", "go", "اینتر", "ارسال با کیبورد")
        ),
        SettingEntry(
            "counter", SettingsSection.CHAT, "chat",
            R.string.settings_counter, R.string.settings_counter_sub,
            listOf("characters", "segments", "count", "شمارنده", "کاراکتر", "سگمنت")
        ),
        SettingEntry(
            "sim-badge", SettingsSection.CHAT, "chat",
            R.string.settings_sim_badge, R.string.settings_sim_badge_sub,
            listOf("dual sim", "slot", "سیم کارت", "نشان سیم")
        ),
        SettingEntry(
            "send-delay", SettingsSection.CHAT, "chat",
            R.string.settings_send_delay, R.string.settings_send_delay_sub,
            listOf("seconds", "wait", "cancel", "تأخیر", "تاخیر", "صبر قبل ارسال")
        ),
        SettingEntry(
            "message-animation", SettingsSection.CHAT, "chat",
            R.string.settings_message_animation, R.string.settings_message_animation_sub,
            listOf("fade", "slide", "pop", "motion", "transition", "انیمیشن", "حرکت", "جابه جایی")
        ),
        SettingEntry(
            "contact-names", SettingsSection.CHAT, "chat",
            R.string.settings_contact_names, R.string.settings_contact_names_sub,
            listOf("name", "phonebook", "address book", "اسم مخاطب", "نام شماره")
        ),
        SettingEntry(
            "date-tap", SettingsSection.CHAT, "dates",
            R.string.settings_date_tap, R.string.settings_date_tap_sub,
            listOf("shamsi", "jalali", "gregorian", "لمس تاریخ", "تقویم")
        ),
        SettingEntry(
            "jalali-scope", SettingsSection.CHAT, "dates",
            R.string.settings_jalali_scope, R.string.settings_jalali_scope_sub,
            listOf("persian calendar", "jalali", "shamsi", "جلالی", "شمسی", "تقویم جلالی")
        ),

        // Inbox
        SettingEntry(
            "tabs", SettingsSection.INBOX, "inbox",
            R.string.settings_tabs, R.string.settings_tabs_sub,
            listOf("categories", "filters", "تب", "برچسب")
        ),
        SettingEntry(
            "sim-filter", SettingsSection.INBOX, "inbox",
            R.string.settings_sim_filter, R.string.settings_sim_filter_sub,
            listOf("dual sim", "SIM1", "SIM2", "فیلتر سیم")
        ),
        SettingEntry(
            "contact-photos", SettingsSection.INBOX, "inbox",
            R.string.settings_contact_photos, R.string.settings_contact_photos_sub,
            listOf("avatar", "picture", "عکس مخاطبین")
        ),
        SettingEntry(
            "show-all-tab", SettingsSection.INBOX, "inbox",
            R.string.settings_show_all_tab, R.string.settings_show_all_tab_sub,
            listOf("all tab", "tabs", "تب همه", "حذف تب")
        ),
        SettingEntry(
            "swipe-delete", SettingsSection.INBOX, "inbox",
            R.string.settings_swipe_delete, R.string.settings_swipe_delete_sub,
            listOf("gesture", "drag", "remove", "کشیدن", "حذف با سوایپ")
        ),

        // Notifications
        SettingEntry(
            "delete-action", SettingsSection.NOTIFY, "notify",
            R.string.settings_delete_action, R.string.settings_delete_action_sub,
            listOf("button", "notification", "دکمه حذف", "اعلان")
        ),
        SettingEntry(
            "copy-codes", SettingsSection.NOTIFY, "notify",
            R.string.settings_copy_codes, R.string.settings_copy_codes_sub,
            listOf("otp", "code", "clipboard", "کد تایید", "کپی کد")
        ),
        SettingEntry(
            "delivery", SettingsSection.NOTIFY, "notify",
            R.string.settings_delivery, R.string.settings_delivery_sub,
            listOf("read receipt", "delivered", "ticks", "گزارش تحویل", "دوتریک")
        ),
        SettingEntry(
            "send-sound", SettingsSection.NOTIFY, "notify",
            R.string.settings_send_sound, R.string.settings_send_sound_sub,
            listOf("tone", "audio", "silent", "صدای ارسال", "بوق")
        ),
        SettingEntry(
            "delivery-sound", SettingsSection.NOTIFY, "notify",
            R.string.settings_delivery_sound, R.string.settings_delivery_sound_sub,
            listOf("tone", "delivered", "report", "صدای تحویل")
        ),
        SettingEntry(
            "lock-screen", SettingsSection.NOTIFY, "notify",
            R.string.settings_lock_screen, R.string.settings_lock_screen_sub,
            listOf("privacy", "hide content", "صفحه قفل", "حریم خصوصی")
        ),

        // Spam
        SettingEntry(
            "filter-studio", SettingsSection.SPAM, "spam-rules",
            R.string.settings_filter_studio, R.string.settings_filter_studio_sub,
            listOf("rules", "blocklist", "allowlist", "keyword", "قانون", "بلاک لیست", "فیلتر")
        ),
        SettingEntry(
            "no-spam-contacts", SettingsSection.SPAM, "spam-rules",
            R.string.settings_no_spam_contacts, R.string.settings_no_spam_contacts_sub,
            listOf("trusted", "address book", "مخاطبین", "اسپم نشدن")
        ),
        SettingEntry(
            "show-new-spam", SettingsSection.SPAM, "spam-rules",
            R.string.settings_new_spam, R.string.settings_new_spam_sub,
            listOf("badge", "count", "اسپم جدید", "نمایش اسپم")
        ),
        SettingEntry(
            "spam-auto-delete", SettingsSection.SPAM, "spam-keep",
            R.string.settings_spam_auto_delete, R.string.settings_spam_auto_delete_sub,
            listOf("purge", "cleanup", "حذف خودکار", "پاکسازی اسپم")
        ),
        SettingEntry(
            "spam-auto-delete-days", SettingsSection.SPAM, "spam-keep",
            R.string.settings_spam_auto_delete_days, searchable = false
        ),

        // General
        SettingEntry(
            "app-language", SettingsSection.GENERAL, "language",
            R.string.settings_app_language, R.string.settings_app_language_sub,
            listOf("persian", "farsi", "english", "زبان", "فارسی")
        ),
        SettingEntry(
            "show-country-code", SettingsSection.GENERAL, "language",
            R.string.settings_show_country_code, R.string.settings_show_country_code_sub,
            listOf("number", "prefix", "+98", "country", "کد کشور", "شماره", "پیش شماره")
        ),
        SettingEntry(
            "auto-delete", SettingsSection.GENERAL, "storage",
            R.string.settings_auto_delete, R.string.settings_auto_delete_sub,
            listOf("cleanup", "limit", "حذف خودکار", "پیام قدیمی")
        ),
        SettingEntry(
            "auto-delete-limit", SettingsSection.GENERAL, "storage",
            R.string.settings_auto_delete_limit, searchable = false
        ),

        // About and tools
        SettingEntry(
            "about", SettingsSection.ABOUT, "about",
            R.string.settings_about_app,
            keywords = listOf("version", "build", "درباره", "نسخه")
        ),
        SettingEntry(
            "crash-log", SettingsSection.ABOUT, "about",
            R.string.settings_crash_log, R.string.settings_crash_log_sub,
            listOf("report", "trace", "گزارش خطا", "کرش")
        ),
        SettingEntry(
            "test-notification", SettingsSection.ABOUT, "tools",
            R.string.settings_test_notification, R.string.settings_test_notification_sub,
            listOf("sound", "debug", "تست اعلان", "نوتیفیکیشن آزمایشی")
        ),
        SettingEntry(
            "restore-look", SettingsSection.ABOUT, "tools",
            R.string.settings_restore_look, R.string.settings_restore_look_sub,
            listOf("default", "reset", "بازگردانی", "پیش فرض")
        )
    )

    /** The cards inside one group, in display order. */
    val blocks: List<SettingsBlock> = listOf(
        SettingsBlock(
            "theme", R.string.settings_theme_header, R.string.settings_theme_sub,
            listOf("theme-mode", "accent", "show-country-code")
        ),
        SettingsBlock(
            "bubbles", R.string.settings_bubbles_header, R.string.settings_bubbles_sub,
            listOf("bubble-style", "bubble-tail", "sent-color", "received-color", "text-size", "message-font")
        ),
        SettingsBlock(
            "background", R.string.settings_background_header, R.string.settings_background_sub,
            listOf("background", "wallpaper", "wallpaper-repick", "remove-wallpaper")
        ),
        SettingsBlock(
            "chat", R.string.settings_chat_header, R.string.settings_chat_sub,
            listOf("show-photos", "date-dividers", "enter-sends", "counter", "contact-names", "sim-badge", "send-delay", "message-animation")
        ),
        SettingsBlock(
            "dates", R.string.settings_dates_header, R.string.settings_dates_sub,
            listOf("date-tap", "jalali-scope")
        ),
        SettingsBlock(
            "inbox", R.string.settings_inbox_header, R.string.settings_inbox_sub,
            listOf("tabs", "show-all-tab", "sim-filter", "contact-photos", "swipe-delete")
        ),
        SettingsBlock(
            "notify", R.string.settings_notifications_header, R.string.settings_notifications_sub,
            listOf("delete-action", "copy-codes", "delivery", "send-sound", "delivery-sound", "lock-screen")
        ),
        SettingsBlock(
            "spam-rules", R.string.settings_spam_rules_header, R.string.settings_spam_rules_sub,
            listOf("filter-studio", "no-spam-contacts", "show-new-spam")
        ),
        SettingsBlock(
            "spam-keep", R.string.settings_spam_keep_header, R.string.settings_spam_keep_sub,
            listOf("spam-auto-delete", "spam-auto-delete-days")
        ),
        SettingsBlock(
            "language", R.string.settings_language_header, R.string.settings_language_sub,
            listOf("app-language")
        ),
        SettingsBlock(
            "storage", R.string.settings_storage_header, R.string.settings_storage_sub,
            listOf("auto-delete", "auto-delete-limit")
        ),
        SettingsBlock(
            "about", R.string.settings_about_header, R.string.settings_about_sub,
            listOf("about", "crash-log")
        ),
        SettingsBlock(
            "tools", R.string.settings_tools_header, R.string.settings_tools_sub,
            listOf("test-notification", "restore-look")
        )
    )

    private val blockById: Map<String, SettingsBlock> = blocks.associateBy { it.id }

    fun byId(id: String): SettingEntry? = entries.firstOrNull { it.id == id }

    fun blockById(id: String): SettingsBlock? = blockById[id]

    fun sectionOf(blockId: String): SettingsSection? =
        entries.firstOrNull { it.block == blockId }?.section

    /**
     * The cards of one group, with the rows that cannot be shown removed.
     *
     * Conditional rows are dropped here rather than inside the row, so a card never ends up holding
     * nothing and the scroll position of a search hit stays correct.
     */
    fun blocksFor(
        section: SettingsSection,
        hasWallpaper: Boolean,
        wallpaperNeedsRepick: Boolean,
        autoDeleteOn: Boolean,
        spamAutoDeleteOn: Boolean
    ): List<SettingsBlock> {
        val keep: (String) -> Boolean = { id ->
            when (id) {
                "wallpaper-repick" -> hasWallpaper && wallpaperNeedsRepick
                "remove-wallpaper" -> hasWallpaper
                "auto-delete-limit" -> autoDeleteOn
                "spam-auto-delete-days" -> spamAutoDeleteOn
                else -> true
            }
        }
        return blocks.filter { block -> sectionOf(block.id) == section }
            .map { block -> block.copy(items = block.items.filter(keep)) }
            .filter { it.items.isNotEmpty() }
    }

    /** How many searchable settings a group holds; shown on its card on the home screen. */
    fun itemCount(section: SettingsSection): Int =
        entries.count { it.section == section && it.searchable }
}

/** A row as search sees it: the strings on screen instead of resource ids. */
data class SettingsHit(
    val id: String,
    val section: SettingsSection,
    val title: String,
    val subtitle: String?,
    val keywords: List<String>
)

/**
 * Text matching for the settings search box.
 *
 * [normalize] is the same kind of tolerance the filter engine grew in 1.2.2: the query comes from a
 * hardware keyboard, so it can carry a zero-width joiner, Persian or Arabic yeh, or diacritics, and
 * none of that should decide whether a setting is found. Matching is also done against both the
 * visible title and the bilingual keywords, because a Persian user may still type the English word
 * they remember from another phone.
 */
object SettingsSearch {

    /** `Character.getType` returns an int while `Character.FORMAT` is a byte. */
    private const val FORMAT_CHARACTER = Character.FORMAT.toInt()

    private val diacriticRanges: List<IntRange> = listOf(0x064B..0x0652, 0x0670..0x0670, 0x0640..0x0640)

    fun normalize(text: String): String {
        val out = StringBuilder(text.length)
        for (ch in text) {
            when {
                ch == '\u064A' -> out.append('\u06CC')      // Arabic yeh -> Persian yeh
                ch == '\u0643' -> out.append('\u06A9')      // Arabic kaf -> Persian keheh
                ch == '\u200C' -> out.append(' ')           // ZWNJ reads as a word break
                diacriticRanges.any { ch.code in it } -> Unit  // diacritics and tatweel
                Character.getType(ch) == FORMAT_CHARACTER -> Unit // ZWSP, RLM, BOM, isolates...
                else -> out.append(ch)
            }
        }
        return out.toString()
            .lowercase(java.util.Locale.ROOT)
            .split(' ')
            .filter { it.isNotBlank() }
            .joinToString(" ")
    }

    /** 4 = the title starts with it, 3 = the title contains it, 2 = a keyword, 1 = the subtitle. */
    fun score(query: String, hit: SettingsHit): Int {
        val q = normalize(query)
        if (q.isBlank()) return 0
        val title = normalize(hit.title)
        if (title.startsWith(q)) return 4
        if (title.contains(q)) return 3
        if (hit.keywords.any { normalize(it).contains(q) }) return 2
        val sub = hit.subtitle?.let { normalize(it) }
        if (sub != null && sub.contains(q)) return 1
        // "bubble color" has no chance as one string, so fall back to every word appearing somewhere.
        val words = q.split(" ").filter { it.length > 1 }
        if (words.size > 1) {
            val hay = buildString {
                append(title).append(' ')
                hit.keywords.forEach { append(normalize(it)).append(' ') }
                hit.subtitle?.let { append(normalize(it)) }
            }
            if (words.all { hay.contains(it) }) return 1
        }
        return 0
    }

    fun rank(query: String, hits: List<SettingsHit>): List<SettingsHit> =
        hits.map { it to score(query, it) }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<SettingsHit, Int>> { it.second }
                .thenBy { normalize(it.first.title) })
            .map { it.first }
}
