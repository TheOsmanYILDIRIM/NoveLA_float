package my.noveldokusha.settings

import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import my.noveldokusha.core.appPreferences.AppPreferences
import my.noveldokusha.core.models.RegexRule
import my.noveldokusha.core.models.RegexRuleBatch
import my.noveldokusha.core.utils.StateExtra_StringNullable
import my.noveldokusha.data.AppRepository
import javax.inject.Inject

data class RegexCleanupUiState(
    val searchQuery: String = "",
    val rules: List<RegexRule> = emptyList(),
    val isBottomSheetOpen: Boolean = false,
    val editingRule: RegexRule? = null,
    val editingIndex: Int? = null,
    val validationError: String? = null,
    val duplicatePatternError: Boolean = false,
    val previewText: String = "",
    val deleteConfirmationPattern: String? = null,
    val deleteConfirmationGroup: String? = null
)

@HiltViewModel
class RegexCleanupSettingsViewModel @Inject constructor(
    private val appPreferences: AppPreferences,
    appRepository: AppRepository,
    stateHandler: SavedStateHandle,
) : ViewModel() {

    // null — глобальные правила; иначе — персональные правила новеллы (bookUrl)
    var bookUrl: String? by StateExtra_StringNullable(stateHandler)

    val isGlobal: Boolean get() = bookUrl == null

    var novelTitle = mutableStateOf("")
        private set

    var uiState = mutableStateOf(RegexCleanupUiState())
        private set

    private val _searchQuery = mutableStateOf("")

    val filteredRules: List<RegexRule>
        get() {
            val query = _searchQuery.value.trim().lowercase()
            if (query.isEmpty()) return uiState.value.rules
            return uiState.value.rules.filter {
                it.pattern.lowercase().contains(query) ||
                it.description.lowercase().contains(query) || it.groupName.lowercase().contains(query)
            }
        }

    init {
        loadRules()
        val url = bookUrl
        if (url != null) {
            viewModelScope.launch(Dispatchers.IO) {
                val title = appRepository.libraryBooks.get(url)?.title.orEmpty()
                withContext(Dispatchers.Main) { novelTitle.value = title }
            }
        }
    }

    // ── Целевое хранилище: глобальный список или персональный набор новеллы ──

    private var targetRules: List<RegexRule>
        get() = if (isGlobal) appPreferences.USER_REGEX_CLEANUP_RULES.value
        else appPreferences.USER_REGEX_CLEANUP_RULES_PER_NOVEL.value[bookUrl] ?: emptyList()
        set(value) {
            if (isGlobal) {
                appPreferences.USER_REGEX_CLEANUP_RULES.value = value
            } else {
                val url = checkNotNull(bookUrl) { "bookUrl обязателен в персональном режиме" }
                val map = appPreferences.USER_REGEX_CLEANUP_RULES_PER_NOVEL.value.toMutableMap()
                map[url] = value
                appPreferences.USER_REGEX_CLEANUP_RULES_PER_NOVEL.value = map
            }
        }

    private fun loadRules() {
        viewModelScope.launch {
            uiState.value = uiState.value.copy(rules = targetRules)
        }
    }

    // ── Callbacks ──────────────────────────────────────────────────────────

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
        uiState.value = uiState.value.copy(searchQuery = query)
    }

    fun onAddRule() {
        uiState.value = uiState.value.copy(
            isBottomSheetOpen = true,
            editingRule = RegexRule("", "", isEnabled = true),
            editingIndex = null,
            validationError = null
        )
    }

    fun onEditRule(index: Int) {
        val rule = uiState.value.rules.getOrNull(index) ?: return
        uiState.value = uiState.value.copy(
            isBottomSheetOpen = true,
            editingRule = rule,
            editingIndex = index,
            validationError = null
        )
    }

    fun onDismissBottomSheet() {
        uiState.value = uiState.value.copy(
            isBottomSheetOpen = false,
            editingRule = null,
            editingIndex = null,
            validationError = null,
            duplicatePatternError = false
        )
    }

    fun onSaveRule(
        pattern: String,
        replacement: String,
        enabled: Boolean,
        wholeWordsOnly: Boolean,
        description: String,
        foregroundColor: String = ""
    ) {
        if (!validateRegex(pattern) || !RegexRuleBatch.validColor(foregroundColor)) {
            uiState.value = uiState.value.copy(
                validationError = pattern,
                duplicatePatternError = false
            )
            return
        }

        // Проверка на дублирование pattern
        val trimmedPattern = pattern.trim()
        val currentRules = targetRules
        val isDuplicate = currentRules.withIndex().any { (index, rule) ->
            rule.pattern == trimmedPattern && index != uiState.value.editingIndex
        }
        if (isDuplicate) {
            uiState.value = uiState.value.copy(
                validationError = null,
                duplicatePatternError = true
            )
            return
        }

        uiState.value = uiState.value.copy(validationError = null, duplicatePatternError = false)

        viewModelScope.launch {
            val currentRules = targetRules.toMutableList()
            val newRule = RegexRule(
                pattern = pattern.trim(),
                replacement = replacement.trim(),
                isEnabled = enabled,
                description = description.trim(),
                wholeWordsOnly = wholeWordsOnly,
                foregroundColor = foregroundColor,
                batchId = uiState.value.editingRule?.groupId.orEmpty(),
                batchName = uiState.value.editingRule?.groupName.orEmpty()
            )

            val editingIndex = uiState.value.editingIndex
            if (editingIndex != null && editingIndex in currentRules.indices) {
                currentRules[editingIndex] = newRule
            } else {
                currentRules.add(newRule)
            }

            targetRules = currentRules
            loadRules()
            onDismissBottomSheet()
        }
    }

    // Import is atomic: validate every rule before touching preferences; existing rules win.
    fun importRules(rules: List<RegexRule>, groupName: String, pinyin: Boolean): Int {
        val current = targetRules
        val id = if (pinyin) "pinyin-tr-v1" else java.util.UUID.randomUUID().toString()
        val grouped = RegexRuleBatch.grouped(rules, id, groupName.trim().take(80))
        val merged = RegexRuleBatch.merge(current, grouped)
        if (merged.size != current.size) targetRules = merged
        uiState.value = uiState.value.copy(rules = merged)
        return merged.size - current.size
    }

    fun toggleGroup(id: String) {
        val current = targetRules
        val members = current.filter { it.groupId == id }
        if (members.isEmpty()) return
        val next = RegexRuleBatch.setGroupEnabled(current, id, members.any { !it.isEnabled })
        targetRules = next
        uiState.value = uiState.value.copy(rules = next)
    }

    fun requestDeleteGroup(id: String) {
        uiState.value = uiState.value.copy(deleteConfirmationGroup = id)
    }

    fun dismissDeleteGroup() {
        uiState.value = uiState.value.copy(deleteConfirmationGroup = null)
    }

    fun confirmDeleteGroup() {
        val id = uiState.value.deleteConfirmationGroup ?: return
        val next = RegexRuleBatch.deleteGroup(targetRules, id)
        targetRules = next
        uiState.value = uiState.value.copy(rules = next, deleteConfirmationGroup = null)
    }

    // Moving a collapsed group is an explicit block move; ordinary edits never reorder it.
    fun moveGroup(id: String, direction: Int) {
        val rules = targetRules
        val first = rules.indexOfFirst { it.groupId == id }
        val last = rules.indexOfLast { it.groupId == id }
        if (first < 0) return
        val neighborIndex = if (direction < 0) first - 1 else last + 1
        val neighbor = rules.getOrNull(neighborIndex) ?: return
        val neighborId = neighbor.groupId
        val members = rules.filter { it.groupId == id }
        val rest = rules.filterNot { it.groupId == id }.toMutableList()
        val target = if (neighborId.isEmpty()) rest.indexOf(neighbor)
            else if (direction < 0) rest.indexOfFirst { it.groupId == neighborId }
            else rest.indexOfLast { it.groupId == neighborId }
        if (target < 0) return
        rest.addAll(if (direction < 0) target else target + 1, members)
        targetRules = rest
        uiState.value = uiState.value.copy(rules = rest)
    }

    fun onDeleteRule(pattern: String) {
        uiState.value = uiState.value.copy(deleteConfirmationPattern = pattern)
    }

    fun onConfirmDelete() {
        val pattern = uiState.value.deleteConfirmationPattern ?: return
        viewModelScope.launch {
            val currentRules = targetRules.toMutableList()
            currentRules.removeAll { it.pattern == pattern }
            targetRules = currentRules
            loadRules()
            uiState.value = uiState.value.copy(deleteConfirmationPattern = null)
        }
    }

    fun onDismissDelete() {
        uiState.value = uiState.value.copy(deleteConfirmationPattern = null)
    }

    fun onToggleRule(index: Int) {
        viewModelScope.launch {
            val currentRules = targetRules.toMutableList()
            val rule = currentRules.getOrNull(index) ?: return@launch
            currentRules[index] = rule.copy(isEnabled = !rule.isEnabled)
            targetRules = currentRules
            loadRules()
        }
    }

    fun onMoveRule(fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            val currentRules = targetRules.toMutableList()
            if (fromIndex in currentRules.indices && toIndex in currentRules.indices) {
                val from = currentRules[fromIndex]
                val to = currentRules[toIndex]
                if (from.groupId.isNotEmpty() && from.groupId != to.groupId) return@launch
                val item = currentRules.removeAt(fromIndex)
                val insert = if (from.groupId.isEmpty() && to.groupId.isNotEmpty()) {
                    if (fromIndex < toIndex) currentRules.indexOfLast { it.groupId == to.groupId } + 1
                    else currentRules.indexOfFirst { it.groupId == to.groupId }
                } else toIndex
                currentRules.add(insert, item)
                targetRules = currentRules
            }
            loadRules()
        }
    }

    // ── Персональные правила: перенос в глобальные / удаление набора ──────

    fun onMoveRulesToGlobal() {
        val url = bookUrl ?: return
        viewModelScope.launch {
            val novelRules = appPreferences.USER_REGEX_CLEANUP_RULES_PER_NOVEL.value[url]
                ?: return@launch
            // Персональное правило свежее глобального с тем же pattern — оно побеждает,
            // дубли не создаются, порядок глобальных сохраняется.
            val merged = appPreferences.USER_REGEX_CLEANUP_RULES.value.toMutableList()
            novelRules.forEach { rule ->
                val idx = merged.indexOfFirst { it.pattern == rule.pattern }
                if (idx >= 0) merged[idx] = rule else merged.add(rule)
            }
            appPreferences.USER_REGEX_CLEANUP_RULES.value = merged
            val map = appPreferences.USER_REGEX_CLEANUP_RULES_PER_NOVEL.value.toMutableMap()
            map.remove(url)
            appPreferences.USER_REGEX_CLEANUP_RULES_PER_NOVEL.value = map
            loadRules()
        }
    }

    fun onRemoveNovelRules() {
        val url = bookUrl ?: return
        viewModelScope.launch {
            val map = appPreferences.USER_REGEX_CLEANUP_RULES_PER_NOVEL.value.toMutableMap()
            map.remove(url)
            appPreferences.USER_REGEX_CLEANUP_RULES_PER_NOVEL.value = map
            loadRules()
        }
    }

    fun updatePreview(text: String) {
        uiState.value = uiState.value.copy(previewText = text)
    }

    // ── Validation ─────────────────────────────────────────────────────────

    private fun validateRegex(pattern: String): Boolean {
        return try {
            Regex(pattern)
            true
        } catch (e: Exception) {
            false
        }
    }
}