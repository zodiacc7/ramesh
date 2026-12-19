package com.ramesh.sms


import androidx.activity.compose.BackHandler
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.ramesh.sms.theme.AppearanceStore
import com.ramesh.sms.theme.conversationEnterTransition
import com.ramesh.sms.theme.conversationExitTransition
import com.ramesh.sms.ui.screens.ChatScreen
import com.ramesh.sms.ui.screens.ComposeScreen
import com.ramesh.sms.ui.screens.ConversationsScreen
import com.ramesh.sms.ui.screens.FilterStudioScreen
import com.ramesh.sms.ui.settings.SettingsSection
import com.ramesh.sms.ui.screens.SettingsScreen
import com.ramesh.sms.ui.util.LocalNumberStyle
import com.ramesh.sms.ui.util.NumberStyle
import com.ramesh.sms.ui.util.applicationViewModel
import com.ramesh.sms.ui.viewmodel.ConversationsViewModel

import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.CompositionLocalProvider
@Composable
fun MainNavigation(
    pendingChatNav: ChatNav? = null,
    onChatNavHandled: () -> Unit = {},
    pendingComposeNav: ComposeNav? = null,
    onComposeNavHandled: () -> Unit = {}
) {
    val backStack = rememberNavBackStack(ConversationsNav)
    val conversationsViewModel: ConversationsViewModel = applicationViewModel()
    // Forward means "towards the end of the line", which is the left in RTL layouts. The helpers
    // in MessageTransitions mirror themselves for a back navigation; this flips them for RTL.

    LaunchedEffect(pendingChatNav) {
        if (pendingChatNav != null) {
            conversationsViewModel.clearUnreadForThread(pendingChatNav.threadId)
            val current = backStack.lastOrNull()
            if (current !is ChatNav || current.threadId != pendingChatNav.threadId) {
                backStack.add(pendingChatNav)
            }
            onChatNavHandled()
        }
    }

    LaunchedEffect(pendingComposeNav) {
        if (pendingComposeNav != null) {
            val current = backStack.lastOrNull()
            if (current !is ComposeNav || current != pendingComposeNav) {
                backStack.add(pendingComposeNav)
            }
            onComposeNavHandled()
        }
    }

    // Coming back from a chat or from settings has to re-read the inbox. This is a single activity,
    // so navigating inside the app never resumes the activity and Lifecycle.ON_RESUME does not fire:
    // a conversation marked as spam from the chat (or a message that arrived while the chat was
    // open) would sit stale until the app was restarted.
    val isInboxOnTop = backStack.lastOrNull() is ConversationsNav
    LaunchedEffect(isInboxOnTop) {
        if (isInboxOnTop) {
            conversationsViewModel.loadThreads(silent = true, force = true)
        }
    }

    // The "message animation" setting is about entering and leaving screens - opening a
    // conversation, closing it, opening settings - not about how an individual bubble appears.
    val animationStyle = AppearanceStore.current.messageAnimation
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    // The inbox ViewModel owns the preferences, and the sender name is drawn on five different
    // screens; publishing the number style once here means none of them can disagree about a phone
    // number (see senderDisplayName).
    val inboxState by conversationsViewModel.uiState.collectAsStateWithLifecycle()
    val numberStyle = NumberStyle(
        showCountryCode = inboxState.showCountryCode,
        countryDigits = inboxState.countryDigits
    )

    CompositionLocalProvider(LocalNumberStyle provides numberStyle) {
        NavDisplay(
            backStack = backStack,
            // Without the ViewModel-store decorator each entry shares one store and a screen's state
            // outlives its entry; without the saveable decorator a rotation loses what was typed. Both
            // also matter for `viewModel()` inside an entry: the store decorator scopes the ViewModel to
            // the entry, so Filter Studio starts clean every time it is opened instead of resuming the
            // previous tab and playground text.
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator()
            ),
            // Both directions are exact mirrors: the incoming screen slides in while the outgoing one
            // slides away, and the chosen style decides between slide, fade, pop and none.
            transitionSpec = {
                conversationEnterTransition(animationStyle, forward = true, rtl = rtl)
                    .togetherWith(conversationExitTransition(animationStyle, forward = true, rtl = rtl))
            },
            popTransitionSpec = {
                conversationEnterTransition(animationStyle, forward = false, rtl = rtl)
                    .togetherWith(conversationExitTransition(animationStyle, forward = false, rtl = rtl))
            },
            entryProvider = entryProvider {
                entry<ConversationsNav> {
                    ConversationsScreen(
                        onNavigateToChat = { chatNav -> backStack.add(chatNav) },
                        onNavigateToFilterStudio = { backStack.add(FilterStudioNav) },
                        onNavigateToCompose = { backStack.add(ComposeNav()) },
                        onNavigateToTestLab = { backStack.add(TestLabNav) },
                        onNavigateToSettings = { backStack.add(SettingsNav) },
                        viewModel = conversationsViewModel,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                entry<ChatNav> { nav ->
                    ChatScreen(
                        nav = nav,
                        onBackClick = { if (backStack.size > 1) backStack.removeLastOrNull() },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                entry<SettingsNav> {
                    SettingsScreen(
                        onBackClick = { if (backStack.size > 1) backStack.removeLastOrNull() },
                        onOpenFilterStudio = { backStack.add(FilterStudioNav) },
                        inboxViewModel = conversationsViewModel,
                        onOpenSection = { group, focus ->
                            backStack.add(SettingsGroupNav(group.key, focus))
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                entry<SettingsGroupNav> { nav ->
                    // An unknown key lands on the settings home instead of an empty screen.
                    val group = SettingsSection.fromKey(nav.group)
                    if (group == null) {
                        SettingsScreen(
                            onBackClick = { if (backStack.size > 1) backStack.removeLastOrNull() },
                            onOpenFilterStudio = { backStack.add(FilterStudioNav) },
                            inboxViewModel = conversationsViewModel,
                            onOpenSection = { next, focus -> backStack.add(SettingsGroupNav(next.key, focus)) },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        SettingsScreen(
                            onBackClick = { if (backStack.size > 1) backStack.removeLastOrNull() },
                            onOpenFilterStudio = { backStack.add(FilterStudioNav) },
                            inboxViewModel = conversationsViewModel,
                            section = group,
                            focusId = nav.focus,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                entry<FilterStudioNav> {
                    FilterStudioScreen(
                        onBackClick = { if (backStack.size > 1) backStack.removeLastOrNull() },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                entry<ComposeNav> { nav ->
                    ComposeScreen(
                        onBackClick = { if (backStack.size > 1) backStack.removeLastOrNull() },
                        // Replace the compose screen with the chat it just sent into. Guarded so the
                        // stack can never be emptied between the two calls.
                        onNavigateToChat = { chatNav ->
                            if (backStack.size > 1) backStack.removeLastOrNull()
                            backStack.add(chatNav)
                        },
                        initialAddress = nav.address,
                        initialBody = nav.body,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                entry<TestLabNav> {
                    com.ramesh.sms.testing.TestLabScreen(
                        onBackClick = { if (backStack.size > 1) backStack.removeLastOrNull() },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        )
    }

    // Handle the system back button so popTransitionSpec is used (same animation as the app's own
    // back button) - but only while there is something to pop. On the inbox itself the stack holds
    // a single entry, and NavDisplay throws "backstack cannot be empty" if that last entry is
    // removed; letting the event fall through to the system is also what makes Back close the app
    // normally instead of crashing on exit.
    val canNavigateBack = backStack.size > 1
    BackHandler(enabled = canNavigateBack) {
        if (backStack.size > 1) backStack.removeLastOrNull()
    }
}
