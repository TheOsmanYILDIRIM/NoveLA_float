package my.noveldokusha.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Rule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.BorderStroke
import my.noveldokusha.core.models.RegexRule
import my.noveldokusha.core.models.RegexRuleBatch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegexCleanupSettingsScreen(
    viewModel: RegexCleanupSettingsViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    applyStatusBarPadding: Boolean = true,
    compactHeader: Boolean = false
) {
    val state by viewModel.uiState
    val filteredRules = viewModel.filteredRules
    var showBatch by remember { mutableStateOf(false) }
    var expandedGroups by remember { mutableStateOf(setOf<String>()) }
    val focusManager = LocalFocusManager.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .then(if (applyStatusBarPadding) Modifier.statusBarsPadding() else Modifier)
            .background(MaterialTheme.colorScheme.background)
    ) {
        // ── TopBar ─────────────────────────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .padding(top = 8.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                if (compactHeader) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Rule,
                                contentDescription = stringResource(
                                    id = if (viewModel.isGlobal) R.string.regex_cleanup_title
                                    else R.string.regex_cleanup_novel_rules
                                ),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else {
                    Text(
                        text = stringResource(
                            id = if (viewModel.isGlobal) R.string.regex_cleanup_title
                            else R.string.regex_cleanup_novel_rules
                        ),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Surface(
                onClick = { viewModel.onAddRule() },
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.heightIn(min = 28.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = stringResource(id = R.string.add_new_rule),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // ── Novel Header & Actions (персональный режим) ───────────────────
        if (!viewModel.isGlobal) {
            Text(
                text = stringResource(
                    id = R.string.regex_cleanup_novel_title_format,
                    viewModel.novelTitle.value.ifEmpty { viewModel.bookUrl.orEmpty() }
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 6.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { viewModel.onMoveRulesToGlobal() },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = stringResource(id = R.string.regex_cleanup_move_to_global),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = { viewModel.onRemoveNovelRules() },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = stringResource(id = R.string.regex_cleanup_remove_novel_rules),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        OutlinedButton(
            onClick = { showBatch = true },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
        ) { Text(stringResource(R.string.regex_batch_title)) }

        if (showBatch) {
            RegexBatchDialog(
                onDismiss = { showBatch = false },
                onImport = viewModel::importRules
            )
        }

        // ── Search Bar ─────────────────────────────────────────────────────
        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = { viewModel.onSearchQueryChange(it) },
            placeholder = {
                Text(
                    text = stringResource(id = R.string.search_patterns_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                cursorColor = MaterialTheme.colorScheme.onSurface
            ),
            textStyle = MaterialTheme.typography.bodySmall,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .padding(bottom = 8.dp)
        )

        // ── Rules List ─────────────────────────────────────────────────────
        if (filteredRules.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(id = R.string.no_regex_rules_yet),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
                    .padding(horizontal = 14.dp)
                    .then(if (applyStatusBarPadding) Modifier.navigationBarsPadding() else Modifier)
            ) {
                val groups = filteredRules.filter { it.groupId.isNotEmpty() }.groupBy { it.groupId }
                val displayed = mutableSetOf<String>()
                for ((position, rule) in filteredRules.withIndex()) {
                    val id = rule.groupId
                    if (id.isEmpty()) {
                        item(key = "single:" + position + ":" + rule.pattern) {
                    RegexRuleRow(
                        rule = rule,
                        isLast = false,
                        onEdit = {
                            val index = state.rules.indexOf(rule)
                            if (index >= 0) viewModel.onEditRule(index)
                        },
                        onDelete = { viewModel.onDeleteRule(rule.pattern) },
                        onToggle = {
                            val index = state.rules.indexOf(rule)
                            if (index >= 0) viewModel.onToggleRule(index)
                        },
                        onMoveUp = {
                            val index = state.rules.indexOf(rule)
                            if (index > 0) viewModel.onMoveRule(index, index - 1)
                        },
                        onMoveDown = {
                            val index = state.rules.indexOf(rule)
                            if (index >= 0 && index < state.rules.lastIndex) viewModel.onMoveRule(index, index + 1)
                        }
                    )
                        }
                    } else if (displayed.add(id)) {
                        val all = state.rules.filter { it.groupId == id }
                        val expanded = id in expandedGroups || state.searchQuery.isNotBlank()
                        item(key = "group:" + id) {
                            RegexGroupRow(
                                title = if (id == "pinyin-tr-v1") stringResource(R.string.regex_group_pinyin)
                                    else rule.groupName.ifBlank { stringResource(R.string.regex_group_default) },
                                count = all.size,
                                enabled = all.all { it.isEnabled },
                                expanded = expanded,
                                onExpand = {
                                    expandedGroups = if (id in expandedGroups) expandedGroups - id else expandedGroups + id
                                },
                                onToggle = { viewModel.toggleGroup(id) },
                                onDelete = { viewModel.requestDeleteGroup(id) },
                                onMoveUp = { viewModel.moveGroup(id, -1) },
                                onMoveDown = { viewModel.moveGroup(id, 1) }
                            )
                        }
                        if (expanded) itemsIndexed(groups.getValue(id), key = { index, member -> "member:" + id + ":" + index + ":" + member.pattern }) { _, rule ->
                            Box(Modifier.padding(start = 16.dp)) {
                    RegexRuleRow(
                        rule = rule,
                        isLast = false,
                        onEdit = {
                            val index = state.rules.indexOf(rule)
                            if (index >= 0) viewModel.onEditRule(index)
                        },
                        onDelete = { viewModel.onDeleteRule(rule.pattern) },
                        onToggle = {
                            val index = state.rules.indexOf(rule)
                            if (index >= 0) viewModel.onToggleRule(index)
                        },
                        onMoveUp = {
                            val index = state.rules.indexOf(rule)
                            if (index > 0) viewModel.onMoveRule(index, index - 1)
                        },
                        onMoveDown = {
                            val index = state.rules.indexOf(rule)
                            if (index >= 0 && index < state.rules.lastIndex) viewModel.onMoveRule(index, index + 1)
                        }
                    )
                            }
                        }
                    }
                }
            }
        }

        // ── Modal Bottom Sheet ─────────────────────────────────────────────
        if (state.isBottomSheetOpen && state.editingRule != null) {
            ModalBottomSheet(
                onDismissRequest = { viewModel.onDismissBottomSheet() },
                containerColor = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                modifier = Modifier.navigationBarsPadding()
            ) {
                RegexRuleBottomSheetContent(
                    rule = state.editingRule!!,
                    validationError = state.validationError?.let { pattern ->
                        stringResource(id = R.string.invalid_regex_pattern_with, pattern)
                    },
                    duplicatePatternError = state.duplicatePatternError,
                    previewText = state.previewText.ifEmpty {
                        stringResource(id = R.string.preview_sample_text)
                    },
                    onSave = { pattern, replacement, enabled, wholeWords, desc, color ->
                        viewModel.onSaveRule(pattern, replacement, enabled, wholeWords, desc, color)
                    },
                    onPreviewChange = { viewModel.updatePreview(it) },
                    onDismiss = { viewModel.onDismissBottomSheet() }
                )
            }
        }

        state.deleteConfirmationGroup?.let {
            AlertDialog(
                onDismissRequest = viewModel::dismissDeleteGroup,
                title = { Text(stringResource(R.string.regex_group_delete)) },
                text = { Text(stringResource(R.string.regex_group_delete_help)) },
                confirmButton = { TextButton(onClick = viewModel::confirmDeleteGroup) { Text(stringResource(R.string.delete)) } },
                dismissButton = { TextButton(onClick = viewModel::dismissDeleteGroup) { Text(stringResource(R.string.cancel)) } }
            )
        }

        // ── Delete Confirmation Dialog ─────────────────────────────────────
        if (state.deleteConfirmationPattern != null) {
            AlertDialog(
                onDismissRequest = { viewModel.onDismissDelete() },
                title = {
                    Text(
                        text = stringResource(id = R.string.delete_rule),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                },
                text = {
                    Text(
                        text = stringResource(
                            id = R.string.delete_rule_confirmation,
                            state.deleteConfirmationPattern!!
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                confirmButton = {
                    OutlinedButton(
                        onClick = { viewModel.onConfirmDelete() },
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                    ) {
                        Text(stringResource(id = R.string.delete))
                    }
                },
                dismissButton = {
                    OutlinedButton(
                        onClick = { viewModel.onDismissDelete() },
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    ) {
                        Text(stringResource(id = R.string.cancel))
                    }
                }
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Single Rule Row
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun RegexGroupRow(
    title: String, count: Int, enabled: Boolean, expanded: Boolean,
    onExpand: () -> Unit, onToggle: () -> Unit, onDelete: () -> Unit,
    onMoveUp: () -> Unit, onMoveDown: () -> Unit
) {
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable(onClick = onExpand).padding(vertical = 8.dp)) {
                Text((if (expanded) "▾ " else "▸ ") + title, style = MaterialTheme.typography.titleSmall,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.regex_group_count, count), style = MaterialTheme.typography.labelSmall)
            }
            Switch(checked = enabled, onCheckedChange = { onToggle() })
            IconButton(onClick = onMoveUp, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onMoveDown, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete), modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun RegexRuleRow(
    rule: RegexRule,
    isLast: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggle: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    val alphaModifier = if (rule.isEnabled) Modifier else Modifier.alpha(0.35f)

    Row(
        modifier = alphaModifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Pattern column
        Text(
            text = rule.pattern,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodySmall,
            color = ruleColor(rule.foregroundColor) ?: MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        // Enabled/Disabled badge
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (rule.isEnabled) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant,
            contentColor = if (rule.isEnabled) MaterialTheme.colorScheme.onPrimaryContainer
                           else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        ) {
            Text(
                text = if (rule.isEnabled) stringResource(id = R.string.rule_enabled)
                       else stringResource(id = R.string.rule_disabled),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }

        // Actions column
        Row(
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onEdit,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(14.dp)
                )
            }
            IconButton(
                onClick = onMoveUp,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowUpward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
            }
            IconButton(
                onClick = onMoveDown,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowDownward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }

    if (!isLast) {
        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
            modifier = Modifier.padding(start = 4.dp)
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Bottom Sheet Content
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun RegexRuleBottomSheetContent(
    rule: RegexRule,
    validationError: String?,
    duplicatePatternError: Boolean,
    previewText: String,
    onSave: (pattern: String, replacement: String, enabled: Boolean, wholeWordsOnly: Boolean, description: String, color: String) -> Unit,
    onPreviewChange: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var pattern by remember { mutableStateOf(rule.pattern) }
    var replacement by remember { mutableStateOf(rule.replacement) }
    var foregroundColor by remember { mutableStateOf(rule.foregroundColor) }
    val validColor = RegexRuleBatch.validColor(foregroundColor)
    var description by remember { mutableStateOf(rule.description) }
    var isEnabled by remember { mutableStateOf(rule.isEnabled) }
    var wholeWordsOnly by remember { mutableStateOf(rule.wholeWordsOnly) }
    var localPreviewText by remember { mutableStateOf(previewText) }
    var isPatternValid by remember { mutableStateOf(true) }
    var showError by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(pattern) {
        isPatternValid = try {
            if (pattern.isNotEmpty()) Regex(pattern)
            true
        } catch (e: Exception) {
            false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp)
    ) {
        // Handle bar
        Surface(
            modifier = Modifier
                .width(36.dp)
                .height(4.dp)
                .align(Alignment.CenterHorizontally),
            shape = RoundedCornerShape(2.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
        ) {}

        Spacer(modifier = Modifier.height(12.dp))

        // Title
        Text(
            text = if (rule.pattern.isEmpty()) stringResource(id = R.string.new_rule) else stringResource(id = R.string.edit_rule),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        // Pattern field
        Text(
            text = stringResource(id = R.string.pattern).uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        OutlinedTextField(
            value = pattern,
            onValueChange = {
                pattern = it
                showError = false
            },
            placeholder = {
                Text(
                    text = stringResource(id = R.string.enter_regex_pattern),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                )
            },
            isError = showError && pattern.isNotEmpty() && !isPatternValid,
            singleLine = true,
            shape = RoundedCornerShape(8.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                cursorColor = MaterialTheme.colorScheme.onSurface
            ),
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            modifier = Modifier.fillMaxWidth()
        )
        if (showError && pattern.isNotEmpty() && !isPatternValid) {
            Text(
                text = stringResource(id = R.string.invalid_regex_pattern),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(start = 8.dp, top = 2.dp)
            )
        }
        if (duplicatePatternError) {
            Text(
                text = stringResource(id = R.string.duplicate_regex_pattern),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(start = 8.dp, top = 2.dp)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // A nonempty color makes this a non-destructive display-only rule.
        Text(stringResource(R.string.regex_color_title), style = MaterialTheme.typography.labelMedium)
        OutlinedTextField(
            value = foregroundColor,
            onValueChange = { foregroundColor = it },
            label = { Text(stringResource(R.string.regex_color_hint)) },
            isError = !validColor,
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 6.dp)) {
            listOf("#E53935", "#00897B", "#1E88E5", "#F57C00", "#8E24AA").forEach { hex ->
                Surface(
                    onClick = { foregroundColor = hex },
                    shape = CircleShape,
                    color = ruleColor(hex) ?: MaterialTheme.colorScheme.primary,
                    border = if (foregroundColor == hex) BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface) else null,
                    modifier = Modifier.size(28.dp)
                ) { }
            }
            TextButton(onClick = { foregroundColor = "" }) { Text(stringResource(R.string.regex_color_clear)) }
        }

        // Replacement field
        Text(
            text = stringResource(id = R.string.replacement).uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        OutlinedTextField(
            value = replacement,
            enabled = foregroundColor.isEmpty(),
            onValueChange = { replacement = it },
            placeholder = {
                Text(
                    text = stringResource(id = R.string.enter_replacement_text),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(8.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                cursorColor = MaterialTheme.colorScheme.onSurface
            ),
            textStyle = MaterialTheme.typography.bodySmall,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Description field
        Text(
            text = stringResource(id = R.string.description).uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            placeholder = {
                Text(
                    text = stringResource(id = R.string.description_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(8.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                cursorColor = MaterialTheme.colorScheme.onSurface
            ),
            textStyle = MaterialTheme.typography.bodySmall,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Enable toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(id = R.string.enabled),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Switch(
                checked = isEnabled,
                onCheckedChange = { isEnabled = it },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.primary,
                    checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            )
        }

        // Whole words only toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(id = R.string.whole_words_only),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Switch(
                checked = wholeWordsOnly,
                onCheckedChange = { wholeWordsOnly = it },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.primary,
                    checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Preview
        Text(
            text = stringResource(id = R.string.preview).uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        OutlinedTextField(
            value = localPreviewText,
            onValueChange = {
                localPreviewText = it
                onPreviewChange(it)
            },
            singleLine = true,
            shape = RoundedCornerShape(8.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                cursorColor = MaterialTheme.colorScheme.onSurface
            ),
            textStyle = MaterialTheme.typography.bodySmall,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(6.dp))

        // Preview result card
        Card(
            shape = RoundedCornerShape(7.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(8.dp)) {
                Text(
                    text = stringResource(id = R.string.preview_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
                Spacer(modifier = Modifier.height(2.dp))
                PreviewText(
                    text = localPreviewText,
                    pattern = pattern,
                    replacement = replacement,
                    isEnabled = isEnabled,
                    wholeWordsOnly = wholeWordsOnly,
                    foregroundColor = foregroundColor
                )
            }
        }

        // Validation error
        if (validationError != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = validationError,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelSmall
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            ) {
                Text(
                    text = stringResource(id = R.string.cancel),
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Button(
                onClick = {
                    if (pattern.isNotEmpty() && isPatternValid && validColor) {
                        onSave(pattern, replacement, isEnabled, wholeWordsOnly, description, foregroundColor)
                    } else {
                        showError = true
                    }
                },
                modifier = Modifier.weight(2f),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(
                    text = stringResource(id = R.string.save).uppercase(),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Preview Text with strikethrough — matches reader logic: text.replace(Regex(pattern), replacement)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun PreviewText(
    text: String,
    pattern: String,
    replacement: String,
    isEnabled: Boolean,
    wholeWordsOnly: Boolean,
    foregroundColor: String = ""
) {
    if (!isEnabled || pattern.isEmpty()) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }

    // Single source of truth for the pattern the reader applies
    val effectivePattern = remember(pattern, wholeWordsOnly) {
        RegexRule(pattern = pattern, wholeWordsOnly = wholeWordsOnly).effectivePattern
    }

    if (foregroundColor.isNotEmpty()) {
        val tint = ruleColor(foregroundColor)
        val ranges = remember(effectivePattern, text) {
            runCatching { Regex(effectivePattern).findAll(text).map { it.range }.toList() }.getOrDefault(emptyList())
        }
        val annotated = buildAnnotatedString {
            append(text)
            if (tint != null) ranges.filter { !it.isEmpty() }.forEach {
                addStyle(androidx.compose.ui.text.SpanStyle(color = tint), it.first, it.last + 1)
            }
        }
        Text(annotated, style = MaterialTheme.typography.bodySmall)
        return
    }

    // Compute result using the same logic as the reader: text.replace(Regex(pattern), replacement)
    val resultText = remember(pattern, wholeWordsOnly, replacement, text) {
        try {
            text.replace(Regex(effectivePattern), replacement)
        } catch (e: Exception) {
            text
        }
    }

    if (resultText == text) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }

    // Display the actual expanded replacement (including capture groups).
    Text(resultText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
}

private fun ruleColor(hex: String): androidx.compose.ui.graphics.Color? =
    if (hex.isEmpty() || !RegexRuleBatch.validColor(hex)) null
    else androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(hex))

@Composable
private fun RegexBatchDialog(onDismiss: () -> Unit, onImport: (List<RegexRule>, String, Boolean) -> Int) {
    var input by remember { mutableStateOf("") }
    var groupName by remember { mutableStateOf("") }
    val defaultName = stringResource(R.string.regex_group_default)
    var feedback by remember { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    fun install(pinyin: Boolean = false, rules: () -> List<RegexRule>) {
        try {
            feedback = onImport(rules(), groupName.ifBlank { defaultName }, pinyin)
            error = null
        } catch (e: Exception) {
            feedback = null
            error = e.message ?: "Invalid rule"
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.regex_batch_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.regex_batch_help), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { install(true) { RegexRuleBatch.turkishPinyin() } }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.regex_batch_pinyin))
                }
                OutlinedTextField(
                    value = groupName, onValueChange = { groupName = it.take(80) },
                    label = { Text(stringResource(R.string.regex_group_name)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = input, onValueChange = { input = it; feedback = null; error = null },
                    label = { Text(stringResource(R.string.regex_batch_paste)) },
                    minLines = 4, maxLines = 8, modifier = Modifier.fillMaxWidth()
                )
                feedback?.let { Text(stringResource(R.string.regex_batch_added, it), color = MaterialTheme.colorScheme.primary) }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(enabled = input.isNotBlank(), onClick = { install { RegexRuleBatch.parse(input) } }) {
                Text(stringResource(R.string.regex_batch_import))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.regex_batch_close)) } }
    )
}
