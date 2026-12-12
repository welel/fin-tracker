package io.github.welel.fintracker.feature.categories

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.feature.EntryHeader
import io.github.welel.fintracker.feature.ScreenGutter
import io.github.welel.fintracker.feature.TrackerEmptyState
import io.github.welel.fintracker.feature.TrackerIconButton
import io.github.welel.fintracker.feature.TrackerTabs

internal val categoryBackground: Color
    @Composable
    get() =
        MaterialTheme.colorScheme.surface.let {
            if (it.luminance() > 0.5f) Color(0xFFFAFAF5) else it
        }

@Composable
internal fun CategoryHeader(
    tab: Int,
    openMenu: () -> Unit,
    onPlans: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    EntryHeader(
        R.string.categories_title,
        openMenu,
        compact = false,
        navigationIcon = R.drawable.symbol_menu,
        navigationLabel = R.string.open_menu,
        actions = { TrackerIconButton(R.drawable.category_plans, R.string.category_plans, onPlans) },
    ) {
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            listOf(R.string.expenses, R.string.income).forEachIndexed { index, label ->
                val active = tab == index
                Box(
                    Modifier.weight(1f)
                        .selectable(active, role = Role.Tab) { onSelect(index) }
                        .heightIn(min = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        Modifier.width(IntrinsicSize.Max).padding(top = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            stringResource(label).uppercase(),
                            Modifier.padding(horizontal = 10.dp),
                            fontSize = 18.sp,
                            lineHeight = 22.sp,
                            letterSpacing = 0.sp,
                            fontWeight = FontWeight.Medium,
                            color = LocalContentColor.current.copy(alpha = if (active) 1f else .72f),
                        )
                        HorizontalDivider(
                            Modifier.padding(top = 2.dp),
                            thickness = 3.dp,
                            color = if (active) LocalContentColor.current else Color.Transparent,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun TransactionTypeTabs(selectedIndex: Int, onSelect: (Int) -> Unit) {
    TrackerTabs(
        labels = listOf(stringResource(R.string.expenses), stringResource(R.string.income)),
        selectedIndex = selectedIndex,
        onSelect = onSelect,
        modifier = Modifier.padding(horizontal = ScreenGutter, vertical = 4.dp),
    )
}

@Composable
internal fun CategoriesScreen(
    categories: List<CategoryEntity>,
    selectedTab: Int,
    padding: PaddingValues,
    onAdd: () -> Unit,
    onEdit: (CategoryEntity) -> Unit,
) {
    Surface(Modifier.fillMaxSize().padding(padding), color = categoryBackground) {
        Box {
            if (categories.isEmpty()) {
                TrackerEmptyState(
                    R.string.category_directory_empty,
                    R.drawable.symbol_other,
                    Modifier.align(Alignment.Center),
                )
            } else {
                key(selectedTab) { CategoryGrid(categories, onCategory = onEdit) }
            }
            AddCategoryButton(onAdd, Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp))
        }
    }
}

@Composable
internal fun AddCategoryButton(onAdd: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    FloatingActionButton(
        onClick = onAdd,
        modifier = modifier,
        shape = CircleShape,
        containerColor = Color(0xFFFFC329),
        contentColor = colors.onTertiaryContainer,
    ) {
        Icon(painterResource(R.drawable.symbol_add), stringResource(R.string.category_add))
    }
}

@Composable
internal fun CategoryGrid(
    categories: List<CategoryEntity>,
    selectedId: String? = null,
    onCategory: (CategoryEntity) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 88.dp),
    ) {
        items(categories, key = { it.id }) { category ->
            CategoryItem(category, selected = category.id == selectedId) { onCategory(category) }
        }
    }
}

@Composable
internal fun CategoryItem(
    category: CategoryEntity,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    CategoryItem(
        name = category.name,
        icon = categoryIcon(category.iconKey),
        color = Color(category.colorArgb.toInt()),
        modifier = modifier,
        selected = selected,
        enabled = enabled,
        onClick = onClick,
    )
}

@Composable
internal fun CategoryItem(
    name: String,
    icon: Int,
    color: Color,
    modifier: Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(6.dp)
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier =
            modifier
                .clip(shape)
                .clickable(enabled, role = Role.Button, onClick = onClick)
                .semantics { this.selected = selected },
        shape = shape,
        color = if (selected) color else Color.Transparent,
        contentColor = if (selected) Color.White else colors.onSurface,
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = 100.dp)
                    .padding(horizontal = 2.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                CategoryBadge(icon, color, if (icon == R.drawable.symbol_more) 46.dp else 64.dp)
            }
            Text(
                name,
                textAlign = TextAlign.Center,
                fontSize = 14.sp,
                lineHeight = 17.sp,
                letterSpacing = 0.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun CategoryBadge(icon: Int, color: Color, size: Dp = 56.dp) {
    Surface(color = color, contentColor = Color.White, shape = CircleShape) {
        Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(size * 0.76f),
            )
        }
    }
}

internal data class CategoryIcon(val key: String, val label: Int, val drawable: Int)

internal val categoryIcons = iconSections.flatMap { it.second }.associateBy { it.key }

internal fun categoryIcon(key: String): Int =
    categoryIcons[key]?.drawable ?: R.drawable.category_symbol_other
