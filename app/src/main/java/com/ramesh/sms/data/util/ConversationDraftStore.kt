package com.ramesh.sms.data.util

import android.content.Context

/** Local per-conversation composer drafts; these are not SMS provider messages. */
class ConversationDraftStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "conversation_drafts",
        Context.MODE_PRIVATE
    )

    fun get(address: String): String {
        val key = keyFor(address) ?: return ""
        return preferences.getString(key, "").orEmpty()
    }

    fun save(address: String, text: String) {
        val key = keyFor(address) ?: return
        if (text.isBlank()) clearKey(key)
        else preferences.edit().putString(key, text).apply()
    }

    fun clear(address: String) {
        keyFor(address)?.let(::clearKey)
    }

    private fun clearKey(key: String) {
        preferences.edit().remove(key).apply()
    }

    private fun keyFor(address: String): String? {
        val canonical = PhoneNumberKeys.canonical(address).ifBlank { address.trim().lowercase() }
        return canonical.takeIf { it.isNotBlank() }?.let { "draft:$it" }
    }
}
