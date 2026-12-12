package io.github.welel.fintracker.feature.transactions

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.data.TagEntity
import io.github.welel.fintracker.domain.TagMatch
import io.github.welel.fintracker.domain.TransactionSelections
import io.github.welel.fintracker.feature.categories.CategoryBadge
import io.github.welel.fintracker.feature.categories.categoryIcon

internal val TransactionSelectionsSaver =
    listSaver<TransactionSelections, Any>(
        save = { listOf(ArrayList(it.categoryIds), ArrayList(it.tagIds), it.tagMatch.name) },
        restore = {
            TransactionSelections(
                (it[0] as List<*>).filterIsInstance<String>().toSet(),
                (it[1] as List<*>).filterIsInstance<String>().toSet(),
                TagMatch.valueOf(it[2] as String),
            )
        },
    )

private enum class FilterSection(@param:StringRes val title: Int) {
    CATEGORIES(R.string.categories_title),
    TAGS(R.string.transaction_tags),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransactionFiltersDialog(
    initial: TransactionSelections,
    categories: List<CategoryEntity>,
    tags: List<TagEntity>,
    onCancel: () -> Unit,
    onApply: (TransactionSelections) -> Unit,
) {
    var draft by
        rememberSaveable(stateSaver = TransactionSelectionsSaver) { mutableStateOf(initial) }
    var categoryMode by rememberSaveable { mutableStateOf(initial.categoryIds.isNotEmpty()) }
    var tagMode by rememberSaveable { mutableStateOf(initial.tagIds.isNotEmpty()) }
    var categorySearch by rememberSaveable { mutableStateOf("") }
    var tagSearch by rememberSaveable { mutableStateOf("") }
    var section by rememberSaveable { mutableStateOf(FilterSection.CATEGORIES) }
    val categoriesById = categories.associateBy { it.id }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize().imePadding(),
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.transaction_filters)) },
                    navigationIcon = {
                        IconButton(onClick = onCancel) {
                            Icon(
                                painterResource(R.drawable.symbol_close),
                                contentDescription = stringResource(R.string.cancel),
                            )
                        }
                    },
                )
            },
            bottomBar = {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    TextButton(
                        onClick = {
                            draft = TransactionSelections()
                            categoryMode = false
                            tagMode = false
                            categorySearch = ""
                            tagSearch = ""
                        }
                    ) {
                        Text(stringResource(R.string.reset_all_filters))
                    }
                    Button(
                        onClick = { onApply(draft) },
                        enabled =
                            (!categoryMode || draft.categoryIds.isNotEmpty()) &&
                                (!tagMode || draft.tagIds.isNotEmpty()),
                    ) {
                        Text(stringResource(R.string.apply_filters))
                    }
                }
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                PrimaryTabRow(selectedTabIndex = section.ordinal) {
                    FilterSection.entries.forEach { choice ->
                        Tab(
                            selected = section == choice,
                            onClick = { section = choice },
                            text = { Text(stringResource(choice.title)) },
                        )
                    }
                }
                key(section) {
                    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                        when (section) {
                            FilterSection.CATEGORIES ->
                                filterSection(
                                    searchLabel = R.string.search_categories,
                                    selective = categoryMode,
                                    onModeChange = {
                                        categoryMode = it
                                        if (!it) draft = draft.copy(categoryIds = emptySet())
                                    },
                                    options = categories.associate { it.id to it.name },
                                    selectedIds = draft.categoryIds,
                                    onSelectionChange = { draft = draft.copy(categoryIds = it) },
                                    search = categorySearch,
                                    onSearchChange = { categorySearch = it },
                                    optionContent = { id, label, _ ->
                                        val category = categoriesById.getValue(id)
                                        CategoryBadge(
                                            categoryIcon(category.iconKey),
                                            Color(category.colorArgb.toInt()),
                                            32.dp,
                                        )
                                        Text(label)
                                    },
                                )
                            FilterSection.TAGS ->
                                filterSection(
                                    searchLabel = R.string.search_tags,
                                    selective = tagMode,
                                    onModeChange = {
                                        tagMode = it
                                        if (!it) draft = draft.withTags(emptySet())
                                    },
                                    options = tags.associate { it.id to it.name },
                                    selectedIds = draft.tagIds,
                                    onSelectionChange = { draft = draft.withTags(it) },
                                    search = tagSearch,
                                    onSearchChange = { tagSearch = it },
                                    optionContent = { _, label, checked ->
                                        TagLabel(label, selected = checked)
                                    },
                                    extraOptions = {
                                        if (draft.tagIds.size > 1) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                FilterChip(
                                                    selected = draft.tagMatch == TagMatch.OR,
                                                    onClick = {
                                                        draft = draft.copy(tagMatch = TagMatch.OR)
                                                    },
                                                    label = {
                                                        Text(stringResource(R.string.tag_match_or))
                                                    },
                                                )
                                                FilterChip(
                                                    selected = draft.tagMatch == TagMatch.AND,
                                                    onClick = {
                                                        draft = draft.copy(tagMatch = TagMatch.AND)
                                                    },
                                                    label = {
                                                        Text(stringResource(R.string.tag_match_and))
                                                    },
                                                )
                                            }
                                        }
                                    },
                                )
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.filterSection(
    @StringRes searchLabel: Int,
    selective: Boolean,
    onModeChange: (Boolean) -> Unit,
    options: Map<String, String>,
    selectedIds: Set<String>,
    onSelectionChange: (Set<String>) -> Unit,
    search: String,
    onSearchChange: (String) -> Unit,
    optionContent: @Composable (String, String, Boolean) -> Unit,
    extraOptions: @Composable () -> Unit = {},
) {
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !selective,
                onClick = { onModeChange(false) },
                label = { Text(stringResource(R.string.filter_all)) },
            )
            FilterChip(
                selected = selective,
                onClick = { onModeChange(true) },
                enabled = options.isNotEmpty(),
                label = { Text(stringResource(R.string.filter_selectively)) },
            )
        }
    }
    if (selective) {
        item {
            OutlinedTextField(
                value = search,
                onValueChange = onSearchChange,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                label = { Text(stringResource(searchLabel)) },
                singleLine = true,
            )
        }
        item { extraOptions() }
        val matchingOptions =
            options.entries.filter { it.value.contains(search.trim(), ignoreCase = true) }
        items(matchingOptions, key = { it.key }) { (id, label) ->
            val checked = id in selectedIds
            Row(
                Modifier.fillMaxWidth()
                    .toggleable(checked, role = Role.Checkbox) {
                        onSelectionChange(if (it) selectedIds + id else selectedIds - id)
                    }
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = checked, onCheckedChange = null)
                optionContent(id, label, checked)
            }
        }
    }
}

@Composable
internal fun TransactionFilterChips(
    options: List<Pair<String, String>>,
    @StringRes clearGroup: Int,
    @StringRes removeOption: Int,
    onRemove: (String?) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        IconButton(onClick = { onRemove(null) }) {
            Icon(
                painterResource(R.drawable.symbol_close),
                contentDescription = stringResource(clearGroup),
            )
        }
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { (id, label) ->
                InputChip(
                    selected = true,
                    onClick = { onRemove(id) },
                    label = { Text(label) },
                    trailingIcon = {
                        Icon(
                            painterResource(R.drawable.symbol_close),
                            contentDescription = stringResource(removeOption, label),
                            modifier = Modifier.padding(2.dp),
                        )
                    },
                )
            }
        }
    }
}
