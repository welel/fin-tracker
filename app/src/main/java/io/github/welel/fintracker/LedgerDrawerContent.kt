package io.github.welel.fintracker

import android.content.Intent
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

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
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Text(
            text = stringResource(R.string.app_name),
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
            style = MaterialTheme.typography.titleLarge,
        )
        LedgerDestination.entries.forEach { target ->
            NavigationDrawerItem(
                label = { Text(stringResource(target.title)) },
                icon = { Icon(painterResource(target.icon), contentDescription = null) },
                selected = current == target.name,
                onClick = { onNavigate(target) },
                modifier = Modifier.padding(horizontal = 12.dp),
            )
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
    NavigationDrawerItem(
        label = { Text(stringResource(title)) },
        icon = { Icon(painterResource(icon), contentDescription = null) },
        selected = false,
        onClick = onClick,
        modifier = Modifier.padding(horizontal = 12.dp),
    )
}
