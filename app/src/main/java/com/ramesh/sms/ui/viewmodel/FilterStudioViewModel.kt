package com.ramesh.sms.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ramesh.sms.data.db.RameshDatabaseHelper
import com.ramesh.sms.data.model.FilterAction
import com.ramesh.sms.data.model.GroupWord
import com.ramesh.sms.data.model.WordScope
import com.ramesh.sms.data.model.RuleGroup
import com.ramesh.sms.data.model.FilterRule
import com.ramesh.sms.data.model.PredefinedRules
import com.ramesh.sms.data.model.RuleCategory
import com.ramesh.sms.data.model.RuleListType
import com.ramesh.sms.data.model.SenderPreference
import com.ramesh.sms.engine.FilterResult
import com.ramesh.sms.data.model.SenderTab
import com.ramesh.sms.engine.RegexTestResult
import com.ramesh.sms.engine.SmsFilterEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * A sender the user has decided about one by one, from the participant sheet: spam, silent or
 * blocked. They were invisible until now - no screen listed them, so a number silenced by mistake
 * could only be found by remembering which conversation it was.
 */
data class DecidedSender(
    val address: String,
    val displayName: String?,
    val action: FilterAction,
    val isBlocked: Boolean,
    val updatedAt: Long,
    val isWhitelisted: Boolean = false
) {
    /** What the row should say, in one word. */
    val label: String
        get() = when {
            isWhitelisted -> "Whitelist"
            isBlocked -> "Blocked"
            action == FilterAction.SPAM -> "Spam"
            action == FilterAction.SILENT -> "Silent"
            else -> "Normal"
        }
}

data class FilterStudioUiState(
    val rules: List<FilterRule> = emptyList(),
    val allowlistRules: List<FilterRule> = emptyList(),
    val blocklistRules: List<FilterRule> = emptyList(),
    val predefinedRules: List<FilterRule> = emptyList(),
    // Playground State
    val testPattern: String = "(لغو\\s*(11|۱۱)|تخفیف|وام\\s*فوری)",
    val isRegex: Boolean = true,
    val testSampleText: String = "مشترک گرامی، ۵۰ درصد تخفیف ویژه خرید اینترنت برای شما فعال شد. جهت انصراف لغو ۱۱ را ارسال فرمایید.",
    val testResult: RegexTestResult? = null,
    val simulatedAction: FilterAction = FilterAction.SPAM,
    val simulatedListType: RuleListType = RuleListType.BLOCKLIST,
    val toastMessage: String? = null,
    /** Senders with a per-sender spam/silent/block decision, for the review tab. */
    val decidedSenders: List<DecidedSender> = emptyList(),
    /** Presets the user deleted: they are absent from [predefinedRules], so they need their own list. */
    val deletedPresets: List<FilterRule> = emptyList(),
    /** Sender used by the full-engine run; blank means "no sender", so sender rules are skipped. */
    val testSender: String = "",
    /**
     * Rule groups: named allow and deny word lists. They are not tabs; the tab editor offers them as
     * filters, so a tab can be narrowed to the conversations a group accepts.
     */
    val groups: List<RuleGroup> = emptyList(),
    /**
     * What the real engine would do with [testSender] + [testSampleText], including the sender-only
     * presets (commercial shortcodes, 021 landlines) that a pattern-only test can never reach.
     */
    val fullEngineResult: FilterResult? = null
)

class FilterStudioViewModel(application: Application) : AndroidViewModel(application) {

    private val dbHelper = RameshDatabaseHelper.getInstance(application)
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    private var playgroundTestJob: Job? = null
    private var engineJob: Job? = null

    private val _uiState = MutableStateFlow(FilterStudioUiState())
    val uiState: StateFlow<FilterStudioUiState> = _uiState.asStateFlow()

    init {
        loadRules()
        loadGroups()
        runPlaygroundTest()
    }

    fun loadGroups() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(groups = dbHelper.getAllGroups())
        }
    }

    fun createGroup(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            dbHelper.createGroup(trimmed, emptyList(), emptyList())
            loadGroups()
        }
    }

    fun deleteGroup(groupId: Long) {
        viewModelScope.launch {
            dbHelper.deleteTab(groupId)
            loadGroups()
        }
    }

    /** Adds a word to the allow list, or to the deny list when [isDeny] is set, limited to [scope]. */
    fun addGroupWord(groupId: Long, isDeny: Boolean, word: String, scope: WordScope) {
        val trimmed = word.trim()
        if (trimmed.isEmpty()) return
        val entry = GroupWord(trimmed, scope)
        viewModelScope.launch {
            val group = _uiState.value.groups.find { it.id == groupId } ?: return@launch
            val allow = if (isDeny) group.allow else group.allow + entry
            val deny = if (isDeny) group.deny + entry else group.deny
            dbHelper.setGroupWords(groupId, allow, deny)
            loadGroups()
        }
    }

    fun removeGroupWord(groupId: Long, isDeny: Boolean, word: GroupWord) {
        viewModelScope.launch {
            val group = _uiState.value.groups.find { it.id == groupId } ?: return@launch
            val allow = if (isDeny) group.allow else group.allow - word
            val deny = if (isDeny) group.deny - word else group.deny
            dbHelper.setGroupWords(groupId, allow, deny)
            loadGroups()
        }
    }

    fun loadRules() {
        viewModelScope.launch {
            val all = dbHelper.getAllRules()
            val allowlist = all.filter { it.listType == RuleListType.ALLOWLIST }
            val blocklist = all.filter { it.listType == RuleListType.BLOCKLIST }
            val predefined = all.filter { it.isPredefined }
            val deletedPresets = dbHelper.getDeletedPredefinedRules()
            val decided = dbHelper.getAllSenderPreferences().values
                .filter { pref ->
                    pref.isBlocked ||
                        pref.isWhitelisted ||
                        pref.defaultAction == FilterAction.SPAM ||
                        pref.defaultAction == FilterAction.SILENT
                }
                .map { pref ->
                    DecidedSender(
                        address = pref.address,
                        displayName = pref.displayName,
                        action = pref.defaultAction,
                        isBlocked = pref.isBlocked,
                        updatedAt = pref.updatedAt,
                        isWhitelisted = pref.isWhitelisted
                    )
                }
                .sortedByDescending { it.updatedAt }
            _uiState.value = _uiState.value.copy(
                rules = all,
                allowlistRules = allowlist,
                blocklistRules = blocklist,
                predefinedRules = predefined,
                deletedPresets = deletedPresets,
                decidedSenders = decided
            )
        }
    }

    /** Puts a sender back to normal: no spam tier, not blocked, not whitelisted, verdict re-evaluated. */
    fun restoreSender(address: String) {
        viewModelScope.launch {
            val existing = dbHelper.getSenderPreference(address)
            dbHelper.saveSenderPreference(
                (existing ?: SenderPreference(address = address)).copy(
                    defaultAction = FilterAction.NORMAL,
                    isBlocked = false,
                    isWhitelisted = false,
                    updatedAt = System.currentTimeMillis()
                )
            )
            _uiState.value = _uiState.value.copy(toastMessage = "Restored $address to normal")
            loadRules()
        }
    }

    fun onPlaygroundPatternChanged(pattern: String) {
        _uiState.value = _uiState.value.copy(testPattern = pattern)
        runPlaygroundTest()
    }

    fun onPlaygroundSampleTextChanged(sample: String) {
        _uiState.value = _uiState.value.copy(testSampleText = sample)
        runPlaygroundTest()
        runFullEngineTest()
    }

    fun onPlaygroundSenderChanged(sender: String) {
        _uiState.value = _uiState.value.copy(testSender = sender)
        runFullEngineTest()
    }

    /**
     * Runs the actual decision chain, not just the pattern, for the current sender and sample.
     *
     * The pattern tester cannot answer "will this message be filtered?", because half the presets
     * (commercial shortcodes, 021 landlines) match the *sender* and a rule can be overridden by an
     * allowlist preset or a blocked sender. This is the only place that shows the winner.
     */
    private fun runFullEngineTest() {
        val state = _uiState.value
        val sender = state.testSender.trim()
        if (sender.isBlank() || state.testSampleText.isBlank()) {
            _uiState.value = state.copy(fullEngineResult = null)
            return
        }
        engineJob?.cancel()
        engineJob = viewModelScope.launch {
            delay(200)
            val rules = dbHelper.getAllRules()
            val pref = dbHelper.getSenderPreference(sender)
            val result = withContext(Dispatchers.Default) {
                SmsFilterEngine.evaluateMessage(
                    sender = sender,
                    body = state.testSampleText,
                    rules = rules,
                    senderPreference = pref
                )
            }
            if (sender == _uiState.value.testSender.trim() && state.testSampleText == _uiState.value.testSampleText) {
                _uiState.value = _uiState.value.copy(fullEngineResult = result)
            }
        }
    }

    fun onPlaygroundIsRegexChanged(isRegex: Boolean) {
        _uiState.value = _uiState.value.copy(isRegex = isRegex)
        runPlaygroundTest()
    }

    fun onPlaygroundActionChanged(action: FilterAction) {
        val listType = if (action == FilterAction.NORMAL) RuleListType.ALLOWLIST else RuleListType.BLOCKLIST
        _uiState.value = _uiState.value.copy(simulatedAction = action, simulatedListType = listType)
    }

    fun onPlaygroundListTypeChanged(listType: RuleListType) {
        val action = if (listType == RuleListType.ALLOWLIST) FilterAction.NORMAL else _uiState.value.simulatedAction
        _uiState.value = _uiState.value.copy(simulatedListType = listType, simulatedAction = action)
    }

    fun setSamplePreset(text: String, pattern: String, listType: RuleListType = RuleListType.BLOCKLIST) {
        val action = if (listType == RuleListType.ALLOWLIST) FilterAction.NORMAL else FilterAction.SPAM
        _uiState.value = _uiState.value.copy(
            testSampleText = text,
            testPattern = pattern,
            simulatedListType = listType,
            simulatedAction = action
        )
        runPlaygroundTest()
    }

    private fun runPlaygroundTest() {
        playgroundTestJob?.cancel()
        playgroundTestJob = viewModelScope.launch {
            delay(200)
            val pattern = _uiState.value.testPattern
            val sample = _uiState.value.testSampleText
            val isRegex = _uiState.value.isRegex
            val result = withContext(Dispatchers.Default) {
                SmsFilterEngine.testPattern(pattern, isRegex, sample)
            }
            if (pattern == _uiState.value.testPattern &&
                sample == _uiState.value.testSampleText &&
                isRegex == _uiState.value.isRegex
            ) {
                _uiState.value = _uiState.value.copy(testResult = result)
            }
        }
    }

    fun savePlaygroundRuleAsCustom(
        name: String,
        description: String = "",
        listType: RuleListType = _uiState.value.simulatedListType,
        action: FilterAction = _uiState.value.simulatedAction
    ) {
        addCustomRule(
            name = name,
            pattern = _uiState.value.testPattern,
            isRegex = _uiState.value.isRegex,
            listType = listType,
            action = action,
            description = description
        )
    }

    /**
     * Saves a rule exactly as the add/edit dialogs collected it.
     *
     * The add dialog used to write into the playground fields first and then call
     * [savePlaygroundRuleAsCustom]. That made the dialog mutate the tester behind the user's back,
     * and it read the values back from state, so two quick edits could save the wrong pattern.
     */
    fun addCustomRule(
        name: String,
        pattern: String,
        isRegex: Boolean,
        listType: RuleListType,
        action: FilterAction,
        description: String = ""
    ) {
        viewModelScope.launch {
            val rule = FilterRule(
                name = name.ifBlank { if (listType == RuleListType.ALLOWLIST) "Custom Allowlist Filter" else "Custom Blocklist Filter" },
                pattern = pattern,
                isRegex = isRegex,
                action = if (listType == RuleListType.ALLOWLIST) FilterAction.NORMAL else action,
                listType = listType,
                isEnabled = true,
                isPredefined = false,
                category = if (listType == RuleListType.ALLOWLIST) RuleCategory.CUSTOM_ALLOWLIST else RuleCategory.CUSTOM,
                description = description
            )
            dbHelper.insertCustomRule(rule)
            loadRules()
            _uiState.value = _uiState.value.copy(
                toastMessage = "${if (listType == RuleListType.ALLOWLIST) "Allowlist" else "Filter"} rule saved successfully!"
            )
        }
    }

    fun toggleRule(rule: FilterRule, isEnabled: Boolean) {
        viewModelScope.launch {
            dbHelper.setRuleEnabled(rule.id, isEnabled, rule.isPredefined)
            loadRules()
        }
    }

    fun updateRule(rule: FilterRule) {
        viewModelScope.launch {
            dbHelper.updateRule(rule)
            loadRules()
            _uiState.value = _uiState.value.copy(toastMessage = "Rule '${rule.name}' updated successfully!")
        }
    }

    fun deleteRule(ruleId: Long) {
        viewModelScope.launch {
            dbHelper.deleteRule(ruleId)
            loadRules()
            _uiState.value = _uiState.value.copy(toastMessage = "Rule deleted successfully")
        }
    }

    fun exportRulesJson(): String {
        return json.encodeToString(_uiState.value.rules)
    }

    fun importRulesJson(jsonString: String, onComplete: (Boolean, Int, Int) -> Unit) {
        viewModelScope.launch {
            try {
                val imported = json.decodeFromString<List<FilterRule>>(jsonString)
                val existingRules = dbHelper.getAllRules()
                val seenInBatch = mutableSetOf<String>()
                var addedCount = 0
                var skippedCount = 0

                for (rule in imported) {
                    // A rule whose regex does not compile never matches: the engine swallows the
                    // exception and returns false. Importing one silently is worse than refusing
                    // it, because the rule then sits in the list looking active.
                    if (rule.isRegex && !SmsFilterEngine.testPattern(rule.pattern, true, "").isValid) {
                        skippedCount++
                        continue
                    }
                    val batchKey = "${rule.listType}_${rule.pattern.trim()}_${rule.action}_${rule.isRegex}_${rule.senderTarget}"
                    val isBatchDuplicate = !seenInBatch.add(batchKey)

                    val isExistingDuplicate = existingRules.any { existing ->
                        (existing.id == rule.id && rule.id < 0) || // Predefined rule with negative ID
                        (
                            existing.pattern.trim().equals(rule.pattern.trim(), ignoreCase = true) &&
                            existing.listType == rule.listType &&
                            existing.action == rule.action &&
                            existing.isRegex == rule.isRegex &&
                            existing.senderTarget == rule.senderTarget
                        )
                    }

                    if (isBatchDuplicate || isExistingDuplicate) {
                        skippedCount++
                    } else {
                        dbHelper.insertCustomRule(
                            rule.copy(id = 0, isPredefined = false, createdAt = System.currentTimeMillis())
                        )
                        addedCount++
                    }
                }
                loadRules()
                onComplete(true, addedCount, skippedCount)
            } catch (e: Exception) {
                onComplete(false, 0, 0)
            }
        }
    }

    /** Puts one deleted preset back, or every preset when [ruleId] is null. */
    fun restorePresets(ruleId: Long? = null) {
        viewModelScope.launch {
            val restored = dbHelper.restorePredefinedRules(ruleId)
            loadRules()
            _uiState.value = _uiState.value.copy(
                toastMessage = if (restored > 0) {
                    if (ruleId == null) "All preset rules restored" else "Preset restored"
                } else {
                    "Nothing to restore"
                }
            )
        }
    }

    /** How many shipped presets the user has deleted, so the screen can offer a reset. */
    val deletedPresetCount: Int
        get() = PredefinedRules.getDefaultRules().size - _uiState.value.predefinedRules.size

    fun clearToast() {
        _uiState.value = _uiState.value.copy(toastMessage = null)
    }
}

