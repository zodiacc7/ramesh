package com.ramesh.sms.ui.screens

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState as animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MarkChatRead
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ramesh.sms.ChatNav
import com.ramesh.sms.R
import com.ramesh.sms.data.model.ConversationThread
import com.ramesh.sms.data.model.SearchMessageResult
import com.ramesh.sms.data.model.SenderTab
import com.ramesh.sms.data.util.AppLanguage
import com.ramesh.sms.data.util.threadMatchesTab
import com.ramesh.sms.receiver.SmsReceiver
import com.ramesh.sms.theme.AppearanceStore
import com.ramesh.sms.theme.PillShape
import com.ramesh.sms.theme.SpamWarningBorderDark
import com.ramesh.sms.theme.SpamWarningBorderLight
import com.ramesh.sms.theme.SpamWarningDark
import com.ramesh.sms.theme.SpamWarningLight
import com.ramesh.sms.theme.SpamWarningOnDark
import com.ramesh.sms.theme.SpamWarningOnLight
import com.ramesh.sms.theme.SquircleCardShape
import com.ramesh.sms.ui.components.AddToTabDialog
import com.ramesh.sms.ui.components.ContactProfileDialog
import com.ramesh.sms.ui.components.ConversationAvatar
import com.ramesh.sms.ui.components.CustomizationSheet
import com.ramesh.sms.ui.components.DefaultSmsBanner
import com.ramesh.sms.ui.components.SearchField
import com.ramesh.sms.ui.components.ALL_TAB_ID
import com.ramesh.sms.ui.components.SenderTabRow
import com.ramesh.sms.ui.components.SimBadge
import com.ramesh.sms.ui.components.SimFilterRow
import com.ramesh.sms.ui.components.TabEditorDialog
import com.ramesh.sms.ui.components.UndoIconButton
import com.ramesh.sms.ui.components.rememberUndoAvailable
import com.ramesh.sms.ui.util.SmsDateFormats
import com.ramesh.sms.ui.util.applicationViewModel
import com.ramesh.sms.ui.util.contentAware
import com.ramesh.sms.ui.util.senderDisplayName
import com.ramesh.sms.ui.viewmodel.ConversationsViewModel
import com.ramesh.sms.ui.viewmodel.UNDO_DELETE_WINDOW_MILLIS
import com.ramesh.sms.util.DefaultSmsAppHelper
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput

private val ListBottomFabPadding = 88.dp
private val AvatarDividerInset = 78.dp
private val NoSelectionIds: Set<Long> = emptySet()

/** Sentinel used by the tab editor to mean "creating a brand new tab". */
private const val NEW_TAB_ID = -1L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationsScreen(
    onNavigateToChat: (ChatNav) -> Unit,
    onNavigateToFilterStudio: () -> Unit,
    onNavigateToCompose: () -> Unit,
    onNavigateToTestLab: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    // See applicationViewModel: the Navigation 3 store decorator has no APPLICATION_KEY.
    viewModel: ConversationsViewModel = applicationViewModel(),
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val selectedThreadIds = viewModel.selectedThreadIds
    val isSelectionMode = viewModel.isSelectionMode
    val context = LocalContext.current

    val defaultSmsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshDefaultSmsStatus()
        viewModel.loadThreads(force = true)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onInboxResumed()
    }

    // Listen for NEW_SMS_RECEIVED broadcast from SmsReceiver so the inbox reloads
    // immediately when a new SMS arrives, without requiring a ContentObserver.
    // The broadcast never leaves the app, so it is registered as not exported.
    val appContext = context.applicationContext
    DisposableEffect(viewModel, appContext) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context?, intent: Intent?) {
                if (intent?.action == SmsReceiver.ACTION_NEW_SMS_RECEIVED) {
                    viewModel.loadThreads(force = true)
                }
            }
        }
        val filter = IntentFilter(SmsReceiver.ACTION_NEW_SMS_RECEIVED)
        // Both calls are guarded: an unregister that fails (the process tearing down while the
        // effect is being disposed, or a receiver that never registered) used to throw out of
        // onDispose, which is a crash with no screen attached to it - exactly the kind that shows up
        // only when leaving the app.
        val registered = runCatching {
            ContextCompat.registerReceiver(
                appContext,
                receiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }.isSuccess
        onDispose {
            if (registered) {
                runCatching { appContext.unregisterReceiver(receiver) }
            }
        }
    }

    val openChat: (ChatNav) -> Unit = { nav ->
        viewModel.clearUnreadForThread(nav.threadId)
        onNavigateToChat(nav)
    }

    val simSlotMap = remember(state.availableSims) {
        state.availableSims.associate { it.subscriptionId to it.slotNumber }
    }
    val hasMultipleSims = state.availableSims.size > 1

    // Two-step delete, no dialogs: the first tap on a bin arms it (filled, red), the second
    // deletes. One flag per place a bin appears.
    var selectionDeleteArmed by remember { mutableStateOf(false) }
    var menuDeleteArmed by remember { mutableStateOf(false) }
    var tabDeleteArmed by remember { mutableStateOf(false) }
    // null = editor closed, NEW_TAB_ID = creating a tab, otherwise the id of the tab being edited.
    var tabEditorId by remember { mutableStateOf<Long?>(null) }
    /** Which tab is waiting for the second "delete all" tap; cleared when the menu closes. */
    var deleteAllArmedTabId by remember { mutableStateOf<Long?>(null) }
    var showAddToTabDialog by remember { mutableStateOf(false) }
    var activeProfileDialogInfo by remember { mutableStateOf<ProfileDialogData?>(null) }
    var showCustomizationSheet by remember { mutableStateOf(false) }
    // Every deletion opens one 20-second undo window in the view model; the icon in the top bar
    // is the only way back. There is no snackbar undo any more.
    // The search field is hidden behind a magnifier button until the user asks for it. A query
    // that survived a trip to a chat keeps the field open, so results are never shown without it.
    var isSearchOpen by remember { mutableStateOf(state.searchQuery.isNotBlank()) }
    val searchFocusRequester = remember { FocusRequester() }
    LaunchedEffect(isSearchOpen) {
        if (isSearchOpen) {
            // Let the field enter the composition before asking for focus.
            delay(120)
            runCatching { searchFocusRequester.requestFocus() }
        }
    }
    val swipeToDelete = AppearanceStore.current.swipeToDelete
    val undoAvailable = rememberUndoAvailable(state.undoUntil)
    // Long press opens the same actions the swipe reveals, so they stay reachable on devices
    // where the system back gesture eats edge swipes.
    var threadOptions by remember { mutableStateOf<ConversationThread?>(null) }
    // A pinned conversation being dragged among the other pinned ones. The row follows the finger;
    // every crossed pin changes order immediately, and release only persists the final order.
    var pinDragId by remember { mutableStateOf<Long?>(null) }
    var pinDragOffset by remember { mutableFloatStateOf(0f) }
    var pinDragOrder by remember { mutableStateOf<List<Long>>(emptyList()) }
    // A refused provider write used to look like "the swipe does nothing"; surface it instead.
    LaunchedEffect(state.deleteFailureTick) {
        if (state.deleteFailureTick > 0L) {
            Toast.makeText(context, R.string.inbox_delete_failed, Toast.LENGTH_LONG).show()
        }
    }

    val requestDeleteConversation: (ConversationThread) -> Unit = { thread ->
        viewModel.requestDeleteConversation(thread.threadId)
    }

    BackHandler(enabled = isSelectionMode) {
        viewModel.clearSelection()
    }
    BackHandler(enabled = isSearchOpen && !isSelectionMode) {
        viewModel.onSearchQueryChanged("")
        isSearchOpen = false
    }

    // The list remembers where it was per tab, so closing a chat lands back on the conversation
    // that was opened; it only jumps to the first row when the tab itself changed.
    val initialScrollIndex = remember(viewModel, state.selectedTabId) {
        viewModel.inboxScrollIndex(state.selectedTabId)
    }
    // A distinct list state per tab prevents an in-flight fling/drag from the previous tab
    // from continuing against the newly filtered conversation list.
    val inboxListState = remember(state.selectedTabId, initialScrollIndex) {
        LazyListState(firstVisibleItemIndex = initialScrollIndex)
    }
    // Pin dragging follows the same adjacent-swap model as the tab strip. The dragged
    // row keeps a pointer-relative offset; after each swap that offset is compensated by the
    // exact slot distance, so a layout pass cannot make the row jump or undo the swap.
    val pinDragScope = rememberCoroutineScope()
    val pinDragEdge = with(LocalDensity.current) { 48.dp.toPx() }
    val pinDragFor: (ConversationThread) -> PinDragHandlers? = { thread ->
        if (thread.isPinned && (!isSelectionMode || thread.threadId in selectedThreadIds)) {
            PinDragHandlers(
                isDragged = pinDragId == thread.threadId,
                offset = if (pinDragId == thread.threadId) pinDragOffset else 0f,
                onStart = {
                    pinDragId = thread.threadId
                    pinDragOffset = 0f
                    pinDragOrder = state.pinnedThreadIds.toList()
                },
                onDrag = { dy ->
                    pinDragOffset += dy
                    val layout = inboxListState.layoutInfo
                    val items = layout.visibleItemsInfo
                    val draggedInfo = items.find { it.key == thread.threadId }
                    if (draggedInfo != null) {
                        val draggedTop = draggedInfo.offset + pinDragOffset
                        when {
                            draggedTop < layout.viewportStartOffset + pinDragEdge ->
                                pinDragScope.launch { inboxListState.scrollBy(-15f) }
                            draggedTop + draggedInfo.size > layout.viewportEndOffset - pinDragEdge ->
                                pinDragScope.launch { inboxListState.scrollBy(15f) }
                        }

                        val visibleThreads = state.filteredThreads
                            .filter { it.threadId !in state.pendingDeleteIds }
                        val visiblePinIds = visibleThreads.asSequence()
                            .filter { it.isPinned }
                            .map { it.threadId }
                            .toSet()
                        val visiblePins = pinDragOrder.filter { it in visiblePinIds }
                        val draggedIndex = visiblePins.indexOf(thread.threadId)
                        if (draggedIndex >= 0) {
                            val draggedCenter = draggedInfo.offset + draggedInfo.size / 2f + pinDragOffset
                            var swapped = false

                            // Move at most one slot per pointer event, just like SenderTabRow.
                            if (draggedIndex < visiblePins.lastIndex) {
                                val nextId = visiblePins[draggedIndex + 1]
                                val nextInfo = items.find { it.key == nextId }
                                if (nextInfo != null &&
                                    draggedCenter > nextInfo.offset + nextInfo.size / 2f
                                ) {
                                    val reorderedVisible = visiblePins.toMutableList().apply {
                                        val value = this[draggedIndex]
                                        this[draggedIndex] = this[draggedIndex + 1]
                                        this[draggedIndex + 1] = value
                                    }
                                    val slots = pinDragOrder.indices.filter {
                                        pinDragOrder[it] in visiblePinIds
                                    }
                                    val merged = pinDragOrder.toMutableList()
                                    slots.forEachIndexed { index, slot ->
                                        merged[slot] = reorderedVisible[index]
                                    }
                                    // The row's layout origin moves down by this distance.
                                    // Compensate so its rendered position stays under the finger.
                                    pinDragOffset -= nextInfo.offset - draggedInfo.offset
                                    pinDragOrder = merged
                                    viewModel.previewPinnedOrder(merged)
                                    // LazyColumn normally anchors the first visible item by key.
                                    // Reordering the first pin changes that key's index and can
                                    // scroll the whole list. Keep the viewport's numeric anchor.
                                    inboxListState.requestScrollToItem(
                                        inboxListState.firstVisibleItemIndex,
                                        inboxListState.firstVisibleItemScrollOffset
                                    )
                                    swapped = true
                                }
                            }

                            // Check the previous neighbour independently, but never perform
                            // a second swap in the same event after moving to the right.
                            if (!swapped && draggedIndex > 0) {
                                val previousId = visiblePins[draggedIndex - 1]
                                val previousInfo = items.find { it.key == previousId }
                                if (previousInfo != null &&
                                    draggedCenter < previousInfo.offset + previousInfo.size / 2f
                                ) {
                                    val reorderedVisible = visiblePins.toMutableList().apply {
                                        val value = this[draggedIndex]
                                        this[draggedIndex] = this[draggedIndex - 1]
                                        this[draggedIndex - 1] = value
                                    }
                                    val slots = pinDragOrder.indices.filter {
                                        pinDragOrder[it] in visiblePinIds
                                    }
                                    val merged = pinDragOrder.toMutableList()
                                    slots.forEachIndexed { index, slot ->
                                        merged[slot] = reorderedVisible[index]
                                    }
                                    // The row's layout origin moves up by this distance.
                                    pinDragOffset += draggedInfo.offset - previousInfo.offset
                                    pinDragOrder = merged
                                    viewModel.previewPinnedOrder(merged)
                                    // Preserve the viewport position when a row moves into slot 0.
                                    inboxListState.requestScrollToItem(
                                        inboxListState.firstVisibleItemIndex,
                                        inboxListState.firstVisibleItemScrollOffset
                                    )
                                }
                            }
                        }
                    }
                },
                onEnd = {
                    if (pinDragOrder.isNotEmpty()) viewModel.setPinnedOrder(pinDragOrder)
                    pinDragId = null
                    pinDragOffset = 0f
                    pinDragOrder = emptyList()
                }
            )
        } else {
            null
        }
    }

    DisposableEffect(inboxListState, state.selectedTabId) {
        // Capture the owner tab for this list state. Reading a mutable "current tab" here could
        // accidentally save the old tab's scroll position under the newly selected tab.
        val listTabId = state.selectedTabId
        onDispose {
            viewModel.rememberInboxScrollIndex(listTabId, inboxListState.firstVisibleItemIndex)
        }
    }
    LaunchedEffect(state.selectedTabId) {
        if (viewModel.consumeScrollToTop()) {
            runCatching { inboxListState.scrollToItem(0) }
            viewModel.rememberInboxScrollIndex(state.selectedTabId, 0)
        }
    }
    val currentlyVisibleThreads = remember(state.filteredThreads, state.pendingDeleteIds) {
        state.filteredThreads.filter { it.threadId !in state.pendingDeleteIds }
    }
    val isDebuggable = remember(context) {
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }

    Scaffold(
        topBar = {
            ConversationsTopBar(
                isSelectionMode = isSelectionMode,
                selectedThreadIds = selectedThreadIds,
                visibleThreads = currentlyVisibleThreads,
                showUndo = undoAvailable,
                onUndo = { viewModel.undoPendingDeletions() },
                threads = state.threads,
                isDebuggable = isDebuggable,
                onClearSelection = { viewModel.clearSelection() },
                onSelectAll = { viewModel.selectAllThreads() },
                onTogglePinSelected = { pinned -> viewModel.setSelectedPinned(pinned) },
                onMarkSelectedRead = {
                    viewModel.markSelectedConversationsRead { count ->
                        Toast.makeText(
                            context,
                            context.getString(R.string.inbox_marked_read_count, count),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                deleteArmed = selectionDeleteArmed,
                onDeleteSelected = {
                    if (selectionDeleteArmed) {
                        selectionDeleteArmed = false
                        viewModel.deleteSelectedConversations { deletedCount ->
                            Toast.makeText(
                                context,
                                context.getString(R.string.inbox_deleted_count, deletedCount),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    } else {
                        selectionDeleteArmed = true
                    }
                },
                showTabs = state.showTabs,
                onAddToTab = { showAddToTabDialog = true },
                onOpenSearch = { isSearchOpen = true },
                onMarkAllRead = {
                    // Spam is stored already read (it never notifies), so `unreadCount` is 0 for a
                    // conversation whose only "new" thing is filtered spam. Counting that as "all
                    // already read" is why the option did nothing when only spam was outstanding.
                    val hasUnread = state.threads.any {
                        it.unreadCount > 0 || it.newSpamCount > 0
                    }
                    if (hasUnread) {
                        viewModel.markAllConversationsRead {
                            Toast.makeText(
                                context,
                                context.getString(R.string.inbox_all_marked_read),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    } else {
                        Toast.makeText(
                            context,
                            context.getString(R.string.inbox_all_already_read),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                onNavigateToTestLab = onNavigateToTestLab,
                onNavigateToFilterStudio = onNavigateToFilterStudio,
                onOpenCustomization = { showCustomizationSheet = true },
                onOpenSettings = onNavigateToSettings
            )
        },
        floatingActionButton = {
            AnimatedVisibility(
                visible = !isSelectionMode,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                SmallFloatingActionButton(
                    onClick = onNavigateToCompose,
                    content = { Icon(Icons.Default.Edit, contentDescription = null) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            }
        },
        modifier = modifier
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedVisibility(
                visible = !isSelectionMode && isSearchOpen,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                    SearchField(
                        query = state.searchQuery,
                        onQueryChange = { viewModel.onSearchQueryChanged(it) },
                        hint = stringResource(R.string.inbox_search_hint),
                        focusRequester = searchFocusRequester,
                        trailing = {
                            // Closes the search and returns to the plain inbox.
                            IconButton(
                                onClick = {
                                    viewModel.onSearchQueryChanged("")
                                    isSearchOpen = false
                                }
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.inbox_close_search),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    )
            }

            AnimatedVisibility(
                visible = !isSelectionMode && state.showTabs,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                SenderTabRow(
                    // A tab waiting out the undo window has already left the strip; bringing it
                    // back is the undo button's job.
                    tabs = state.tabs.filter { it.id !in state.pendingDeleteTabIds },
                    selectedTabId = state.selectedTabId,
                    threads = state.threads,
                    allTabIndex = state.allTabIndex,
                    onSelectTab = { viewModel.selectTab(it) },
                    onCreateTabClick = { tabEditorId = NEW_TAB_ID },
                    onReorderTabs = { viewModel.reorderTabs(it) },
                    showAllTab = state.showAllTab,
                    showConversationCount = state.showTabConversationCount,
                    showNewConversationCount = state.showTabNewCount,
                    tabCounterVisibility = state.tabCounterVisibility,
                    // Both flags belong to the "arm then confirm" taps; the pull-down has to hand
                    // them back, or the next tab opened would already show the red wording.
                    onTabMenuDismissed = {
                        tabDeleteArmed = false
                        deleteAllArmedTabId = null
                    },
                    tabMenu = { tab, closeMenu ->
                        val isAll = tab.id == ALL_TAB_ID
                        if (!isAll) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.tab_row_edit)) },
                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                onClick = {
                                    closeMenu()
                                    tabEditorId = tab.id
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.inbox_mark_all_read)) },
                            leadingIcon = { Icon(Icons.Default.MarkChatRead, contentDescription = null) },
                            onClick = {
                                closeMenu()
                                // Spam is stored read, so its badge counts new spam instead; a tab
                                // whose only unread thing is spam still has something to clear.
                                val hasUnread = state.threads.any {
                                    (it.unreadCount > 0 || it.newSpamCount > 0) &&
                                        (isAll || threadMatchesTab(it, tab))
                                }
                                if (hasUnread) {
                                    viewModel.markTabRead(if (isAll) null else tab) {
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.inbox_all_marked_read),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                } else {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.inbox_all_already_read),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        )
                        if (tab.spamOnly) {
                            // Two taps, no dialog: the shared undo window is the real safety net.
                            val armed = deleteAllArmedTabId == tab.id
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            if (armed) R.string.tab_delete_all_again else R.string.tab_delete_all
                                        )
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        if (armed) Icons.Default.Delete else Icons.Default.DeleteOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    if (!armed) {
                                        deleteAllArmedTabId = tab.id
                                    } else {
                                        val removed = viewModel.deleteAllInTab(tab)
                                        deleteAllArmedTabId = null
                                        closeMenu()
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.tab_delete_all_toast, removed),
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            )
                        }
                        if (isDebuggable) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.inbox_test_lab)) },
                                leadingIcon = { Icon(Icons.Default.BugReport, contentDescription = null) },
                                onClick = {
                                    closeMenu()
                                    onNavigateToTestLab()
                                }
                            )
                        }
                        if (isAll) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.tab_hide_all)) },
                                leadingIcon = { Icon(Icons.Default.VisibilityOff, contentDescription = null) },
                                onClick = {
                                    closeMenu()
                                    viewModel.setShowAllTab(false)
                                }
                            )
                        } else {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            if (tabDeleteArmed) R.string.comp_delete_again else R.string.tab_row_delete
                                        )
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        if (tabDeleteArmed) Icons.Default.Delete else Icons.Default.DeleteOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    if (!tabDeleteArmed) {
                                        tabDeleteArmed = true
                                    } else {
                                        closeMenu()
                                        viewModel.deleteTab(tab.id)
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.inbox_tab_deleted, tab.name),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        tabDeleteArmed = false
                                    }
                                }
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            AnimatedVisibility(
                visible = !isSelectionMode && hasMultipleSims && state.showSimFilter,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                SimFilterRow(
                    availableSims = state.availableSims,
                    selectedSubId = state.selectedSimFilterSubId,
                    threads = state.threads,
                    onSelectSubId = { viewModel.selectSimFilter(it) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (!state.hasSmsPermission) {
                Surface(
                    shape = PillShape,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.sms_permission_needed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                val settingsIntent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                }
                                context.startActivity(settingsIntent)
                            }
                        ) {
                            Text(stringResource(R.string.open_settings))
                        }
                    }
                }
            }

            val loadError = state.error
            if (loadError != null && state.hasSmsPermission) {
                Surface(
                    shape = PillShape,
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = loadError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { viewModel.loadThreads(force = true) }) {
                            Text(stringResource(R.string.retry))
                        }
                    }
                }
            }

            if (!state.isDefaultSmsApp) {
                DefaultSmsBanner(
                    onRequestDefault = {
                        DefaultSmsAppHelper.requestDefaultSmsApp(context) { intent ->
                            defaultSmsLauncher.launch(intent)
                        }
                    },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            val isSearchActive = state.searchQuery.isNotBlank()
            val displayedThreads = currentlyVisibleThreads
            val displayedMessages = state.matchingMessages

            if (state.isLoading && state.threads.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else if (isSearchActive) {
                val hasResults = displayedThreads.isNotEmpty() || displayedMessages.isNotEmpty()

                if (state.isSearching && !hasResults) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                } else if (!hasResults) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.size(80.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = stringResource(R.string.inbox_no_messages),
                                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                        modifier = Modifier.size(40.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "No messages match \"${state.searchQuery}\"",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Try searching for a different keyword or contact name",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        state = inboxListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = ListBottomFabPadding)
                    ) {
                        if (displayedThreads.isNotEmpty()) {
                            item(key = "header_conversations") {
                                SearchSectionHeader(
                                    title = "CONVERSATIONS",
                                    count = displayedThreads.size
                                )
                            }
                            items(
                                items = displayedThreads,
                                key = { "thread_${it.threadId}" },
                                contentType = { "thread" }
                            ) { thread ->
                                SwipeToDeleteContainer(
                                    enabled = swipeToDelete,
                                    onDelete = { requestDeleteConversation(thread) },
                                    onMarkRead = { viewModel.clearUnreadForThread(thread.threadId) }
                                ) {
                                    ConversationItem(
                                        thread = thread,
                                        selectedIds = NoSelectionIds,
                                        isSelectionMode = false,
                                        showNewSpam = state.showNewSpam,
                                        simSlotNumber = if (hasMultipleSims && state.showSimBadge) simSlotMap[thread.subId] else null,
                                        useShamsi = state.useShamsiInLists,
                                        appLanguage = state.appLanguage,
                                        onClick = {
                                            openChat(
                                                ChatNav(
                                                    threadId = thread.threadId,
                                                    address = thread.address,
                                                    contactName = thread.contactName,
                                                    // A spam row opens on the message that was
                                                    // filtered and highlights it, instead of
                                                    // dropping the user at the bottom of the thread
                                                    // to find it themselves.
                                                    initialMessageId = thread.newestSpamMessageId
                                                )
                                            )
                                        },
                                        onLongClick = { threadOptions = thread },
                                        pinDrag = null,
                                        onAvatarClick = {
                                            activeProfileDialogInfo = ProfileDialogData(
                                                threadId = thread.threadId,
                                                address = thread.address,
                                                contactName = thread.contactName,
                                                photoUri = thread.photoUri,
                                                contactLookupUri = thread.contactLookupUri,
                                                isContact = thread.isContact
                                            )
                                        }
                                    )
                                }
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = AvatarDividerInset, end = 16.dp),
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                )
                            }
                        }

                        if (displayedMessages.isNotEmpty()) {
                            item(key = "header_messages") {
                                SearchSectionHeader(
                                    title = "MESSAGES",
                                    count = displayedMessages.size
                                )
                            }
                            items(
                                items = displayedMessages,
                                key = { "msg_${it.messageId}" },
                                contentType = { "search_msg" }
                            ) { msg ->
                                SearchMessageResultItem(
                                    item = msg,
                                    searchQuery = state.searchQuery,
                                    simSlotNumber = if (hasMultipleSims) simSlotMap[msg.subId] else null,
                                    useShamsi = state.useShamsiInLists,
                                    appLanguage = state.appLanguage,
                                    onClick = {
                                        openChat(
                                            ChatNav(
                                                threadId = msg.threadId,
                                                address = msg.address,
                                                contactName = msg.contactName,
                                                initialMessageId = msg.messageId
                                            )
                                        )
                                    },
                                    onAvatarClick = {
                                        activeProfileDialogInfo = ProfileDialogData(
                                            threadId = msg.threadId,
                                            address = msg.address,
                                            contactName = msg.contactName,
                                            photoUri = msg.photoUri,
                                            contactLookupUri = msg.contactLookupUri,
                                            isContact = !msg.contactName.isNullOrBlank()
                                        )
                                    }
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = AvatarDividerInset, end = 16.dp),
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                )
                            }
                        }
                    }
                }
            } else if (displayedThreads.isEmpty()) {
                val selectedTab = if (state.showTabs) state.selectedTabId?.let { id -> state.tabs.find { it.id == id } } else null
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.size(80.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (selectedTab != null) Icons.Default.FolderOpen
                                    else Icons.Default.Shield,
                                    contentDescription = stringResource(R.string.inbox_no_messages),
                                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                    modifier = Modifier.size(40.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = if (selectedTab != null) "No conversations in \"${selectedTab.name}\""
                            else "No SMS messages found",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (selectedTab != null) {
                                if (selectedTab.senderAddresses.isEmpty()) {
                                    "No senders have been added to this tab yet"
                                } else {
                                    "None of the senders in this tab have messages in your inbox"
                                }
                            }
                            else "Incoming SMS messages will appear here",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                        if (selectedTab != null) {
                            Spacer(modifier = Modifier.height(16.dp))
                            FilledTonalButton(
                                onClick = { tabEditorId = selectedTab.id },
                                shape = PillShape
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.inbox_manage_senders), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                ConversationsInboxList(
                    threads = displayedThreads,
                    listState = inboxListState,
                    isPinDragActive = pinDragId != null,
                    pinDragFor = pinDragFor,
                    showNewSpam = state.showNewSpam,
                    selectedIds = selectedThreadIds,
                    isSelectionMode = isSelectionMode,
                    simSlotMap = simSlotMap,
                    hasMultipleSims = hasMultipleSims,
                    showSimBadge = state.showSimBadge,
                    useShamsi = state.useShamsiInLists,
                    appLanguage = state.appLanguage,
                    onOpenChat = openChat,
                    onToggleSelect = viewModel::toggleSelectThread,
                    onEnterSelection = viewModel::enterSelectionMode,
                    onAvatarClick = { thread ->
                        activeProfileDialogInfo = ProfileDialogData(
                            threadId = thread.threadId,
                            address = thread.address,
                            contactName = thread.contactName,
                            photoUri = thread.photoUri,
                            contactLookupUri = thread.contactLookupUri,
                            isContact = thread.isContact
                        )
                    },
                    onDelete = { requestDeleteConversation(it) },
                    onMarkRead = { viewModel.clearUnreadForThread(it) }
                )
            }
        }
    }

    LaunchedEffect(threadOptions) {
        if (threadOptions == null) menuDeleteArmed = false
    }
    LaunchedEffect(isSelectionMode) {
        if (!isSelectionMode) selectionDeleteArmed = false
    }
    threadOptions?.let { thread ->
        val optionsTitle = senderDisplayName(thread.contactName, thread.address)
        AlertDialog(
            onDismissRequest = { threadOptions = null },
            shape = SquircleCardShape,
            title = {
                Text(
                    text = optionsTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column {
                    ConversationActionRow(
                        icon = Icons.Default.MarkChatRead,
                        label = stringResource(R.string.inbox_mark_read)
                    ) {
                        threadOptions = null
                        viewModel.clearUnreadForThread(thread.threadId)
                    }
                    // Same two-step bin: the row turns into a filled bin on the first tap and only
                    // the second one deletes.
                    ConversationActionRow(
                        icon = if (menuDeleteArmed) Icons.Default.Delete else Icons.Default.DeleteOutline,
                        label = stringResource(
                            if (menuDeleteArmed) {
                                R.string.inbox_delete_again
                            } else {
                                R.string.inbox_delete_conversation
                            }
                        ),
                        isDestructive = true
                    ) {
                        if (menuDeleteArmed) {
                            threadOptions = null
                            menuDeleteArmed = false
                            requestDeleteConversation(thread)
                        } else {
                            menuDeleteArmed = true
                        }
                    }
                    ConversationActionRow(
                        icon = Icons.Default.PushPin,
                        label = stringResource(
                            if (thread.isPinned) R.string.inbox_unpin else R.string.inbox_pin
                        )
                    ) {
                        threadOptions = null
                        viewModel.setConversationPinned(thread.threadId, !thread.isPinned)
                    }
                    ConversationActionRow(
                        icon = Icons.Default.SelectAll,
                        label = stringResource(R.string.inbox_select_messages)
                    ) {
                        threadOptions = null
                        viewModel.enterSelectionMode(thread.threadId)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { threadOptions = null }) {
                    Text(stringResource(R.string.inbox_cancel))
                }
            }
        )
    }

    tabEditorId?.let { editingId ->
        val liveTab = if (editingId == NEW_TAB_ID) null else state.tabs.find { it.id == editingId }
        if (editingId == NEW_TAB_ID || liveTab != null) {
            TabEditorDialog(
                initialTab = liveTab,
                allThreads = state.threads,
                groups = state.groups,
                showConversationCount = liveTab?.let { state.tabCounterVisibility[it.id]?.showTotal } ?: true,
                showNewConversationCount = liveTab?.let { state.tabCounterVisibility[it.id]?.showNew } ?: true,
                onDismiss = { tabEditorId = null },
                onSave = { name, addresses, filterMask, groupIds, negatedGroupIds, showTotalCount, showNewCount ->
                    if (liveTab == null) {
                        viewModel.createTab(name, addresses, filterMask, groupIds, negatedGroupIds, showTotalCount, showNewCount) {
                            Toast.makeText(
                                context,
                                context.getString(R.string.inbox_tab_created, name),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    } else {
                        viewModel.saveTab(liveTab.id, name, addresses, filterMask, groupIds, negatedGroupIds, showTotalCount, showNewCount)
                        Toast.makeText(
                            context,
                            context.getString(R.string.inbox_tab_saved, name),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    tabEditorId = null
                }
            )
        }
    }


    if (showAddToTabDialog) {
        AddToTabDialog(
            selectedCount = selectedThreadIds.size,
            tabs = state.tabs,
            onDismiss = { showAddToTabDialog = false },
            onAssignToTabs = { tabIds ->
                viewModel.addSelectedToTabs(tabIds) { count ->
                    Toast.makeText(
                        context,
                        context.getString(R.string.inbox_added_to_tab_count, count),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                showAddToTabDialog = false
            },
            onCreateNewTab = {
                showAddToTabDialog = false
                tabEditorId = NEW_TAB_ID
            }
        )
    }

    activeProfileDialogInfo?.let { profile ->
        ContactProfileDialog(
            address = profile.address,
            contactName = profile.contactName,
            photoUri = profile.photoUri,
            contactLookupUri = profile.contactLookupUri,
            isContact = profile.isContact,
            onDismiss = { activeProfileDialogInfo = null },
            onOpenInfo = {
                activeProfileDialogInfo = null
                openChat(
                    ChatNav(
                        threadId = profile.threadId,
                        address = profile.address,
                        contactName = profile.contactName
                    )
                )
            }
        )
    }

    if (showCustomizationSheet) {
        CustomizationSheet(
            showTabs = state.showTabs,
            onToggleShowTabs = { enabled ->
                viewModel.setShowTabsEnabled(enabled)
            },
            showSimFilter = state.showSimFilter,
            onToggleShowSimFilter = { enabled ->
                viewModel.setShowSimFilterEnabled(enabled)
            },
            noSpamForContacts = state.noSpamForContacts,
            onToggleNoSpamForContacts = { enabled ->
                viewModel.setNoSpamForContactsEnabled(enabled)
            },
            enableDateTapShamsiToggle = state.enableDateTapShamsiToggle,
            onToggleDateTapShamsi = { enabled ->
                viewModel.setDateTapShamsiEnabled(enabled)
            },
            showNotificationDeleteAction = state.showNotificationDeleteAction,
            onToggleNotificationDeleteAction = { enabled ->
                viewModel.setNotificationDeleteActionEnabled(enabled)
            },
            onOpenSettings = {
                showCustomizationSheet = false
                onNavigateToSettings()
            },
            onDismiss = { showCustomizationSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConversationsTopBar(
    isSelectionMode: Boolean,
    selectedThreadIds: Set<Long>,
    visibleThreads: List<ConversationThread>,
    showUndo: Boolean = false,
    onUndo: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    threads: List<ConversationThread>,
    isDebuggable: Boolean,
    onClearSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onTogglePinSelected: (Boolean) -> Unit = {},
    onMarkSelectedRead: () -> Unit,
    deleteArmed: Boolean = false,
    onDeleteSelected: () -> Unit,
    showTabs: Boolean = true,
    onAddToTab: () -> Unit = {},
    onMarkAllRead: () -> Unit,
    onNavigateToTestLab: () -> Unit,
    onNavigateToFilterStudio: () -> Unit,
    onOpenCustomization: () -> Unit,
    onOpenSettings: () -> Unit
) {
    if (isSelectionMode) {
        val selectedCount = selectedThreadIds.size
        val allFilteredSelected = visibleThreads.isNotEmpty() &&
                selectedThreadIds.containsAll(visibleThreads.map { it.threadId })
        TopAppBar(
            title = {
                Text(
                    text = "$selectedCount selected",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            navigationIcon = {
                IconButton(onClick = onClearSelection) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.inbox_cancel_selection),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            actions = {
                IconButton(onClick = onSelectAll) {
                    Icon(
                        imageVector = if (allFilteredSelected) Icons.Default.Deselect else Icons.Default.SelectAll,
                        contentDescription = if (allFilteredSelected) "Deselect all" else "Select all",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                // Pin acts on the whole selection: unpin when every selected chat is already pinned.
                val selectedThreads = threads.filter { it.threadId in selectedThreadIds }
                val allSelectedPinned = selectedThreads.isNotEmpty() && selectedThreads.all { it.isPinned }
                IconButton(onClick = { onTogglePinSelected(!allSelectedPinned) }) {
                    Icon(
                        imageVector = Icons.Default.PushPin,
                        contentDescription = stringResource(
                            if (allSelectedPinned) R.string.inbox_unpin else R.string.inbox_pin
                        ),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                if (showTabs) {
                    IconButton(onClick = onAddToTab) {
                        Icon(
                            imageVector = Icons.Default.DriveFileMove,
                            contentDescription = stringResource(R.string.inbox_add_to_tab),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                IconButton(onClick = onMarkSelectedRead) {
                    Icon(
                        imageVector = Icons.Default.MarkChatRead,
                        contentDescription = stringResource(R.string.inbox_mark_as_read),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                // Two-step delete: the bin fills in when armed and the second tap deletes.
                IconButton(onClick = onDeleteSelected) {
                    Icon(
                        imageVector = if (deleteArmed) {
                            Icons.Default.Delete
                        } else {
                            Icons.Default.DeleteOutline
                        },
                        contentDescription = stringResource(
                            if (deleteArmed) R.string.inbox_delete_again else R.string.inbox_delete_selected
                        ),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            },
            windowInsets = TopAppBarDefaults.windowInsets,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )
        )
    } else {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        // Persian letters sit smaller than Latin at the same size; the name is the
                        // screen's title, so it gets a size that reads from across the room.
                        fontSize = 28.sp,
                        lineHeight = 34.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = stringResource(R.string.sms_inbox),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            },
            actions = {
                // The one undo affordance of the inbox: it stays for 20 seconds after any
                // deletion (conversations, batches, tabs) and then removes itself.
                UndoIconButton(available = showUndo, onClick = onUndo)

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    IconButton(onClick = onOpenSearch) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = stringResource(R.string.inbox_search),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = stringResource(R.string.inbox_settings),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            },
            windowInsets = TopAppBarDefaults.windowInsets,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        )
    }
}

@Composable
private fun ConversationsInboxList(
    threads: List<ConversationThread>,
    listState: LazyListState = rememberLazyListState(),
    isPinDragActive: Boolean = false,
    pinDragFor: (ConversationThread) -> PinDragHandlers? = { null },
    showNewSpam: Boolean = true,
    selectedIds: Set<Long>,
    isSelectionMode: Boolean,
    simSlotMap: Map<Int, Int> = emptyMap(),
    hasMultipleSims: Boolean = false,
    showSimBadge: Boolean = true,
    useShamsi: Boolean = false,
    appLanguage: AppLanguage = AppLanguage.SYSTEM,
    onOpenChat: (ChatNav) -> Unit,
    onToggleSelect: (Long) -> Unit,
    onEnterSelection: (Long) -> Unit,
    onAvatarClick: (ConversationThread) -> Unit,
    onDelete: ((ConversationThread) -> Unit)? = null,
    onMarkRead: ((Long) -> Unit)? = null
) {
    val showAvatars = AppearanceStore.current.showInboxAvatars
    val swipeEnabled = AppearanceStore.current.swipeToDelete
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = ListBottomFabPadding)
    ) {
        items(
            items = threads,
            key = { it.threadId },
            contentType = { "thread" }
        ) { thread ->
            val dragHandlers = pinDragFor(thread)
            val isDragging = dragHandlers?.isDragged == true
            SwipeToDeleteContainer(
                enabled = swipeEnabled && !isSelectionMode,
                onDelete = { onDelete?.invoke(thread) },
                onMarkRead = { onMarkRead?.invoke(thread.threadId) },
                modifier = Modifier
                    .zIndex(if (isDragging) 1f else 0f)
                    // Placement animations feed transient coordinates back into the drag
                    // hit-testing. Disable them for every row until the drag is committed.
                    .then(if (isPinDragActive) Modifier else Modifier.animateItem())
            ) {
                ConversationItem(
                    thread = thread,
                    selectedIds = selectedIds,
                    isSelectionMode = isSelectionMode,
                    pinDrag = dragHandlers,
                    showAvatar = showAvatars,
                    showNewSpam = showNewSpam,
                    simSlotNumber = if (hasMultipleSims && showSimBadge) simSlotMap[thread.subId] else null,
                    useShamsi = useShamsi,
                    appLanguage = appLanguage,
                    onClick = {
                        if (isSelectionMode) {
                            onToggleSelect(thread.threadId)
                        } else {
                            onOpenChat(
                                ChatNav(
                                    threadId = thread.threadId,
                                    address = thread.address,
                                    contactName = thread.contactName,
                                    initialMessageId = thread.newestSpamMessageId
                                )
                            )
                        }
                    },
                    onLongClick = {
                        if (isSelectionMode) {
                            onToggleSelect(thread.threadId)
                        } else {
                            onEnterSelection(thread.threadId)
                        }
                    },
                    onAvatarClick = {
                        onAvatarClick(thread)
                    }
                )
            }
            HorizontalDivider(
                modifier = Modifier.padding(
                    start = if (showAvatars) AvatarDividerInset else 16.dp,
                    end = 16.dp
                ),
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
            )
        }
    }
}

@Composable
private fun ConversationItem(
    modifier: Modifier = Modifier,
    thread: ConversationThread,
    selectedIds: Set<Long>,
    isSelectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    /** Set for pinned rows: their long press starts a drag that reorders the pinned rows. */
    pinDrag: PinDragHandlers? = null,
    showAvatar: Boolean = true,
    simSlotNumber: Int? = null,
    useShamsi: Boolean = false,
    appLanguage: AppLanguage = AppLanguage.SYSTEM,
    /** Whether unopened spam is marked new (Settings switch). */
    showNewSpam: Boolean = true,
    onAvatarClick: (() -> Unit)? = null
) {
    val isSelected by remember(thread.threadId) {
        derivedStateOf { thread.threadId in selectedIds }
    }
    val displayName = senderDisplayName(thread.contactName, thread.address)
    val latestPinDrag by rememberUpdatedState(pinDrag)

    // A selected row is tinted with the theme's primary at a low alpha *plus* a left/right accent
    // bar, because a primary tint on a primary-heavy theme is the classic "I cannot tell what is
    // selected" case. The tint keeps the row's text readable; the bar makes the state unambiguous.
    val itemBgColor = if (isSelected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    } else {
        Color.Transparent
    }
    val dateText = remember(thread.date, useShamsi, appLanguage) {
        SmsDateFormats.conversationList(thread.date, useShamsi, appLanguage)
    }
    // A row is "spam" when the newest received message was filtered, or when the whole conversation
    // is spam. Both cases print a chip: before, the only marker was a 46% alpha that just made the
    // row look broken, and the chip appeared only while the spam was still unread - so the moment
    // you opened the spam tab, nothing told you which conversations those were.
    val showsSpam = thread.hasSpam || thread.isLastReceivedSpam || thread.spamOnly
    // The spam chip counts every filtered message nobody has opened yet, not only the ones the
    // database flagged on arrival: a spam message the provider stored unread has no `is_new` mark,
    // and it is exactly what used to leave the chip empty while the "not spam" badge grew.
    val unseenSpamCount = if (showNewSpam) thread.unseenSpamCount else 0
    val showsUnreadBadge = thread.normalUnreadCount > 0 && !isSelectionMode
    val isDark = isSystemInDarkTheme()
    val spamRowTint = if (isDark) {
        SpamWarningDark.copy(alpha = 0.55f)
    } else {
        SpamWarningLight.copy(alpha = 0.9f)
    }

    // The accent bar is drawn as an explicit overlay on the start edge, so "selected" is readable
    // even when the tint happens to match the theme.
    // Read the colour during composition: the draw lambda below is not composable.
    val selectionAccentColor = MaterialTheme.colorScheme.primary
    val selectionAccent = if (isSelected) {
        Modifier.drawBehind {
            val barWidth = 4.dp.toPx()
            // RTL-aware: the bar sits on the leading edge of the row, not always on the left.
            val left = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - barWidth
            drawRect(
                color = selectionAccentColor,
                topLeft = Offset(left, 0f),
                size = Size(barWidth, size.height)
            )
        }
    } else {
        Modifier
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val dragging = pinDrag?.isDragged == true
                translationY = if (dragging) pinDrag.offset else 0f
                shadowElevation = if (dragging) 18.dp.toPx() else 0f
                scaleX = if (dragging) 1.015f else 1f
                scaleY = if (dragging) 1.015f else 1f
            }
            .background(
                when {
                    isSelected -> itemBgColor
                    showsSpam -> spamRowTint
                    else -> itemBgColor
                }
            )
            .then(selectionAccent)
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    if (!(isSelected && pinDrag != null)) onLongClick()
                }
            )
            .pointerInput(thread.threadId, isSelected, pinDrag != null) {
                if (isSelected && pinDrag != null) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { latestPinDrag?.onStart?.invoke() },
                        onDrag = { change, amount ->
                            change.consume()
                            latestPinDrag?.onDrag?.invoke(amount.y)
                        },
                        onDragEnd = { latestPinDrag?.onEnd?.invoke() },
                        onDragCancel = { latestPinDrag?.onEnd?.invoke() }
                    )
                }
            }
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showAvatar || isSelectionMode) {
        Box(
            modifier = Modifier.size(50.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isSelectionMode && isSelected) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = stringResource(R.string.inbox_selected),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(26.dp)
                    )
                }
            } else if (isSelectionMode) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .border(
                            width = 2.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                            shape = CircleShape
                        )
                ) {
                    ConversationAvatar(
                        address = thread.address,
                        contactName = thread.contactName,
                        photoUri = thread.photoUri,
                        size = 48.dp
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .then(
                            if (onAvatarClick != null) {
                                Modifier.clickable(
                                    role = Role.Button,
                                    onClick = onAvatarClick
                                )
                            } else Modifier
                        )
                ) {
                    ConversationAvatar(
                        address = thread.address,
                        contactName = thread.contactName,
                        photoUri = thread.photoUri,
                        size = 48.dp
                    )
                }
            }
        }
        }

        if (showAvatar || isSelectionMode) {
            Spacer(modifier = Modifier.width(14.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (thread.isPinned) {
                    Icon(
                        imageVector = Icons.Default.PushPin,
                        contentDescription = stringResource(R.string.inbox_pinned),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(13.dp)
                            .padding(end = 4.dp)
                    )
                }
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.titleMedium.contentAware(),
                    fontWeight = if (
                        (thread.unreadCount > 0 && !thread.isUnreadSpam) || unseenSpamCount > 0
                    ) {
                        FontWeight.ExtraBold
                    } else {
                        FontWeight.SemiBold
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                // The timestamp block owns the end of the row, so it stays flush with the edge in
                // both LTR and RTL layouts.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 8.dp)
                ) {
                    if (simSlotNumber != null) {
                        SimBadge(slotNumber = simSlotNumber)
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (showsUnreadBadge) FontWeight.Bold else FontWeight.Normal,
                        color = if (showsUnreadBadge) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    )
                }
            }

            Spacer(modifier = Modifier.height(3.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = thread.snippet,
                    style = MaterialTheme.typography.bodyMedium.contentAware(),
                    color = if (showsUnreadBadge) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (showsUnreadBadge) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                // The spam chip is the answer to "the tab badge says 3, which message is it?":
                // every spam row carries it, and it shows how many filtered messages are still
                // unread, so the number in the badge can be traced to rows here.
                if (showsSpam && !isSelectionMode) {
                    Spacer(modifier = Modifier.width(8.dp))
                    SpamChip(newCount = unseenSpamCount)
                }

                if (showsUnreadBadge) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Badge(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ) {
                        Text(
                            text = thread.normalUnreadCount.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * The spam marker on an inbox row.
 *
 * A shield and the word "Spam" are always drawn for a spam conversation, so the rows in a spam tab
 * can be recognised at a glance; [newCount] adds the number of filtered messages nobody has looked
 * at yet, which is exactly what the tab badge counts.
 */
@Composable
private fun SpamChip(newCount: Int) {
    val isDark = isSystemInDarkTheme()
    val content = if (isDark) SpamWarningOnDark else SpamWarningOnLight
    val border = if (isDark) SpamWarningBorderDark else SpamWarningBorderLight
    // While arrivals are still unopened the chip is filled solid instead of tinted: that is the
    // row-level answer to "the badge went up, which one is it?", and it has to be visible at a
    // glance rather than a subtle outline.
    val filled = newCount > 0
    Surface(
        shape = PillShape,
        color = if (filled) {
            content.copy(alpha = if (isDark) 0.85f else 0.9f)
        } else {
            content.copy(alpha = if (isDark) 0.22f else 0.12f)
        },
        contentColor = if (filled) (if (isDark) SpamWarningDark else Color.White) else content,
        border = BorderStroke(0.5.dp, border.copy(alpha = if (filled) 0.9f else 0.7f))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Shield,
                contentDescription = null,
                tint = if (filled) {
                    if (isDark) SpamWarningDark else Color.White
                } else {
                    content
                },
                modifier = Modifier.size(11.dp)
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
                text = if (newCount > 0) {
                    stringResource(R.string.inbox_spam_with_new, newCount)
                } else {
                    stringResource(R.string.comp_spam)
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (filled) {
                    if (isDark) SpamWarningDark else Color.White
                } else {
                    content
                },
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SearchSectionHeader(
    title: String,
    count: Int
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.5.sp,
            color = MaterialTheme.colorScheme.primary
        )
        Surface(
            shape = PillShape,
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun SearchMessageResultItem(
    item: SearchMessageResult,
    searchQuery: String,
    onClick: () -> Unit,
    simSlotNumber: Int? = null,
    onAvatarClick: (() -> Unit)? = null,
    useShamsi: Boolean = false,
    appLanguage: AppLanguage = AppLanguage.SYSTEM
) {
    val displayName = senderDisplayName(item.contactName, item.address)

    val primaryColor = MaterialTheme.colorScheme.primary
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val annotatedSnippet = remember(item.body, searchQuery, primaryColor, textColor) {
        buildAnnotatedSearchSnippet(item.body, searchQuery, primaryColor, textColor)
    }
    val dateText = remember(item.date, useShamsi, appLanguage) {
        SmsDateFormats.conversationList(item.date, useShamsi, appLanguage)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .then(
                    if (onAvatarClick != null) {
                        Modifier.clickable(role = Role.Button, onClick = onAvatarClick)
                    } else Modifier
                )
        ) {
            ConversationAvatar(
                address = item.address,
                contactName = item.contactName,
                photoUri = item.photoUri,
                size = 48.dp
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.titleMedium.contentAware(),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (simSlotNumber != null) {
                        SimBadge(slotNumber = simSlotNumber)
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = annotatedSnippet,
                    style = MaterialTheme.typography.bodyMedium.contentAware(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (item.isSpam) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = PillShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    ) {
                        Text(
                            text = stringResource(R.string.comp_spam),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }
    }
}

private fun buildAnnotatedSearchSnippet(
    body: String,
    query: String,
    primaryColor: Color,
    textColor: Color
): AnnotatedString {
    if (query.isBlank()) return AnnotatedString(body)

    val builder = AnnotatedString.Builder()
    val lowerBody = body.lowercase(Locale.getDefault())
    val lowerQuery = query.trim().lowercase(Locale.getDefault())

    var currentIndex = 0
    var matchIndex = lowerBody.indexOf(lowerQuery, currentIndex)

    while (matchIndex != -1) {
        if (matchIndex > currentIndex) {
            builder.append(body.substring(currentIndex, matchIndex))
        }
        val endIndex = matchIndex + lowerQuery.length
        builder.pushStyle(
            SpanStyle(
                color = primaryColor,
                fontWeight = FontWeight.ExtraBold,
                background = primaryColor.copy(alpha = 0.15f)
            )
        )
        builder.append(body.substring(matchIndex, endIndex))
        builder.pop()
        currentIndex = endIndex
        matchIndex = lowerBody.indexOf(lowerQuery, currentIndex)
    }

    if (currentIndex < body.length) {
        builder.append(body.substring(currentIndex))
    }

    return builder.toAnnotatedString()
}

private data class ProfileDialogData(
    val threadId: Long,
    val address: String,
    val contactName: String?,
    val photoUri: String? = null,
    val contactLookupUri: String? = null,
    val isContact: Boolean = !contactName.isNullOrBlank()
)

/**
 * Reveals an action button when a conversation row is dragged sideways: dragging towards one
 * side offers "mark as read", dragging towards the other offers "delete". Nothing is applied
 * until the button itself is tapped, so a mistimed gesture never destroys anything.
 */
@Composable
private fun SwipeToDeleteContainer(
    enabled: Boolean,
    onDelete: () -> Unit,
    onMarkRead: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val revealPx = with(LocalDensity.current) { 84.dp.toPx() }
    val layoutDirection = LocalLayoutDirection.current
    val isRtl = layoutDirection == LayoutDirection.Rtl
    var targetOffset by remember { mutableFloatStateOf(0f) }
    val animatedOffset by animateFloat(
        targetValue = targetOffset,
        animationSpec = tween(durationMillis = 170),
        label = "swipeReveal"
    )
    val revealed = abs(animatedOffset) > 1f
    // The revealed bin arms itself on the first tap, exactly like the one in the strip.
    var deleteArmed by remember { mutableStateOf(false) }
    LaunchedEffect(revealed) {
        if (!revealed) deleteArmed = false
    }
    // Negative offset slides the row towards the physical left, so the exposed strip sits on the
    // physical right. Alignment.End/Start are direction aware, therefore the mapping flips in RTL.
    val showDelete = animatedOffset < 0f
    val actionAlignment = when {
        showDelete && isRtl -> Alignment.CenterStart
        showDelete -> Alignment.CenterEnd
        isRtl -> Alignment.CenterEnd
        else -> Alignment.CenterStart
    }

    Box(modifier.fillMaxWidth()) {
        if (revealed) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(horizontal = 10.dp)
                    .clickable { targetOffset = 0f },
                contentAlignment = actionAlignment
            ) {
                val container = if (showDelete) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                }
                val onContainer = if (showDelete) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onPrimaryContainer
                }
                Surface(
                    shape = CircleShape,
                    color = container,
                    contentColor = onContainer,
                    modifier = Modifier.size(52.dp)
                ) {
                    IconButton(
                        onClick = {
                            when {
                                !showDelete -> {
                                    targetOffset = 0f
                                    onMarkRead()
                                }
                                deleteArmed -> {
                                    deleteArmed = false
                                    targetOffset = 0f
                                    onDelete()
                                }
                                else -> deleteArmed = true
                            }
                        },
                        modifier = Modifier.size(52.dp)
                    ) {
                        Icon(
                            imageVector = when {
                                !showDelete -> Icons.Default.MarkChatRead
                                deleteArmed -> Icons.Default.Delete
                                else -> Icons.Default.DeleteOutline
                            },
                            contentDescription = stringResource(
                                when {
                                    !showDelete -> R.string.inbox_mark_read
                                    deleteArmed -> R.string.inbox_delete_again
                                    else -> R.string.inbox_delete_conversation
                                }
                            ),
                            tint = onContainer,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = animatedOffset }
                .draggable(
                    state = rememberDraggableState { delta ->
                        targetOffset = (targetOffset + delta).coerceIn(-revealPx, revealPx)
                    },
                    enabled = enabled,
                    orientation = Orientation.Horizontal,
                    onDragStarted = { },
                    onDragStopped = {
                        targetOffset = when {
                            abs(targetOffset) < revealPx / 2f -> 0f
                            targetOffset > 0f -> revealPx
                            else -> -revealPx
                        }
                    }
                )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                content()
            }
        }
    }
}

/** One tappable row inside the conversation long-press sheet. */
@Composable
private fun ConversationActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    val tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
    }
}

/** Drag handlers of a pinned conversation row; see ConversationItem. */
class PinDragHandlers(
    val isDragged: Boolean,
    val offset: Float,
    val onStart: () -> Unit,
    val onDrag: (Float) -> Unit,
    val onEnd: () -> Unit
)
