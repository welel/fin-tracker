package io.github.welel.fintracker.feature.categories

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.feature.EntryHeader

private val expenseShortcuts =
    listOf(
        "bills",
        "flight",
        "price_tag",
        "paw",
        "devices",
        "cooking",
        "paint",
        "washer",
        "camping",
        "leisure",
        "transportation",
        "health",
        "education",
        "shirt",
        "sneaker",
    )
private val incomeShortcuts =
    listOf(
        "other",
        "paycheck",
        "transportation",
        "car_repair",
        "cash",
        "loan",
        "refund",
        "groceries",
        "rental",
        "ticket",
        "taxi",
        "phone_pay",
        "family",
        "makeup_brush",
        "cocktail",
    )
private val catalogGold = Color(0xFFFFC326)
private val neutralCircle = Color(0xFFA3B7B0)

@Composable
internal fun CategoryIconChoices(
    type: String,
    selectedKey: String?,
    enabled: Boolean,
    selectedColor: Color? = null,
    onSelect: (String) -> Unit,
) {
    var showCatalog by rememberSaveable { mutableStateOf(false) }
    val shortcuts = if (type == INCOME) incomeShortcuts else expenseShortcuts
    val keys =
        if (
            selectedKey != null &&
                selectedKey in categoryIcons.keys &&
                selectedKey !in expenseShortcuts &&
                selectedKey !in incomeShortcuts
        )
            listOf(selectedKey) + shortcuts.take(14)
        else shortcuts
    // Align the circles with the catalog while the surrounding form uses wider text gutters.
    Column(
        Modifier.layout { measurable, constraints ->
            val extra = 10.dp.roundToPx()
            val width = constraints.maxWidth
            val content =
                measurable.measure(
                    constraints.copy(minWidth = width + 2 * extra, maxWidth = width + 2 * extra)
                )
            layout(width, content.height) { content.placeRelative(-extra, 0) }
        }
    ) {
        keys
            .map { categoryIcons.getValue(it) }
            .chunked(4)
            .forEach { row ->
                IconRow(
                    row,
                    selectedKey,
                    selectedColor,
                    enabled,
                    onSelect,
                    onMore = { showCatalog = true },
                )
            }
    }
    if (showCatalog) {
        IconCatalog(selectedKey, { showCatalog = false }) { key ->
            showCatalog = false
            onSelect(key)
        }
    }
}

@Composable
private fun IconRow(
    icons: List<CategoryIcon>,
    selectedKey: String?,
    selectedColor: Color?,
    enabled: Boolean,
    onSelect: (String) -> Unit,
    onMore: (() -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        repeat(4) { index ->
            val icon = icons.getOrNull(index)
            val chosen = icon != null && icon.key == selectedKey
            val showMore = icon == null && onMore != null
            val label = stringResource(icon?.label ?: R.string.category_icon_catalog)
            Box(Modifier.weight(1f).aspectRatio(1.21f), contentAlignment = Alignment.Center) {
                if (icon != null || showMore) {
                    Surface(
                        modifier =
                            Modifier.size(80.dp)
                                .clickable(enabled = enabled, role = Role.Button) {
                                    if (icon != null) onSelect(icon.key) else onMore?.invoke()
                                }
                                .semantics {
                                    contentDescription = label
                                    selected = chosen
                                },
                        shape = RoundedCornerShape(6.dp),
                        shadowElevation = if (chosen) 8.dp else 0.dp,
                        color =
                            if (chosen) MaterialTheme.colorScheme.surfaceContainerLow
                            else Color.Transparent,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (icon != null)
                                CategoryBadge(
                                    icon.drawable,
                                    if (chosen && selectedColor != null) selectedColor
                                    else neutralCircle,
                                    64.dp,
                                )
                            else CategoryBadge(R.drawable.symbol_more, catalogGold, 46.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IconCatalog(selectedKey: String?, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    var pending by rememberSaveable { mutableStateOf(selectedKey) }

    Dialog(
        onDismissRequest = onDismiss,
        properties =
            DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Scaffold(
            containerColor = categoryBackground,
            topBar = { EntryHeader(R.string.category_icon_catalog, onDismiss, compact = false) },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 6.dp, end = 6.dp, bottom = 88.dp),
                ) {
                    iconSections.forEach { (title, icons) ->
                        item {
                            Text(
                                stringResource(title),
                                Modifier.padding(start = 15.dp, top = 28.dp, bottom = 6.dp),
                                fontSize = 16.sp,
                            )
                        }
                        items(icons.chunked(4)) { row ->
                            IconRow(row, pending, null, true, { pending = it })
                        }
                    }
                }
                Box(Modifier.align(Alignment.BottomCenter)) {
                    CategoryAction(
                        R.string.category_select,
                        pending?.let { it in categoryIcons } == true,
                    ) {
                        pending?.let(onSelect)
                    }
                }
            }
        }
    }
}
