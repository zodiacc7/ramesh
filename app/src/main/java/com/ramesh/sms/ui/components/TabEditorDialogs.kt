package com.ramesh.sms.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ramesh.sms.R
import com.ramesh.sms.data.model.RuleGroup
import com.ramesh.sms.data.model.ConversationThread
import com.ramesh.sms.data.model.SenderTab
import com.ramesh.sms.data.util.PhoneNumberKeys
import com.ramesh.sms.theme.PillShape
import com.ramesh.sms.theme.SquircleCardShape

/**
 * Telegram-style tab editor: one screen that holds everything about a tab – its name, the
 * senders that belong to it and the "show only" content filters.
 *
 * [initialTab] is `null` when a new tab is being created.
 */
@Composable
fun TabEditorDialog(
    initialTab: SenderTab?,
    allThreads: List<ConversationThread>,
    groups: List<RuleGroup>,
    showConversationCount: Boolean = true,
    showNewConversationCount: Boolean = true,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        addresses: List<String>,
        filterMask: Int,
        groupIds: List<Long>,
        negatedGroupIds: List<Long>,
        showConversationCount: Boolean,
        showNewConversationCount: Boolean
    ) -> Unit
) {
    // Keyed on the tab id only, so background refreshes of the inbox never reset what the
    // user has typed or toggled in the dialog.
    val stableKey = initialTab?.id ?: -1L

    var name by remember(stableKey) { mutableStateOf(initialTab?.name.orEmpty()) }
    var mask by remember(stableKey) { mutableStateOf(initialTab?.filterMask ?: 0) }
    var searchQuery by remember(stableKey) { mutableStateOf("") }
    var showTotalCount by remember(stableKey) { mutableStateOf(showConversationCount) }
    var showNewCount by remember(stableKey) { mutableStateOf(showNewConversationCount) }
    var showOnlyExpanded by remember(stableKey) { mutableStateOf(false) }
    var sendersExpanded by remember(stableKey) { mutableStateOf(true) }
    var countersExpanded by remember(stableKey) { mutableStateOf(false) }
    var selectedGroups by remember(stableKey) {
        mutableStateOf(initialTab?.groups?.map { it.id }?.toSet() ?: emptySet<Long>())
    }
    var negatedGroups by remember(stableKey) {
        mutableStateOf(initialTab?.negatedGroupIds ?: emptySet<Long>())
    }
    // Which group row is open; an open row shows its other settings (the "Not" choice).

    val senders = remember(allThreads) {
        allThreads.distinctBy { PhoneNumberKeys.canonical(it.address) }
    }

    val selection = remember(stableKey, senders) {
        val map = mutableStateMapOf<String, Boolean>()
        val existing = initialTab?.senderAddresses.orEmpty()
        for (sender in senders) {
            val canonical = PhoneNumberKeys.canonical(sender.address)
            map[canonical] = canonical in existing || PhoneNumberKeys.keys(sender.address).any { it in existing }
        }
        map
    }

    val visibleSenders = remember(senders, searchQuery) {
        val query = searchQuery.trim()
        if (query.isEmpty()) senders
        else senders.filter {
            it.address.contains(query, ignoreCase = true) ||
                it.contactName?.contains(query, ignoreCase = true) == true
        }
    }

    fun toggleFilter(maskToSet: Int, opposite: Int) {
        mask = if (mask and maskToSet != 0) {
            mask and maskToSet.inv()
        } else {
            (mask and opposite.inv()) or maskToSet
        }
    }

    val selectedCount = selection.count { it.value }
    val canSave = name.isNotBlank() && (selectedCount > 0 || mask != 0 || selectedGroups.isNotEmpty())

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        // Cap the dialog to the screen so the Cancel/Save row can never be pushed off-screen;
        // the body scrolls instead when there are many senders.
        val maxDialogHeight = (LocalConfiguration.current.screenHeightDp.dp * 0.88f)
        Surface(
            shape = SquircleCardShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .heightIn(max = maxDialogHeight)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 20.dp, top = 20.dp)
                ) {
                Text(
                    text = stringResource(
                        if (initialTab == null) R.string.tab_new_title else R.string.tab_edit_title
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.tab_name_label)) },
                    singleLine = true,
                    shape = SquircleCardShape,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        imeAction = ImeAction.Done
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(14.dp))
                Row(modifier = Modifier.fillMaxWidth().clickable { showOnlyExpanded = !showOnlyExpanded }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(text = stringResource(R.string.tab_show_only), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(if (showOnlyExpanded) "−" else "+", color = MaterialTheme.colorScheme.primary)
                }
                if (showOnlyExpanded) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EditorChip(
                            label = stringResource(R.string.tab_filter_spam),
                            selected = mask and SenderTab.MASK_SPAM_ONLY != 0,
                            onClick = {
                                toggleFilter(SenderTab.MASK_SPAM_ONLY, SenderTab.MASK_NON_SPAM_ONLY)
                            }
                        )
                        EditorChip(
                            label = stringResource(R.string.tab_filter_not_spam),
                            selected = mask and SenderTab.MASK_NON_SPAM_ONLY != 0,
                            onClick = {
                                toggleFilter(SenderTab.MASK_NON_SPAM_ONLY, SenderTab.MASK_SPAM_ONLY)
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EditorChip(
                            label = stringResource(R.string.tab_filter_contacts),
                            selected = mask and SenderTab.MASK_CONTACTS_ONLY != 0,
                            onClick = {
                                toggleFilter(SenderTab.MASK_CONTACTS_ONLY, SenderTab.MASK_NON_CONTACTS_ONLY)
                            }
                        )
                        EditorChip(
                            label = stringResource(R.string.tab_filter_unknown),
                            selected = mask and SenderTab.MASK_NON_CONTACTS_ONLY != 0,
                            onClick = {
                                toggleFilter(SenderTab.MASK_NON_CONTACTS_ONLY, SenderTab.MASK_CONTACTS_ONLY)
                            }
                        )
                    }
                    // Rule groups from Filter Studio sit in the same row of choices. One tap selects a
                    // group; a second tap turns it red as "Not <group>" (every conversation except the
                    // group's); a third tap clears it.
                    if (groups.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            groups.forEach { group ->
                                val negated = group.id in negatedGroups
                                GroupEditorChip(
                                    label = if (negated) {
                                        stringResource(R.string.tab_group_not, group.name)
                                    } else {
                                        group.name
                                    },
                                    selected = group.id in selectedGroups,
                                    negated = negated,
                                    onClick = {
                                        when {
                                            negated -> {
                                                negatedGroups = negatedGroups - group.id
                                                selectedGroups = selectedGroups - group.id
                                            }
                                            group.id in selectedGroups -> {
                                                negatedGroups = negatedGroups + group.id
                                            }
                                            else -> {
                                                selectedGroups = selectedGroups + group.id
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(10.dp))

                }
                Row(modifier = Modifier.fillMaxWidth().clickable { sendersExpanded = !sendersExpanded }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(text = stringResource(R.string.tab_senders_selected, selectedCount), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(if (sendersExpanded) "−" else "+", color = MaterialTheme.colorScheme.primary)
                }
                if (sendersExpanded) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.tab_senders_selected, selectedCount),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        if (selectedCount > 0) {
                            TextButton(onClick = { selection.replaceAll(false) }) {
                                Text(stringResource(R.string.tab_clear))
                            }
                        }
                    }

                    SearchField(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        hint = stringResource(R.string.tab_search_senders),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    if (visibleSenders.isEmpty()) {
                        Text(
                            text = stringResource(R.string.tab_no_senders),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                            items(visibleSenders, key = { it.threadId }) { sender ->
                                val canonical = PhoneNumberKeys.canonical(sender.address)
                                val checked = selection[canonical] == true
                                ListItem(
                                    headlineContent = {
                                        Text(
                                            text = sender.contactName ?: sender.address,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    supportingContent = if (sender.contactName != null) {
                                        { Text(sender.address, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    } else null,
                                    leadingContent = {
                                        Checkbox(checked = checked, onCheckedChange = null)
                                    },
                                    colors = ListItemDefaults.colors(
                                        containerColor = Color.Transparent
                                    ),
                                    modifier = Modifier.clickable {
                                        selection[canonical] = !(selection[canonical] ?: false)
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(10.dp))
                }
                Row(modifier = Modifier.fillMaxWidth().clickable { countersExpanded = !countersExpanded }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(text = stringResource(R.string.tab_counters_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(if (countersExpanded) "−" else "+", color = MaterialTheme.colorScheme.primary)
                }
                if (countersExpanded) {
                    TabCounterSettingRow(title = stringResource(R.string.tab_show_conversation_count), checked = showTotalCount, onCheckedChange = { showTotalCount = it })
                    TabCounterSettingRow(title = stringResource(R.string.tab_show_new_count), checked = showNewCount, onCheckedChange = { showNewCount = it })
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(
                        if (canSave) R.string.tab_editor_hint_ok else R.string.tab_editor_hint_need
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (canSave) {
                        MaterialTheme.colorScheme.outline
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                )

                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Row(
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.tab_cancel)) }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(
                        onClick = {
                            val addresses = senderAddresses(
                                senders = senders,
                                selection = selection,
                                existing = initialTab?.senderAddresses.orEmpty()
                            )
                            onSave(
                                name.trim(),
                                addresses,
                                mask,
                                selectedGroups.toList(),
                                negatedGroups.filter { it in selectedGroups },
                                showTotalCount,
                                showNewCount
                            )
                        },
                        enabled = canSave
                    ) {
                        Text(stringResource(R.string.tab_save), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun TabCounterSettingRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun senderAddresses(
    senders: List<ConversationThread>,
    selection: Map<String, Boolean>,
    existing: Set<String>
): List<String> {
    val canonicals = senders.map { PhoneNumberKeys.canonical(it.address) }
    val selected = canonicals.filter { selection[it] == true }
    // Senders that belong to the tab but have no conversation right now must survive the save.
    val orphaned = existing.filterNot { it in canonicals }
    return (selected + orphaned).distinct()
}

private fun androidx.compose.runtime.snapshots.SnapshotStateMap<String, Boolean>.replaceAll(
    value: Boolean
) {
    for (key in keys.toList()) this[key] = value
}

@Composable
private fun GroupEditorChip(label: String, selected: Boolean, negated: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        shape = PillShape,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = if (negated) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.primaryContainer
            },
            selectedLabelColor = if (negated) {
                MaterialTheme.colorScheme.onError
            } else {
                MaterialTheme.colorScheme.onPrimaryContainer
            }
        )
    )
}

@Composable
private fun EditorChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        shape = PillShape,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    )
}

