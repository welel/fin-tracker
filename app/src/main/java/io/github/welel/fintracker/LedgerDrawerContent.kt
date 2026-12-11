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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
        Surface(color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrackerMark(40.dp)
                Text(
                    text = stringResource(R.string.app_name),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        }
        Column(Modifier.padding(top = 8.dp)) {
            LedgerDestination.entries.forEach { target ->
                val selected = current == target.name
                Surface(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    shape = MaterialTheme.shapes.small,
                    color = if (selected) colors.secondaryContainer else colors.surfaceContainerLow,
                    contentColor = if (selected) colors.onSecondaryContainer else colors.onSurface,
                ) {
                    DrawerRow(
                        target.title,
                        target.icon,
                        Modifier.selectable(selected, onClick = { onNavigate(target) }),
                        selected,
                    )
                }
            }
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
    DrawerRow(
        title,
        icon,
        Modifier.padding(horizontal = 8.dp)
            .clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = onClick),
    )
}

@Composable
private fun DrawerRow(
    @StringRes title: Int,
    @DrawableRes icon: Int,
    modifier: Modifier,
    selected: Boolean = false,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null)
        Text(
            stringResource(title),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else null,
        )
    }
}
