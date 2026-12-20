package com.ramesh.sms.data.model

import kotlinx.serialization.Serializable

@Serializable
data class SenderPreference(
    val address: String,
    val displayName: String? = null,
    val defaultAction: FilterAction = FilterAction.NORMAL,
    val customSoundUri: String? = null,
    val isBlocked: Boolean = false,
    val notes: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val preferredSubId: Int = PreferredSimMode.AUTO,
    /** Never blocked, hidden or demoted by any rule. Set from the Whitelist choice. */
    val isWhitelisted: Boolean = false
)
