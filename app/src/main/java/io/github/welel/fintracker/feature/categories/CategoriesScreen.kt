package io.github.welel.fintracker.feature.categories

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.feature.contrastingContentColor

@Composable
internal fun TransactionTypeTabs(selectedIndex: Int, onSelect: (Int) -> Unit) {
    PrimaryTabRow(selectedTabIndex = selectedIndex, containerColor = Color.Transparent) {
        Tab(
            selected = selectedIndex == 0,
            onClick = { onSelect(0) },
            text = { Text(stringResource(R.string.expenses)) },
        )
        Tab(
            selected = selectedIndex == 1,
            onClick = { onSelect(1) },
            text = { Text(stringResource(R.string.income)) },
        )
    }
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
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(categories, key = { it.id }) { category ->
                CategoryItem(category, Modifier.clickable(role = Role.Button) { onEdit(category) })
            }
        }
        FloatingActionButton(
            onClick = onAdd,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp),
            shape = CircleShape,
        ) {
            Icon(
                painterResource(R.drawable.symbol_add),
                contentDescription = stringResource(R.string.category_add),
            )
        }
    }
}

@Composable
internal fun CategoryItem(
    category: CategoryEntity,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
    CategoryItem(
        name = category.name,
        icon = categoryIcon(category.iconKey),
        color = Color(category.colorArgb.toInt()),
        modifier = modifier,
        selected = selected,
    )
}

@Composable
internal fun CategoryItem(
    name: String,
    icon: Int,
    color: Color,
    modifier: Modifier,
    selected: Boolean = false,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            color = if (selected) color else color.copy(alpha = 0.16f),
            contentColor =
                if (selected) color.contrastingContentColor()
                else MaterialTheme.colorScheme.onSurface,
            shape = if (selected) RoundedCornerShape(12.dp) else CircleShape,
        ) {
            Box(modifier = Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                Icon(painterResource(icon), contentDescription = null)
            }
        }
        Text(text = name, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall)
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
