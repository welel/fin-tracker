package io.github.welel.fintracker.feature

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.domain.CategoryTotal
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.feature.categories.categoryIcon
import java.math.BigInteger

@Composable
internal fun CategorySummaryRow(
    category: CategoryEntity,
    total: CategoryTotal,
    currency: Currency,
    modifier: Modifier = Modifier,
    trailingIcon: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    CategorySummaryRow(
        name = category.name,
        icon = categoryIcon(category.iconKey),
        color = Color(category.colorArgb.toInt()),
        amountMinor = total.amountMinor,
        percent = total.percent,
        currency = currency,
        modifier = modifier,
        trailingIcon = trailingIcon,
        onClick = onClick,
    )
}

@Composable
internal fun CategorySummaryRow(
    name: String,
    @DrawableRes icon: Int,
    color: Color,
    amountMinor: BigInteger,
    percent: Int,
    currency: Currency,
    modifier: Modifier = Modifier,
    trailingIcon: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(shape = CircleShape, color = color.copy(alpha = 0.16f), contentColor = color) {
                Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                    Icon(painterResource(icon), contentDescription = null)
                }
            }
            Text(name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.category_share, percent),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(moneyLabel(amountMinor, currency), style = MaterialTheme.typography.labelLarge)
            trailingIcon?.invoke()
        }
    }
}
