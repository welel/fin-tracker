package io.github.welel.fintracker.feature.categories

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.feature.EntryHeader

private val shortcuts =
    listOf(
        0xFF99ABB3L to R.string.category_color_gray,
        0xFFF2E149L to R.string.category_yellow,
        0xFF4CA1EFL to R.string.account_color_blue,
        0xFFFF4954L to R.string.account_color_red,
        0xFFC2A2F2L to R.string.account_color_purple,
        0xFF72D26EL to R.string.account_color_green,
        0xFFEAA5FFL to R.string.account_color_pink,
    )

@Composable
internal fun CategoryColorChoices(
    current: Long,
    enabled: Boolean,
    onSelect: (Long) -> Unit,
    onCustom: () -> Unit,
) {
    val colors =
        if (current == 0L || shortcuts.any { it.first == current }) shortcuts
        else listOf(current to null) + shortcuts.dropLast(1)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        colors.forEach { (value, label) ->
            Swatch(
                value,
                current == value,
                enabled,
                Modifier.size(32.dp, 48.dp),
                32.dp,
                label?.let { stringResource(it) },
            ) {
                onSelect(value)
            }
        }
        Box(
            Modifier.size(32.dp, 48.dp).selectable(false, enabled, Role.Button, onClick = onCustom),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.symbol_add),
                stringResource(R.string.category_custom_color),
                Modifier.size(32.dp).background(Color(0xFFA4B7B1), CircleShape).padding(4.dp),
                tint = Color.White,
            )
        }
    }
}

@Composable
private fun Swatch(
    value: Long,
    checked: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    size: Dp,
    label: String? = null,
    onClick: () -> Unit,
) {
    val description =
        label ?: stringResource(R.string.category_shade, value.toString(16).takeLast(6).uppercase())
    Box(
        modifier.selectable(checked, enabled, Role.RadioButton, onClick = onClick).semantics {
            contentDescription = description
        },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(size).background(Color(value), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Icon(painterResource(R.drawable.symbol_confirm), null, tint = Color.White)
        }
    }
}

@Composable
internal fun CategoryPaletteScreen(current: Long, onBack: () -> Unit, onSelect: (Long) -> Unit) {
    BackHandler(onBack = onBack)
    var pending by rememberSaveable { mutableLongStateOf(current) }
    val pager =
        rememberPagerState(
            initialPage = categoryPalette.indexOfFirst { current in it }.coerceAtLeast(0)
        ) {
            categoryPalette.size
        }
    Scaffold(
        containerColor = categoryBackground,
        topBar = { EntryHeader(R.string.category_palette, onBack, compact = false) },
        bottomBar = {
            Box(
                Modifier.fillMaxWidth().navigationBarsPadding(),
                contentAlignment = Alignment.Center,
            ) {
                CategoryAction(R.string.category_select, pending != 0L) { onSelect(pending) }
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(top = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HorizontalPager(pager, Modifier.weight(1f)) { page ->
                Column(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
                    val rows = categoryPalette[page].chunked(6)
                    repeat(10) { index ->
                        Row(Modifier.weight(1f).fillMaxWidth()) {
                            rows.getOrNull(index)?.forEach { value ->
                                Swatch(
                                    value,
                                    value == pending,
                                    true,
                                    Modifier.weight(1f).fillMaxHeight(),
                                    38.dp,
                                ) {
                                    pending = value
                                }
                            }
                        }
                    }
                }
            }
            Row(
                Modifier.padding(top = 14.dp, bottom = 44.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                repeat(categoryPalette.size) { i ->
                    Spacer(
                        Modifier.size(8.dp)
                            .background(
                                if (i == pager.currentPage) Color(0xFF4CAF50)
                                else Color(0xFF607D8B),
                                CircleShape,
                            )
                    )
                }
            }
        }
    }
}
