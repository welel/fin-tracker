package io.github.welel.fintracker.feature.transactions

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxColors
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
        save = {
            listOf(
                ArrayList(it.categoryIds),
                ArrayList(it.tagIds),
                it.tagMatch.name,
                it.includeUntagged,
            )
        },
        restore = {
            TransactionSelections(
                (it[0] as List<*>).filterIsInstance<String>().toSet(),
                (it[1] as List<*>).filterIsInstance<String>().toSet(),
                TagMatch.valueOf(it[2] as String),
                it[3] as Boolean,
            )
        },
    )

// UI-only key. Persist the untagged choice separately from real tag IDs.
internal const val UNTAGGED_OPTION = ""

private enum class FilterSection(
    @param:StringRes val title: Int,
    @param:StringRes val prompt: Int,
    @param:StringRes val search: Int,
) {
    CATEGORIES(
        R.string.categories_title,
        R.string.filter_select_categories,
        R.string.search_categories,
    ),
    TAGS(R.string.transaction_tags, R.string.filter_select_tags, R.string.search_tags),
}

@Composable
internal fun TransactionFiltersDialog(
    initial: TransactionSelections,
    categories: List<CategoryEntity>,
    tags: List<TagEntity>,
    onCancel: () -> Unit,
    onApply: (TransactionSelections) -> Unit,
) {
    val categoryOptions = categories.associate { it.id to it.name }
    val tagOptions =
        tags.associate { it.id to it.name } +
            (UNTAGGED_OPTION to stringResource(R.string.filter_no_tags))
    val categoriesById = categories.associateBy { it.id }
    val all =
        TransactionSelections(
            categoryOptions.keys,
            tagOptions.keys - UNTAGGED_OPTION,
            includeUntagged = true,
        )
    var draft by
        rememberSaveable(stateSaver = TransactionSelectionsSaver) {
            mutableStateOf(
                initial.copy(
                    categoryIds = initial.categoryIds.ifEmpty { all.categoryIds },
                    tagIds = if (initial.hasTagFilter) initial.tagIds else all.tagIds,
                    includeUntagged = !initial.hasTagFilter || initial.includeUntagged,
                )
            )
        }
    var section by rememberSaveable { mutableStateOf<FilterSection?>(null) }
    val selectedTags = if (draft.includeUntagged) draft.tagIds + UNTAGGED_OPTION else draft.tagIds
    val colors = MaterialTheme.colorScheme
    val light = colors.surface.luminance() > 0.5f
    val actionColor = if (light) Color(0xFF009663) else colors.primary

    Dialog(
        onDismissRequest = onCancel,
        properties =
            DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            Spacer(Modifier.fillMaxWidth().height(56.dp).clickable(onClick = onCancel))
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = if (light) Color(0xFFFAF9F4) else colors.background,
                contentColor = if (light) Color(0xFF42412E) else colors.onBackground,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            ) {
                Column(Modifier.navigationBarsPadding()) {
                    Row(
                        Modifier.padding(top = 20.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onCancel) {
                            Icon(
                                painterResource(R.drawable.symbol_close),
                                stringResource(R.string.cancel),
                            )
                        }
                        Text(stringResource(R.string.transaction_filters), fontSize = 22.sp)
                    }
                    Column(
                        Modifier.weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        FilterSection.entries.forEach { choice ->
                            val isCategory = choice == FilterSection.CATEGORIES
                            FilterPanel(
                                choice,
                                section == choice,
                                onExpand = { section = if (section == choice) null else choice },
                                options = if (isCategory) categoryOptions else tagOptions,
                                checked = if (isCategory) draft.categoryIds else selectedTags,
                                onCheck = { ids ->
                                    draft =
                                        if (isCategory) draft.copy(categoryIds = ids)
                                        else
                                            draft.copy(
                                                tagIds = ids - UNTAGGED_OPTION,
                                                includeUntagged = UNTAGGED_OPTION in ids,
                                            )
                                },
                                match = draft.tagMatch,
                                onMatch = { draft = draft.copy(tagMatch = it) },
                                actionColor = actionColor,
                            ) { id ->
                                if (isCategory) {
                                    val category = categoriesById[id]
                                    CategoryBadge(
                                        category?.let { categoryIcon(it.iconKey) }
                                            ?: R.drawable.symbol_transactions,
                                        category?.let { Color(it.colorArgb.toInt()) }
                                            ?: Color(0xFF639E88),
                                        32.dp,
                                    )
                                    Spacer(Modifier.width(20.dp))
                                } else if (id != null) {
                                    Text(
                                        stringResource(
                                            if (id == UNTAGGED_OPTION)
                                                R.string.filter_untagged_symbol
                                            else R.string.filter_tag_symbol
                                        ),
                                        color = Color(0xFFA0B9AF),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                }
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(end = 24.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(
                            onClick = {
                                draft = all
                                section = null
                            },
                            modifier = Modifier.width(124.dp),
                        ) {
                            Text(
                                stringResource(R.string.reset_all_filters).uppercase(),
                                color = actionColor,
                            )
                        }
                        TextButton(
                            onClick = {
                                val applied =
                                    if (
                                        selectedTags == tagOptions.keys &&
                                            (draft.tagMatch == TagMatch.OR || draft.tagIds.size < 2)
                                    )
                                        TransactionSelections()
                                    else draft.withTags(draft.tagIds)
                                onApply(
                                    applied.copy(
                                        categoryIds =
                                            if (draft.categoryIds == all.categoryIds) emptySet()
                                            else draft.categoryIds
                                    )
                                )
                            },
                            modifier = Modifier.width(92.dp),
                            enabled =
                                (categoryOptions.isEmpty() || draft.categoryIds.isNotEmpty()) &&
                                    selectedTags.isNotEmpty(),
                            colors = ButtonDefaults.textButtonColors(contentColor = actionColor),
                        ) {
                            Text(stringResource(R.string.apply_filters).uppercase())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterPanel(
    section: FilterSection,
    expanded: Boolean,
    onExpand: () -> Unit,
    options: Map<String, String>,
    checked: Set<String>,
    onCheck: (Set<String>) -> Unit,
    match: TagMatch,
    onMatch: (TagMatch) -> Unit,
    actionColor: Color,
    icon: @Composable (String?) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val light = colors.surface.luminance() > 0.5f
    val muted = if (light) Color(0xFFA0B9AF) else colors.outline
    val checkColors =
        CheckboxDefaults.colors(
            checkedColor = if (light) Color(0xFF639E88) else colors.primary,
            uncheckedColor = muted,
        )
    val allChecked = checked == options.keys
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surfaceContainerLow)
    ) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(onClick = onExpand)
                .heightIn(min = 60.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(section.title), Modifier.weight(1f), fontSize = 16.sp)
            Text(
                stringResource(
                    if (allChecked) R.string.filter_all else R.string.filter_selectively
                ),
                fontSize = 16.sp,
            )
            Icon(
                painterResource(R.drawable.symbol_chevron),
                null,
                Modifier.padding(start = 6.dp).rotate(if (expanded) -90f else 90f),
                tint = muted,
            )
        }
        if (expanded) {

            var query by rememberSaveable { mutableStateOf("") }
            CompositionLocalProvider(
                LocalTextStyle provides
                    LocalTextStyle.current.copy(fontSize = 22.sp, lineHeight = 28.sp)
            ) {
                Column(
                    Modifier.background(if (light) Color(0xFFF4F8F6) else colors.surfaceContainer)
                        .padding(6.dp)
                ) {
                    FilterSearch(section, query, { query = it }, actionColor, muted)
                    FilterAll(
                        options.keys,
                        checked,
                        onCheck,
                        checkColors,
                        actionColor,
                        if (section == FilterSection.TAGS) match else null,
                        onMatch,
                        icon,
                    )
                    val results =
                        options.entries.filter {
                            it.value.contains(query.trim(), ignoreCase = true)
                        }
                    key(query) {
                        LazyColumn(
                            Modifier.fillMaxWidth()
                                .height(288.dp)
                                .background(colors.surfaceContainerLow)
                        ) {
                            items(results, key = { it.key }) { (id, label) ->
                                val selected = id in checked
                                Row(
                                    Modifier.fillMaxWidth()
                                        .toggleable(selected, role = Role.Checkbox) {
                                            onCheck(if (it) checked + id else checked - id)
                                        }
                                        .heightIn(min = 56.dp)
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(selected, null, colors = checkColors)
                                    Spacer(Modifier.width(12.dp))
                                    icon(id)
                                    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterSearch(
    section: FilterSection,
    query: String,
    onSearch: (String) -> Unit,
    actionColor: Color,
    muted: Color,
) {
    var searching by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.padding(top = 10.dp, start = 10.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (searching) {
            val focus = remember { FocusRequester() }
            val label = stringResource(section.search)
            LaunchedEffect(Unit) { focus.requestFocus() }
            BasicTextField(
                query,
                onSearch,
                Modifier.weight(1f)
                    .drawBehind {
                        drawLine(
                            actionColor,
                            Offset(0f, size.height),
                            Offset(size.width, size.height),
                            1.dp.toPx(),
                        )
                    }
                    .padding(bottom = 3.dp)
                    .focusRequester(focus)
                    .semantics { contentDescription = label },
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(color = LocalContentColor.current),
                decorationBox = { field ->
                    Box {
                        if (query.isEmpty()) Text(label, color = muted)
                        field()
                    }
                },
            )
        } else Text(stringResource(section.prompt), Modifier.weight(1f))
        IconButton(
            onClick = {
                searching = !searching
                onSearch("")
            }
        ) {
            Icon(
                painterResource(
                    if (searching) R.drawable.symbol_close else R.drawable.symbol_search
                ),
                stringResource(
                    if (searching) R.string.close_transaction_search else section.search
                ),
                tint = actionColor,
            )
        }
    }
}

@Composable
private fun FilterAll(
    allIds: Set<String>,
    checked: Set<String>,
    onCheck: (Set<String>) -> Unit,
    checkColors: CheckboxColors,
    actionColor: Color,
    match: TagMatch?,
    onMatch: (TagMatch) -> Unit,
    icon: @Composable (String?) -> Unit,
) {
    val allChecked = allIds == checked
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val state =
            when {
                allChecked -> ToggleableState.On
                checked.isEmpty() -> ToggleableState.Off
                else -> ToggleableState.Indeterminate
            }
        Row(
            Modifier.weight(1f)
                .triStateToggleable(
                    state,
                    role = Role.Checkbox,
                    onClick = { onCheck(if (allChecked) emptySet() else allIds) },
                )
                .heightIn(min = 56.dp)
                .padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TriStateCheckbox(state, null, colors = checkColors)
            Spacer(Modifier.width(12.dp))
            icon(null)
            Text(stringResource(R.string.filter_all))
        }
        if (match != null) {
            val or = match == TagMatch.OR
            Row(
                Modifier.clickable { onMatch(if (or) TagMatch.AND else TagMatch.OR) }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painterResource(if (or) R.drawable.filter_or else R.drawable.filter_and),
                    null,
                    tint = actionColor,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(if (or) R.string.tag_match_or else R.string.tag_match_and),
                    color = actionColor,
                )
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
    categories: List<CategoryEntity> = emptyList(),
) {
    val accent =
        if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) Color(0xFF639E88)
        else MaterialTheme.colorScheme.primary
    Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onRemove(null) }, modifier = Modifier.size(36.dp)) {
            Icon(
                painterResource(R.drawable.symbol_close),
                stringResource(clearGroup),
                Modifier.size(20.dp),
                tint = accent,
            )
        }
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            options.forEach { (id, label) ->
                val category = categories.firstOrNull { it.id == id }
                val color = category?.let { Color(it.colorArgb.toInt()) } ?: accent
                Surface(
                    onClick = { onRemove(id) },
                    shape = RoundedCornerShape(8.dp),
                    color = color,
                    contentColor = if (color.luminance() > 0.55f) Color.Black else Color.White,
                ) {
                    Row(
                        Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (category != null)
                            Icon(
                                painterResource(categoryIcon(category.iconKey)),
                                null,
                                Modifier.size(14.dp),
                            )
                        Text(label, style = MaterialTheme.typography.bodySmall)
                        Icon(
                            painterResource(R.drawable.symbol_close),
                            stringResource(removeOption, label),
                            Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
    }
}
