package com.ramesh.sms.data.repository

import android.app.PendingIntent
import android.app.role.RoleManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.util.Log
import com.ramesh.sms.data.db.RameshDatabaseHelper
import com.ramesh.sms.data.db.SpamMetaWrite
import com.ramesh.sms.data.model.ConversationThread
import com.ramesh.sms.data.model.FilterAction
import com.ramesh.sms.data.model.GroupWord
import com.ramesh.sms.data.model.PreferredSimMode
import com.ramesh.sms.data.model.SearchMessageResult
import com.ramesh.sms.data.model.SenderPreference
import com.ramesh.sms.data.model.RuleGroup
import com.ramesh.sms.data.model.SenderTab
import com.ramesh.sms.data.model.SmsMessage
import com.ramesh.sms.data.telephony.SimRepository
import com.ramesh.sms.data.util.AppPreferences
import com.ramesh.sms.data.util.PhoneNumberKeys
import com.ramesh.sms.data.util.SmsReactionParser
import com.ramesh.sms.data.util.foldSmsReactions
import com.ramesh.sms.data.util.UserPreferences
import com.ramesh.sms.engine.FilterRulesCache
import com.ramesh.sms.engine.IncomingSmsPolicy
import com.ramesh.sms.engine.NotificationHelper
import com.ramesh.sms.engine.SmsFilterEngine
import com.ramesh.sms.receiver.SmsSendTracker
import com.ramesh.sms.receiver.SmsSentReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong

private const val TAG = "SmsRepository"

class SmsRepository(
    private val context: Context,
    private val userPreferences: UserPreferences = AppPreferences(context)
) {

    private val dbHelper = RameshDatabaseHelper.getInstance(context)

    fun isDefaultSmsApp(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null &&
                roleManager.isRoleAvailable(RoleManager.ROLE_SMS) &&
                roleManager.isRoleHeld(RoleManager.ROLE_SMS)
            ) {
                return true
            }
        }
        return try {
            Telephony.Sms.getDefaultSmsPackage(context) == context.packageName
        } catch (_: Exception) {
            false
        }
    }

    val simRepository = SimRepository(context)

    fun putDefaultSmsSubscription(values: ContentValues, subscriptionId: Int? = null) {
        val subId = if (subscriptionId != null && subscriptionId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            subscriptionId
        } else {
            defaultSmsSubscriptionId()
        }
        if (subId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            values.put(Telephony.Sms.SUBSCRIPTION_ID, subId)
        }
    }

    private fun defaultSmsSubscriptionId(): Int = simRepository.getDefaultSmsSubscriptionId()

    private fun smsManager(subscriptionId: Int? = null): SmsManager {
        val defaultManager = context.getSystemService(SmsManager::class.java)
            ?: SmsManager.getDefault()
        val subId = if (subscriptionId != null && subscriptionId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            subscriptionId
        } else {
            defaultSmsSubscriptionId()
        }
        if (subId == SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            return defaultManager
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            defaultManager.createForSubscriptionId(subId)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getSmsManagerForSubscriptionId(subId)
        }
    }

    suspend fun getCachedThreads(): List<ConversationThread> =
        dbHelper.getCachedThreads().filterNot { thread ->
            IncomingSmsPolicy.isGhostConversation(thread.address, thread.snippet)
        }

    suspend fun saveCachedThreads(threads: List<ConversationThread>) =
        dbHelper.replaceCachedThreads(threads)

    /**
     * Reads the inbox from the telephony provider.
     *
     * Filter decisions reached for messages seen for the first time are returned as
     * [ThreadsLoadResult.pendingSpamMarks] rather than written here. A write during the read used
     * to emit `spamMetaChanged`, which cancelled the very reload that produced it and left the UI
     * on the previous list.
     */
    suspend fun loadThreads(): ThreadsLoadResult = withContext(Dispatchers.IO) {
        try {
            val threadRows = readThreadRows()
                ?: return@withContext ThreadsLoadResult(getCachedThreads(), emptyList())
            if (threadRows.isEmpty()) {
                dbHelper.replaceCachedThreads(emptyList())
                return@withContext ThreadsLoadResult(emptyList(), emptyList())
            }

            val threadIds = threadRows.mapTo(LinkedHashSet(threadRows.size)) { it.threadId }
            val canonicalAddresses = loadCanonicalAddressMap()
            val contactDetails = loadContactDetailMap()
            val contactNames = contactDetails.mapValues { it.value.name }

            val addresses = HashMap<Long, String>(threadRows.size)
            val contactState = HashMap<Long, Boolean>(threadRows.size)
            for (row in threadRows) {
                val address = resolveRecipientAddress(row.recipientIds, canonicalAddresses)
                val contactName = PhoneNumberKeys.lookupValue(contactDetails, address)?.name
                    ?: PhoneNumberKeys.lookup(contactNames, address)
                addresses[row.threadId] = address
                contactState[row.threadId] = !contactName.isNullOrBlank()
            }

            val unread = readUnreadSnapshot()
            val latestInbox = readLatestInboxMessages(threadIds)
            val latestSms = readLatestSms(threadIds, addresses)
            val threadSubIds = readThreadSubIds(threadIds)

            val metaIds = LinkedHashSet<Long>(threadIds.size * 2)
            latestInbox.values.forEach { metaIds.add(it.messageId) }
            unread.latestUnreadByThread.values.forEach { metaIds.add(it.messageId) }
            val spamMetaMap = dbHelper.getSpamMetaMapForIds(metaIds)
            // Spam is silent and stored read, so it never shows in a thread's unread count. The
            // badges read this map to prove that a spam message arrived without a notification.
            val newSpamByAddress = dbHelper.getNewSpamCounts()

            // The cached rules and sender preferences are served from memory by FilterRulesCache,
            // so they are always available - a sender blocked a second ago must win over a stale
            // verdict stored for this message.
            val cache = FilterRulesCache.getInstance(dbHelper)
            val evaluator = InboxActionEvaluator(
                storedMeta = spamMetaMap,
                senderPreferences = cache.senderPreferences(),
                preparedRules = cache.preparedRules(),
                noSpamForContacts = userPreferences.noSpamForContacts,
                normalizeAddress = { dbHelper.normalizeAddress(it) }
            )

            val addresses = HashMap<Long, String>(threadRows.size)
            val contactState = HashMap<Long, Boolean>(threadRows.size)
            for (row in threadRows) {
                val address = resolveRecipientAddress(row.recipientIds, canonicalAddresses)
                val contactName = PhoneNumberKeys.lookupValue(contactDetails, address)?.name
                    ?: PhoneNumberKeys.lookup(contactNames, address)
                addresses[row.threadId] = address
                contactState[row.threadId] = !contactName.isNullOrBlank()
            }

            // The verdict on the newest message of every conversation drives the row.
            val lastActionByThread = HashMap<Long, FilterAction>(threadRows.size)
            for (row in threadRows) {
                val lastInbox = latestInbox[row.threadId] ?: continue
                lastActionByThread[row.threadId] = evaluator.actionFor(
                    messageId = lastInbox.messageId,
                    address = addresses.getValue(row.threadId),
                    body = lastInbox.body,
                    isContact = contactState.getValue(row.threadId)
                )
            }

            // A conversation whose newest message is spam may be spam-only. One batched query for
            // all of them replaces the old one-query-per-conversation check (an N+1 that ran on
            // every refresh).
            val spamCandidates = lastActionByThread.filterValues { it == FilterAction.SPAM }.keys
            val spamOnly = if (spamCandidates.isEmpty()) {
                emptySet()
            } else {
                spamOnlyThreads(readInboxRowsForThreads(spamCandidates)) { inboxRow ->
                    val threadId = inboxRow.threadId
                    evaluator.actionFor(
                        messageId = inboxRow.messageId,
                        address = addresses[threadId] ?: "",
                        body = inboxRow.body,
                        isContact = contactState[threadId] ?: false
                    )
                }
            }

            val threads = ArrayList<ConversationThread>(threadRows.size)
            for (row in threadRows) {
                val threadId = row.threadId
                val address = addresses.getValue(threadId)
                val isContact = contactState.getValue(threadId)

                // A conversation that only ever received spam has nothing to show.
                if (IncomingSmsPolicy.isGhostConversation(address, row.snippet)) {
                    continue
                }

                val contactDetail = PhoneNumberKeys.lookupValue(contactDetails, address)
                val unreadCount = unread.countFor(threadId)
                val lastInbox = latestInbox[threadId]
                val lastMessageAction = lastActionByThread[threadId] ?: FilterAction.NORMAL
                val isUnreadSpam = unreadCount > 0 && unread.latestFor(threadId)?.let { latest ->
                    evaluator.actionFor(
                        messageId = latest.messageId,
                        address = address,
                        body = latest.body,
                        isContact = isContact
                    ) == FilterAction.SPAM
                } == true
                // Unread spam is not an unread normal message. The provider's `read` flag says
                // nothing about the filter's verdict, so a spam message that reached the inbox
                // unread used to be counted by the "not spam" tab badge as well as by the spam
                // chip. Resolve the verdict of each unread message and let the normal count skip
                // the ones the filter took.
                val unreadRows = unread.rowsFor(threadId)
                // `unreadCount` stays whole: the row needs to know how much of it is spam so the
                // chip and the normal badge can split it instead of both claiming the same message.
                val nonSpamUnreadCount = if (unreadRows.isEmpty()) {
                    if (isUnreadSpam) 0 else unreadCount
                } else {
                    countNonSpamUnread(unreadRows) { candidate ->
                        evaluator.actionFor(
                            messageId = candidate.messageId,
                            address = address,
                            body = candidate.body,
                            isContact = isContact
                        ) == FilterAction.SPAM
                    }
                }

                threads.add(
                    ConversationThread(
                        threadId = threadId,
                        address = address,
                        contactName = contactDetail?.name
                            ?: PhoneNumberKeys.lookup(contactNames, address),
                        snippet = inboxSnippet(latestSms[row.threadId]?.body ?: row.snippet, lastInbox?.body),
                        date = latestSms[row.threadId]?.date ?: row.date,
                        messageCount = row.messageCount,
                        unreadCount = unreadCount,
                        normalUnreadCount = nonSpamUnreadCount,
                        newSpamCount = newSpamByAddress[PhoneNumberKeys.canonical(address)] ?: 0,
                        hasSpam = lastMessageAction == FilterAction.SPAM || isUnreadSpam,
                        spamOnly = threadId in spamOnly,
                        isUnreadSpam = isUnreadSpam,
                        lastMessageAction = lastMessageAction,
                        newestSpamMessageId = if (lastMessageAction == FilterAction.SPAM) {
                            lastInbox?.messageId
                        } else {
                            null
                        },
                        subId = threadSubIds[threadId] ?: SubscriptionManager.INVALID_SUBSCRIPTION_ID,
                        photoUri = contactDetail?.photoUri,
                        contactLookupUri = contactDetail?.lookupUri
                    )
                )
            }

            val listed = mergeSameNumberThreads(threads)
            dbHelper.replaceCachedThreads(listed)
            ThreadsLoadResult(
                threads = listed,
                pendingSpamMarks = evaluator.pendingMarks.toList()
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error reading threads", e)
            // Keep the last good snapshot on screen instead of an empty inbox.
            ThreadsLoadResult(getCachedThreads(), emptyList())
        }
    }

    /**
     * Every provider thread of the same phone number. `09123456789` and `989123456789` are one
     * contact, but the provider can keep them as two threads; the list and the chat treat them as one.
     */
    private fun sameNumberThreadIds(threadId: Long, address: String): List<Long> {
        if (address.isBlank()) return listOf(threadId)
        val target = PhoneNumberKeys.canonical(address)
        val fromRows = readThreadRows()?.let { rows ->
            val canonicalAddresses = loadCanonicalAddressMap()
            rows.filter {
                PhoneNumberKeys.canonical(resolveRecipientAddress(it.recipientIds, canonicalAddresses)) == target
            }.map { it.threadId }
        }.orEmpty()
        // Every thread that actually holds a message from this number, even when the conversation
        // list does not list it (the list is the less reliable of the two).
        val fromMessages = threadIdsHoldingNumber(address)
        return (fromRows + fromMessages + threadId).filter { it > 0L }.distinct()
    }

    /** Thread ids of every SMS whose address is one of this number's variants. */
    private fun threadIdsHoldingNumber(address: String): List<Long> {
        val variants = numberAddressVariants(address)
        if (variants.isEmpty()) return emptyList()
        val ids = LinkedHashSet<Long>()
        try {
            val (sql, args) = numberSelection(variants, address)
            val target = PhoneNumberKeys.canonical(address)
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms.THREAD_ID, Telephony.Sms.ADDRESS),
                sql,
                args.toTypedArray(),
                null
            )?.use { c ->
                val idx = c.getColumnIndexOrThrow(Telephony.Sms.THREAD_ID)
                val addrIdx = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                while (c.moveToNext()) {
                    if (PhoneNumberKeys.canonical(c.getString(addrIdx) ?: "") == target) ids.add(c.getLong(idx))
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not list threads for a number", e)
        }
        return ids.toList()
    }

    /**
     * Provider selection for one number: its exact written forms, plus (for Iranian mobiles) any
     * address whose digits end with the same national number, however it is spaced or dashed.
     * Callers re-check each row with [PhoneNumberKeys.canonical].
     */
    private fun numberSelection(variants: List<String>, address: String): Pair<String, List<String>> {
        val inClause = variants.joinToString(",") { "?" }
        val digits = PhoneNumberKeys.digitsOnly(address)
        val national = when {
            digits.startsWith("98") && digits.length > 10 -> digits.substring(2)
            digits.startsWith("0") && digits.length > 10 -> digits.substring(1)
            else -> digits
        }
        if (national.length != 10 || !national.startsWith("9")) {
            return "${Telephony.Sms.ADDRESS} IN ($inClause)" to variants
        }
        val stripped = "REPLACE(REPLACE(REPLACE(REPLACE(${Telephony.Sms.ADDRESS}, ' ', ''), '-', ''), '(', ''), ')', '')"
        return "(${Telephony.Sms.ADDRESS} IN ($inClause) OR $stripped LIKE ?)" to (variants + "%$national")
    }

    /**
     * The exact ways one number is written in the provider: `09…`, `989…`, `+989…`, `9…`, plus the
     * raw address. Only Iranian mobiles are expanded, so a foreign number that shares its last
     * digits is never pulled in.
     */
    private fun numberAddressVariants(address: String): List<String> {
        if (address.isBlank()) return emptyList()
        val digits = PhoneNumberKeys.digitsOnly(address)
        val national = when {
            digits.startsWith("98") && digits.length > 10 -> digits.substring(2)
            digits.startsWith("0") && digits.length > 10 -> digits.substring(1)
            else -> digits
        }
        val variants = LinkedHashSet<String>()
        variants.add(address.trim())
        if (digits.isNotEmpty()) variants.add(digits)
        if (national.length == 10 && national.startsWith("9")) {
            variants.add(national)
            variants.add("0$national")
            variants.add("98$national")
            variants.add("+98$national")
        }
        return variants.toList()
    }

    /**
     * Shows one row per phone number. The newest thread stands for the group; counts and flags are
     * combined so nothing from the other thread is lost.
     */
    private fun mergeSameNumberThreads(threads: List<ConversationThread>): List<ConversationThread> {
        val groups = threads.groupBy { PhoneNumberKeys.canonical(it.address) }
        if (groups.size == threads.size) return threads.sortedByDescending { it.date }
        return groups.values.map { group ->
            if (group.size == 1) return@map group.single()
            val newest = group.maxByOrNull { it.date } ?: group.first()
            // The oldest thread id names the row: it does not change when a new message lands in
            // another thread of the same number, so the row's pin and selection stay put.
            newest.copy(
                threadId = group.minOf { it.threadId },
                messageCount = group.sumOf { it.messageCount },
                unreadCount = group.sumOf { it.unreadCount },
                normalUnreadCount = group.sumOf { it.normalUnreadCount },
                newSpamCount = group.maxOf { it.newSpamCount },
                hasSpam = group.any { it.hasSpam },
                isUnreadSpam = group.any { it.isUnreadSpam },
                spamOnly = group.all { it.spamOnly },
                isPinned = group.any { it.isPinned },
                contactName = newest.contactName ?: group.firstNotNullOfOrNull { it.contactName },
                photoUri = newest.photoUri ?: group.firstNotNullOfOrNull { it.photoUri },
                contactLookupUri = newest.contactLookupUri ?: group.firstNotNullOfOrNull { it.contactLookupUri }
            )
        }.sortedByDescending { it.date }
    }

    /**
     * Reads the thread list from the provider, newest first.
     *
     * Returns null when the cursor could not be opened (no permission, provider unavailable), which
     * the caller must not confuse with an empty inbox: writing that empty list into the cache would
     * wipe the snapshot the UI paints on the next launch.
     */
    private fun readThreadRows(): List<ThreadProviderRow>? {
        val uri = Telephony.Threads.CONTENT_URI.buildUpon()
            .appendQueryParameter("simple", "true")
            .build()
        val projection = arrayOf(
            Telephony.Threads._ID,
            Telephony.Threads.DATE,
            Telephony.Threads.MESSAGE_COUNT,
            Telephony.Threads.RECIPIENT_IDS,
            Telephony.Threads.SNIPPET,
            Telephony.Threads.READ
        )
        val rows = ArrayList<ThreadProviderRow>()
        val cursor = context.contentResolver.query(
            uri,
            projection,
            null, null,
            "${Telephony.Threads.DATE} DESC"
        ) ?: return null
        cursor.use {
            val idIdx = it.getColumnIndexOrThrow(Telephony.Threads._ID)
            val dateIdx = it.getColumnIndexOrThrow(Telephony.Threads.DATE)
            val msgCountIdx = it.getColumnIndexOrThrow(Telephony.Threads.MESSAGE_COUNT)
            val recipientIdsIdx = it.getColumnIndexOrThrow(Telephony.Threads.RECIPIENT_IDS)
            val snippetIdx = it.getColumnIndexOrThrow(Telephony.Threads.SNIPPET)
            val readIdx = it.getColumnIndexOrThrow(Telephony.Threads.READ)
            while (it.moveToNext()) {
                rows.add(
                    ThreadProviderRow(
                        threadId = it.getLong(idIdx),
                        date = it.getLong(dateIdx),
                        messageCount = it.getInt(msgCountIdx),
                        recipientIds = it.getString(recipientIdsIdx) ?: "",
                        snippet = it.getString(snippetIdx) ?: "",
                        read = it.getInt(readIdx) == 1
                    )
                )
            }
        }
        return rows
    }

    /** Unread counters, from one query over the unread inbox, newest first. */
    private fun readUnreadSnapshot(): UnreadSnapshot {
        val rows = ArrayList<InboxRow>()
        try {
            val cursor = context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(Telephony.Sms._ID, Telephony.Sms.THREAD_ID, Telephony.Sms.BODY),
                "${Telephony.Sms.READ} = 0",
                null,
                "${Telephony.Sms.DATE} DESC"
            ) ?: return buildUnreadSnapshot(emptyList())
            cursor.use {
                val idIdx = it.getColumnIndexOrThrow(Telephony.Sms._ID)
                val threadIdx = it.getColumnIndexOrThrow(Telephony.Sms.THREAD_ID)
                val bodyIdx = it.getColumnIndexOrThrow(Telephony.Sms.BODY)
                while (it.moveToNext()) {
                    rows.add(
                        InboxRow(
                            messageId = it.getLong(idIdx),
                            threadId = it.getLong(threadIdx),
                            body = it.getString(bodyIdx) ?: ""
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error querying unread batch", e)
        }
        // The snapshot also groups the rows per conversation: every unread message needs its own
        // filter verdict, because one conversation can hold spam and ordinary messages at once.
        return buildUnreadSnapshot(rows)
    }

    /** The newest received message of every thread, newest first, in one query. */
    private fun readLatestInboxMessages(threadIds: Set<Long>): Map<Long, InboxRow> {
        if (threadIds.isEmpty()) return emptyMap()
        val rows = ArrayList<InboxRow>()
        val remaining = threadIds.toMutableSet()
        try {
            val cursor = context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(Telephony.Sms._ID, Telephony.Sms.THREAD_ID, Telephony.Sms.BODY),
                null,
                null,
                "${Telephony.Sms.DATE} DESC"
            ) ?: return emptyMap()
            cursor.use {
                val idIdx = it.getColumnIndexOrThrow(Telephony.Sms._ID)
                val threadIdx = it.getColumnIndexOrThrow(Telephony.Sms.THREAD_ID)
                val bodyIdx = it.getColumnIndexOrThrow(Telephony.Sms.BODY)
                // Stops as soon as every conversation has its newest message.
                while (it.moveToNext() && remaining.isNotEmpty()) {
                    val threadId = it.getLong(threadIdx)
                    if (remaining.remove(threadId)) {
                        rows.add(
                            InboxRow(
                                messageId = it.getLong(idIdx),
                                threadId = threadId,
                                body = it.getString(bodyIdx) ?: ""
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error querying latest inbox batch", e)
        }
        return latestInboxByThread(rows)
    }

    /**
     * The newest SMS (date and text) of every conversation, in one provider query.
     *
     * The row shows the same message the chat shows. The provider's thread record can hold an older
     * date and preview (for example after a message is removed or when the number is split across
     * two threads), so the list would show a different last message. Threads with no SMS keep the
     * provider's values.
     */
    private fun readLatestSms(
        threadIds: Set<Long>,
        threadAddresses: Map<Long, String>
    ): Map<Long, LatestSms> {
        if (threadIds.isEmpty()) return emptyMap()

        val index = LatestSmsIndex(threadAddresses)
        val fallbackThreadIds = threadIds.filterTo(LinkedHashSet()) {
            threadAddresses[it].isNullOrBlank()
        }
        val fallback = HashMap<Long, LatestSms>(fallbackThreadIds.size)

        try {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(
                    Telephony.Sms.THREAD_ID,
                    Telephony.Sms.ADDRESS,
                    Telephony.Sms.DATE,
                    Telephony.Sms.BODY
                ),
                null,
                null,
                "${Telephony.Sms.DATE} DESC"
            )?.use { c ->
                val threadIdx = c.getColumnIndexOrThrow(Telephony.Sms.THREAD_ID)
                val addressIdx = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val dateIdx = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
                val bodyIdx = c.getColumnIndexOrThrow(Telephony.Sms.BODY)

                while (c.moveToNext() && (!index.isComplete || fallbackThreadIds.isNotEmpty())) {
                    val threadId = c.getLong(threadIdx)
                    val date = c.getLong(dateIdx)
                    val body = c.getString(bodyIdx) ?: ""
                    val address = if (c.isNull(addressIdx)) null else c.getString(addressIdx)

                    index.consider(address, date, body)
                    if (threadId in fallbackThreadIds) {
                        fallback[threadId] = LatestSms(date, body)
                        fallbackThreadIds.remove(threadId)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error reading latest messages", e)
        }

        return fallback + index.result()
    }

    /** The subscription every thread was last delivered on, in one query. */
    private fun readThreadSubIds(threadIds: Set<Long>): Map<Long, Int> {
        if (threadIds.isEmpty()) return emptyMap()
        val result = HashMap<Long, Int>(threadIds.size)
        val remaining = threadIds.toMutableSet()
        try {
            val cursor = context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms.THREAD_ID, Telephony.Sms.SUBSCRIPTION_ID),
                null,
                null,
                "${Telephony.Sms.DATE} DESC"
            ) ?: return emptyMap()
            cursor.use {
                val threadIdx = it.getColumnIndexOrThrow(Telephony.Sms.THREAD_ID)
                val subIdx = it.getColumnIndex(Telephony.Sms.SUBSCRIPTION_ID)
                while (it.moveToNext() && remaining.isNotEmpty()) {
                    val threadId = it.getLong(threadIdx)
                    if (remaining.remove(threadId)) {
                        result[threadId] = if (subIdx >= 0 && !it.isNull(subIdx)) {
                            it.getInt(subIdx)
                        } else {
                            SubscriptionManager.INVALID_SUBSCRIPTION_ID
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error querying thread SIM subscriptions", e)
        }
        return result
    }

    /**
     * Every received message of [threadIds], in one batched query.
     *
     * Replaces the old `THREAD_ID = ?` query that ran once per conversation to decide whether a
     * conversation was spam-only. The `IN (...)` list is chunked because SQLite refuses statements
     * with more than ~999 bound arguments.
     */
    private fun readInboxRowsForThreads(threadIds: Collection<Long>): List<InboxRow> {
        if (threadIds.isEmpty()) return emptyList()
        val rows = ArrayList<InboxRow>()
        for (chunk in threadIds.distinct().chunked(SQLITE_IN_CHUNK_SIZE)) {
            val placeholders = chunk.joinToString(",") { "?" }
            try {
                val cursor = context.contentResolver.query(
                    Telephony.Sms.Inbox.CONTENT_URI,
                    arrayOf(Telephony.Sms._ID, Telephony.Sms.THREAD_ID, Telephony.Sms.BODY),
                    "${Telephony.Sms.THREAD_ID} IN ($placeholders)",
                    chunk.map { it.toString() }.toTypedArray(),
                    null
                ) ?: continue
                cursor.use {
                    val idIdx = it.getColumnIndexOrThrow(Telephony.Sms._ID)
                    val threadIdx = it.getColumnIndexOrThrow(Telephony.Sms.THREAD_ID)
                    val bodyIdx = it.getColumnIndexOrThrow(Telephony.Sms.BODY)
                    while (it.moveToNext()) {
                        rows.add(
                            InboxRow(
                                messageId = it.getLong(idIdx),
                                threadId = it.getLong(threadIdx),
                                body = it.getString(bodyIdx) ?: ""
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error reading inbox rows for ${chunk.size} thread(s)", e)
            }
        }
        return rows
    }

    suspend fun getMessagesForThread(
        threadId: Long,
        address: String,
        beforeDate: Long? = null,
        limit: Int = 100
    ): List<SmsMessage> = withContext(Dispatchers.IO) {
        val messages = mutableListOf<SmsMessage>()
        val contentResolver = context.contentResolver
        val uri = Telephony.Sms.CONTENT_URI

        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.THREAD_ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.TYPE,
            Telephony.Sms.READ,
            Telephony.Sms.STATUS,
            Telephony.Sms.SUBSCRIPTION_ID
        )

        val effectiveThreadId = if (threadId <= 0 && address.isNotBlank()) {
            getOrCreateThreadId(address)
        } else {
            threadId
        }

        val selection: String
        val selectionArgs: Array<String>
        val numberVariants = numberAddressVariants(address)
        val numberTarget = if (numberVariants.isNotEmpty()) PhoneNumberKeys.canonical(address) else null
        if (numberVariants.isNotEmpty()) {
            // One conversation per number: every message from any form of this number, whichever
            // provider thread holds it, so the newest message is always in the page.
            val (numberSql, numberArgs) = numberSelection(numberVariants, address)
            if (beforeDate != null) {
                selection = "$numberSql AND ${Telephony.Sms.DATE} < ?"
                selectionArgs = (numberArgs + beforeDate.toString()).toTypedArray()
            } else {
                selection = numberSql
                selectionArgs = numberArgs.toTypedArray()
            }
        } else if (effectiveThreadId > 0) {
            val threadArgs = sameNumberThreadIds(effectiveThreadId, address).map { it.toString() }
            val inClause = threadArgs.joinToString(",") { "?" }
            if (beforeDate != null) {
                selection = "${Telephony.Sms.THREAD_ID} IN ($inClause) AND ${Telephony.Sms.DATE} < ?"
                selectionArgs = (threadArgs + beforeDate.toString()).toTypedArray()
            } else {
                selection = "${Telephony.Sms.THREAD_ID} IN ($inClause)"
                selectionArgs = threadArgs.toTypedArray()
            }
        } else {
            val candidateAddrs = (PhoneNumberKeys.keys(address) + address).filter { it.isNotBlank() }.distinct()
            val placeholders = candidateAddrs.joinToString(",") { "?" }
            if (beforeDate != null) {
                selection = "${Telephony.Sms.ADDRESS} IN ($placeholders) AND ${Telephony.Sms.DATE} < ?"
                selectionArgs = (candidateAddrs + beforeDate.toString()).toTypedArray()
            } else {
                selection = "${Telephony.Sms.ADDRESS} IN ($placeholders)"
                selectionArgs = candidateAddrs.toTypedArray()
            }
        }

        try {
            val cursor = contentResolver.query(
                uri,
                projection,
                selection,
                selectionArgs,
                "${Telephony.Sms.DATE} DESC"
            )

            val spamMeta = dbHelper.getSpamMetaMapForThread(address)
            val reactions = dbHelper.getAllReactions()
            val cache = FilterRulesCache.getInstance(dbHelper)
            val preparedRules = cache.preparedRules()
            val senderPref = cache.senderPreference(address)
            val pendingSpamMarks = mutableListOf<SpamMetaWrite>()
            val isContact = !resolveContactName(address).isNullOrBlank()

            cursor?.use {
                val idIdx = it.getColumnIndexOrThrow(Telephony.Sms._ID)
                val threadIdIdx = it.getColumnIndexOrThrow(Telephony.Sms.THREAD_ID)
                val addrIdx = it.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyIdx = it.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateIdx = it.getColumnIndexOrThrow(Telephony.Sms.DATE)
                val typeIdx = it.getColumnIndexOrThrow(Telephony.Sms.TYPE)
                val readIdx = it.getColumnIndexOrThrow(Telephony.Sms.READ)
                val statusIdx = it.getColumnIndexOrThrow(Telephony.Sms.STATUS)
                val subIdIdx = it.getColumnIndex(Telephony.Sms.SUBSCRIPTION_ID)

                while (it.moveToNext() && messages.size < limit) {
                    // The provider query is a wide net (any spacing of the number); keep only rows
                    // that really are this number.
                    if (numberTarget != null &&
                        PhoneNumberKeys.canonical(it.getString(addrIdx) ?: "") != numberTarget
                    ) continue
                    val msgId = it.getLong(idIdx)
                    val tId = it.getLong(threadIdIdx)
                    val addr = it.getString(addrIdx) ?: address
                    val body = it.getString(bodyIdx) ?: ""
                    val date = it.getLong(dateIdx)
                    val type = it.getInt(typeIdx)
                    val read = it.getInt(readIdx) == 1
                    val status = it.getInt(statusIdx)
                    val subId = if (subIdIdx >= 0 && !it.isNull(subIdIdx)) {
                        it.getInt(subIdIdx)
                    } else {
                        SubscriptionManager.INVALID_SUBSCRIPTION_ID
                    }

                    if (IncomingSmsPolicy.isGhostConversation(addr, body)) {
                        continue
                    }

                    val meta = spamMeta[msgId]
                    val isSpam: Boolean
                    val matchedRule: String?
                    val isRevealed: Boolean

                    // The verdict is the engine's, the same one the notification used. A blocked
                    // sender is spam unless a preset (an OTP) lets the message through, so the
                    // view must not override it here. Saving a block drops the cached verdicts.
                    if (meta != null) {
                        isSpam = if (userPreferences.noSpamForContacts && isContact) false else meta.action == FilterAction.SPAM
                        matchedRule = meta.matchedRuleName
                        isRevealed = meta.isRevealed
                    } else {
                        if (type == Telephony.Sms.MESSAGE_TYPE_INBOX) {
                            val eval = SmsFilterEngine.evaluateMessage(
                                sender = addr,
                                body = body,
                                prepared = preparedRules,
                                senderPreference = senderPref,
                                isContact = isContact,
                                noSpamForContacts = userPreferences.noSpamForContacts
                            )
                            isSpam = eval.action == FilterAction.SPAM
                            matchedRule = eval.matchedRuleName
                            isRevealed = false
                            if (eval.action != FilterAction.NORMAL) {
                                pendingSpamMarks.add(
                                    SpamMetaWrite(
                                        messageId = msgId,
                                        address = addr,
                                        matchedRuleName = matchedRule,
                                        action = eval.action
                                    )
                                )
                            }
                        } else {
                            isSpam = false
                            matchedRule = null
                            isRevealed = false
                        }
                    }

                    messages.add(
                        SmsMessage(
                            id = msgId,
                            threadId = tId,
                            address = addr,
                            body = body,
                            date = date,
                            type = type,
                            read = read,
                            isSpam = isSpam,
                            matchedRuleName = matchedRule,
                            isRevealed = isRevealed,
                            status = status,
                            subId = subId,
                            reaction = reactions[msgId],
                            isNewSpam = isSpam && meta?.isNew == true
                        )
                    )
                }
            }

            if (pendingSpamMarks.isNotEmpty()) {
                // Silent: these verdicts are already reflected in the list built above.
                dbHelper.saveMessagesFilterMeta(pendingSpamMarks, notify = false)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error reading messages for thread $threadId", e)
        }

        messages.reverse()
        // Reactions arrive as plain SMS from clients with no reaction protocol, for example
        // Reacted 👍 to "see you at 8". Fold them onto the message they quote instead of showing
        // a second bubble that reads like the contact answered with a sentence about reacting.
        val folded = foldSmsReactions(messages)
        if (folded.size != messages.size) {
            Log.d(TAG, "Folded ${messages.size - folded.size} reaction SMS in thread $threadId")
        }
        folded
    }

    /**
     * Inbox preview for a thread whose newest message may be a reaction SMS.
     *
     * A provider snippet such as Reacted 👍 to "see you at 8" reads as a sentence in the list,
     * while what the user wants is the reaction and the text it answers, so the preview becomes
     * `👍 see you at 8`.
     */
    private fun inboxSnippet(providerSnippet: String, latestInboxBody: String?): String {
        val body = latestInboxBody?.takeIf { it.isNotBlank() } ?: return providerSnippet
        val reaction = SmsReactionParser.parse(body) ?: return providerSnippet
        return "\u200e${reaction.emoji} ${reaction.quoted}"
    }

    private fun getLatestMessageSubId(address: String): Int? {
        try {
            val cursor = context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms.SUBSCRIPTION_ID),
                "${Telephony.Sms.ADDRESS} = ?",
                arrayOf(address),
                "${Telephony.Sms.DATE} DESC"
            )
            cursor?.use {
                val subIdIdx = it.getColumnIndex(Telephony.Sms.SUBSCRIPTION_ID)
                if (subIdIdx >= 0 && it.moveToFirst() && !it.isNull(subIdIdx)) {
                    val id = it.getInt(subIdIdx)
                    if (id != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                        return id
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not query latest message subId for ${PhoneNumberKeys.redact(address)}", e)
        }
        return null
    }

    /**
     * Sends [body] to [address].
     *
     * @param waitForAck whether to block until the radio reports SMS_SENT. The compose screen and the
     *   chat want that: the bubble shows "pending" until it arrives. Broadcast receivers do not —
     *   a direct reply from the notification runs inside `goAsync()` with a short budget, and waiting
     *   up to [SEND_ACK_TIMEOUT_MS] there gets the reply discarded by the system. Those callers pass
     *   `false` and let [com.ramesh.sms.receiver.SmsSentReceiver] update the message afterwards.
     */
    suspend fun sendSms(
        address: String,
        body: String,
        subscriptionId: Int? = null,
        waitForAck: Boolean = true
    ): SendSmsResult = withContext(Dispatchers.IO) {
        if (address.isBlank() || body.isBlank()) {
            return@withContext SendSmsResult(sent = false, storedInProvider = false)
        }

        val targetSubId = if (subscriptionId != null && subscriptionId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            subscriptionId
        } else {
            val senderPref = dbHelper.getSenderPreference(address)
            val prefSetting = senderPref?.preferredSubId ?: PreferredSimMode.AUTO
            val latestSubId = getLatestMessageSubId(address)
            simRepository.resolveOutgoingSubId(prefSetting, latestSubId)
        }

        val smsManager = smsManager(targetSubId)
        val parts = try {
            smsManager.divideMessage(body)
        } catch (e: Exception) {
            Log.e(TAG, "Could not divide message for ${PhoneNumberKeys.redact(address)}", e)
            return@withContext SendSmsResult(sent = false, storedInProvider = false)
        }
        if (parts.isNullOrEmpty()) {
            // divideMessage can return nothing for a body it considers unsendable; the code below
            // indexes parts[0] for the single-part case, so refuse here instead of crashing.
            Log.e(TAG, "Message divided into zero parts for ${PhoneNumberKeys.redact(address)}")
            return@withContext SendSmsResult(sent = false, storedInProvider = false)
        }

        // Insert the Sent row first so the receiver can track STATUS per message.
        var messageId = -1L
        val storedInProvider = try {
            val cv = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, address)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, System.currentTimeMillis())
                put(Telephony.Sms.READ, 1)
                put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_SENT)
                put(Telephony.Sms.STATUS, Telephony.Sms.STATUS_PENDING)
                putDefaultSmsSubscription(this, targetSubId)
            }
            val uri = context.contentResolver.insert(Telephony.Sms.Sent.CONTENT_URI, cv)
            messageId = uri?.lastPathSegment?.toLongOrNull() ?: -1L
            uri != null
        } catch (e: Exception) {
            Log.w(TAG, "Could not store outgoing SMS in provider for ${PhoneNumberKeys.redact(address)}", e)
            false
        }

        val partCount = parts.size
        val token = if (waitForAck) sendTokenCounter.incrementAndGet() else -1L
        val sentAck = if (waitForAck) SmsSendTracker.register(token, partCount) else null

        fun newIntent(action: String): Intent =
            Intent(context, com.ramesh.sms.receiver.SmsSentReceiver::class.java).apply {
                this.action = action
                putExtra(SmsSentReceiver.EXTRA_SEND_TOKEN, token)
                putExtra(SmsSentReceiver.EXTRA_MESSAGE_ID, messageId)
                putExtra(SmsSentReceiver.EXTRA_PART_COUNT, partCount)
                putExtra(SmsSentReceiver.EXTRA_ADDRESS, address)
            }

        val sentIntents = parts.map {
            PendingIntent.getBroadcast(
                context,
                uniqueRequestCode(),
                newIntent(SmsSentReceiver.ACTION_SMS_SENT),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        val deliveryIntents: List<PendingIntent>? = if (userPreferences.deliveryReports) {
            parts.map {
                PendingIntent.getBroadcast(
                    context,
                    uniqueRequestCode(),
                    newIntent(SmsSentReceiver.ACTION_SMS_DELIVERED),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }
        } else {
            null
        }

        try {
            if (partCount > 1) {
                smsManager.sendMultipartTextMessage(
                    address,
                    null,
                    parts,
                    ArrayList(sentIntents),
                    deliveryIntents?.let { ArrayList(it) }
                )
            } else {
                smsManager.sendTextMessage(address, null, body, sentIntents[0], deliveryIntents?.get(0))
            }
        } catch (e: Exception) {
            if (token != -1L) SmsSendTracker.cancel(token)
            Log.e(TAG, "Failed to dispatch SMS to ${PhoneNumberKeys.redact(address)}", e)
            return@withContext SendSmsResult(sent = false, storedInProvider = storedInProvider)
        }

        // The message is on its way: this is the moment the optional "sent" click belongs to, not
        // the earlier database write and not the radio ack, which can be seconds late or never come.
        if (userPreferences.sendSound) {
            com.ramesh.sms.engine.OutboundSounds.play(context)
        }

        if (sentAck == null) {
            // The caller explicitly asked not to wait; the dispatch itself already succeeded.
            return@withContext SendSmsResult(sent = true, storedInProvider = storedInProvider)
        }

        // Wait for radio-level acknowledgement; carriers normally ack within seconds.
        val confirmed = runCatching { withTimeoutOrNull(SEND_ACK_TIMEOUT_MS) { sentAck.await() } }.getOrNull() == true

        if (confirmed && messageId > 0) {
            threadIdForMessage(messageId)?.let { pruneThread(it) }
        }

        SendSmsResult(sent = confirmed, storedInProvider = storedInProvider)
    }

    suspend fun markThreadRead(threadId: Long) = withContext(Dispatchers.IO) {
        val address = dbHelper.getCachedThreadAddresses(listOf(threadId))[threadId]?.takeIf { it.isNotBlank() }
            ?: lookupSmsAddressForThread(threadId)
        markThreadsRead(sameNumberThreadIds(threadId, address))
    }

    suspend fun markThreadsRead(threadIds: Collection<Long>) = withContext(Dispatchers.IO) {
        if (threadIds.isEmpty()) return@withContext
        val ids = threadIds.distinct()
        val values = readAndSeenValues()
        for (threadId in ids) {
            try {
                val convUri = ContentUris.withAppendedId(
                    Telephony.MmsSms.CONTENT_CONVERSATIONS_URI,
                    threadId
                )
                context.contentResolver.update(convUri, values, "${Telephony.Sms.READ} = 0", null)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to mark conversation read $threadId", e)
            }
        }
        try {
            val placeholders = ids.joinToString(",") { "?" }
            val args = ids.map { it.toString() }.toTypedArray()
            context.contentResolver.update(
                Telephony.Sms.CONTENT_URI,
                values,
                "${Telephony.Sms.THREAD_ID} IN ($placeholders) AND ${Telephony.Sms.READ} = 0",
                args
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to mark threads read $ids", e)
        }
        val notificationHelper = NotificationHelper.getInstance(context)
        ids.forEach { notificationHelper.cancelNotification(it) }
    }

    /**
     * Puts a conversation back in the unread state, the counterpart of [markThreadRead].
     *
     * Only received messages are touched: a sent message has no unread notion, and the inbox counts
     * unread incoming messages when it draws the badge.
     */
    suspend fun markThreadUnread(threadId: Long) = withContext(Dispatchers.IO) {
        if (threadId <= 0L) return@withContext
        val values = ContentValues().apply {
            put(Telephony.Sms.READ, 0)
            put(Telephony.Sms.SEEN, 0)
        }
        val incomingOnly = "${Telephony.Sms.THREAD_ID} = ? AND ${Telephony.Sms.TYPE} = ?"
        val args = arrayOf(threadId.toString(), Telephony.Sms.MESSAGE_TYPE_INBOX.toString())
        try {
            context.contentResolver.update(Telephony.Sms.CONTENT_URI, values, incomingOnly, args)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to mark conversation unread $threadId", e)
        }
        try {
            val convUri = ContentUris.withAppendedId(
                Telephony.MmsSms.CONTENT_CONVERSATIONS_URI,
                threadId
            )
            context.contentResolver.update(convUri, values, null, null)
        } catch (e: Exception) {
            Log.w(TAG, "Could not update the conversation row for $threadId", e)
        }
    }

    /** Clears every "new spam" mark, so "mark all as read" really empties the spam badges too. */
    suspend fun markAllNewSpamSeen(): Int = dbHelper.markAllNewSpamSeen()

    suspend fun markAllMessagesRead() = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.update(
                Telephony.Sms.CONTENT_URI,
                readAndSeenValues(),
                "${Telephony.Sms.READ} = 0",
                null
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to mark all messages read", e)
        }
        // The conversation rows carry their own `read` flag, which is what other messaging apps
        // and the conversation provider read. Marking every message without it left those rows
        // still claiming unread messages.
        try {
            context.contentResolver.update(
                Telephony.Threads.CONTENT_URI,
                ContentValues().apply { put(Telephony.Threads.READ, 1) },
                "${Telephony.Threads.READ} = 0",
                null
            )
        } catch (e: Exception) {
            Log.w(TAG, "Could not clear the conversation unread flags", e)
        }
    }

    private fun readAndSeenValues(): ContentValues {
        return ContentValues().apply {
            put(Telephony.Sms.READ, 1)
            put(Telephony.Sms.SEEN, 1)
        }
    }

    private fun threadIdForMessage(messageId: Long): Long? {
        return try {
            context.contentResolver.query(
                ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, messageId),
                arrayOf(Telephony.Sms.THREAD_ID),
                null,
                null,
                null
            )?.use { cursor ->
                val idx = cursor.getColumnIndex(Telephony.Sms.THREAD_ID)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getLong(idx) else null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not resolve thread for message $messageId", e)
            null
        }
    }

    /**
     * Enforces the optional per-conversation message cap by removing the oldest messages
     * of [threadId] once the conversation grows past [UserPreferences.autoDeleteLimit].
     * Returns the number of removed messages.
     */
    suspend fun pruneThread(threadId: Long): Int = withContext(Dispatchers.IO) {
        val limit = userPreferences.autoDeleteLimit
        if (limit <= 0 || threadId <= 0L) return@withContext 0

        val staleIds = mutableListOf<Long>()
        try {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(android.provider.BaseColumns._ID),
                "${Telephony.Sms.THREAD_ID} = ?",
                arrayOf(threadId.toString()),
                "${Telephony.Sms.DATE} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(android.provider.BaseColumns._ID)
                var position = 0
                while (cursor.moveToNext()) {
                    if (position >= limit) staleIds.add(cursor.getLong(idIdx))
                    position++
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not scan conversation $threadId for trimming", e)
            return@withContext 0
        }

        if (staleIds.isEmpty()) return@withContext 0

        var removed = 0
        staleIds.chunked(200).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            try {
                removed += context.contentResolver.delete(
                    Telephony.Sms.CONTENT_URI,
                    "${android.provider.BaseColumns._ID} IN ($placeholders)",
                    chunk.map { it.toString() }.toTypedArray()
                )
            } catch (e: Exception) {
                Log.w(TAG, "Could not trim ${chunk.size} messages of conversation $threadId", e)
            }
        }
        if (removed > 0) {
            dbHelper.deleteSpamMetaForMessageIds(staleIds)
        }
        removed
    }

    suspend fun deleteMessage(messageId: Long): Boolean = withContext(Dispatchers.IO) {
        try {
            val uri = ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, messageId)
            val rows = context.contentResolver.delete(uri, null, null)
            if (rows > 0) {
                dbHelper.deleteSpamMetaForMessageIds(listOf(messageId))
                true
            } else {
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to delete message $messageId", e)
            false
        }
    }

    private var lastSpamPurgeAt = 0L

    /**
     * Deletes spam messages older than [days] days, and only spam.
     *
     * "Old" is the message's own timestamp inside the SMS provider, not when Ramesh saw it, so a
     * restored backup is judged by the same rule. Unread/undiscovered spam is deleted as well - that
     * is the point of the setting: filtered messages nobody asked for should not pile up forever.
     * Runs at most once every few hours, because it is called from the inbox load path.
     */
    suspend fun purgeOldSpam(days: Int, minIntervalMillis: Long = 6 * 60 * 60 * 1000L): Int =
        withContext(Dispatchers.IO) {
            if (days <= 0) return@withContext 0
            val now = System.currentTimeMillis()
            if (lastSpamPurgeAt != 0L && now - lastSpamPurgeAt < minIntervalMillis) return@withContext 0
            lastSpamPurgeAt = now
            val cutoff = now - days * 24L * 60L * 60L * 1000L
            val spamIds = try {
                dbHelper.getAllSpamMetaMap().filterValues { it.isSpam }.keys
            } catch (e: Exception) {
                Log.w(TAG, "Could not read the spam index", e)
                return@withContext 0
            }
            if (spamIds.isEmpty()) return@withContext 0

            val expired = mutableListOf<Long>()
            try {
                for (chunk in spamIds.toList().chunked(SQLITE_IN_CHUNK_SIZE)) {
                    val placeholders = chunk.joinToString(",") { "?" }
                    context.contentResolver.query(
                        Telephony.Sms.CONTENT_URI,
                        arrayOf(Telephony.Sms._ID, Telephony.Sms.DATE),
                        "${Telephony.Sms._ID} IN ($placeholders)",
                        chunk.map { it.toString() }.toTypedArray(),
                        null
                    )?.use { cursor ->
                        val idIndex = cursor.getColumnIndexOrThrow(Telephony.Sms._ID)
                        val dateIndex = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
                        while (cursor.moveToNext()) {
                            if (cursor.getLong(dateIndex) < cutoff) expired.add(cursor.getLong(idIndex))
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Could not read spam dates", e)
                return@withContext 0
            }
            if (expired.isEmpty()) return@withContext 0

            var deleted = 0
            for (chunk in expired.chunked(SQLITE_IN_CHUNK_SIZE)) {
                val placeholders = chunk.joinToString(",") { "?" }
                try {
                    deleted += context.contentResolver.delete(
                        Telephony.Sms.CONTENT_URI,
                        "${Telephony.Sms._ID} IN ($placeholders)",
                        chunk.map { it.toString() }.toTypedArray()
                    )
                } catch (e: Exception) {
                    Log.e(TAG, "Could not delete expired spam", e)
                }
            }
            if (deleted > 0) dbHelper.deleteSpamMetaForMessageIds(expired)
            deleted
        }

    /** Attaches (or clears, when [emoji] is null) a local emoji reaction to a message. */
    suspend fun setReaction(messageId: Long, emoji: String?) = withContext(Dispatchers.IO) {
        dbHelper.setReaction(messageId, emoji)
    }

    suspend fun revealSpamMessage(messageId: Long, isRevealed: Boolean) = withContext(Dispatchers.IO) {
        dbHelper.setMessageRevealed(messageId, isRevealed)
    }

    suspend fun markMessageNotSpam(messageId: Long) = withContext(Dispatchers.IO) {
        dbHelper.unmarkSpam(messageId)
    }

    private fun loadCanonicalAddressMap(): Map<String, String> {
        val cached = canonicalCache
        val now = System.currentTimeMillis()
        if (cached != null && now - cached.loadedAt < LOOKUP_CACHE_TTL_MS) {
            return cached.values
        }
        val map = HashMap<String, String>()
        try {
            val uri = Uri.parse("content://mms-sms/canonical-addresses")
            val cursor = context.contentResolver.query(
                uri,
                arrayOf("_id", "address"),
                null, null, null
            )
            cursor?.use {
                val idIdx = it.getColumnIndex("_id")
                val addrIdx = it.getColumnIndex("address")
                if (idIdx < 0 || addrIdx < 0) return map
                while (it.moveToNext()) {
                    val id = it.getString(idIdx) ?: continue
                    map[id] = it.getString(addrIdx) ?: ""
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Batch canonical-address query failed, falling back", e)
        }
        canonicalCache = CachedLookupMap(now, map)
        return map
    }

    private fun loadContactDetailMap(): Map<String, ContactDetail> {
        val cached = contactDetailCache
        val now = System.currentTimeMillis()
        if (cached != null && now - cached.loadedAt < LOOKUP_CACHE_TTL_MS) {
            return cached.values
        }
        val map = HashMap<String, ContactDetail>()
        try {
            val cursor = context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI,
                    ContactsContract.CommonDataKinds.Phone.PHOTO_URI
                ),
                null, null, null
            )
            cursor?.use {
                val contactIdIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val lookupKeyIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY)
                val nameIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val thumbIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI)
                val photoIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_URI)

                while (it.moveToNext()) {
                    val name = if (nameIdx >= 0) it.getString(nameIdx) else null
                    val number = if (numIdx >= 0) it.getString(numIdx) else null
                    if (name.isNullOrBlank() || number.isNullOrBlank()) continue

                    val contactId = if (contactIdIdx >= 0 && !it.isNull(contactIdIdx)) it.getLong(contactIdIdx) else null
                    val lookupKey = if (lookupKeyIdx >= 0) it.getString(lookupKeyIdx) else null
                    val lookupUri = if (contactId != null && !lookupKey.isNullOrBlank()) {
                        ContactsContract.Contacts.getLookupUri(contactId, lookupKey)?.toString()
                    } else null

                    val photoUri = when {
                        thumbIdx >= 0 && !it.isNull(thumbIdx) -> it.getString(thumbIdx)
                        photoIdx >= 0 && !it.isNull(photoIdx) -> it.getString(photoIdx)
                        else -> null
                    }

                    val detail = ContactDetail(name, photoUri, lookupUri)
                    for (key in PhoneNumberKeys.keys(number)) {
                        map.putIfAbsent(key, detail)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Batch contact query failed, falling back", e)
        }
        contactDetailCache = CachedLookupMap(now, map)
        return map
    }

    private fun loadContactNameMap(): Map<String, String> {
        return loadContactDetailMap().mapValues { it.value.name }
    }

    private fun resolveRecipientAddress(
        recipientIds: String,
        canonicalAddresses: Map<String, String> = emptyMap()
    ): String {
        if (recipientIds.isBlank()) return ""
        val ids = recipientIds.split(" ")
        for (id in ids) {
            if (id.isBlank()) continue
            val cached = canonicalAddresses[id]
            if (!cached.isNullOrBlank()) return cached
            try {
                val uri = Uri.parse("content://mms-sms/canonical-address/$id")
                val cursor = context.contentResolver.query(uri, null, null, null, null)
                cursor?.use {
                    if (it.moveToFirst()) {
                        return it.getString(0) ?: ""
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "canonical-address lookup failed", e)
            }
        }
        return recipientIds
    }

    suspend fun deleteThread(threadId: Long): Boolean = withContext(Dispatchers.IO) {
        val address = dbHelper.getCachedThreadAddresses(listOf(threadId))[threadId]?.takeIf { it.isNotBlank() }
            ?: lookupSmsAddressForThread(threadId)
        deleteThreads(sameNumberThreadIds(threadId, address))
    }

    suspend fun deleteThreads(threadIds: Collection<Long>): Boolean = withContext(Dispatchers.IO) {
        if (threadIds.isEmpty()) return@withContext false
        val ids = threadIds.distinct()
        val cachedAddresses = dbHelper.getCachedThreadAddresses(ids)
        val addresses = LinkedHashSet<String>()
        for (id in ids) {
            val cached = cachedAddresses[id]?.takeIf { it.isNotBlank() }
            val address = cached ?: lookupSmsAddressForThread(id)
            if (address.isNotBlank()) addresses.add(address)
        }

        var smsOk = true
        try {
            for (chunk in ids.chunked(SQLITE_IN_CHUNK_SIZE)) {
                val placeholders = chunk.joinToString(",") { "?" }
                val args = chunk.map { it.toString() }.toTypedArray()
                context.contentResolver.delete(
                    Telephony.Sms.CONTENT_URI,
                    "${Telephony.Sms.THREAD_ID} IN ($placeholders)",
                    args
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to delete SMS for threads $ids", e)
            smsOk = false
        }

        for (id in ids) {
            try {
                val threadUri = ContentUris.withAppendedId(Telephony.Threads.CONTENT_URI, id)
                context.contentResolver.delete(threadUri, null, null)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to delete thread record $id", e)
            }
        }

        for (address in addresses) {
            try {
                dbHelper.deleteSpamMetaForAddress(address)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to delete spam meta for ${PhoneNumberKeys.redact(address)}", e)
            }
        }

        smsOk
    }

    private fun lookupSmsAddressForThread(threadId: Long): String {
        return try {
            val cursor = context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS),
                "${Telephony.Sms.THREAD_ID} = ?",
                arrayOf(threadId.toString()),
                "${Telephony.Sms.DATE} DESC"
            )
            cursor?.use {
                val addrIdx = it.getColumnIndex(Telephony.Sms.ADDRESS)
                if (addrIdx >= 0 && it.moveToFirst()) {
                    it.getString(addrIdx) ?: ""
                } else {
                    ""
                }
            } ?: ""
        } catch (e: Exception) {
            Log.w(TAG, "Could not look up address for thread $threadId", e)
            ""
        }
    }

    suspend fun searchAllMessages(query: String): List<SearchMessageResult> = withContext(Dispatchers.IO) {
        val trimmedQuery = query.trim()
        if (trimmedQuery.length < 2) return@withContext emptyList()
        val results = mutableListOf<SearchMessageResult>()
        val contentResolver = context.contentResolver

        val uri = Telephony.Sms.CONTENT_URI.buildUpon()
            // Push the cap into the provider query instead of scanning the whole inbox.
            // Headroom above SEARCH_RESULT_CAP absorbs ghost/sent rows filtered in Kotlin.
            .appendQueryParameter("limit", (SEARCH_RESULT_LIMIT * 4).toString())
            .build()
        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.THREAD_ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.READ,
            Telephony.Sms.TYPE,
            Telephony.Sms.SUBSCRIPTION_ID
        )

        val selection = "${Telephony.Sms.BODY} LIKE ? OR ${Telephony.Sms.ADDRESS} LIKE ?"
        val selectionArgs = arrayOf("%$trimmedQuery%", "%$trimmedQuery%")

        try {
            val contactDetails = loadContactDetailMap()
            val contactNames = contactDetails.mapValues { it.value.name }
            val cursor = contentResolver.query(
                uri,
                projection,
                selection,
                selectionArgs,
                "${Telephony.Sms.DATE} DESC"
            )

            val hits = mutableListOf<SearchHit>()
            cursor?.use {
                val idIdx = it.getColumnIndexOrThrow(Telephony.Sms._ID)
                val threadIdIdx = it.getColumnIndexOrThrow(Telephony.Sms.THREAD_ID)
                val addrIdx = it.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyIdx = it.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateIdx = it.getColumnIndexOrThrow(Telephony.Sms.DATE)
                val readIdx = it.getColumnIndexOrThrow(Telephony.Sms.READ)
                val typeIdx = it.getColumnIndexOrThrow(Telephony.Sms.TYPE)
                val subIdIdx = it.getColumnIndex(Telephony.Sms.SUBSCRIPTION_ID)

                while (it.moveToNext() && hits.size < SEARCH_RESULT_LIMIT) {
                    var threadId = it.getLong(threadIdIdx)
                    val address = it.getString(addrIdx) ?: ""
                    val body = it.getString(bodyIdx) ?: ""
                    val subId = if (subIdIdx >= 0 && !it.isNull(subIdIdx)) {
                        it.getInt(subIdIdx)
                    } else {
                        SubscriptionManager.INVALID_SUBSCRIPTION_ID
                    }
                    if (IncomingSmsPolicy.isGhostConversation(address, body)) {
                        continue
                    }
                    if (threadId <= 0 && address.isNotBlank()) {
                        threadId = Telephony.Threads.getOrCreateThreadId(context, address)
                    }
                    hits.add(
                        SearchHit(
                            messageId = it.getLong(idIdx),
                            threadId = threadId,
                            address = address,
                            body = body,
                            date = it.getLong(dateIdx),
                            read = it.getInt(readIdx) == 1,
                            type = it.getInt(typeIdx),
                            subId = subId
                        )
                    )
                }
            }

            val spamMetaMap = dbHelper.getSpamMetaMapForIds(hits.map { it.messageId })
            val pendingSpamMarks = mutableListOf<SpamMetaWrite>()
            val cache = FilterRulesCache.getInstance(dbHelper)
            val preparedRules = cache.preparedRules()
            val senderPrefs = cache.senderPreferences()

            for (hit in hits) {
                val detail = PhoneNumberKeys.lookupValue(contactDetails, hit.address)
                val contactName = detail?.name ?: PhoneNumberKeys.lookup(contactNames, hit.address)
                val isContact = !contactName.isNullOrBlank()

                val meta = spamMetaMap[hit.messageId]
                val pref = senderPrefs[dbHelper.normalizeAddress(hit.address)]
                val isSpam = if (meta != null) {
                    if (userPreferences.noSpamForContacts && isContact) false else meta.action == FilterAction.SPAM
                } else if (hit.type == Telephony.Sms.MESSAGE_TYPE_INBOX) {
                    val eval = SmsFilterEngine.evaluateMessage(
                        sender = hit.address,
                        body = hit.body,
                        prepared = preparedRules,
                        senderPreference = pref,
                        isContact = isContact,
                        noSpamForContacts = userPreferences.noSpamForContacts
                    )
                    if (eval.action != FilterAction.NORMAL) {
                        pendingSpamMarks.add(
                            SpamMetaWrite(
                                messageId = hit.messageId,
                                address = hit.address,
                                matchedRuleName = eval.matchedRuleName,
                                action = eval.action
                            )
                        )
                    }
                    eval.action == FilterAction.SPAM
                } else {
                    false
                }

                results.add(
                    SearchMessageResult(
                        messageId = hit.messageId,
                        threadId = hit.threadId,
                        address = hit.address,
                        contactName = contactName,
                        body = hit.body,
                        date = hit.date,
                        read = hit.read,
                        type = hit.type,
                        isSpam = isSpam,
                        subId = hit.subId,
                        photoUri = detail?.photoUri,
                        contactLookupUri = detail?.lookupUri
                    )
                )
            }

            if (pendingSpamMarks.isNotEmpty()) {
                dbHelper.saveMessagesFilterMeta(pendingSpamMarks, notify = false)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error searching all messages for query: $query", e)
        }

        results
    }

    suspend fun searchContacts(query: String): List<ContactItem> = withContext(Dispatchers.IO) {
        val cleanQuery = PhoneNumberKeys.toLatinDigits(query).trim()
        val contacts = mutableListOf<ContactItem>()
        val seenKeys = mutableSetOf<String>()

        // 1. Get cached conversations to enrich matching contacts with threadId / snippet / photo
        val cachedThreads = try { getCachedThreads() } catch (_: Exception) { emptyList() }
        val threadsByCanonical = cachedThreads.associateBy { PhoneNumberKeys.canonical(it.address) }

        if (cleanQuery.isBlank()) {
            // Return top contacts alphabetically
            try {
                val cursor = context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER,
                        ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI
                    ),
                    null,
                    null,
                    "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
                )
                cursor?.use {
                    val nameIdx = it.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val numIdx = it.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    val photoIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI)
                    while (it.moveToNext() && contacts.size < 50) {
                        val name = it.getString(nameIdx) ?: ""
                        val number = (it.getString(numIdx) ?: "").replace(" ", "")
                        val photoUri = if (photoIdx >= 0 && !it.isNull(photoIdx)) it.getString(photoIdx) else null
                        val key = PhoneNumberKeys.canonical(number)
                        if (number.isNotBlank() && seenKeys.add(key)) {
                            val thread = threadsByCanonical[key]
                            contacts.add(
                                ContactItem(
                                    name = name,
                                    number = number,
                                    photoUri = photoUri ?: thread?.photoUri,
                                    threadId = thread?.threadId,
                                    snippet = thread?.snippet
                                )
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error listing all contacts", e)
            }
            return@withContext contacts
        }

        // 2. Query ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI (Native phone matching)
        try {
            val filterUri = Uri.withAppendedPath(
                ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI,
                Uri.encode(cleanQuery)
            )
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI
            )
            context.contentResolver.query(
                filterUri,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val photoIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI)
                while (cursor.moveToNext() && contacts.size < 50) {
                    val name = cursor.getString(nameIdx) ?: ""
                    val rawNumber = cursor.getString(numIdx) ?: ""
                    val number = rawNumber.replace(" ", "")
                    val photoUri = if (photoIdx >= 0 && !cursor.isNull(photoIdx)) cursor.getString(photoIdx) else null
                    val key = PhoneNumberKeys.canonical(number)
                    if (number.isNotBlank() && seenKeys.add(key)) {
                        val thread = threadsByCanonical[key]
                        contacts.add(
                            ContactItem(
                                name = name,
                                number = number,
                                photoUri = photoUri ?: thread?.photoUri,
                                threadId = thread?.threadId,
                                snippet = thread?.snippet
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Phone CONTENT_FILTER_URI query failed", e)
        }

        // 3. Fallback LIKE query on ContactsContract if filter returned empty or query has digits
        val digits = PhoneNumberKeys.digitsOnly(cleanQuery)
        if (contacts.isEmpty()) {
            val candidateKeys = if (digits.length >= 3) {
                (PhoneNumberKeys.keys(digits) + cleanQuery).distinct()
            } else {
                listOf(cleanQuery)
            }
            val selectionClauses = candidateKeys.joinToString(" OR ") {
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ? OR ${ContactsContract.CommonDataKinds.Phone.NUMBER} LIKE ?"
            }
            val selectionArgs = candidateKeys.flatMap { listOf("%$it%", "%$it%") }.toTypedArray()

            try {
                context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER,
                        ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI
                    ),
                    selectionClauses,
                    selectionArgs,
                    null
                )?.use { cursor ->
                    val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val numIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    val photoIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI)
                    while (cursor.moveToNext() && contacts.size < 50) {
                        val name = cursor.getString(nameIdx) ?: ""
                        val num = (cursor.getString(numIdx) ?: "").replace(" ", "")
                        val photoUri = if (photoIdx >= 0 && !cursor.isNull(photoIdx)) cursor.getString(photoIdx) else null
                        val key = PhoneNumberKeys.canonical(num)
                        if (num.isNotBlank() && seenKeys.add(key)) {
                            val thread = threadsByCanonical[key]
                            contacts.add(
                                ContactItem(
                                    name = name,
                                    number = num,
                                    photoUri = photoUri ?: thread?.photoUri,
                                    threadId = thread?.threadId,
                                    snippet = thread?.snippet
                                )
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Fallback contact search failed", e)
            }
        }

        // 4. Also search cached threads to find active conversations with unsaved numbers or matching snippets
        for (thread in cachedThreads) {
            val threadKey = PhoneNumberKeys.canonical(thread.address)
            if (threadKey in seenKeys) continue

            val matchesAddress = (digits.isNotBlank() && PhoneNumberKeys.keys(thread.address).any { it.contains(digits) }) ||
                thread.address.contains(cleanQuery, ignoreCase = true)
            val matchesName = thread.contactName?.contains(cleanQuery, ignoreCase = true) == true

            if (matchesAddress || matchesName) {
                seenKeys.add(threadKey)
                contacts.add(
                    ContactItem(
                        name = thread.contactName ?: thread.address,
                        number = thread.address,
                        photoUri = thread.photoUri,
                        threadId = thread.threadId,
                        snippet = thread.snippet
                    )
                )
            }
        }

        contacts
    }

    suspend fun getOrCreateThreadId(address: String): Long = withContext(Dispatchers.IO) {
        val sanitized = PhoneNumberKeys.sanitizeAddress(address)
        if (sanitized.isBlank()) return@withContext 0L

        // 1. Try system Telephony.Threads API
        try {
            val threadId = Telephony.Threads.getOrCreateThreadId(context, sanitized)
            if (threadId > 0L) return@withContext threadId
        } catch (e: Exception) {
            Log.w(TAG, "Telephony.Threads.getOrCreateThreadId failed for ${PhoneNumberKeys.redact(sanitized)}", e)
        }

        // 2. Fallback: Query Telephony.Sms directly for an existing thread with this address
        try {
            val candidateAddresses = (PhoneNumberKeys.keys(sanitized) + sanitized + address).filter { it.isNotBlank() }.distinct()
            val placeholders = candidateAddresses.joinToString(",") { "?" }
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms.THREAD_ID),
                "${Telephony.Sms.ADDRESS} IN ($placeholders)",
                candidateAddresses.toTypedArray(),
                "${Telephony.Sms.DATE} DESC"
            )?.use { cursor ->
                val tIdIdx = cursor.getColumnIndex(Telephony.Sms.THREAD_ID)
                if (tIdIdx >= 0 && cursor.moveToFirst()) {
                    val foundId = cursor.getLong(tIdIdx)
                    if (foundId > 0L) return@withContext foundId
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Fallback thread ID lookup failed for ${PhoneNumberKeys.redact(sanitized)}", e)
        }

        0L
    }

    fun invalidateLookupCaches() {
        canonicalCache = null
        contactDetailCache = null
    }

    companion object {
        /** How long to wait for the radio-level sent acknowledgement before reporting failure. */
        private const val SEND_ACK_TIMEOUT_MS = 20_000L

        /** Maximum number of matching rows processed from search. */
        private const val SEARCH_RESULT_LIMIT = 250

        private val sendTokenCounter = AtomicLong(System.nanoTime())

        private fun uniqueRequestCode(): Int =
            (sendTokenCounter.incrementAndGet() and 0x7FFFFFFFL).toInt()
    }

    fun resolveContactDetail(phoneNumber: String): ContactDetail? {
        if (phoneNumber.isBlank()) return null
        PhoneNumberKeys.lookupValue(loadContactDetailMap(), phoneNumber)?.let { return it }
        try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(phoneNumber)
            )
            val projection = arrayOf(
                ContactsContract.PhoneLookup._ID,
                ContactsContract.PhoneLookup.LOOKUP_KEY,
                ContactsContract.PhoneLookup.DISPLAY_NAME,
                ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI,
                ContactsContract.PhoneLookup.PHOTO_URI
            )
            val cursor = context.contentResolver.query(uri, projection, null, null, null)
            cursor?.use {
                if (it.moveToFirst()) {
                    val nameIdx = it.getColumnIndex(ContactsContract.PhoneLookup.DISPLAY_NAME)
                    val idIdx = it.getColumnIndex(ContactsContract.PhoneLookup._ID)
                    val keyIdx = it.getColumnIndex(ContactsContract.PhoneLookup.LOOKUP_KEY)
                    val thumbIdx = it.getColumnIndex(ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI)
                    val photoIdx = it.getColumnIndex(ContactsContract.PhoneLookup.PHOTO_URI)

                    val name = if (nameIdx >= 0) it.getString(nameIdx) else null
                    val contactId = if (idIdx >= 0 && !it.isNull(idIdx)) it.getLong(idIdx) else null
                    val lookupKey = if (keyIdx >= 0) it.getString(keyIdx) else null
                    val lookupUri = if (contactId != null && !lookupKey.isNullOrBlank()) {
                        ContactsContract.Contacts.getLookupUri(contactId, lookupKey)?.toString()
                    } else null

                    val photoUri = when {
                        thumbIdx >= 0 && !it.isNull(thumbIdx) -> it.getString(thumbIdx)
                        photoIdx >= 0 && !it.isNull(photoIdx) -> it.getString(photoIdx)
                        else -> null
                    }

                    if (!name.isNullOrBlank()) {
                        return ContactDetail(name, photoUri, lookupUri)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "PhoneLookup query failed", e)
        }
        return null
    }

    fun resolveContactName(phoneNumber: String): String? {
        return resolveContactDetail(phoneNumber)?.name
    }

    suspend fun getAllTabs(): List<SenderTab> = dbHelper.getAllTabs()

    /** Rule groups from Filter Studio, offered as filters in the tab editor. */
    suspend fun getAllGroups(): List<RuleGroup> = dbHelper.getAllGroups()

    suspend fun createGroup(name: String, allow: Collection<GroupWord>, deny: Collection<GroupWord>): Long =
        dbHelper.createGroup(name, allow, deny)

    suspend fun setGroupWords(groupId: Long, allow: Collection<GroupWord>, deny: Collection<GroupWord>): Boolean =
        dbHelper.setGroupWords(groupId, allow, deny)

    suspend fun setTabGroups(
        tabId: Long,
        groupIds: Collection<Long>,
        negatedGroupIds: Collection<Long> = emptyList()
    ): Boolean = dbHelper.setTabGroups(tabId, groupIds, negatedGroupIds)

    /**
     * Conversations the user pinned. Local only: the telephony provider has no pin, and a thread
     * cache that is rebuilt from the provider on every refresh is nowhere to keep one.
     */
    suspend fun getPinnedThreadIds(): Set<Long> = dbHelper.getPinnedThreadIds()

    suspend fun setThreadPinned(threadId: Long, pinned: Boolean) =
        dbHelper.setThreadPinned(threadId, pinned)

    suspend fun movePinnedThread(threadId: Long, up: Boolean) =
        dbHelper.movePinnedThread(threadId, up)

    suspend fun setPinOrder(threadIds: List<Long>) = dbHelper.setPinOrder(threadIds)

    suspend fun createTab(
        name: String,
        addresses: Collection<String> = emptyList(),
        filterMask: Int = 0,
        sortOrder: Int? = null
    ): Long = dbHelper.createTab(name, addresses, filterMask, sortOrder)

    /** Moves existing tabs down so the built-in Contacts / Other / Spam tabs can sit in front. */
    suspend fun shiftTabSortOrders(delta: Int): Boolean = dbHelper.shiftTabSortOrders(delta)

    suspend fun updateTabFilterMask(tabId: Long, filterMask: Int): Boolean =
        dbHelper.updateTabFilterMask(tabId, filterMask)

    suspend fun updateTabName(tabId: Long, newName: String): Boolean =
        dbHelper.updateTabName(tabId, newName)

    suspend fun updateTabOrder(tabIds: List<Long>): Boolean =
        dbHelper.updateTabOrder(tabIds)

    suspend fun deleteTab(tabId: Long): Boolean =
        dbHelper.deleteTab(tabId)

    suspend fun addSendersToTab(tabId: Long, addresses: Collection<String>): Boolean =
        dbHelper.addSendersToTab(tabId, addresses)

    suspend fun removeSendersFromTab(tabId: Long, addresses: Collection<String>): Boolean =
        dbHelper.removeSendersFromTab(tabId, addresses)

    suspend fun setTabSenders(tabId: Long, addresses: Collection<String>): Boolean =
        dbHelper.setTabSenders(tabId, addresses)

    /** Rule keywords of a tab (a "group"); stored beside its senders, not instead of them. */
    suspend fun setTabKeywords(tabId: Long, keywords: Collection<String>): Boolean =
        dbHelper.setTabKeywords(tabId, keywords)

    suspend fun getTabsForSender(address: String): List<SenderTab> =
        dbHelper.getTabsForSender(address)

    suspend fun setSenderTabs(address: String, tabIds: Collection<Long>) =
        dbHelper.setSenderTabs(address, tabIds)

    /** Clears the silent-spam counter for [address] once the user has opened the conversation. */
    suspend fun markNewSpamSeen(address: String) = dbHelper.markNewSpamSeen(address)

    suspend fun getSenderPreference(address: String): SenderPreference? =
        dbHelper.getSenderPreference(address)

    suspend fun updateSenderPreferredSubId(address: String, preferredSubId: Int) =
        dbHelper.updateSenderPreferredSubId(address, preferredSubId)
}

/**
 * Outcome of [SmsRepository.loadThreads].
 *
 * [pendingSpamMarks] holds the filter verdicts the read had to compute itself. The caller persists
 * them *after* publishing [threads], so the write notification can never race the reload that
 * produced it.
 */
data class ThreadsLoadResult(
    val threads: List<ConversationThread>,
    val pendingSpamMarks: List<SpamMetaWrite>
)

data class SendSmsResult(
    val sent: Boolean,
    val storedInProvider: Boolean
) {
    companion object {
        val NOT_SENT = SendSmsResult(sent = false, storedInProvider = false)
    }
}

data class ContactDetail(
    val name: String,
    val photoUri: String? = null,
    val lookupUri: String? = null
)

data class ContactItem(
    val name: String,
    val number: String,
    val photoUri: String? = null,
    val threadId: Long? = null,
    val snippet: String? = null
)

private data class ThreadProviderRow(
    val threadId: Long,
    val date: Long,
    val messageCount: Int,
    val recipientIds: String,
    val snippet: String,
    val read: Boolean
)

private data class CachedLookupMap<T>(
    val loadedAt: Long,
    val values: Map<String, T>
)

private data class SearchHit(
    val messageId: Long,
    val threadId: Long,
    val address: String,
    val body: String,
    val date: Long,
    val read: Boolean,
    val type: Int,
    val subId: Int
)

private const val LOOKUP_CACHE_TTL_MS = 60_000L
private const val SQLITE_IN_CHUNK_SIZE = 500

@Volatile
private var canonicalCache: CachedLookupMap<String>? = null

@Volatile
private var contactDetailCache: CachedLookupMap<ContactDetail>? = null

