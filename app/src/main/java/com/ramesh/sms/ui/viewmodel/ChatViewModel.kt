package com.ramesh.sms.ui.viewmodel

import android.app.Application
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import android.util.Log
import android.telephony.SubscriptionManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ramesh.sms.data.db.RameshDatabaseHelper
import com.ramesh.sms.data.model.FilterAction
import com.ramesh.sms.data.model.FilterRule
import com.ramesh.sms.data.model.PreferredSimMode
import com.ramesh.sms.data.model.RuleCategory
import com.ramesh.sms.data.model.SenderPreference
import com.ramesh.sms.data.model.SenderTab
import com.ramesh.sms.data.model.ConversationThread
import com.ramesh.sms.data.model.SimInfo
import com.ramesh.sms.data.model.SmsMessage
import com.ramesh.sms.data.repository.SendSmsResult
import com.ramesh.sms.data.repository.SmsRepository
import com.ramesh.sms.data.util.PhoneNumberKeys
import com.ramesh.sms.data.util.MessageLinkScanner
import com.ramesh.sms.data.util.MessageSpan
import com.ramesh.sms.data.util.AppLanguage
import com.ramesh.sms.data.util.ConversationDraftStore
import com.ramesh.sms.data.util.AppPreferences
import com.ramesh.sms.data.util.showsJalaliDates
import com.ramesh.sms.data.util.UserPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ChatUiState(
    val isLoading: Boolean = true,
    val threadId: Long = 0,
    val address: String = "",
    val contactName: String? = null,
    val photoUri: String? = null,
    val contactLookupUri: String? = null,
    val messages: List<SmsMessage> = emptyList(),
    val senderPreference: SenderPreference? = null,
    val senderRules: List<FilterRule> = emptyList(),
    val isSending: Boolean = false,
    val error: String? = null,
    val hasMoreOlder: Boolean = true,
    val isLoadingOlder: Boolean = false,
    val availableTabs: List<SenderTab> = emptyList(),
    val senderTabIds: Set<Long> = emptySet(),
    val availableSims: List<SimInfo> = emptyList(),
    val selectedSim: SimInfo? = null,
    val showShamsiDate: Boolean = false,
    val enableDateTapShamsiToggle: Boolean = true,
    /** UI language for date formatting. */
    val appLanguage: AppLanguage = AppLanguage.SYSTEM,
    /** Countdown for the configurable "send delay"; 0 when no message is queued. */
    val pendingSendSecondsLeft: Int = 0,
    /** Length of the delay the queued send is waiting out; the composer fills over it. */
    val pendingSendTotalSeconds: Int = 0,
    /** When the queued send started waiting (epoch ms); the composer's fill runs from this moment. */
    val pendingSendStartedAt: Long = 0L,
    val pendingSendText: String? = null,
    /** Messages hidden while they wait out the undo window before being deleted for real. */
    val pendingDeleteIds: Set<Long> = emptySet(),
    /** Setting: label a group bubble with the sender's contact name instead of leaving it anonymous. */
    val showContactNames: Boolean = false,
    /** True when the thread has more than one sender; a one-to-one chat needs no labels. */
    val isGroupThread: Boolean = false,
    /** Sender address to contact name, for the labels above group bubbles. */
    val participantNames: Map<String, String> = emptyMap(),
    /** Contact names of the numbers written inside the messages, keyed by canonical number. */
    val bodyNumberNames: Map<String, String> = emptyMap(),
    /** When the undo window closes; 0 when nothing is waiting. */
    val undoUntil: Long = 0L,
    /** Whether freshly filtered spam is marked as new (Settings toggle). */
    val showNewSpam: Boolean = true
)

/**
 * Runs the work a deletion still needs after the conversation screen is gone.
 *
 * A process-wide scope is deliberate: the undo window is 20 seconds, and nothing in the app may
 * lose a delete the user already confirmed by navigating away.
 */
private val deleteScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

class ChatViewModel(
    application: Application,
    private val initialThreadId: Long,
    private val initialAddress: String,
    private val initialContactName: String?,
    private val initialMessageId: Long? = null,
    private val userPreferences: UserPreferences = AppPreferences(application)
) : AndroidViewModel(application) {

    private val repository = SmsRepository(application)
    private val draftStore = ConversationDraftStore(application)
    private val dbHelper = RameshDatabaseHelper.getInstance(application)
    val selectedMessageIds = mutableStateSetOf<Long>()
    var isSelectionMode by mutableStateOf(false)
        private set
    var isDeletingSelection by mutableStateOf(false)
        private set
    /**
     * Pending provider deletions, keyed by message id.
     *
     * These jobs do NOT run in [viewModelScope]: this ViewModel is scoped to the chat entry on the
     * back stack, so leaving the screen - which is what pressing back a second after a delete does -
     * cancelled the timer and the message reappeared on the next load. [deleteScope] outlives it.
     */
    private val pendingMessageDeletes = mutableMapOf<Long, Job>()
    private var messagesJob: Job? = null
    private var olderJob: Job? = null
    private var observerDebounceJob: Job? = null
    private var smsContentObserver: ContentObserver? = null
    @Volatile
    private var isScreenResumed = false

    private val _uiState = MutableStateFlow(
        ChatUiState(
            threadId = initialThreadId,
            address = initialAddress,
            contactName = initialContactName,
            showShamsiDate = showsJalaliDates(
                userPreferences.jalaliScope,
                userPreferences.showShamsiDate
            ),
            enableDateTapShamsiToggle = userPreferences.enableDateTapShamsiToggle,
            appLanguage = userPreferences.appLanguage,
            showNewSpam = userPreferences.showNewSpam,
            showContactNames = userPreferences.showContactNamesInMessages,
        )
    )
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    init {
        registerSmsContentObserver()
        loadContactDetails()
        loadMessages()
        loadSenderSettings()
        loadTabs()
        viewModelScope.launch {
            dbHelper.rulesChanged.drop(1).collect {
                loadSenderSettings()
                loadMessages()
            }
        }
        viewModelScope.launch {
            dbHelper.prefsChanged.drop(1).collect {
                loadSenderSettings()
                loadMessages()
            }
        }
        viewModelScope.launch {
            dbHelper.spamMetaChanged.drop(1).collect {
                loadMessages()
            }
        }
        viewModelScope.launch {
            dbHelper.tabsChanged.collect {
                loadTabs()
            }
        }
        viewModelScope.launch {
            repository.simRepository.observeActiveSims().collect { sims ->
                val current = _uiState.value
                val resolved = resolveSelectedSim(
                    activeSims = sims,
                    prefSetting = current.senderPreference?.preferredSubId ?: PreferredSimMode.AUTO,
                    messages = current.messages,
                    currentSelectedSim = current.selectedSim
                )
                _uiState.value = current.copy(
                    availableSims = sims,
                    selectedSim = resolved
                )
            }
        }
    }

    fun loadMessages(markAsRead: Boolean = isScreenResumed) {
        messagesJob?.cancel()
        messagesJob = viewModelScope.launch {
            var currentThreadId = _uiState.value.threadId
            if (currentThreadId <= 0L && initialAddress.isNotBlank()) {
                val resolvedId = repository.getOrCreateThreadId(initialAddress)
                if (resolvedId > 0L) {
                    currentThreadId = resolvedId
                    _uiState.value = _uiState.value.copy(threadId = resolvedId)
                }
            }
            if (markAsRead && currentThreadId > 0L) {
                repository.markThreadRead(currentThreadId)
            }
            val hadMessages = _uiState.value.messages.isNotEmpty()
            if (!hadMessages) {
                _uiState.value = _uiState.value.copy(isLoading = true)
            }
            try {
                val page = repository.getMessagesForThread(
                    threadId = currentThreadId,
                    address = initialAddress,
                    beforeDate = null,
                    limit = MESSAGE_PAGE_SIZE
                )
                if (!hadMessages) {
                    _uiState.value = _uiState.value.copy(
                        messages = page,
                        hasMoreOlder = page.size == MESSAGE_PAGE_SIZE,
                        error = null
                    )
                    // The messages are now in hand (and keep their NEW marks in this state for as
                    // long as the chat is open), so the badge may stop counting them.
                    if (page.any { it.isNewSpam }) {
                        page.firstOrNull { it.isNewSpam }?.address?.let { address ->
                            repository.markNewSpamSeen(address)
                        }
                    }
                    if (initialMessageId != null) {
                        loadUntilMessageVisible(initialMessageId)
                    }
                    _uiState.value = _uiState.value.copy(isLoading = false)
                } else {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        messages = mergeLatestPage(_uiState.value.messages, page),
                        error = null
                    )
                }
                loadParticipantNames(_uiState.value.messages)
                loadBodyNumberNames(_uiState.value.messages)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = e.message ?: "Failed to load chat messages"
                )
            }
        }
    }

    /**
     * Contact names for the people who sent messages in this thread.
     *
     * A one-to-one conversation already says who the other side is in its title, so this only runs
     * for a group thread, where each bubble needs its own sender. Queries are cheap but not free, so
     * the list is capped and everything runs off the main thread.
     */
    private fun loadParticipantNames(messages: List<SmsMessage>) {
        if (!_uiState.value.showContactNames) return
        val senders = messages.asSequence()
            .filter { it.isInbox }
            .map { it.address }
            .filter { it.isNotBlank() }
            .distinct()
            .toList()
        // One person can be stored as 09… and 98…: those are one sender, not a group.
        val people = senders.map { PhoneNumberKeys.canonical(it) }.distinct()
        if (people.size <= 1) {
            if (_uiState.value.participantNames.isNotEmpty() || _uiState.value.isGroupThread) {
                _uiState.value = _uiState.value.copy(participantNames = emptyMap(), isGroupThread = false)
            }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val names = senders.take(MAX_PARTICIPANT_LOOKUPS).mapNotNull { address ->
                repository.resolveContactName(address)?.let { address to it }
            }.toMap()
            _uiState.value = _uiState.value.copy(participantNames = names, isGroupThread = true)
        }
    }

    /**
     * Names for the numbers written inside the messages, when the "contact names" setting is on.
     *
     * Only numbers the phone has a contact for are kept, so a conversation without any known number
     * does no lookups. Capped, and off the main thread like the sender lookups.
     */
    private fun loadBodyNumberNames(messages: List<SmsMessage>) {
        if (!_uiState.value.showContactNames) {
            if (_uiState.value.bodyNumberNames.isNotEmpty()) {
                _uiState.value = _uiState.value.copy(bodyNumberNames = emptyMap())
            }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val numbers = messages.asSequence()
                .flatMap { MessageLinkScanner.scan(it.body).asSequence() }
                .filter { it.kind == MessageSpan.Kind.PHONE }
                .map { it.value }
                .distinct()
                .take(MAX_PARTICIPANT_LOOKUPS)
                .toList()
            val names = numbers.mapNotNull { number ->
                repository.resolveContactName(number)?.let { PhoneNumberKeys.canonical(number) to it }
            }.toMap()
            _uiState.value = _uiState.value.copy(bodyNumberNames = names)
        }
    }

    fun loadOlderMessages() {
        val state = _uiState.value
        if (!state.hasMoreOlder || state.isLoadingOlder || state.isLoading) return
        if (olderJob?.isActive == true) return
        olderJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoadingOlder = true)
            try {
                val beforeDate = _uiState.value.messages.firstOrNull()?.date
                if (beforeDate == null) {
                    _uiState.value = _uiState.value.copy(
                        isLoadingOlder = false,
                        hasMoreOlder = false
                    )
                    return@launch
                }
                val currentThreadId = _uiState.value.threadId.takeIf { it > 0L } ?: initialThreadId
                val page = repository.getMessagesForThread(
                    threadId = currentThreadId,
                    address = initialAddress,
                    beforeDate = beforeDate,
                    limit = MESSAGE_PAGE_SIZE
                )
                val current = _uiState.value.messages
                val existingIds = current.mapTo(HashSet()) { it.id }
                val older = page.filter { it.id !in existingIds }
                _uiState.value = _uiState.value.copy(
                    isLoadingOlder = false,
                    messages = older + current,
                    hasMoreOlder = page.size == MESSAGE_PAGE_SIZE && older.isNotEmpty()
                )
            } catch (_: Exception) {
                _uiState.value = _uiState.value.copy(isLoadingOlder = false)
            }
        }
    }

    private suspend fun loadUntilMessageVisible(messageId: Long) {
        var pagesLoaded = 0
        while (pagesLoaded < MAX_TARGET_PAGES) {
            val state = _uiState.value
            if (state.messages.any { it.id == messageId }) return
            if (!state.hasMoreOlder) return
            val beforeDate = state.messages.firstOrNull()?.date ?: return
            val currentThreadId = _uiState.value.threadId.takeIf { it > 0L } ?: initialThreadId
            val page = repository.getMessagesForThread(
                threadId = currentThreadId,
                address = initialAddress,
                beforeDate = beforeDate,
                limit = MESSAGE_PAGE_SIZE
            )
            val current = _uiState.value.messages
            val existingIds = current.mapTo(HashSet()) { it.id }
            val older = page.filter { it.id !in existingIds }
            _uiState.value = _uiState.value.copy(
                messages = older + current,
                hasMoreOlder = page.size == MESSAGE_PAGE_SIZE && older.isNotEmpty()
            )
            pagesLoaded++
            if (older.isEmpty()) return
        }
    }

    private fun mergeLatestPage(
        existing: List<SmsMessage>,
        latestPage: List<SmsMessage>
    ): List<SmsMessage> {
        if (latestPage.isEmpty()) return existing
        val latestIds = HashSet<Long>(latestPage.size)
        var minDate = Long.MAX_VALUE
        for (msg in latestPage) {
            latestIds.add(msg.id)
            if (msg.date < minDate) minDate = msg.date
        }
        val olderKept = existing.filter { it.id !in latestIds && it.date < minDate }
        if (olderKept.isEmpty()) return latestPage
        return olderKept + latestPage
    }

    fun loadSenderSettings() {
        viewModelScope.launch {
            try {
                val pref = dbHelper.getSenderPreference(initialAddress)
                val senderRules = dbHelper.getSenderRules(initialAddress)
                _uiState.value = _uiState.value.copy(
                    senderPreference = pref,
                    senderRules = senderRules
                )
                val resolvedSim = resolveSelectedSim(
                    activeSims = _uiState.value.availableSims,
                    prefSetting = pref?.preferredSubId ?: PreferredSimMode.AUTO,
                    messages = _uiState.value.messages,
                    currentSelectedSim = _uiState.value.selectedSim
                )
                _uiState.value = _uiState.value.copy(selectedSim = resolvedSim)
            } catch (e: Exception) {
                Log.w("ChatViewModel", "Failed to load sender settings", e)
            }
        }
    }

    fun toggleSim() {
        val current = _uiState.value
        val sims = current.availableSims
        if (sims.size <= 1) return
        val currentIndex = sims.indexOfFirst { it.subscriptionId == current.selectedSim?.subscriptionId }
        val nextIndex = if (currentIndex in sims.indices) (currentIndex + 1) % sims.size else 0
        _uiState.value = current.copy(selectedSim = sims[nextIndex])
    }

    fun selectSim(sim: SimInfo) {
        _uiState.value = _uiState.value.copy(selectedSim = sim)
    }

    fun setPreferredSim(mode: Int) {
        viewModelScope.launch {
            repository.updateSenderPreferredSubId(initialAddress, mode)
            val pref = repository.getSenderPreference(initialAddress)
            val resolved = resolveSelectedSim(
                activeSims = _uiState.value.availableSims,
                prefSetting = mode,
                messages = _uiState.value.messages,
                currentSelectedSim = null
            )
            _uiState.value = _uiState.value.copy(
                senderPreference = pref,
                selectedSim = resolved
            )
        }
    }

    private fun resolveSelectedSim(
        activeSims: List<SimInfo>,
        prefSetting: Int,
        messages: List<SmsMessage>,
        currentSelectedSim: SimInfo?
    ): SimInfo? {
        if (activeSims.isEmpty()) return null
        if (activeSims.size == 1) return activeSims.first()

        // If user already manually toggled a SIM in this conversation session, retain it
        if (currentSelectedSim != null && activeSims.any { it.subscriptionId == currentSelectedSim.subscriptionId }) {
            return currentSelectedSim
        }

        // 1. Explicit SIM preference
        if (prefSetting >= 0) {
            val matched = activeSims.find { it.subscriptionId == prefSetting }
            if (matched != null) return matched
        }

        // 2. System default SIM preference
        val defaultSubId = repository.simRepository.getDefaultSmsSubscriptionId()
        if (prefSetting == PreferredSimMode.SYSTEM_DEFAULT) {
            val matched = activeSims.find { it.subscriptionId == defaultSubId }
            if (matched != null) return matched
        }

        // 3. AUTO: check latest message with valid SIM in thread
        val latestMessageWithSim = messages.lastOrNull {
            it.subId != SubscriptionManager.INVALID_SUBSCRIPTION_ID
        }
        if (latestMessageWithSim != null) {
            val matched = activeSims.find { it.subscriptionId == latestMessageWithSim.subId }
            if (matched != null) return matched
        }

        return activeSims.find { it.subscriptionId == defaultSubId } ?: activeSims.first()
    }

    private var pendingSendJob: Job? = null

    /**
     * Queues an outgoing message. When the user configured a send delay, a visible countdown
     * runs first and [cancelPendingSend] aborts it; otherwise the SMS is dispatched at once.
     */
    /** The cached conversations the "forward to" picker offers, minus this one. */
    suspend fun forwardTargets(): List<ConversationThread> =
        dbHelper.getCachedThreads().filter { it.threadId != initialThreadId }

    /**
     * Sends [body] to another conversation.
     *
     * A forward is a normal SMS, so it goes through the same repository call the composer uses. It
     * deliberately skips the send-delay countdown: that delay exists so a message the user just
     * typed can still be cancelled, not to slow down a deliberate forward.
     */
    fun forwardMessage(body: String, address: String, onComplete: (SendSmsResult) -> Unit = {}) {
        viewModelScope.launch {
            onComplete(repository.sendSms(address, body))
        }
    }

    fun getDraft(): String = draftStore.get(initialAddress)

    fun saveDraft(text: String) = draftStore.save(initialAddress, text)

    fun clearDraft() = draftStore.clear(initialAddress)

    fun sendMessage(text: String, onComplete: (SendSmsResult) -> Unit = {}) {
        if (text.isBlank()) return
        if (pendingSendJob?.isActive == true) return

        val delaySeconds = userPreferences.sendDelaySeconds
        if (delaySeconds <= 0) {
            dispatchMessage(text, onComplete)
            return
        }

        val startedAt = System.currentTimeMillis()
        pendingSendJob = viewModelScope.launch {
            try {
                for (remaining in delaySeconds downTo 1) {
                    _uiState.value = _uiState.value.copy(
                        pendingSendText = text,
                        pendingSendSecondsLeft = remaining,
                        pendingSendTotalSeconds = delaySeconds,
                        pendingSendStartedAt = startedAt
                    )
                    delay(1_000L)
                }
                _uiState.value = _uiState.value.copy(
                    pendingSendText = null,
                    pendingSendSecondsLeft = 0,
                    pendingSendStartedAt = 0L
                )
                dispatchMessage(text, onComplete)
            } catch (cancelled: CancellationException) {
                _uiState.value = _uiState.value.copy(
                    pendingSendText = null,
                    pendingSendSecondsLeft = 0,
                    pendingSendStartedAt = 0L
                )
                throw cancelled
            }
        }
    }

    /** Aborts a queued send before the delay elapsed. */
    fun cancelPendingSend(): String? {
        val queued = _uiState.value.pendingSendText
        pendingSendJob?.cancel()
        pendingSendJob = null
        _uiState.value = _uiState.value.copy(
            pendingSendText = null,
            pendingSendSecondsLeft = 0,
            pendingSendStartedAt = 0L
        )
        return queued
    }

    private fun dispatchMessage(text: String, onComplete: (SendSmsResult) -> Unit) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSending = true)
            val subIdToSend = _uiState.value.selectedSim?.subscriptionId
            val result = repository.sendSms(initialAddress, text, subIdToSend)
            _uiState.value = _uiState.value.copy(isSending = false)
            if (result.sent) {
                clearDraft()
                loadMessages()
            }
            onComplete(result)
        }
    }

    fun toggleSpamReveal(messageId: Long, isRevealed: Boolean) {
        viewModelScope.launch {
            repository.revealSpamMessage(messageId, isRevealed)
            // Update local state in-place for instant UI responsiveness
            val updated = _uiState.value.messages.map {
                if (it.id == messageId) it.copy(isRevealed = isRevealed) else it
            }
            _uiState.value = _uiState.value.copy(messages = updated)
        }
    }

    /** Toggles an emoji reaction: picking the current emoji again removes it. */
    fun toggleReaction(messageId: Long, emoji: String) {
        viewModelScope.launch {
            val current = _uiState.value.messages.firstOrNull { it.id == messageId }?.reaction
            val next = if (current == emoji) null else emoji
            repository.setReaction(messageId, next)
            val updated = _uiState.value.messages.map {
                if (it.id == messageId) it.copy(reaction = next) else it
            }
            _uiState.value = _uiState.value.copy(messages = updated)
        }
    }

    fun markMessageNotSpam(messageId: Long) {
        viewModelScope.launch {
            repository.markMessageNotSpam(messageId)
            val updated = _uiState.value.messages.map {
                if (it.id == messageId) it.copy(isSpam = false, isRevealed = true) else it
            }
            _uiState.value = _uiState.value.copy(messages = updated)
        }
    }

    /**
     * Hides a message and deletes it for real when the undo window closes.
     *
     * Deleting immediately (and offering an "undo" that re-inserted rows) would mean writing back
     * into the SMS provider, which only a default SMS app may do reliably. Hiding first makes undo
     * a local cancellation instead of a restore, so it works on any install.
     */
    fun deleteMessage(messageId: Long) {
        if (messageId in _uiState.value.pendingDeleteIds) return
        _uiState.value = _uiState.value.copy(
            pendingDeleteIds = _uiState.value.pendingDeleteIds + messageId,
            undoUntil = System.currentTimeMillis() + UNDO_DELETE_WINDOW_MILLIS
        )
        pendingMessageDeletes.remove(messageId)?.cancel()
        pendingMessageDeletes[messageId] = deleteScope.launch {
            delay(UNDO_DELETE_WINDOW_MILLIS)
            pendingMessageDeletes.remove(messageId)
            commitDelete(messageId)
        }
    }

    /** Removes one message for real and drops it from the list if the screen is still alive. */
    private suspend fun commitDelete(messageId: Long) {
        _uiState.value = _uiState.value.copy(
            pendingDeleteIds = _uiState.value.pendingDeleteIds - messageId
        )
        if (repository.deleteMessage(messageId)) {
            val updated = _uiState.value.messages.filter { it.id != messageId }
            _uiState.value = _uiState.value.copy(messages = updated)
        }
    }

    /** Brings back every message waiting out the undo window. */
    fun undoPendingDeletions() {
        val pending = _uiState.value.pendingDeleteIds
        if (pending.isEmpty()) return
        pending.forEach { pendingMessageDeletes.remove(it)?.cancel() }
        _uiState.value = _uiState.value.copy(pendingDeleteIds = emptySet(), undoUntil = 0L)
    }

    /** Clears the unread badge of this conversation; used by the swipe-to-mark-read action. */
    fun markConversationRead() {
        val threadId = _uiState.value.threadId
        if (threadId <= 0L) return
        viewModelScope.launch {
            repository.markThreadRead(threadId)
        }
    }

    fun enterSelectionMode(messageId: Long) {
        selectedMessageIds.clear()
        selectedMessageIds.add(messageId)
        isSelectionMode = true
    }

    /** Selects every message currently loaded, for the "select all" entry in the selection bar. */
    fun selectAllMessages() {
        _uiState.value.messages.forEach { selectedMessageIds.add(it.id) }
        isSelectionMode = selectedMessageIds.isNotEmpty()
    }

    /** The double check in the selection bar: marks the conversation read. */
    fun markSelectedMessagesRead() {
        val threadId = _uiState.value.threadId
        viewModelScope.launch {
            if (threadId > 0L) repository.markThreadRead(threadId)
            _uiState.value = _uiState.value.copy(
                messages = _uiState.value.messages.map { message ->
                    if (message.isInbox) message.copy(read = true) else message
                }
            )
            clearSelection()
        }
    }

    fun toggleSelectMessage(messageId: Long) {
        if (messageId in selectedMessageIds) {
            selectedMessageIds.remove(messageId)
        } else {
            selectedMessageIds.add(messageId)
        }
        isSelectionMode = selectedMessageIds.isNotEmpty()
    }

    fun clearSelection() {
        selectedMessageIds.clear()
        isSelectionMode = false
    }

    fun deleteSelectedMessages(onComplete: (Int) -> Unit = {}) {
        val targetIds = selectedMessageIds.toSet()
        if (targetIds.isEmpty()) return
        targetIds.forEach { deleteMessage(it) }
        selectedMessageIds.clear()
        isSelectionMode = false
        onComplete(targetIds.size)
    }

    /**
     * Applies one of the four contact choices: auto detect (NORMAL, not whitelisted), whitelist
     * (NORMAL, whitelisted), silent or spam. Whitelisting clears any block, so the two never disagree.
     */
    fun updateSenderDefaultAction(action: FilterAction, whitelisted: Boolean = false) {
        viewModelScope.launch {
            val currentPref = _uiState.value.senderPreference ?: SenderPreference(
                address = initialAddress,
                displayName = initialContactName
            )
            val updated = currentPref.copy(
                defaultAction = action,
                isBlocked = action == FilterAction.SPAM && !whitelisted,
                isWhitelisted = whitelisted
            )
            dbHelper.saveSenderPreference(updated)
            _uiState.value = _uiState.value.copy(senderPreference = updated)
        }
    }

    fun addSenderRule(pattern: String, isRegex: Boolean, action: FilterAction, name: String) {
        viewModelScope.launch {
            val rule = FilterRule(
                name = name.ifBlank { "Custom Rule for $initialAddress" },
                pattern = pattern,
                isRegex = isRegex,
                action = action,
                isEnabled = true,
                isPredefined = false,
                category = RuleCategory.CUSTOM,
                senderTarget = initialAddress,
                description = "Sender-specific rule"
            )
            dbHelper.insertCustomRule(rule)
            loadSenderSettings()
        }
    }

    fun loadContactDetails() {
        viewModelScope.launch {
            val detail = withContext(Dispatchers.IO) {
                repository.resolveContactDetail(initialAddress)
            }
            if (detail != null) {
                _uiState.value = _uiState.value.copy(
                    contactName = detail.name,
                    photoUri = detail.photoUri,
                    contactLookupUri = detail.lookupUri
                )
            }
        }
    }

    fun setScreenResumed(resumed: Boolean) {
        isScreenResumed = resumed
        if (resumed) {
            _uiState.value = _uiState.value.copy(
                showShamsiDate = showsJalaliDates(
                userPreferences.jalaliScope,
                userPreferences.showShamsiDate
            ),
                enableDateTapShamsiToggle = userPreferences.enableDateTapShamsiToggle
            )
            loadContactDetails()
        }
    }

    fun toggleShamsiDate() {
        if (!_uiState.value.enableDateTapShamsiToggle) return
        val nextValue = !_uiState.value.showShamsiDate
        userPreferences.showShamsiDate = nextValue
        _uiState.value = _uiState.value.copy(
            showShamsiDate = nextValue
        )
    }

    fun loadTabs() {
        viewModelScope.launch {
            val allTabs = repository.getAllTabs()
            val senderTabs = repository.getTabsForSender(initialAddress)
            _uiState.value = _uiState.value.copy(
                availableTabs = allTabs,
                senderTabIds = senderTabs.map { it.id }.toSet()
            )
        }
    }

    fun toggleSenderTab(tabId: Long, enable: Boolean) {
        viewModelScope.launch {
            if (enable) {
                repository.addSendersToTab(tabId, listOf(initialAddress))
            } else {
                repository.removeSendersFromTab(tabId, listOf(initialAddress))
            }
            loadTabs()
        }
    }

    fun createTabWithCurrentSender(name: String, onCreated: (Long) -> Unit = {}) {
        viewModelScope.launch {
            val id = repository.createTab(name, listOf(initialAddress))
            if (id != -1L) {
                loadTabs()
                onCreated(id)
            }
        }
    }

    private fun registerSmsContentObserver() {
        val resolver = getApplication<Application>().contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                scheduleReload()
            }

            override fun onChange(selfChange: Boolean, uri: Uri?) {
                scheduleReload()
            }
        }
        try {
            resolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer)
            smsContentObserver = observer
        } catch (e: Exception) {
            Log.e("ChatViewModel", "Failed to register SMS observer", e)
        }
    }

    private fun scheduleReload() {
        observerDebounceJob?.cancel()
        observerDebounceJob = viewModelScope.launch {
            delay(SMS_OBSERVER_DEBOUNCE_MS)
            loadMessages()
        }
    }

    override fun onCleared() {
        // Leaving the conversation is not a change of mind. The undo button lives on this screen, so
        // anything still waiting out its undo window is deleted now - otherwise a back press a
        // second after a delete brought the message straight back.
        val waiting = pendingMessageDeletes.keys.toList()
        waiting.forEach { id -> pendingMessageDeletes.remove(id)?.cancel() }
        if (waiting.isNotEmpty()) {
            deleteScope.launch { waiting.forEach { commitDelete(it) } }
        }
        observerDebounceJob?.cancel()
        val observer = smsContentObserver
        if (observer != null) {
            try {
                getApplication<Application>().contentResolver.unregisterContentObserver(observer)
            } catch (e: Exception) {
                Log.e("ChatViewModel", "Failed to unregister SMS observer", e)
            }
            smsContentObserver = null
        }
        super.onCleared()
    }

    companion object {
        private const val MESSAGE_PAGE_SIZE = 100

        /** Cap on contact lookups per group thread; a group bigger than this is labelled by number. */
        private const val MAX_PARTICIPANT_LOOKUPS = 12
        private const val MAX_TARGET_PAGES = 20
        private const val SMS_OBSERVER_DEBOUNCE_MS = 400L
    }
}
