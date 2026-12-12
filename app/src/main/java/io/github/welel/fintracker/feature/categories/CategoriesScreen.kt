package io.github.welel.fintracker.feature.categories

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.feature.ScreenGutter
import io.github.welel.fintracker.feature.TrackerEmptyState
import io.github.welel.fintracker.feature.TrackerTabs
import io.github.welel.fintracker.feature.contrastingContentColor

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
    onSelectTab: (Int) -> Unit,
    onAdd: () -> Unit,
    onEdit: (CategoryEntity) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize().padding(padding)) {
        TransactionTypeTabs(selectedTab, onSelect = onSelectTab)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (categories.isEmpty()) {
                TrackerEmptyState(
                    R.string.category_directory_empty,
                    R.drawable.symbol_other,
                    Modifier.align(Alignment.Center),
                )
            } else {
                key(selectedTab) { CategoryGrid(categories, onCategory = onEdit) }
            }
        }
        AddCategoryButton(
            onAdd,
            Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp),
        )
    }
}

@Composable
internal fun AddCategoryButton(onAdd: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    FloatingActionButton(
        onClick = onAdd,
        modifier = modifier,
        shape = CircleShape,
        containerColor = colors.tertiaryContainer,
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
        contentPadding = PaddingValues(horizontal = ScreenGutter, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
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
    val shape = MaterialTheme.shapes.medium
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier =
            modifier
                .clip(shape)
                .clickable(enabled, role = Role.Button, onClick = onClick)
                .semantics { this.selected = selected },
        shape = shape,
        color = if (selected) colors.secondaryContainer else Color.Transparent,
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurface,
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = 88.dp)
                    .padding(horizontal = 2.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            CategoryBadge(icon, color)
            Text(
                name,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall.copy(letterSpacing = 0.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun CategoryBadge(icon: Int, color: Color, size: Dp = 56.dp) {
    Surface(color = color, contentColor = color.contrastingContentColor(), shape = CircleShape) {
        Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(size * 0.6f),
            )
        }
    }
}

internal data class CategoryIcon(val key: String, val label: Int, val drawable: Int)

internal val categoryIcons =
    listOf(
        CategoryIcon("other", R.string.account_icon_other, R.drawable.symbol_other),
        CategoryIcon("health", R.string.account_icon_health, R.drawable.symbol_health),
        CategoryIcon("leisure", R.string.account_icon_leisure, R.drawable.symbol_leisure),
        CategoryIcon("home", R.string.home_title, R.drawable.symbol_home),
        CategoryIcon("cafe", R.string.account_icon_cafe, R.drawable.symbol_cafe),
        CategoryIcon("education", R.string.account_icon_education, R.drawable.symbol_education),
        CategoryIcon("gift", R.string.account_icon_gift, R.drawable.symbol_gift),
        CategoryIcon("groceries", R.string.account_icon_groceries, R.drawable.symbol_groceries),
        CategoryIcon("family", R.string.account_icon_family, R.drawable.symbol_family),
        CategoryIcon("workout", R.string.account_icon_workout, R.drawable.symbol_workout),
        CategoryIcon(
            "transportation",
            R.string.account_icon_transport,
            R.drawable.symbol_transportation,
        ),
        CategoryIcon("paycheck", R.string.account_icon_paycheck, R.drawable.symbol_paycheck),
        CategoryIcon("interest", R.string.account_icon_interest, R.drawable.symbol_interest),
        CategoryIcon("bills", R.string.account_icon_bills, R.drawable.symbol_bills),
    )

internal fun categoryIcon(key: String): Int =
    categoryIcons.firstOrNull { it.key == key }?.drawable ?: R.drawable.symbol_other
