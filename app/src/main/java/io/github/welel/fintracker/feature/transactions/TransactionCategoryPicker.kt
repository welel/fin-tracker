package io.github.welel.fintracker.feature.transactions

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.feature.TrackerIconButton
import io.github.welel.fintracker.feature.categories.AddCategoryButton
import io.github.welel.fintracker.feature.categories.CategoryGrid
import io.github.welel.fintracker.feature.categories.categoryBackground

@Composable
internal fun TransactionCategoryPicker(
    categories: List<CategoryEntity>,
    selectedId: String?,
    onCategory: (CategoryEntity) -> Unit,
    onAdd: () -> Unit,
    onClose: () -> Unit,
) {
    var search by rememberSaveable { mutableStateOf<String?>(null) }
    val matching =
        categories.filter { it.name.contains(search.orEmpty().trim(), ignoreCase = true) }
    val colors = MaterialTheme.colorScheme
    val light = colors.surface.luminance() > 0.5f
    val back: () -> Unit = { if (search == null) onClose() else search = null }
    Dialog(
        onDismissRequest = back,
        properties =
            DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Scaffold(
            modifier = Modifier.imePadding(),
            containerColor = categoryBackground,
            topBar = {
                Surface(
                    color = if (light) Color(0xFF639E88) else colors.primaryContainer,
                    contentColor = if (light) Color.White else colors.onPrimaryContainer,
                    shape = RoundedCornerShape(bottomStart = 40.dp, bottomEnd = 40.dp),
                    shadowElevation = 6.dp,
                ) {
                    Row(
                        Modifier.fillMaxWidth()
                            .statusBarsPadding()
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TrackerIconButton(R.drawable.symbol_back, R.string.back, back)
                        if (search == null) {
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                Text(
                                    stringResource(R.string.transaction_category_title),
                                    Modifier.semantics { heading() },
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                            TrackerIconButton(
                                R.drawable.symbol_search,
                                R.string.search_categories,
                                { search = "" },
                            )
                        } else {
                            PickerSearchField(
                                query = search.orEmpty(),
                                onQuery = { search = it },
                                label = stringResource(R.string.search_categories),
                                modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
                                lineColor = LocalContentColor.current.copy(alpha = 0.25f),
                            )
                            TrackerIconButton(
                                R.drawable.symbol_close,
                                R.string.cancel,
                                { search = null },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                if (matching.isEmpty()) {
                    Column(
                        Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            stringResource(
                                if (categories.isEmpty()) R.string.category_directory_empty
                                else R.string.picker_nothing_found
                            ),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Icon(
                            painterResource(R.drawable.category_search_empty),
                            contentDescription = null,
                            modifier = Modifier.padding(top = 12.dp),
                            tint = Color(0xFFA3B8B1),
                        )
                    }
                } else {
                    CategoryGrid(matching, selectedId = selectedId, onCategory = onCategory)
                }
                AddCategoryButton(
                    onAdd,
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
                )
            }
        }
    }
}

@Composable
internal fun PickerSearchField(
    query: String,
    onQuery: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    lineColor: Color = MaterialTheme.colorScheme.primary,
) {
    val requester = remember { FocusRequester() }
    val content = LocalContentColor.current
    Column(modifier) {
        BasicTextField(
            value = query,
            onValueChange = onQuery,
            enabled = enabled,
            singleLine = true,
            modifier =
                Modifier.fillMaxWidth().focusRequester(requester).semantics {
                    contentDescription = label
                },
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = content),
            cursorBrush = SolidColor(content),
            decorationBox = { input ->
                Box {
                    if (query.isEmpty()) Text(label, color = content.copy(alpha = 0.64f))
                    input()
                }
            },
        )
        HorizontalDivider(color = lineColor)
    }
    LaunchedEffect(Unit) { if (enabled) requester.requestFocus() }
}
