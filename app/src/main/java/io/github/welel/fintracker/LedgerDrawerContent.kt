package io.github.welel.fintracker

import android.content.Intent
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.feature.ScreenGutter
import io.github.welel.fintracker.feature.TrackerMark

internal enum class LedgerDestination(val title: Int, val icon: Int) {
    HOME(R.string.home_title, R.drawable.symbol_home),
    ACCOUNTS(R.string.accounts_title, R.drawable.symbol_bills),
    CHARTS(R.string.charts_title, R.drawable.symbol_charts),
    CATEGORIES(R.string.categories_title, R.drawable.symbol_categories),
    SETTINGS(R.string.settings_title, R.drawable.symbol_settings),
}

@Composable
internal fun LedgerDrawerContent(
    current: String,
    onNavigate: (LedgerDestination) -> Unit,
    onExternalAction: () -> Unit,
    shareUrl: String = stringResource(R.string.app_share_url),
    rateUrl: String = stringResource(R.string.app_rate_url),
    supportEmail: String = stringResource(R.string.app_support_email),
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()).padding(ScreenGutter),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrackerMark(44.dp)
            Text(
                text = stringResource(R.string.app_name),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
                color = colors.onSurface,
            )
        }
        LedgerDestination.entries.forEach { target ->
            val selected = current == target.name
            NavigationDrawerItem(
                label = {
                    Text(
                        stringResource(target.title),
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                },
                icon = { Icon(painterResource(target.icon), contentDescription = null) },
                selected = selected,
                onClick = { onNavigate(target) },
                shape = shape,
                colors =
                    NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = colors.secondaryContainer,
                        selectedTextColor = colors.onSecondaryContainer,
                        selectedIconColor = colors.onSecondaryContainer,
                    ),
            )
        }
        if (shareUrl.isNotBlank() || rateUrl.isNotBlank() || supportEmail.isNotBlank()) {
            HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
        }
        val context = LocalContext.current
        if (shareUrl.isNotBlank()) {
            val message = stringResource(R.string.share_app_message, shareUrl)
            DrawerAction(R.string.share_app, R.drawable.symbol_share) {
                onExternalAction()
                val send =
                    Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, message)
                context.launchExternalActivity(
                    Intent.createChooser(send, null),
                    R.string.share_app_unavailable,
                )
            }
        }
        if (rateUrl.isNotBlank()) {
            DrawerAction(R.string.rate_app, R.drawable.symbol_star) {
                onExternalAction()
                context.launchExternalActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(rateUrl.trim()))
                )
            }
        }
        if (supportEmail.isNotBlank()) {
            DrawerAction(R.string.contact_support, R.drawable.symbol_mail) {
                onExternalAction()
                val address = Uri.encode(supportEmail.trim(), "@")
                context.launchExternalActivity(
                    Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$address"))
                )
            }
        }
    }
}

@Composable
private fun DrawerAction(@StringRes title: Int, @DrawableRes icon: Int, onClick: () -> Unit) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .clickable(role = Role.Button, onClick = onClick)
                .heightIn(min = 48.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null)
        Text(stringResource(title), style = MaterialTheme.typography.labelLarge)
    }
}
