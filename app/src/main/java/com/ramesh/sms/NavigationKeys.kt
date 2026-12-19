package com.ramesh.sms

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object ConversationsNav : NavKey

@Serializable
data class ChatNav(
    val threadId: Long,
    val address: String,
    val contactName: String? = null,
    val initialMessageId: Long? = null,
    val initialBody: String? = null
) : NavKey

@Serializable
data object FilterStudioNav : NavKey

@Serializable
data object SettingsNav : NavKey

/**
 * One group inside settings.
 *
 * The group is carried as a string, not as the enum itself: a saved back stack has to survive a
 * group being renamed or removed, and an unknown key simply lands back on the settings home.
 */
@Serializable
data class SettingsGroupNav(
    val group: String,
    val focus: String? = null
) : NavKey

@Serializable
data class ComposeNav(
    val address: String = "",
    val body: String = ""
) : NavKey

@Serializable
data object TestLabNav : NavKey

