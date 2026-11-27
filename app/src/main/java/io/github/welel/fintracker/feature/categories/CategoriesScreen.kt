package io.github.welel.fintracker.feature.categories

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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME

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
internal fun CategoriesScreen(categories: List<CategoryEntity>, padding: PaddingValues) {
    var selectedType by rememberSaveable { mutableIntStateOf(0) }
    val type = if (selectedType == 0) EXPENSE else INCOME
    Column(modifier = Modifier.fillMaxSize().padding(padding)) {
        TransactionTypeTabs(selectedType, onSelect = { selectedType = it })
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(categories.filter { it.type == type }, key = { it.id }) { category ->
                CategoryItem(category)
            }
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
            contentColor = if (selected) Color(0xFF17211B) else color,
            shape = CircleShape,
        ) {
            Box(modifier = Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                Icon(painterResource(icon), contentDescription = null)
            }
        }
        Text(text = name, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall)
    }
}

internal fun categoryIcon(key: String): Int =
    when (key) {
        "health" -> R.drawable.symbol_health
        "leisure" -> R.drawable.symbol_leisure
        "home" -> R.drawable.symbol_home
        "cafe" -> R.drawable.symbol_cafe
        "education" -> R.drawable.symbol_education
        "gift" -> R.drawable.symbol_gift
        "groceries" -> R.drawable.symbol_groceries
        "family" -> R.drawable.symbol_family
        "workout" -> R.drawable.symbol_workout
        "transportation" -> R.drawable.symbol_transportation
        "paycheck" -> R.drawable.symbol_paycheck
        "interest" -> R.drawable.symbol_interest
        else -> R.drawable.symbol_other
    }
