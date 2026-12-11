package io.github.welel.fintracker.feature

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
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
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        TrackerListRow(
            headline = { Text(name) },
            modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
            leading = {
                Surface(
                    shape = CircleShape,
                    color = color,
                    contentColor = color.contrastingContentColor(),
                ) {
                    Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                        Icon(painterResource(icon), contentDescription = null)
                    }
                }
            },
            supporting = { Text(stringResource(R.string.category_share, percent)) },
            trailing = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        moneyLabel(amountMinor, currency),
                        modifier = Modifier.widthIn(max = 132.dp),
                        textAlign = TextAlign.End,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    trailingIcon?.invoke()
                }
            },
        )
    }
}
