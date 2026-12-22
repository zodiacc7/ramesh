package com.ramesh.sms.data.repository

import com.ramesh.sms.data.util.PhoneNumberKeys

internal data class LatestSms(val date: Long, val body: String)

internal class LatestSmsIndex(threadAddresses: Map<Long, String>) {
    private val threadIdsByAddress: Map<String, List<Long>> = threadAddresses.entries
        .filter { it.value.isNotBlank() }
        .groupBy { PhoneNumberKeys.canonical(it.value) }
        .filterKeys { it.isNotBlank() }
        .mapValues { (_, entries) -> entries.map { it.key } }

    private val latestByAddress = HashMap<String, LatestSms>()

    val isComplete: Boolean
        get() = latestByAddress.size == threadIdsByAddress.size

    fun consider(address: String?, date: Long, body: String) {
        if (address.isNullOrBlank()) return
        val key = PhoneNumberKeys.canonical(address)
        if (key !in threadIdsByAddress) return
        val current = latestByAddress[key]
        if (current == null || date > current.date) {
            latestByAddress[key] = LatestSms(date, body)
        }
    }

    fun result(): Map<Long, LatestSms> = buildMap {
        for ((address, threadIds) in threadIdsByAddress) {
            val latest = latestByAddress[address] ?: continue
            threadIds.forEach { threadId -> put(threadId, latest) }
        }
    }
}
