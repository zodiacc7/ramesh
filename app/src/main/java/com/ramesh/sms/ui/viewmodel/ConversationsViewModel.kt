package com.ramesh.sms.ui.viewmodel

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ramesh.sms.R
import com.ramesh.sms.data.db.RameshDatabaseHelper
import com.ramesh.sms.data.model.RuleGroup
import com.ramesh.sms.data.model.ConversationThread
import com.ramesh.sms.data.model.SearchMessageResult
import com.ramesh.sms.data.model.SenderTab
import com.ramesh.sms.data.model.SimInfo
import com.ramesh.sms.data.repository.SmsRepository
import com.ramesh.sms.data.util.AppLanguage
import com.ramesh.sms.data.util.ConversationDraftStore
import com.ramesh.sms.data.util.AppPreferences
import com.ramesh.sms.data.util.JalaliScope
import com.ramesh.sms.data.util.showsJalaliDates
import com.ramesh.sms.data.util.LockScreenPrivacy
import com.ramesh.sms.data.util.PhoneNumberKeys
import com.ramesh.sms.data.util.UserPreferences
import com.ramesh.sms.data.util.threadMatchesTab
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

data class TabCounterVisibility(val showTotal: Boolean = true, val showNew: Boolean = true)

data class ConversationsUiState(
    val isLoading: Boolean = true,
    val isSearching: Boolean = false,
    val threads: List<ConversationThread> = emptyList(),
    val filteredThreads: List<ConversationThread> = emptyList(),
    val matchingMessages: List<SearchMessageResult> = emptyList(),
    val searchQuery: String = "",
    val isDefaultSmsApp: Boolean = false,
    val hasSmsPermission: Boolean = true,
    val error: String? = null,
    val tabs: List<SenderTab> = emptyList(),
    val tabCounterVisibility: Map<Long, TabCounterVisibility> = emptyMap(),
    /** Rule groups the tab editor offers as filters. */
    val groups: List<RuleGroup> = emptyList(),
    val selectedTabId: Long? = null,
    val availableSims: List<SimInfo> = emptyList(),
    val selectedSimFilterSubId: Int? = null,
    val enableDateTapShamsiToggle: Boolean = true,
    val showNotificationDeleteAction: Boolean = false,
    val showTabs: Boolean = true,
    val showSimFilter: Boolean = true,
    val noSpamForContacts: Boolean = false,
    val deliveryReports: Boolean = false,
    val sendDelaySeconds: Int = 0,
    val autoDeleteLimit: Int = 0,
    /** Delete spam this many days after it arrived; 0 = never. */
    val spamAutoDeleteDays: Int = 0,
    val lockScreenPrivacy: LockScreenPrivacy = LockScreenPrivacy.FULL,
    val appLanguage: AppLanguage = AppLanguage.SYSTEM,
    /** Show a SIM slot badge next to each conversation (only meaningful with 2+ SIMs). */
    val showSimBadge: Boolean = true,
    /** Jalali calendar scope: inside chats only, or everywhere. */
    val jalaliScope: JalaliScope = JalaliScope.CHAT_ONLY,
    /**
     * Whether every conversation list draws Jalali dates.
     *
     * Resolved once from both calendar preferences, so the All tab, every custom tab and the search
     * results can no longer disagree with each other or with the chat screen.
     */
    val useShamsiInLists: Boolean = false,
    /** Position of the "All" pseudo tab inside the tab strip. */
    val allTabIndex: Int = 0,
    /** Conversations waiting out the undo window before they are really deleted. */
    val pendingDeleteIds: Set<Long> = emptySet(),
    /** Tabs waiting out the undo window before they are really deleted. */
    val pendingDeleteTabIds: Set<Long> = emptySet(),
    /** When the current undo window closes; 0 when nothing is waiting. */
    val undoUntil: Long = 0L,
    /** Whether freshly filtered spam is marked as new (Settings toggle). */
    val showNewSpam: Boolean = true,
    /** Play the message tone when a message is sent. */
    val sendSound: Boolean = false,
    /** Play the message tone when a delivery report arrives. */
    val deliverySound: Boolean = false,
    /** Show the contact name under a phone number found inside a message. */
    val showContactNamesInMessages: Boolean = false,
    /** Whether the built-in "All" tab is part of the strip. */
    val showAllTab: Boolean = true,
    val showTabConversationCount: Boolean = true,
    val showTabNewCount: Boolean = true,
    /** Conversations held at the top of the list. Local only - see [pinnedThreadIds]. */
    val pinnedThreadIds: Set<Long> = emptySet(),
    /** Forces StateFlow to publish pin-order changes because Set equality ignores iteration order. */
    val pinOrderRevision: Long = 0L,
    /** Changes whenever a delete request came back from the provider empty handed. */
    val deleteFailureTick: Long = 0L
)

/** Id used for the "All" pseudo tab while reordering the tab strip (matches ALL_TAB_ID). */
const val ALL_TAB_SENTINEL = -1L

/** How long a deletion can be undone. The top bar shows the undo icon for this long. */
const val UNDO_DELETE_WINDOW_MILLIS = 20_000L

class ConversationsViewModel(
    application: Application,
    private val userPreferences: UserPreferences
) : AndroidViewModel(application) {

    constructor(application: Application) : this(application, AppPreferences(application))

    private val repository = SmsRepository(application, userPreferences)
    private val draftStore = ConversationDraftStore(application)
    private val dbHelper = RameshDatabaseHelper.getInstance(application)
    private var searchJob: Job? = null
    private val pendingDeletes = mutableMapOf<Long, Job>()
    private val pendingTabDeletes = mutableMapOf<Long, Job>()
    private val refreshScheduler = RefreshScheduler(viewModelScope) { refreshThreads() }
    private var defaultSmsCheckJob: Job? = null
    private var observerDebounceJob: Job? = null

    /** True once the tab strip has been read, so the launch default is applied only once. */
    private var initialTabApplied = false
    private var smsContentObserver: ContentObserver? = null

    private val _uiState = MutableStateFlow(
        ConversationsUiState(
            enableDateTapShamsiToggle = userPreferences.enableDateTapShamsiToggle,
            showNotificationDeleteAction = userPreferences.showNotificationDeleteAction,
            showTabs = userPreferences.showTabs,
            showSimFilter = userPreferences.showSimFilter,
            noSpamForContacts = userPreferences.noSpamForContacts,
            deliveryReports = userPreferences.deliveryReports,
            sendDelaySeconds = userPreferences.sendDelaySeconds,
            autoDeleteLimit = userPreferences.autoDeleteLimit,
            spamAutoDeleteDays = userPreferences.spamAutoDeleteDays,
            lockScreenPrivacy = userPreferences.lockScreenPrivacy,
            appLanguage = userPreferences.appLanguage,
            allTabIndex = userPreferences.allTabIndex,
            showSimBadge = userPreferences.showSimBadge,
            jalaliScope = userPreferences.jalaliScope,
            showNewSpam = userPreferences.showNewSpam,
            sendSound = userPreferences.sendSound,
            deliverySound = userPreferences.deliverySound,
            showContactNamesInMessages = userPreferences.showContactNamesInMessages,
            showAllTab = userPreferences.showAllTab,
            showTabConversationCount = userPreferences.showTabConversationCount,
            showTabNewCount = userPreferences.showTabNewCount,
            useShamsiInLists = showsJalaliDates(
                userPreferences.jalaliScope,
                userPreferences.showShamsiDate
            )
        )
    )
    val uiState: StateFlow<ConversationsUiState> = _uiState.asStateFlow()

    val selectedThreadIds = mutableStateSetOf<Long>()
    var isSelectionMode by mutableStateOf(false)
        private set

    init {
        registerSmsContentObserver()
        seedBuiltInTabs()
        loadTabs()
        loadThreads()
        viewModelScope.launch {
            dbHelper.rulesChanged.drop(1).collect { loadThreads(silent = true, force = true) }
        }
        viewModelScope.launch {
            dbHelper.prefsChanged.drop(1).collect { loadThreads(silent = true, force = true) }
        }
        viewModelScope.launch {
            dbHelper.spamMetaChanged.drop(1).collect { loadThreads(silent = true, force = true) }
        }
        viewModelScope.launch {
            dbHelper.tabsChanged.collect { loadTabs() }
        }
        viewModelScope.launch {
            repository.simRepository.observeActiveSims().collect { sims ->
                val current = _uiState.value
                val validFilter = if (current.selectedSimFilterSubId != null && sims.any { it.subscriptionId == current.selectedSimFilterSubId }) {
                    current.selectedSimFilterSubId
                } else {
                    null
                }
                _uiState.value = current.copy(
                    availableSims = sims,
                    selectedSimFilterSubId = validFilter,
                    filteredThreads = filterThreads(
                        threads = current.threads,
                        query = current.searchQuery.trim(),
                        selectedTabId = current.selectedTabId,
                        tabs = current.tabs,
                        selectedSimFilterSubId = validFilter
                    )
                )
            }
        }
    }

    /**
     * Creates the three built-in tabs the inbox is supposed to start with:
     * Contacts (only contacts), Other (unknown senders that are not spam) and Spam (spam only).
     *
     * "All" is not a database row - it is a pseudo tab drawn at [allTabIndex] - so the order
     * Contacts | Other | All | Spam comes from putting All at index 2. Runs once: a user who
     * deletes one of them does not get it back on the next launch.
     */
    private fun seedBuiltInTabs() {
        if (userPreferences.defaultTabsSeeded) return
        viewModelScope.launch {
            val app = getApplication<Application>()
            // Anything the user already had keeps its order, but after the built-ins.
            repository.shiftTabSortOrders(3)
            repository.createTab(
                name = app.getString(R.string.tab_builtin_contacts),
                filterMask = SenderTab.MASK_CONTACTS_ONLY,
                sortOrder = 0
            )
            repository.createTab(
                name = app.getString(R.string.tab_builtin_other),
                filterMask = SenderTab.MASK_NON_CONTACTS_ONLY or SenderTab.MASK_NON_SPAM_ONLY,
                sortOrder = 1
            )
            repository.createTab(
                name = app.getString(R.string.tab_builtin_spam),
                filterMask = SenderTab.MASK_SPAM_ONLY,
                sortOrder = 2
            )
            userPreferences.defaultTabsSeeded = true
            userPreferences.allTabIndex = 2
            _uiState.value = _uiState.value.copy(allTabIndex = 2)
            loadTabs()
        }
    }

    /**
     * Opens (and refreshes) the undo window.
     *
     * Every deletion in the app shares one window: the top bar shows a single undo icon for
     * [UNDO_DELETE_WINDOW_MILLIS] and it brings back everything deleted inside that window.
     */
    private fun openUndoWindow() {
        _uiState.value = _uiState.value.copy(
            undoUntil = System.currentTimeMillis() + UNDO_DELETE_WINDOW_MILLIS
        )
    }

    /** Brings back every conversation and tab waiting out the undo window. */
    fun undoPendingDeletions() {
        val pendingThreads = _uiState.value.pendingDeleteIds
        val pendingTabs = _uiState.value.pendingDeleteTabIds
        pendingThreads.forEach { pendingDeletes.remove(it)?.cancel() }
        pendingTabs.forEach { pendingTabDeletes.remove(it)?.cancel() }
        _uiState.value = _uiState.value.copy(
            pendingDeleteIds = emptySet(),
            pendingDeleteTabIds = emptySet(),
            undoUntil = 0L
        )
        if (pendingTabs.isNotEmpty()) {
            // The tab rows are only hidden while they wait; reloading brings them back.
            loadTabs()
        }
    }

    fun onInboxResumed() {
        _uiState.value = _uiState.value.copy(
            enableDateTapShamsiToggle = userPreferences.enableDateTapShamsiToggle,
            showNotificationDeleteAction = userPreferences.showNotificationDeleteAction,
            showTabs = userPreferences.showTabs,
            showSimFilter = userPreferences.showSimFilter,
            noSpamForContacts = userPreferences.noSpamForContacts,
            deliveryReports = userPreferences.deliveryReports,
            sendDelaySeconds = userPreferences.sendDelaySeconds,
            autoDeleteLimit = userPreferences.autoDeleteLimit,
            spamAutoDeleteDays = userPreferences.spamAutoDeleteDays,
            lockScreenPrivacy = userPreferences.lockScreenPrivacy,
            appLanguage = userPreferences.appLanguage,
            allTabIndex = userPreferences.allTabIndex,
            showSimBadge = userPreferences.showSimBadge,
            jalaliScope = userPreferences.jalaliScope,
            showNewSpam = userPreferences.showNewSpam,
            sendSound = userPreferences.sendSound,
            deliverySound = userPreferences.deliverySound,
            showContactNamesInMessages = userPreferences.showContactNamesInMessages,
            showAllTab = userPreferences.showAllTab,
            showTabConversationCount = userPreferences.showTabConversationCount,
            showTabNewCount = userPreferences.showTabNewCount,
            useShamsiInLists = showsJalaliDates(
                userPreferences.jalaliScope,
                userPreferences.showShamsiDate
            )
        )
        repository.invalidateLookupCaches()
        checkDefaultSmsStatus()
        loadTabs()
        loadThreads(silent = true, force = true)
    }

    fun clearUnreadForThread(threadId: Long) {
        val current = _uiState.value
        val updatedThreads = current.threads.map { thread ->
            if (thread.threadId == threadId && (thread.unreadCount > 0 || thread.isUnreadSpam || thread.newSpamCount > 0)) {
                thread.copy(
                    unreadCount = 0,
                    normalUnreadCount = 0,
                    isUnreadSpam = false,
                    newSpamCount = 0
                )
            } else {
                thread
            }
        }
        if (updatedThreads != current.threads) {
            _uiState.value = current.copy(
                threads = updatedThreads,
                filteredThreads = current.filteredThreads.map { thread ->
                    if (thread.threadId == threadId && (thread.unreadCount > 0 || thread.isUnreadSpam || thread.newSpamCount > 0)) {
                        thread.copy(
                    unreadCount = 0,
                    normalUnreadCount = 0,
                    isUnreadSpam = false,
                    newSpamCount = 0
                )
                    } else {
                        thread
                    }
                }
            )
        }
        viewModelScope.launch {
            repository.markThreadRead(threadId)
            if (updatedThreads != current.threads) {
                repository.saveCachedThreads(updatedThreads)
            }
            // The "new spam" flag itself is cleared by the chat, once its messages are on screen
            // (see ChatViewModel.loadMessages): clearing it here raced the load and the fresh
            // arrivals had already lost their NEW marks by the time they were drawn.
        }
    }

    fun loadThreads(silent: Boolean = false, force: Boolean = false) {
        val hasPermission = ContextCompat.checkSelfPermission(
            getApplication<Application>(),
            Manifest.permission.READ_SMS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPermission) {
            _uiState.value = _uiState.value.copy(
                hasSmsPermission = false,
                isLoading = false,
                error = SMS_PERMISSION_ERROR
            )
            return
        }
        val permissionError = _uiState.value.error == SMS_PERMISSION_ERROR
        if (!_uiState.value.hasSmsPermission || permissionError) {
            _uiState.value = _uiState.value.copy(
                hasSmsPermission = true,
                error = if (permissionError) null else _uiState.value.error
            )
        }

        // Refreshes are queued, never cancelled: cancelling dropped the list the in-flight read
        // had just built, which is how a new SMS (and a freshly applied spam verdict) stayed
        // invisible until the app was restarted. A request that arrives mid-read is served by one
        // follow-up pass instead.
        if (refreshScheduler.isRunning) {
            if (force) refreshScheduler.request()
            return
        }
        refreshScheduler.request()
    }

    private suspend fun refreshThreads() {
        _uiState.value = _uiState.value.copy(
            isDefaultSmsApp = repository.isDefaultSmsApp()
        )

        // Spam the user asked to be rid of after N days goes before the list is read, so the rows
        // it emptied disappear in the same pass. The repository throttles this internally.
        if (_uiState.value.spamAutoDeleteDays > 0) {
            runCatching { repository.purgeOldSpam(_uiState.value.spamAutoDeleteDays) }
        }

        val cached = try {
            repository.getCachedThreads()
        } catch (e: Exception) {
            emptyList()
        }
        val query = _uiState.value.searchQuery.trim()
        val pins = runCatching { repository.getPinnedThreadIds() }.getOrDefault(emptySet())
        if (pins != _uiState.value.pinnedThreadIds) {
            _uiState.value = _uiState.value.copy(pinnedThreadIds = pins)
        }
        if (cached.isNotEmpty() && _uiState.value.threads.isEmpty()) {
            val cachedWithPins = withPinnedFlags(withDraftSnippets(cached), pins)
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                threads = cachedWithPins,
                filteredThreads = filterThreads(cachedWithPins, query)
            )
        } else if (_uiState.value.threads.isEmpty()) {
            _uiState.value = _uiState.value.copy(isLoading = true)
        }

        try {
            val loaded = repository.loadThreads()
            val currentQuery = _uiState.value.searchQuery.trim()
            val loadedWithPins = withPinnedFlags(withDraftSnippets(loaded.threads), pins)
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                threads = loadedWithPins,
                filteredThreads = filterThreads(loadedWithPins, currentQuery),
                error = null
            )
            // Persist the verdicts this read had to compute only now that the list they describe
            // is on screen. Saving inside the read emitted `spamMetaChanged`, which bounced back
            // into this screen and cancelled the very refresh that produced it.
            if (loaded.pendingSpamMarks.isNotEmpty()) {
                dbHelper.saveMessagesFilterMeta(loaded.pendingSpamMarks, notify = false)
            }
            if (currentQuery.length >= SEARCH_MIN_QUERY_LENGTH) {
                val messages = repository.searchAllMessages(currentQuery)
                _uiState.value = _uiState.value.copy(
                    matchingMessages = messages,
                    isSearching = false
                )
            } else {
                _uiState.value = _uiState.value.copy(
                    matchingMessages = emptyList(),
                    isSearching = false
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                error = e.message ?: "Failed to load messages"
            )
        }
    }

    /** Draft text replaces the SMS snippet in the inbox until it is sent or cleared. */
    private fun withDraftSnippets(threads: List<ConversationThread>): List<ConversationThread> =
        threads.map { thread ->
            val draft = draftStore.get(thread.address)
            if (draft.isNotBlank()) thread.copy(snippet = "Draft: $draft") else thread
        }

    private fun scheduleSilentReload() {
        observerDebounceJob?.cancel()
        observerDebounceJob = viewModelScope.launch {
            delay(SMS_OBSERVER_DEBOUNCE_MS)
            loadThreads(silent = true, force = true)
        }
    }

    private fun registerSmsContentObserver() {
        val resolver = getApplication<Application>().contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                scheduleSilentReload()
            }

            override fun onChange(selfChange: Boolean, uri: Uri?) {
                scheduleSilentReload()
            }
        }
        try {
            resolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer)
            smsContentObserver = observer
        } catch (e: Exception) {
            Log.e("ConversationsViewModel", "Failed to register SMS observer", e)
            return
        }
        try {
            resolver.registerContentObserver(Telephony.Threads.CONTENT_URI, true, observer)
        } catch (e: Exception) {
            Log.e("ConversationsViewModel", "Failed to register threads observer", e)
        }
        try {
            resolver.registerContentObserver(Telephony.Sms.Inbox.CONTENT_URI, true, observer)
        } catch (e: Exception) {
            Log.e("ConversationsViewModel", "Failed to register inbox observer", e)
        }
    }

    override fun onCleared() {
        observerDebounceJob?.cancel()
        refreshScheduler.cancel()
        val observer = smsContentObserver
        if (observer != null) {
            try {
                getApplication<Application>().contentResolver.unregisterContentObserver(observer)
            } catch (e: Exception) {
                Log.e("ConversationsViewModel", "Failed to unregister SMS observer", e)
            }
            smsContentObserver = null
        }
        super.onCleared()
    }

    private fun withPinnedFlags(
        threads: List<ConversationThread>,
        pins: Set<Long>
    ): List<ConversationThread> {
        if (pins.isEmpty()) return threads.map { if (it.isPinned) it.copy(isPinned = false) else it }
        return threads.map { it.copy(isPinned = it.threadId in pins) }
    }

    /**
     * Pins or unpins a conversation and reorders the list in the same step, so the row moves under
     * the finger rather than waiting for the next refresh.
     */
    fun setConversationPinned(threadId: Long, pinned: Boolean) {
        val current = _uiState.value
        // A new pin goes to the top, the same as the stored pin time (newest first).
        val pins = if (pinned) setOf(threadId) + current.pinnedThreadIds else current.pinnedThreadIds - threadId
        applyPins(pins)
        viewModelScope.launch { repository.setThreadPinned(threadId, pinned) }
    }

    /** Updates the visible pin order during a drag without writing to storage on every pointer event. */
    fun previewPinnedOrder(order: List<Long>) {
        if (order != _uiState.value.pinnedThreadIds.toList()) {
            applyPins(LinkedHashSet(order))
        }
    }

    /** Puts the pinned conversations in this order (top first) and stores it once the drag ends. */
    fun setPinnedOrder(order: List<Long>) {
        applyPins(LinkedHashSet(order))
        viewModelScope.launch { persistPinOrder() }
    }

    /** Moves a pinned conversation one place up or down among the other pinned conversations. */
    fun movePinned(threadId: Long, up: Boolean) {
        val order = _uiState.value.pinnedThreadIds.toMutableList()
        val index = order.indexOf(threadId)
        val other = if (up) index - 1 else index + 1
        if (index < 0 || other !in order.indices) return
        java.util.Collections.swap(order, index, other)
        applyPins(LinkedHashSet(order))
        viewModelScope.launch { persistPinOrder() }
    }

    /**
     * Writes the on-screen pin order. Writes run one at a time and always send the latest order, so
     * two quick moves cannot undo each other in the database.
     */
    private suspend fun persistPinOrder() {
        pinWriteMutex.withLock {
            repository.setPinOrder(_uiState.value.pinnedThreadIds.toList())
        }
    }

    private val pinWriteMutex = kotlinx.coroutines.sync.Mutex()

    private fun applyPins(pins: Set<Long>) {
        val current = _uiState.value
        val flagged = withPinnedFlags(current.threads, pins)
        _uiState.value = current.copy(
            pinnedThreadIds = pins,
            threads = flagged,
            pinOrderRevision = current.pinOrderRevision + 1L
        )
        _uiState.value = _uiState.value.copy(
            filteredThreads = filterThreads(threads = flagged, query = current.searchQuery.trim())
        )
    }

    private fun filterThreads(
        threads: List<ConversationThread>,
        query: String,
        selectedTabId: Long? = _uiState.value.selectedTabId,
        tabs: List<SenderTab> = _uiState.value.tabs,
        selectedSimFilterSubId: Int? = _uiState.value.selectedSimFilterSubId,
        showTabs: Boolean = _uiState.value.showTabs,
        showSimFilter: Boolean = _uiState.value.showSimFilter
    ): List<ConversationThread> {
        val tab = if (showTabs && selectedTabId != null) tabs.find { it.id == selectedTabId } else null
        // A spam-only conversation has no content left to open, so it never becomes an empty row
        // in the inbox or in a "not spam" filter tab.
        val spamTabSelected = tab?.spamOnly == true
        // The All tab is the one list that must hold everything the phone has: a conversation whose
        // messages are all spam was being dropped from it, which made messages that do exist look
        // missing. Only the per-tab lists keep that rule, where a spam-only row would be empty.
        val usable = threads.filter {
            it.messageCount > 0 && (tab == null || spamTabSelected || !it.spamOnly)
        }
        val tabFiltered = if (tab != null) {
            usable.filter { threadMatchesTab(it, tab) }
        } else {
            usable
        }
        val effectiveSubId = if (showSimFilter) selectedSimFilterSubId else null
        val simFiltered = if (effectiveSubId != null) {
            tabFiltered.filter { it.subId == effectiveSubId }
        } else {
            tabFiltered
        }
        // Pinned first: a stable sort leaves every other row exactly where it was, so nothing about
        // the date order, the tab filter or the search results changes.
        // Pinned rows follow their pin order (top pin first); the rest keep the date order.
        val pinRank = _uiState.value.pinnedThreadIds.withIndex().associate { it.value to it.index }
        fun pinnedFirst(list: List<ConversationThread>): List<ConversationThread> =
            if (list.any { it.isPinned }) {
                list.sortedWith(
                    compareByDescending<ConversationThread> { it.isPinned }
                        .thenBy { pinRank[it.threadId] ?: Int.MAX_VALUE }
                )
            } else {
                list
            }

        if (query.isBlank()) return pinnedFirst(simFiltered)
        return pinnedFirst(simFiltered.filter {
            (it.contactName?.contains(query, ignoreCase = true) == true) ||
                    it.address.contains(query, ignoreCase = true) ||
                    it.snippet.contains(query, ignoreCase = true)
        })
    }

    fun selectSimFilter(subId: Int?) {
        val current = _uiState.value
        if (current.selectedSimFilterSubId == subId) return
        _uiState.value = current.copy(
            selectedSimFilterSubId = subId,
            filteredThreads = filterThreads(
                threads = current.threads,
                query = current.searchQuery.trim(),
                selectedTabId = current.selectedTabId,
                tabs = current.tabs,
                selectedSimFilterSubId = subId
            )
        )
    }

    fun onSearchQueryChanged(query: String) {
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            _uiState.value = _uiState.value.copy(
                searchQuery = query,
                filteredThreads = filterThreads(_uiState.value.threads, ""),
                matchingMessages = emptyList(),
                isSearching = false
            )
            return
        }

        val filtered = filterThreads(_uiState.value.threads, trimmed)
        if (trimmed.length < SEARCH_MIN_QUERY_LENGTH) {
            _uiState.value = _uiState.value.copy(
                searchQuery = query,
                filteredThreads = filtered,
                matchingMessages = emptyList(),
                isSearching = false
            )
            return
        }

        _uiState.value = _uiState.value.copy(
            searchQuery = query,
            filteredThreads = filtered,
            isSearching = true
        )

        searchJob = viewModelScope.launch {
            delay(200)
            val messageResults = repository.searchAllMessages(trimmed)
            _uiState.value = _uiState.value.copy(
                matchingMessages = messageResults,
                isSearching = false
            )
        }
    }

    /** Turns the "new spam" marks on or off everywhere in the inbox. */
    fun setShowNewSpamEnabled(enabled: Boolean) {
        userPreferences.showNewSpam = enabled
        _uiState.value = _uiState.value.copy(showNewSpam = enabled)
    }

    fun setDateTapShamsiEnabled(enabled: Boolean) {
        userPreferences.enableDateTapShamsiToggle = enabled
        _uiState.value = _uiState.value.copy(
            enableDateTapShamsiToggle = enabled
        )
    }

    fun setNotificationDeleteActionEnabled(enabled: Boolean) {
        userPreferences.showNotificationDeleteAction = enabled
        _uiState.value = _uiState.value.copy(
            showNotificationDeleteAction = enabled
        )
    }

    fun setShowTabsEnabled(enabled: Boolean) {
        userPreferences.showTabs = enabled
        val current = _uiState.value
        _uiState.value = current.copy(
            showTabs = enabled,
            filteredThreads = filterThreads(
                threads = current.threads,
                query = current.searchQuery.trim(),
                selectedTabId = current.selectedTabId,
                tabs = current.tabs,
                selectedSimFilterSubId = current.selectedSimFilterSubId,
                showTabs = enabled,
                showSimFilter = current.showSimFilter
            )
        )
    }

    fun setShowSimBadgeEnabled(enabled: Boolean) {
        userPreferences.showSimBadge = enabled
        _uiState.value = _uiState.value.copy(showSimBadge = enabled)
    }

    fun setSendSound(enabled: Boolean) {
        userPreferences.sendSound = enabled
        _uiState.value = _uiState.value.copy(sendSound = enabled)
    }

    fun setDeliverySound(enabled: Boolean) {
        userPreferences.deliverySound = enabled
        _uiState.value = _uiState.value.copy(deliverySound = enabled)
    }

    fun setContactNamesInMessagesEnabled(enabled: Boolean) {
        userPreferences.showContactNamesInMessages = enabled
        _uiState.value = _uiState.value.copy(showContactNamesInMessages = enabled)
    }

    fun setShowTabConversationCount(enabled: Boolean) {
        userPreferences.showTabConversationCount = enabled
        _uiState.value = _uiState.value.copy(showTabConversationCount = enabled)
    }

    fun setShowTabNewCount(enabled: Boolean) {
        userPreferences.showTabNewCount = enabled
        _uiState.value = _uiState.value.copy(showTabNewCount = enabled)
    }

    fun setShowAllTab(enabled: Boolean) {
        userPreferences.showAllTab = enabled
        val current = _uiState.value
        // With no All chip, nothing would be highlighted: move the selection onto the first tab.
        // When there are no tabs at all the list still shows every conversation, and the strip
        // offers "+ New tab", which is the state the user asked for.
        val selection = if (!enabled && current.selectedTabId == null) {
            current.tabs.firstOrNull()?.id
        } else {
            current.selectedTabId
        }
        _uiState.value = current.copy(
            showAllTab = enabled,
            selectedTabId = selection,
            filteredThreads = filterThreads(
                threads = current.threads,
                query = current.searchQuery.trim(),
                selectedTabId = selection,
                tabs = current.tabs,
                selectedSimFilterSubId = current.selectedSimFilterSubId
            )
        )
    }

    fun setJalaliScope(scope: JalaliScope) {
        userPreferences.jalaliScope = scope
        _uiState.value = _uiState.value.copy(
            jalaliScope = scope,
            useShamsiInLists = showsJalaliDates(scope, userPreferences.showShamsiDate)
        )
    }

    fun setShowSimFilterEnabled(enabled: Boolean) {
        userPreferences.showSimFilter = enabled
        val current = _uiState.value
        _uiState.value = current.copy(
            showSimFilter = enabled,
            filteredThreads = filterThreads(
                threads = current.threads,
                query = current.searchQuery.trim(),
                selectedTabId = current.selectedTabId,
                tabs = current.tabs,
                selectedSimFilterSubId = current.selectedSimFilterSubId,
                showTabs = current.showTabs,
                showSimFilter = enabled
            )
        )
    }

    fun setNoSpamForContactsEnabled(enabled: Boolean) {
        userPreferences.noSpamForContacts = enabled
        _uiState.value = _uiState.value.copy(noSpamForContacts = enabled)
        loadThreads(silent = true, force = true)
    }

    /** Turns the spam auto-delete on or off and applies it immediately (0 days = off). */
    fun setSpamAutoDeleteDays(days: Int) {
        val normalised = days.coerceIn(0, 365)
        userPreferences.spamAutoDeleteDays = normalised
        _uiState.value = _uiState.value.copy(spamAutoDeleteDays = normalised)
        viewModelScope.launch {
            repository.purgeOldSpam(normalised, minIntervalMillis = 0L)
            loadThreads(silent = true, force = true)
        }
    }

    fun setDeliveryReportsEnabled(enabled: Boolean) {
        userPreferences.deliveryReports = enabled
        _uiState.value = _uiState.value.copy(deliveryReports = enabled)
    }

    fun setSendDelaySeconds(seconds: Int) {
        userPreferences.sendDelaySeconds = seconds
        _uiState.value = _uiState.value.copy(sendDelaySeconds = seconds)
    }

    fun setAutoDeleteLimit(limit: Int) {
        userPreferences.autoDeleteLimit = limit
        _uiState.value = _uiState.value.copy(autoDeleteLimit = limit)
    }

    fun setAppLanguage(language: AppLanguage) {
        userPreferences.appLanguage = language
        _uiState.value = _uiState.value.copy(appLanguage = language)
    }

    fun setLockScreenPrivacy(privacy: LockScreenPrivacy) {
        userPreferences.lockScreenPrivacy = privacy
        _uiState.value = _uiState.value.copy(lockScreenPrivacy = privacy)
    }

    fun checkDefaultSmsStatus() {
        _uiState.value = _uiState.value.copy(isDefaultSmsApp = repository.isDefaultSmsApp())
    }

    fun refreshDefaultSmsStatus() {
        defaultSmsCheckJob?.cancel()
        checkDefaultSmsStatus()
        if (_uiState.value.isDefaultSmsApp) return
        defaultSmsCheckJob = viewModelScope.launch {
            repeat(10) {
                delay(250)
                checkDefaultSmsStatus()
                if (_uiState.value.isDefaultSmsApp) return@launch
            }
        }
    }

    fun enterSelectionMode(threadId: Long) {
        selectedThreadIds.clear()
        selectedThreadIds.add(threadId)
        isSelectionMode = true
    }

    fun toggleSelectThread(threadId: Long) {
        if (threadId in selectedThreadIds) {
            selectedThreadIds.remove(threadId)
        } else {
            selectedThreadIds.add(threadId)
        }
        isSelectionMode = selectedThreadIds.isNotEmpty()
    }

    fun selectAllThreads() {
        val allFilteredIds = _uiState.value.filteredThreads.map { it.threadId }
        val allSelected = selectedThreadIds.containsAll(allFilteredIds) && allFilteredIds.isNotEmpty()
        if (allSelected) {
            selectedThreadIds.clear()
            isSelectionMode = false
        } else {
            selectedThreadIds.clear()
            selectedThreadIds.addAll(allFilteredIds)
            isSelectionMode = true
        }
    }

    fun clearSelection() {
        selectedThreadIds.clear()
        isSelectionMode = false
    }

    /** Pins every selected conversation, or unpins them all when they are already all pinned. */
    fun setSelectedPinned(pinned: Boolean) {
        selectedThreadIds.toList().forEach { setConversationPinned(it, pinned) }
        selectedThreadIds.clear()
        isSelectionMode = false
    }

    /**
     * Deletes the selection through the same undo window as a single conversation, so the batch
     * is one undoable action instead of an exception to the rule.
     */
    fun deleteSelectedConversations(onComplete: (Int) -> Unit = {}) {
        val targetIds = selectedThreadIds.toSet()
        if (targetIds.isEmpty()) return
        targetIds.forEach { requestDeleteConversation(it) }
        selectedThreadIds.clear()
        isSelectionMode = false
        onComplete(targetIds.size)
    }

    fun markSelectedConversationsRead(onComplete: (Int) -> Unit = {}) {
        val targetIds = selectedThreadIds.toSet()
        if (targetIds.isEmpty()) return

        viewModelScope.launch {
            val count = targetIds.size
            repository.markThreadsRead(targetIds)
            clearSelection()
            loadThreads(silent = true, force = true)
            onComplete(count)
        }
    }

    fun markAllConversationsRead(onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.markAllMessagesRead()
            // Spam is stored already read, so the SMS provider update above leaves its badges
            // untouched; the spam flags are what those badges count.
            repository.markAllNewSpamSeen()
            loadThreads(silent = true, force = true)
            onComplete()
        }
    }

    /**
     * Marks the conversations one tab shows as read.
     *
     * The tab menu needs what the top bar used to do, but scoped: with several tabs, clearing the
     * unread state of the entire inbox from one of them was wrong. [tab] null means the All view.
     */
    fun markTabRead(tab: SenderTab?, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            val targets = _uiState.value.threads.filter { thread ->
                tab == null || threadMatchesTab(thread, tab)
            }
            targets.forEach { repository.markThreadRead(it.threadId) }
            repository.markAllNewSpamSeen()
            loadThreads(silent = true, force = true)
            onComplete()
        }
    }

    /**
     * Deletes every conversation the tab currently shows.
     *
     * Each one goes through [requestDeleteConversation], so the shared 20-second undo window covers
     * the batch: the whole tab comes back from the undo button, not one conversation at a time.
     */
    fun deleteAllInTab(tab: SenderTab): Int {
        val targets = _uiState.value.threads.filter { threadMatchesTab(it, tab) }.map { it.threadId }
        targets.forEach { requestDeleteConversation(it) }
        return targets.size
    }

    fun loadTabs() {
        viewModelScope.launch {
            val tabs = repository.getAllTabs()
            val groups = repository.getAllGroups()
            val current = _uiState.value
            val storedSelection = current.selectedTabId
            val storedStillExists = storedSelection != null && tabs.any { it.id == storedSelection }
            val validSelectedTabId = when {
                storedStillExists -> storedSelection
                // On the very first load the app opens on the first real tab instead of the All
                // pseudo tab, no matter where All currently sits in the strip.
                !initialTabApplied -> tabs.firstOrNull()?.id
                storedSelection == null -> null
                else -> tabs.firstOrNull()?.id
            }
            initialTabApplied = true
            _uiState.value = current.copy(
                tabs = tabs,
                tabCounterVisibility = tabs.associate { it.id to TabCounterVisibility(userPreferences.showTabConversationCount(it.id), userPreferences.showTabNewCount(it.id)) },
                groups = groups,
                selectedTabId = validSelectedTabId,
                filteredThreads = filterThreads(current.threads, current.searchQuery.trim(), validSelectedTabId, tabs)
            )
        }
    }

    /**
     * Scroll position of the inbox list, remembered per tab.
     *
     * The screen itself is disposed while a chat is open, so without this the list came back at the
     * top - the position has to live somewhere that outlives the composable. Only switching tabs is
     * supposed to start at the first row, so [pendingScrollToTop] is raised by [selectTab] alone.
     */
    private val inboxScrollPositions = mutableStateMapOf<Long?, Int>()
    var pendingScrollToTop by mutableStateOf(false)
        private set

    fun inboxScrollIndex(tabId: Long?): Int = inboxScrollPositions[tabId] ?: 0

    fun rememberInboxScrollIndex(tabId: Long?, index: Int) {
        inboxScrollPositions[tabId] = index
    }

    /** True exactly once per tab change, so the list jumps to the top on a real switch only. */
    fun consumeScrollToTop(): Boolean {
        if (!pendingScrollToTop) return false
        pendingScrollToTop = false
        return true
    }

    fun selectTab(tabId: Long?) {
        val current = _uiState.value
        if (current.selectedTabId == tabId) return
        // Re-entering the same tab (back from a chat) must not scroll; a different tab must.
        pendingScrollToTop = true
        // The contacts-only filter is remembered, but filterThreads applies it to the All tab only.
        _uiState.value = current.copy(
            selectedTabId = tabId,
            filteredThreads = filterThreads(current.threads, current.searchQuery.trim(), tabId, current.tabs)
        )
    }

    fun createTab(
        name: String,
        addresses: Collection<String> = emptyList(),
        filterMask: Int = 0,
        groupIds: Collection<Long> = emptyList(),
        negatedGroupIds: Collection<Long> = emptyList(),
        showConversationCount: Boolean = true,
        showNewConversationCount: Boolean = true,
        onCreated: (Long) -> Unit = {}
    ) {
        viewModelScope.launch {
            val id = repository.createTab(name, addresses, filterMask)
            if (id != -1L) {
                if (groupIds.isNotEmpty()) repository.setTabGroups(id, groupIds, negatedGroupIds)
                userPreferences.setShowTabConversationCount(id, showConversationCount)
                userPreferences.setShowTabNewCount(id, showNewConversationCount)
                loadTabs()
                selectTab(id)
                onCreated(id)
            }
        }
    }

    /**
     * Saves a tab edited in the unified editor: name, senders and the content filter mask.
     * Writes everything first and then reloads from the database, so the refreshed state can
     * never clobber the values that were just written.
     */
    fun saveTab(
        tabId: Long,
        name: String,
        addresses: Collection<String>,
        filterMask: Int,
        groupIds: Collection<Long>,
        negatedGroupIds: Collection<Long> = emptyList(),
        showConversationCount: Boolean = true,
        showNewConversationCount: Boolean = true
    ) {
        viewModelScope.launch {
            repository.updateTabName(tabId, name)
            repository.setTabSenders(tabId, addresses)
            repository.updateTabFilterMask(tabId, filterMask)
            repository.setTabGroups(tabId, groupIds, negatedGroupIds)
            userPreferences.setShowTabConversationCount(tabId, showConversationCount)
            userPreferences.setShowTabNewCount(tabId, showNewConversationCount)
            val tabs = repository.getAllTabs()
            val groups = repository.getAllGroups()
            val current = _uiState.value
            val selected = current.selectedTabId?.takeIf { id -> tabs.any { it.id == id } }
            _uiState.value = current.copy(
                tabs = tabs,
                tabCounterVisibility = tabs.associate { it.id to TabCounterVisibility(userPreferences.showTabConversationCount(it.id), userPreferences.showTabNewCount(it.id)) },
                groups = groups,
                selectedTabId = selected,
                filteredThreads = filterThreads(
                    threads = current.threads,
                    query = current.searchQuery.trim(),
                    selectedTabId = selected,
                    tabs = tabs,
                    selectedSimFilterSubId = current.selectedSimFilterSubId
                )
            )
        }
    }

    /** Turns a content filter flag on or off for [tabId] and re-applies the inbox filter. */
    fun setTabFilterFlag(tabId: Long, mask: Int, enabled: Boolean) {
        val current = _uiState.value
        val tab = current.tabs.find { it.id == tabId } ?: return
        val updatedTab = tab.withFlag(mask, enabled)
        val updatedTabs = current.tabs.map { if (it.id == tabId) updatedTab else it }
        _uiState.value = current.copy(
            tabs = updatedTabs,
            filteredThreads = filterThreads(
                threads = current.threads,
                query = current.searchQuery.trim(),
                selectedTabId = current.selectedTabId,
                tabs = updatedTabs,
                selectedSimFilterSubId = current.selectedSimFilterSubId
            )
        )
        viewModelScope.launch {
            repository.updateTabFilterMask(tabId, updatedTab.filterMask)
            // Re-read from the database so the UI matches what was actually persisted.
            val tabs = repository.getAllTabs()
            val fresh = tabs.find { it.id == tabId }
            if (fresh != null && fresh.filterMask != updatedTab.filterMask) {
                val current = _uiState.value
                val revertedTabs = current.tabs.map { if (it.id == tabId) fresh else it }
                _uiState.value = current.copy(
                    tabs = revertedTabs,
                    filteredThreads = filterThreads(
                        threads = current.threads,
                        query = current.searchQuery.trim(),
                        selectedTabId = current.selectedTabId,
                        tabs = revertedTabs,
                        selectedSimFilterSubId = current.selectedSimFilterSubId
                    )
                )
            }
        }
    }

    fun renameTab(tabId: Long, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        val current = _uiState.value
        // Update the in-memory list first so the tab strip shows the new name without a reload.
        _uiState.value = current.copy(
            tabs = current.tabs.map { if (it.id == tabId) it.copy(name = trimmed) else it }
        )
        viewModelScope.launch {
            repository.updateTabName(tabId, trimmed)
        }
    }

    /**
     * Persists a new tab order. [orderedIds] may contain [ALL_TAB_SENTINEL], which moves the
     * "All" pseudo tab; only real tabs are written to the database.
     */
    fun reorderTabs(orderedIds: List<Long>) {
        val current = _uiState.value
        val allIndex = orderedIds.indexOf(ALL_TAB_SENTINEL).takeIf { it >= 0 } ?: current.allTabIndex
        val realIds = orderedIds.filter { it != ALL_TAB_SENTINEL }
        val byId = current.tabs.associateBy { it.id }
        val reordered = realIds.mapNotNull { byId[it] }
        if (reordered.size != current.tabs.size) return
        userPreferences.allTabIndex = allIndex
        _uiState.value = current.copy(tabs = reordered, allTabIndex = allIndex)
        viewModelScope.launch {
            repository.updateTabOrder(realIds)
        }
    }

    /**
     * Hides one conversation right away and deletes it after the undo window, so the user can
     * still take the deletion back without losing messages.
     */
    fun requestDeleteConversation(threadId: Long) {
        val current = _uiState.value
        if (threadId in current.pendingDeleteIds) return
        _uiState.value = current.copy(pendingDeleteIds = current.pendingDeleteIds + threadId)
        openUndoWindow()
        pendingDeletes.remove(threadId)?.cancel()
        pendingDeletes[threadId] = viewModelScope.launch {
            delay(UNDO_DELETE_WINDOW_MILLIS)
            _uiState.value = _uiState.value.copy(
                pendingDeleteIds = _uiState.value.pendingDeleteIds - threadId
            )
            pendingDeletes.remove(threadId)
            selectedThreadIds.remove(threadId)
            if (selectedThreadIds.isEmpty()) isSelectionMode = false
            val deleted = repository.deleteThread(threadId)
            if (deleted) {
                loadThreads(silent = true, force = true)
            } else {
                // The provider refuses writes when Ramesh is not the default SMS app; tell the UI
                // instead of silently putting the conversation back.
                _uiState.value = _uiState.value.copy(deleteFailureTick = System.currentTimeMillis())
            }
        }
    }

    /** Cancels a queued deletion and brings the conversation back. */
    fun undoDeleteConversation(threadId: Long) {
        pendingDeletes.remove(threadId)?.cancel()
        val current = _uiState.value
        if (threadId in current.pendingDeleteIds) {
            val remaining = current.pendingDeleteIds - threadId
            _uiState.value = current.copy(
                pendingDeleteIds = remaining,
                undoUntil = if (remaining.isEmpty() && current.pendingDeleteTabIds.isEmpty()) {
                    0L
                } else {
                    current.undoUntil
                }
            )
        }
    }

    /**
     * Hides a tab and deletes it after the undo window. The row leaves the strip immediately, so
     * the first tap of the two-step bin has a visible effect the second one can confirm.
     */
    fun deleteTab(tabId: Long) {
        if (tabId in _uiState.value.pendingDeleteTabIds) return
        _uiState.value = _uiState.value.copy(
            pendingDeleteTabIds = _uiState.value.pendingDeleteTabIds + tabId
        )
        openUndoWindow()
        pendingTabDeletes.remove(tabId)?.cancel()
        pendingTabDeletes[tabId] = viewModelScope.launch {
            delay(UNDO_DELETE_WINDOW_MILLIS)
            pendingTabDeletes.remove(tabId)
            _uiState.value = _uiState.value.copy(
                pendingDeleteTabIds = _uiState.value.pendingDeleteTabIds - tabId
            )
            if (_uiState.value.selectedTabId == tabId) {
                selectTab(null)
            }
            repository.deleteTab(tabId)
        }
    }

    fun addSelectedToTab(tabId: Long, onComplete: (Int) -> Unit = {}) {
        val targetIds = selectedThreadIds.toSet()
        if (targetIds.isEmpty()) return
        val addresses = _uiState.value.threads
            .filter { it.threadId in targetIds }
            .map { it.address }
        viewModelScope.launch {
            repository.addSendersToTab(tabId, addresses)
            clearSelection()
            onComplete(addresses.size)
        }
    }

    fun addSelectedToTabs(tabIds: Collection<Long>, onComplete: (Int) -> Unit = {}) {
        val targetIds = selectedThreadIds.toSet()
        if (targetIds.isEmpty()) return
        val addresses = _uiState.value.threads
            .filter { it.threadId in targetIds }
            .map { it.address }
        viewModelScope.launch {
            for (tabId in tabIds) {
                repository.addSendersToTab(tabId, addresses)
            }
            clearSelection()
            onComplete(addresses.size)
        }
    }

    fun createTabWithSelected(name: String, onCreated: (Long) -> Unit = {}) {
        val targetIds = selectedThreadIds.toSet()
        val addresses = _uiState.value.threads
            .filter { it.threadId in targetIds }
            .map { it.address }
        viewModelScope.launch {
            val id = repository.createTab(name, addresses)
            clearSelection()
            if (id != -1L) {
                selectTab(id)
                onCreated(id)
            }
        }
    }

    fun setTabSenders(tabId: Long, addresses: Collection<String>) {
        viewModelScope.launch {
            repository.setTabSenders(tabId, addresses)
        }
    }
}

private const val SMS_OBSERVER_DEBOUNCE_MS = 400L
private const val SEARCH_MIN_QUERY_LENGTH = 2
private const val SMS_PERMISSION_ERROR = "SMS permission required"
