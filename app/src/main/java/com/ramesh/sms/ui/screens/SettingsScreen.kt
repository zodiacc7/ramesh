package com.ramesh.sms.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.TextSnippet
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ramesh.sms.R
import com.ramesh.sms.data.util.AppLanguage
import com.ramesh.sms.data.util.JalaliScope
import com.ramesh.sms.data.util.LockScreenPrivacy
import com.ramesh.sms.engine.NotificationHelper
import com.ramesh.sms.theme.AccentColor
import com.ramesh.sms.theme.Appearance
import com.ramesh.sms.theme.AppearanceStore
import com.ramesh.sms.theme.BubbleStyle
import com.ramesh.sms.theme.BubbleTone
import com.ramesh.sms.theme.ChatBackdrop
import com.ramesh.sms.theme.ChatFontFamily
import com.ramesh.sms.theme.ChatFontSize
import com.ramesh.sms.theme.MessageAnimation
import com.ramesh.sms.theme.SquircleCardShape
import com.ramesh.sms.theme.SquircleMediumShape
import com.ramesh.sms.theme.ThemeMode
import com.ramesh.sms.theme.backdropColorOrNull
import com.ramesh.sms.theme.bubbleBackground
import com.ramesh.sms.theme.bubbleContent
import com.ramesh.sms.theme.bubbleContentBottomPadding
import com.ramesh.sms.theme.chatBubbleShape
import com.ramesh.sms.theme.conversationEnterTransition
import com.ramesh.sms.theme.conversationExitTransition
import com.ramesh.sms.ui.components.AccentSwatchPicker
import com.ramesh.sms.ui.components.ChatDateHeader
import com.ramesh.sms.ui.components.SearchField
import com.ramesh.sms.ui.components.SettingsActionRow
import com.ramesh.sms.ui.components.SettingsChoiceRow
import com.ramesh.sms.ui.components.SettingsColorChoiceRow
import com.ramesh.sms.ui.components.SettingsGroup
import com.ramesh.sms.ui.components.SettingsRowIcon
import com.ramesh.sms.ui.components.SettingsSectionHeader
import com.ramesh.sms.ui.components.SettingsSliderRow
import com.ramesh.sms.ui.components.SettingsSwitchRow
import com.ramesh.sms.ui.components.SpamAutoDeleteDays
import com.ramesh.sms.ui.components.autoDeleteLimitForProgress
import com.ramesh.sms.ui.components.hasPersistedReadAccess
import com.ramesh.sms.ui.components.persistWallpaperAccess
import com.ramesh.sms.ui.components.progressForAutoDeleteLimit
import com.ramesh.sms.ui.components.spamAutoDeleteDaysForStep
import com.ramesh.sms.ui.components.spamAutoDeleteStep
import com.ramesh.sms.ui.settings.SettingEntry
import com.ramesh.sms.ui.settings.SettingsCatalog
import com.ramesh.sms.ui.settings.SettingsHit
import com.ramesh.sms.ui.settings.SettingsSearch
import com.ramesh.sms.ui.settings.SettingsSection
import com.ramesh.sms.ui.viewmodel.ConversationsUiState
import com.ramesh.sms.ui.viewmodel.ConversationsViewModel
import com.ramesh.sms.util.CrashLog
import kotlin.math.roundToInt

private val ToneDotColors: List<Pair<String, androidx.compose.ui.graphics.Color?>> =
    BubbleTone.values().map { tone ->
        tone.label to when (tone) {
            BubbleTone.ACCENT, BubbleTone.SURFACE -> null
            else -> tone.lightBg
        }
    }

private val BackdropDotColors: List<Pair<String, androidx.compose.ui.graphics.Color?>> =
    ChatBackdrop.values().map { backdrop ->
        backdrop.label to backdrop.light
    }

/**
 * Settings, in two levels.
 *
 * `section = null` is the home screen: a search box and the seven groups. Passing a section shows
 * only that group's cards, on its own navigation entry, so the back gesture returns to the list
 * instead of unwinding a long scroll. [focusId] is the row a search hit pointed at: the group opens
 * scrolled to it.
 *
 * [onOpenSection] is unused on a group screen, and the default keeps the screen callable from a
 * preview or a test that only renders one group.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBackClick: () -> Unit,
    onOpenFilterStudio: () -> Unit,
    inboxViewModel: ConversationsViewModel,
    modifier: Modifier = Modifier,
    section: SettingsSection? = null,
    focusId: String? = null,
    onOpenSection: (SettingsSection, String?) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val look = AppearanceStore.current
    val inboxState by inboxViewModel.uiState.collectAsStateWithLifecycle()
    var showResetDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var query by remember(section) { mutableStateOf("") }

    // Sliders keep their own value while dragging so the preference is only written once the
    // user lets go; that avoids a disk write on every pixel.
    val sendDelayState = remember(inboxState.sendDelaySeconds) {
        mutableFloatStateOf(inboxState.sendDelaySeconds.toFloat().coerceIn(0f, 9f))
    }
    val autoDeleteProgressState = remember(inboxState.autoDeleteLimit) {
        mutableFloatStateOf(progressForAutoDeleteLimit(inboxState.autoDeleteLimit))
    }
    // 0 = off, otherwise the number of days. The slider only becomes visible once the switch is on,
    // and it snaps to [SpamAutoDeleteDays] instead of running 1..90 in a straight line.
    val spamAutoDeleteDaysState = remember(inboxState.spamAutoDeleteDays) {
        mutableIntStateOf(inboxState.spamAutoDeleteDays)
    }
    val spamDaysStepState = remember(inboxState.spamAutoDeleteDays) {
        mutableIntStateOf(spamAutoDeleteStep(inboxState.spamAutoDeleteDays))
    }

    // Read once: the file is small, and reading it on every recomposition of a long list is waste.
    var crashLog by remember { mutableStateOf(CrashLog.read(context)) }

    // "1.2.0.05 (1020005)": the build number is the part that says which download is installed, and
    // it is the part that decides whether a build is a release (ends in 99) or a preview.
    val appVersion = remember(context) {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            "${info.versionName} (${if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()})"
        }.getOrNull().orEmpty()
    }

    fun sendTestNotification() {
        val shown = NotificationHelper.getInstance(context).showTestNotification()
        Toast.makeText(
            context,
            context.getString(
                if (shown) R.string.settings_test_notification_sent
                else R.string.settings_test_notification_blocked
            ),
            Toast.LENGTH_SHORT
        ).show()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            sendTestNotification()
        } else {
            Toast.makeText(
                context,
                context.getString(R.string.settings_test_notification_blocked),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun update(transform: (Appearance) -> Appearance) {
        AppearanceStore.update(context, transform)
    }

    // Remembers that the last picked wallpaper could not be granted persistent access, so the row
    // can warn instead of pretending everything is fine until the next reboot.
    var wallpaperNeedsNewPick by remember { mutableStateOf(false) }

    val wallpaperPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val persisted = persistWallpaperAccess(context, uri)
            wallpaperNeedsNewPick = !persisted
            if (!persisted) {
                Toast.makeText(
                    context,
                    context.getString(R.string.settings_wallpaper_needs_pick),
                    Toast.LENGTH_LONG
                ).show()
            }
            update { it.copy(wallpaperUri = uri.toString()) }
        }
    }

    // A stored wallpaper whose grant was lost (app data cleared, provider removed) cannot be
    // decoded any more; surface that instead of showing an empty chat background.
    LaunchedEffect(look.wallpaperUri) {
        val stored = look.wallpaperUri
        wallpaperNeedsNewPick = if (stored.isNullOrBlank()) {
            false
        } else {
            val parsed = runCatching { Uri.parse(stored) }.getOrNull()
            parsed == null || !hasPersistedReadAccess(context, parsed)
        }
    }

    val scope = SettingsScope(
        look = look,
        state = inboxState,
        vm = inboxViewModel,
        context = context,
        appVersion = appVersion,
        wallpaperNeedsNewPick = wallpaperNeedsNewPick,
        sendDelay = sendDelayState,
        autoDeleteProgress = autoDeleteProgressState,
        spamAutoDeleteDays = spamAutoDeleteDaysState,
        spamDaysStep = spamDaysStepState,
        update = { transform -> update(transform) },
        pickWallpaper = { wallpaperPicker.launch(arrayOf("image/*")) },
        openFilterStudio = onOpenFilterStudio,
        openAbout = { showAboutDialog = true },
        openReset = { showResetDialog = true },
        requestTestNotification = {
            val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            if (needsPermission) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                sendTestNotification()
            }
        },
        shareCrashLog = {
            val log = crashLog
            if (log != null) {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Ramesh crash log")
                    putExtra(Intent.EXTRA_TEXT, log)
                }
                runCatching {
                    context.startActivity(
                        Intent.createChooser(share, context.getString(R.string.settings_crash_log))
                    )
                }
                CrashLog.clear(context)
                crashLog = null
            }
        }
    )

    val hasWallpaper = look.wallpaperUri != null
    val autoDeleteOn = inboxState.autoDeleteLimit > 0
    val spamAutoDeleteOn = spamAutoDeleteDaysState.intValue > 0
    val blocks = if (section == null) {
        emptyList()
    } else {
        SettingsCatalog.blocksFor(
            section = section,
            hasWallpaper = hasWallpaper,
            wallpaperNeedsRepick = wallpaperNeedsNewPick,
            autoDeleteOn = autoDeleteOn,
            spamAutoDeleteOn = spamAutoDeleteOn
        )
    }
    // The bubble preview is the first item of the Look group, so every scroll target after it is
    // one row further down than its index in [blocks].
    val previewFirst = section == SettingsSection.LOOK
    val listState = rememberLazyListState()

    // Computed here rather than inside the list: the LazyListScope builder is not a composable
    // context, so a remembered value has to be created above the Scaffold.
    val results = remember(query, inboxState.appLanguage, context) {
        searchResults(query, context)
    }

    LaunchedEffect(section, focusId, blocks.size) {
        val target = focusId?.let { id -> SettingsCatalog.byId(id)?.block }
        if (target != null) {
            val index = blocks.indexOfFirst { it.id == target }
            if (index >= 0) {
                listState.animateScrollToItem(if (previewFirst) index + 1 else index)
            }
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (section == null) {
                                stringResource(R.string.settings_title)
                            } else {
                                stringResource(section.titleRes)
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = if (section == null) {
                                stringResource(R.string.settings_subtitle)
                            } else {
                                stringResource(section.subRes)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.settings_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(bottom = 40.dp)
        ) {
            if (section == null) {
                item(key = "search") {
                    SearchField(
                        query = query,
                        onQueryChange = { query = it },
                        hint = stringResource(R.string.settings_search_hint),
                        clearContentDescription = stringResource(R.string.settings_search_clear)
                    )
                }
                if (query.isBlank()) {
                    SettingsCatalog.sections.forEach { group ->
                        item(key = "card-${group.key}") {
                            SettingsSectionCard(
                                section = group,
                                onClick = { onOpenSection(group, null) }
                            )
                        }
                    }
                } else if (results.isEmpty()) {
                    item(key = "empty") {
                        SearchNoneFound(query)
                    }
                } else {
                    item(key = "results-count") {
                        Text(
                            text = stringResource(R.string.settings_search_results, results.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 6.dp, bottom = 6.dp)
                        )
                    }
                    item(key = "results") {
                        SettingsGroup {
                            results.forEachIndexed { index, hit ->
                                SettingsActionRow(
                                    title = hit.title,
                                    subtitle = stringResource(hit.section.titleRes),
                                    icon = sectionIcon(hit.section),
                                    showDivider = index < results.lastIndex,
                                    onClick = { onOpenSection(hit.section, hit.id) }
                                )
                            }
                        }
                    }
                }
            } else {
                if (previewFirst) {
                    item(key = "preview") {
                        BubblePreviewCard(look)
                    }
                }
                blocks.forEach { block ->
                    item(key = "block-${block.id}") {
                        SettingsSectionHeader(
                            title = stringResource(block.titleRes),
                            subtitle = stringResource(block.subRes)
                        )
                    }
                    item(key = "group-${block.id}") {
                        SettingsGroup {
                            block.items.forEach { id -> SettingRow(id, scope) }
                        }
                    }
                }
            }
        }
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            shape = SquircleCardShape,
            icon = {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.settings_about_version, appVersion),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.settings_about_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    // The repository address used to be part of a sentence, which read as text and
                    // was not a link. Now it is one: tapping it opens the browser.
                    val sourceUrl = stringResource(R.string.settings_about_url)
                    val uriHandler = LocalUriHandler.current
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { uriHandler.openUri(sourceUrl) }
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Link,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.settings_about_source),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "  " + sourceUrl.removePrefix("https://"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) {
                    Text(stringResource(R.string.settings_about_close), fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            shape = SquircleCardShape,
            title = {
                Text(
                    text = stringResource(R.string.settings_restore_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.settings_restore_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetDialog = false
                        AppearanceStore.reset(context)
                    }
                ) {
                    Text(stringResource(R.string.settings_restore), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text(stringResource(R.string.settings_cancel))
                }
            }
        )
    }
}

/**
 * Everything a settings row is allowed to touch, handed to [SettingRow] as one object.
 *
 * The rows used to be inline in one giant `LazyColumn`, which is why they could read the screen's
 * local state directly. Splitting the screen into groups means the rows live in their own function
 * now, so the state comes through here instead - and the search box can render any row inside any
 * group without knowing what it does.
 */
private class SettingsScope(
    val look: Appearance,
    val state: ConversationsUiState,
    val vm: ConversationsViewModel,
    val context: android.content.Context,
    val appVersion: String,
    val wallpaperNeedsNewPick: Boolean,
    val sendDelay: MutableFloatState,
    val autoDeleteProgress: MutableFloatState,
    val spamAutoDeleteDays: MutableIntState,
    val spamDaysStep: MutableIntState,
    val update: ((Appearance) -> Appearance) -> Unit,
    val pickWallpaper: () -> Unit,
    val openFilterStudio: () -> Unit,
    val openAbout: () -> Unit,
    val openReset: () -> Unit,
    val requestTestNotification: () -> Unit,
    val shareCrashLog: () -> Unit
)

/** The row for one catalog id. Ids that cannot be shown were already removed by the catalog. */
@Composable
private fun SettingRow(id: String, s: SettingsScope) {
    val look = s.look
    val state = s.state
    when (id) {
        "theme-mode" -> SettingsChoiceRow(
            title = stringResource(R.string.settings_theme_mode),
            subtitle = stringResource(R.string.settings_theme_mode_sub),
            options = ThemeMode.values().map { it.label },
            selectedIndex = look.themeMode.ordinal,
            onSelect = { index -> s.update { it.copy(themeMode = ThemeMode.values()[index]) } }
        )

        "accent" -> Column(modifier = Modifier.padding(top = 12.dp, bottom = 14.dp)) {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(
                    text = stringResource(R.string.settings_accent),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.settings_accent_sub),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            AccentSwatchPicker(
                selected = look.accent,
                onSelect = { accent -> s.update { it.copy(accent = accent) } }
            )
            if (look.accent == AccentColor.SYSTEM) {
                Text(
                    text = stringResource(R.string.settings_accent_system),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
        }

        "bubble-style" -> SettingsChoiceRow(
            title = stringResource(R.string.settings_bubble_style),
            subtitle = stringResource(R.string.settings_bubble_style_sub),
            options = BubbleStyle.values().map { it.label },
            selectedIndex = look.bubbleStyle.ordinal,
            onSelect = { index -> s.update { it.copy(bubbleStyle = BubbleStyle.values()[index]) } }
        )

        "bubble-tail" -> SettingsSwitchRow(
            icon = Icons.Default.ChatBubbleOutline,
            title = stringResource(R.string.settings_bubble_tail),
            subtitle = stringResource(R.string.settings_bubble_tail_sub),
            checked = look.bubbleTail,
            onCheckedChange = { enabled -> s.update { it.copy(bubbleTail = enabled) } },
            showDivider = true
        )

        "sent-color" -> SettingsColorChoiceRow(
            title = stringResource(R.string.settings_sent_color),
            options = ToneDotColors,
            selectedIndex = look.sentTone.ordinal,
            onSelect = { index -> s.update { it.copy(sentTone = BubbleTone.values()[index]) } }
        )

        "received-color" -> SettingsColorChoiceRow(
            title = stringResource(R.string.settings_received_color),
            options = ToneDotColors,
            selectedIndex = look.receivedTone.ordinal,
            onSelect = { index -> s.update { it.copy(receivedTone = BubbleTone.values()[index]) } }
        )

        "text-size" -> SettingsChoiceRow(
            title = stringResource(R.string.settings_text_size),
            options = ChatFontSize.values().map { it.label },
            selectedIndex = look.chatFontSize.ordinal,
            onSelect = { index -> s.update { it.copy(chatFontSize = ChatFontSize.values()[index]) } }
        )

        "message-font" -> SettingsChoiceRow(
            title = stringResource(R.string.settings_message_font),
            options = ChatFontFamily.values().map { it.label },
            selectedIndex = look.fontFamily.ordinal,
            onSelect = { index -> s.update { it.copy(fontFamily = ChatFontFamily.values()[index]) } },
            showDivider = true
        )

        "background" -> SettingsColorChoiceRow(
            title = stringResource(R.string.settings_background),
            options = BackdropDotColors,
            selectedIndex = look.backdrop.ordinal,
            onSelect = { index -> s.update { it.copy(backdrop = ChatBackdrop.values()[index]) } }
        )

        "wallpaper" -> SettingsActionRow(
            title = if (look.wallpaperUri == null) {
                stringResource(R.string.settings_choose_image)
            } else {
                stringResource(R.string.settings_change_image)
            },
            subtitle = stringResource(R.string.settings_pick_photo),
            icon = Icons.Default.Wallpaper,
            showDivider = look.wallpaperUri != null,
            onClick = s.pickWallpaper
        )

        "wallpaper-repick" -> SettingsActionRow(
            // The file is still remembered but no longer readable, so the chat shows a plain
            // background. Say it out loud instead of leaving the row silent.
            title = stringResource(R.string.settings_wallpaper_needs_pick),
            subtitle = stringResource(R.string.settings_wallpaper_needs_pick_sub),
            icon = Icons.Default.Warning,
            onClick = s.pickWallpaper
        )

        "remove-wallpaper" -> SettingsActionRow(
            title = stringResource(R.string.settings_remove_wallpaper),
            subtitle = stringResource(R.string.settings_remove_wallpaper_sub),
            icon = Icons.Default.DeleteOutline,
            onClick = { s.update { it.copy(wallpaperUri = null) } }
        )

        "show-photos" -> SettingsSwitchRow(
            icon = Icons.Default.People,
            title = stringResource(R.string.settings_show_photos),
            subtitle = stringResource(R.string.settings_show_photos_sub),
            checked = look.showChatAvatars,
            onCheckedChange = { enabled -> s.update { it.copy(showChatAvatars = enabled) } },
            showDivider = true
        )

        "date-dividers" -> SettingsSwitchRow(
            icon = Icons.Default.CalendarMonth,
            title = stringResource(R.string.settings_date_dividers),
            subtitle = stringResource(R.string.settings_date_dividers_sub),
            checked = look.showDateHeaders,
            onCheckedChange = { enabled -> s.update { it.copy(showDateHeaders = enabled) } },
            showDivider = true
        )

        "enter-sends" -> SettingsSwitchRow(
            icon = Icons.Default.Keyboard,
            title = stringResource(R.string.settings_enter_sends),
            subtitle = stringResource(R.string.settings_enter_sends_sub),
            checked = look.enterToSend,
            onCheckedChange = { enabled -> s.update { it.copy(enterToSend = enabled) } },
            showDivider = true
        )

        "counter" -> SettingsSwitchRow(
            icon = Icons.Default.TextSnippet,
            title = stringResource(R.string.settings_counter),
            subtitle = stringResource(R.string.settings_counter_sub),
            checked = look.showCharacterCounter,
            onCheckedChange = { enabled -> s.update { it.copy(showCharacterCounter = enabled) } },
            showDivider = true
        )

        "date-tap" -> SettingsSwitchRow(
            icon = Icons.Default.CalendarMonth,
            title = stringResource(R.string.settings_date_tap),
            subtitle = stringResource(R.string.settings_date_tap_sub),
            checked = state.enableDateTapShamsiToggle,
            onCheckedChange = { enabled -> s.vm.setDateTapShamsiEnabled(enabled) },
            showDivider = true
        )

        "jalali-scope" -> SettingsChoiceRow(
            title = stringResource(R.string.settings_jalali_scope),
            subtitle = stringResource(R.string.settings_jalali_scope_sub),
            options = listOf(
                stringResource(R.string.settings_jalali_chat_only),
                stringResource(R.string.settings_jalali_everywhere)
            ),
            selectedIndex = if (state.jalaliScope == JalaliScope.EVERYWHERE) 1 else 0,
            onSelect = { index ->
                s.vm.setJalaliScope(
                    if (index == 1) JalaliScope.EVERYWHERE else JalaliScope.CHAT_ONLY
                )
            }
        )

        "sim-badge" -> SettingsSwitchRow(
            icon = Icons.Default.SimCard,
            title = stringResource(R.string.settings_sim_badge),
            subtitle = stringResource(R.string.settings_sim_badge_sub),
            checked = state.showSimBadge,
            onCheckedChange = { enabled -> s.vm.setShowSimBadgeEnabled(enabled) },
            showDivider = true
        )

        "send-delay" -> {
            val delaySeconds = s.sendDelay.floatValue.roundToInt().coerceIn(0, 9)
            SettingsSliderRow(
                title = stringResource(R.string.settings_send_delay),
                subtitle = stringResource(R.string.settings_send_delay_sub),
                value = s.sendDelay.floatValue,
                valueRange = 0f..9f,
                steps = 8,
                valueLabel = if (delaySeconds == 0) {
                    stringResource(R.string.settings_off)
                } else {
                    stringResource(R.string.settings_seconds_value, delaySeconds)
                },
                onValueChange = { s.sendDelay.floatValue = it.roundToInt().toFloat() },
                onValueChangeFinished = { s.vm.setSendDelaySeconds(delaySeconds) }
            )
        }

        "message-animation" -> SettingsChoiceRow(
            title = stringResource(R.string.settings_message_animation),
            subtitle = stringResource(R.string.settings_message_animation_sub),
            options = listOf(
                stringResource(R.string.settings_animation_fade),
                stringResource(R.string.settings_animation_slide),
                stringResource(R.string.settings_animation_pop),
                stringResource(R.string.settings_animation_none)
            ),
            selectedIndex = look.messageAnimation.ordinal,
            onSelect = { index -> s.update { it.copy(messageAnimation = MessageAnimation.entries[index]) } },
            // The point of this row is that the choice is visible, so the preview sits under the
            // picker instead of at the top of a screen the user has already scrolled past.
            footer = { AnimationPreviewRow(look) }
        )

        "tabs" -> SettingsSwitchRow(
            icon = Icons.Default.Tab,
            title = stringResource(R.string.settings_tabs),
            subtitle = stringResource(R.string.settings_tabs_sub),
            checked = state.showTabs,
            onCheckedChange = { enabled -> s.vm.setShowTabsEnabled(enabled) },
            showDivider = true
        )

        "show-country-code" -> SettingsSwitchRow(
            icon = Icons.Default.Dialpad,
            title = stringResource(R.string.settings_show_country_code),
            subtitle = stringResource(R.string.settings_show_country_code_sub),
            checked = state.showCountryCode,
            onCheckedChange = { enabled -> s.vm.setShowCountryCode(enabled) },
            showDivider = true
        )

        "send-sound" -> SettingsSwitchRow(
            icon = Icons.Default.VolumeUp,
            title = stringResource(R.string.settings_send_sound),
            subtitle = stringResource(R.string.settings_send_sound_sub),
            checked = state.sendSound,
            onCheckedChange = { enabled -> s.vm.setSendSound(enabled) },
            showDivider = true
        )

        "delivery-sound" -> SettingsSwitchRow(
            icon = Icons.Default.VolumeUp,
            title = stringResource(R.string.settings_delivery_sound),
            subtitle = stringResource(R.string.settings_delivery_sound_sub),
            checked = state.deliverySound,
            onCheckedChange = { enabled -> s.vm.setDeliverySound(enabled) },
            showDivider = true
        )

        "contact-names" -> SettingsSwitchRow(
            icon = Icons.Default.Contacts,
            title = stringResource(R.string.settings_contact_names),
            subtitle = stringResource(R.string.settings_contact_names_sub),
            checked = state.showContactNamesInMessages,
            onCheckedChange = { enabled -> s.vm.setContactNamesInMessagesEnabled(enabled) },
            showDivider = true
        )

        "show-all-tab" -> SettingsSwitchRow(
            icon = Icons.Default.Tab,
            title = stringResource(R.string.settings_show_all_tab),
            subtitle = stringResource(R.string.settings_show_all_tab_sub),
            checked = state.showAllTab,
            onCheckedChange = { enabled -> s.vm.setShowAllTab(enabled) },
            showDivider = true
        )

        "sim-filter" -> SettingsSwitchRow(
            icon = Icons.Default.SimCard,
            title = stringResource(R.string.settings_sim_filter),
            subtitle = stringResource(R.string.settings_sim_filter_sub),
            checked = state.showSimFilter,
            onCheckedChange = { enabled -> s.vm.setShowSimFilterEnabled(enabled) },
            showDivider = true
        )

        "contact-photos" -> SettingsSwitchRow(
            icon = Icons.Default.People,
            title = stringResource(R.string.settings_contact_photos),
            subtitle = stringResource(R.string.settings_contact_photos_sub),
            checked = look.showInboxAvatars,
            onCheckedChange = { enabled -> s.update { it.copy(showInboxAvatars = enabled) } },
            showDivider = true
        )

        "swipe-delete" -> SettingsSwitchRow(
            icon = Icons.Default.Delete,
            title = stringResource(R.string.settings_swipe_delete),
            subtitle = stringResource(R.string.settings_swipe_delete_sub),
            checked = look.swipeToDelete,
            onCheckedChange = { enabled -> s.update { it.copy(swipeToDelete = enabled) } }
        )

        "delete-action" -> SettingsSwitchRow(
            icon = Icons.Default.DeleteOutline,
            title = stringResource(R.string.settings_delete_action),
            subtitle = stringResource(R.string.settings_delete_action_sub),
            checked = state.showNotificationDeleteAction,
            onCheckedChange = { enabled -> s.vm.setNotificationDeleteActionEnabled(enabled) },
            showDivider = true
        )

        "copy-codes" -> SettingsSwitchRow(
            icon = Icons.Default.ContentCopy,
            title = stringResource(R.string.settings_copy_codes),
            subtitle = stringResource(R.string.settings_copy_codes_sub),
            checked = look.otpCopyAction,
            onCheckedChange = { enabled -> s.update { it.copy(otpCopyAction = enabled) } },
            showDivider = true
        )

        "delivery" -> SettingsSwitchRow(
            icon = Icons.Default.CheckCircle,
            title = stringResource(R.string.settings_delivery),
            subtitle = stringResource(R.string.settings_delivery_sub),
            checked = state.deliveryReports,
            onCheckedChange = { enabled -> s.vm.setDeliveryReportsEnabled(enabled) },
            showDivider = true
        )

        "lock-screen" -> SettingsChoiceRow(
            title = stringResource(R.string.settings_lock_screen),
            subtitle = stringResource(R.string.settings_lock_screen_sub),
            options = listOf(
                LockScreenPrivacy.FULL.label,
                LockScreenPrivacy.SENDER_ONLY.label,
                LockScreenPrivacy.HIDDEN.label
            ),
            selectedIndex = state.lockScreenPrivacy.ordinal,
            onSelect = { index -> s.vm.setLockScreenPrivacy(LockScreenPrivacy.entries[index]) }
        )

        "no-spam-contacts" -> SettingsSwitchRow(
            icon = Icons.Default.Shield,
            title = stringResource(R.string.settings_no_spam_contacts),
            subtitle = stringResource(R.string.settings_no_spam_contacts_sub),
            checked = state.noSpamForContacts,
            onCheckedChange = { enabled -> s.vm.setNoSpamForContactsEnabled(enabled) },
            showDivider = true
        )

        "filter-studio" -> SettingsActionRow(
            title = stringResource(R.string.settings_filter_studio),
            subtitle = stringResource(R.string.settings_filter_studio_sub),
            icon = Icons.Default.FilterAlt,
            showDivider = true,
            onClick = s.openFilterStudio
        )

        "show-new-spam" -> SettingsSwitchRow(
            icon = Icons.Default.Shield,
            title = stringResource(R.string.settings_new_spam),
            subtitle = stringResource(R.string.settings_new_spam_sub),
            checked = state.showNewSpam,
            onCheckedChange = { enabled -> s.vm.setShowNewSpamEnabled(enabled) }
        )

        "spam-auto-delete" -> {
            val days = s.spamAutoDeleteDays.intValue
            SettingsSwitchRow(
                icon = Icons.Default.Shield,
                title = stringResource(R.string.settings_spam_auto_delete),
                subtitle = stringResource(R.string.settings_spam_auto_delete_sub),
                checked = days > 0,
                onCheckedChange = { enabled ->
                    val next = if (enabled) DEFAULT_SPAM_AUTO_DELETE_DAYS else 0
                    s.spamAutoDeleteDays.intValue = next
                    s.spamDaysStep.intValue = spamAutoDeleteStep(next)
                    s.vm.setSpamAutoDeleteDays(next)
                },
                showDivider = days > 0
            )
        }

        "spam-auto-delete-days" -> SettingsSliderRow(
            title = stringResource(R.string.settings_spam_auto_delete_days),
            value = s.spamDaysStep.intValue.toFloat(),
            valueRange = 0f..(SpamAutoDeleteDays.size - 1).toFloat(),
            steps = SpamAutoDeleteDays.size - 2,
            valueLabel = stringResource(
                R.string.settings_days_count,
                spamAutoDeleteDaysForStep(s.spamDaysStep.intValue)
            ),
            onValueChange = { s.spamDaysStep.intValue = it.roundToInt() },
            onValueChangeFinished = {
                val days = spamAutoDeleteDaysForStep(s.spamDaysStep.intValue)
                s.spamAutoDeleteDays.intValue = days
                s.vm.setSpamAutoDeleteDays(days)
            }
        )

        "app-language" -> SettingsChoiceRow(
            title = stringResource(R.string.settings_app_language),
            subtitle = stringResource(R.string.settings_app_language_sub),
            options = AppLanguage.entries.map { it.label },
            selectedIndex = state.appLanguage.ordinal,
            onSelect = { index ->
                s.vm.setAppLanguage(AppLanguage.entries[index])
                (s.context as? Activity)?.recreate()
            }
        )

        "auto-delete" -> {
            val on = state.autoDeleteLimit > 0
            // Switch first, slider second: the limit means nothing while the feature is off, and a
            // slider whose left end was "Off" could be dragged by accident.
            SettingsSwitchRow(
                icon = Icons.Default.Delete,
                title = stringResource(R.string.settings_auto_delete),
                subtitle = stringResource(R.string.settings_auto_delete_sub),
                checked = on,
                onCheckedChange = { enabled ->
                    s.vm.setAutoDeleteLimit(if (enabled) DEFAULT_AUTO_DELETE_LIMIT else 0)
                },
                showDivider = on
            )
        }

        "auto-delete-limit" -> {
            val pendingAutoDelete = autoDeleteLimitForProgress(s.autoDeleteProgress.floatValue)
            SettingsSliderRow(
                title = stringResource(R.string.settings_auto_delete_limit),
                value = s.autoDeleteProgress.floatValue,
                valueRange = 1f..100f,
                valueLabel = stringResource(
                    R.string.settings_messages_count,
                    java.text.NumberFormat.getIntegerInstance().format(pendingAutoDelete.toLong())
                ),
                onValueChange = { s.autoDeleteProgress.floatValue = it },
                onValueChangeFinished = {
                    s.vm.setAutoDeleteLimit(autoDeleteLimitForProgress(s.autoDeleteProgress.floatValue))
                }
            )
        }

        "about" -> SettingsActionRow(
            title = stringResource(R.string.settings_about_app),
            subtitle = stringResource(R.string.settings_about_version, s.appVersion),
            icon = Icons.Default.Info,
            onClick = s.openAbout
        )

        "crash-log" -> SettingsActionRow(
            title = stringResource(R.string.settings_crash_log),
            subtitle = stringResource(R.string.settings_crash_log_sub),
            icon = Icons.Default.BugReport,
            onClick = s.shareCrashLog
        )

        "test-notification" -> SettingsActionRow(
            title = stringResource(R.string.settings_test_notification),
            subtitle = stringResource(R.string.settings_test_notification_sub),
            icon = Icons.Default.NotificationsActive,
            showDivider = true,
            onClick = s.requestTestNotification
        )

        "restore-look" -> SettingsActionRow(
            title = stringResource(R.string.settings_restore_look),
            subtitle = stringResource(R.string.settings_restore_look_sub),
            icon = Icons.Default.RestartAlt,
            onClick = s.openReset
        )
    }
}

/** One group on the home screen. */
@Composable
private fun SettingsSectionCard(
    section: SettingsSection,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .clickable(onClick = onClick),
        shape = SquircleMediumShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsRowIcon(icon = sectionIcon(section))
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(section.titleRes),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(section.subRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline
            )
        }
    }
}

@Composable
private fun SearchNoneFound(query: String) {
    Text(
        text = stringResource(R.string.settings_search_none, query),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp)
    )
}

/**
 * Match the query against every searchable row.
 *
 * Resolved through `context.getString` rather than `stringResource` because the number of rows is
 * only known here. The caller remembers the result on the query and the app language, so switching
 * language cannot leave the previous language's titles on screen.
 */
private fun searchResults(query: String, context: android.content.Context): List<SettingsHit> {
    if (query.isBlank()) return emptyList()
    val hits = SettingsCatalog.entries.filter { it.searchable }.map { entry: SettingEntry ->
        SettingsHit(
            id = entry.id,
            section = entry.section,
            title = context.getString(entry.titleRes),
            subtitle = if (entry.subRes != 0) context.getString(entry.subRes) else null,
            keywords = entry.keywords
        )
    }
    return SettingsSearch.rank(query, hits)
}

private fun sectionIcon(section: SettingsSection) = when (section) {
    SettingsSection.LOOK -> Icons.Default.Palette
    SettingsSection.CHAT -> Icons.Default.Forum
    SettingsSection.INBOX -> Icons.Default.Inbox
    SettingsSection.NOTIFY -> Icons.Default.NotificationsActive
    SettingsSection.SPAM -> Icons.Default.Shield
    SettingsSection.GENERAL -> Icons.Default.Settings
    SettingsSection.ABOUT -> Icons.Default.Info
}

/**
 * Plays the chosen animation next to the picker itself.
 *
 * The setting is about entering and leaving a conversation, so the preview is a miniature screen
 * that slides/fades/scales in - exactly what happens when the user opens a chat. It used to show a
 * bubble, which made a "conversation transition" setting look like it did nothing.
 */
@Composable
private fun AnimationPreviewRow(look: Appearance) {
    var replay by remember { mutableIntStateOf(0) }
    // Replay on every change, including the very first composition, so the row always demonstrates
    // the current choice instead of showing a static picture.
    LaunchedEffect(look.messageAnimation) { replay++ }
    val style = look.messageAnimation
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clickable { replay++ }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(SquircleCardShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.CenterStart
        ) {
            PreviewConversationSlot(replay = replay, style = style, rtl = rtl) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.settings_animation_preview_page),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.settings_animation_replay),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

/**
 * Runs a screen transition inside a small preview box.
 *
 * Kept as its own composable so the `AnimatedVisibility` call never resolves to the
 * `RowScope`/`ColumnScope` extension, which needs an explicit receiver.
 */
@Composable
private fun PreviewConversationSlot(
    replay: Int,
    style: MessageAnimation,
    rtl: Boolean,
    content: @Composable () -> Unit
) {
    val state = remember(replay, style) {
        MutableTransitionState(false).apply { targetState = true }
    }
    AnimatedVisibility(
        visibleState = state,
        enter = conversationEnterTransition(style, forward = true, rtl = rtl),
        exit = conversationExitTransition(style, forward = true, rtl = rtl)
    ) {
        content()
    }
}

@Composable
private fun BubblePreviewCard(look: Appearance) {
    // Replay the chosen animation whenever the style or the backdrop changes, so the picker shows a
    // result instead of asking the user to send themselves an SMS to see it.
    var replay by remember { mutableIntStateOf(0) }
    LaunchedEffect(look.messageAnimation, look.backdrop) { replay++ }
    val previewBackground = look.backdrop.backdropColorOrNull()
        ?: MaterialTheme.colorScheme.surfaceContainerLow

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            // Tapping the card replays the animation, so the style can be checked on demand.
            .clickable { replay++ },
        shape = SquircleCardShape,
        colors = CardDefaults.cardColors(containerColor = previewBackground),
        border = BorderStroke(
            0.5.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        )
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            ChatDateHeader(text = stringResource(R.string.settings_today))
            ConversationPreviewSlotForCard(replay, look) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        shape = chatBubbleShape(false, look.bubbleStyle, look.bubbleTail),
                        color = look.receivedTone.bubbleBackground(false),
                        border = BorderStroke(
                            0.5.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.settings_preview_in),
                            style = MaterialTheme.typography.bodyMedium,
                            color = look.receivedTone.bubbleContent(false),
                            modifier = Modifier
                                .widthIn(max = 240.dp)
                                .padding(
                                    start = 12.dp,
                                    end = 12.dp,
                                    top = 9.dp,
                                    bottom = 9.dp + bubbleContentBottomPadding(
                                        look.bubbleStyle,
                                        look.bubbleTail
                                    )
                                )
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            ConversationPreviewSlotForCard(replay, look) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Surface(
                        shape = chatBubbleShape(true, look.bubbleStyle, look.bubbleTail),
                        color = look.sentTone.bubbleBackground(true)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_preview_out),
                            style = MaterialTheme.typography.bodyMedium,
                            color = look.sentTone.bubbleContent(true),
                            modifier = Modifier
                                .widthIn(max = 240.dp)
                                .padding(
                                    start = 12.dp,
                                    end = 12.dp,
                                    top = 9.dp,
                                    bottom = 9.dp + bubbleContentBottomPadding(
                                        look.bubbleStyle,
                                        look.bubbleTail
                                    )
                                )
                        )
                    }
                }
            }
        }
    }
}

/** Days the spam auto-delete starts at when the switch is turned on. Never zero. */
private const val DEFAULT_SPAM_AUTO_DELETE_DAYS = 30

/** Where the auto-delete slider starts when it is switched on: about a month of messages. */
private const val DEFAULT_AUTO_DELETE_LIMIT = 500

/** Replays the screen transition inside the conversation preview card when it is tapped. */
@Composable
private fun ConversationPreviewSlotForCard(
    replay: Int,
    look: Appearance,
    content: @Composable () -> Unit
) {
    PreviewConversationSlot(
        replay = replay,
        style = look.messageAnimation,
        rtl = LocalLayoutDirection.current == LayoutDirection.Rtl,
        content = content
    )
}
