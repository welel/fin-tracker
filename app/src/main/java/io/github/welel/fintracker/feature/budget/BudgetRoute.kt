package io.github.welel.fintracker.feature.budget

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.rates.ExchangeRateState
import io.github.welel.fintracker.domain.BudgetPlan
import io.github.welel.fintracker.feature.TrackerIconButton
import io.github.welel.fintracker.feature.TrackerTopBar
import io.github.welel.fintracker.feature.moneyLabel
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.flow.StateFlow

private val monthFormat = DateTimeFormatter.ofPattern("MMMM uuuu", Locale.ENGLISH)

private fun YearMonth.title() = format(monthFormat)

private fun YearMonth.name() = month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)

@Composable
internal fun BudgetRoute(
    repository: TrackerRepository,
    initialMonth: YearMonth,
    exchangeRates: StateFlow<ExchangeRateState>,
    onBack: () -> Unit,
) {
    val model: BudgetViewModel =
        viewModel(
            factory =
                viewModelFactory {
                    initializer {
                        BudgetViewModel(
                            repository,
                            createSavedStateHandle(),
                            initialMonth,
                            exchangeRates,
                        )
                    }
                }
        )
    val data by model.data.collectAsStateWithLifecycle()
    val page by model.page.collectAsStateWithLifecycle()
    val write by model.status.collectAsStateWithLifecycle()
    val loaded = data ?: return
    if (loaded.month != page.month) return
    BudgetScreen(
        loaded,
        page,
        write,
        model::show,
        model::save,
        model::saveOptions,
        model::delete,
        onBack,
    )
}

private enum class Popup {
    ACTIONS,
    MONTH,
    COPY,
    DELETE,
    DISCARD,
    REPLACE,
}

@Composable
private fun BudgetScreen(
    data: BudgetData,
    page: BudgetPage,
    write: BudgetWrite,
    show: (BudgetPage) -> Unit,
    save: (BudgetPlan) -> Unit,
    saveOptions: (BudgetOptions) -> Unit,
    delete: () -> Unit,
    onBack: () -> Unit,
) {
    val month = page.month
    val plan = data.plan
    val draft = page.draft
    val options = page.options
    val saving = write == BudgetWrite.SAVING
    var popup by rememberSaveable { mutableStateOf<Popup?>(null) }
    var target by rememberSaveable { mutableStateOf(month) }
    fun leave(destination: YearMonth) {
        if (saving) return
        if (
            (draft != null && draft != data.draft()) || (options != null && options != data.options)
        ) {
            target = destination
            popup = Popup.DISCARD
        } else show(BudgetPage(destination))
    }
    fun back() {
        if (draft != null || options != null) leave(month) else if (!saving) onBack()
    }
    BackHandler(onBack = ::back)
    val title =
        when {
            options != null -> R.string.budget_page_settings
            draft == null -> R.string.budget_page_title
            plan == null -> R.string.budget_page_create
            else -> R.string.budget_page_edit
        }
    Scaffold(
        topBar = {
            TrackerTopBar(title, R.drawable.symbol_back, R.string.back, ::back, !saving) {
                if (options == null && draft == null) {
                    TrackerIconButton(
                        R.drawable.symbol_settings,
                        R.string.budget_page_settings,
                        { show(page.copy(options = data.options)) },
                    )
                    if (plan != null)
                        Box {
                            TrackerIconButton(
                                R.drawable.symbol_more,
                                R.string.budget_page_actions,
                                { popup = Popup.ACTIONS },
                            )
                            DropdownMenu(popup == Popup.ACTIONS, { popup = null }) {
                                DropdownMenuItem(
                                    { Text(stringResource(R.string.budget_page_copy)) },
                                    { popup = Popup.COPY },
                                    enabled = data.sources.isNotEmpty(),
                                )
                                DropdownMenuItem(
                                    { Text(stringResource(R.string.budget_page_delete)) },
                                    { popup = Popup.DELETE },
                                )
                            }
                        }
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding().padding(horizontal = 16.dp)) {
            if (options == null)
                Selector(
                    month.title(),
                    month.year > 0 || month.monthValue > 1,
                    month.year < 9999 || month.monthValue < 12,
                    { leave(month.plusMonths(it.toLong())) },
                    { popup = Popup.MONTH },
                )
            if (write == BudgetWrite.FAILED)
                Text(
                    stringResource(R.string.budget_page_failure),
                    color = MaterialTheme.colorScheme.error,
                )
            when {
                options != null ->
                    BudgetSettings(options, { show(page.copy(options = it)) }, !saving, saveOptions)
                draft != null ->
                    BudgetEditor(
                        data,
                        draft,
                        { show(page.copy(draft = it)) },
                        !saving,
                        save,
                        ::back,
                    )
                plan == null ->
                    EmptyMonth(
                        data,
                        { show(page.copy(draft = data.draft(template = it))) },
                        { popup = Popup.COPY },
                    )
                data.usage != null ->
                    BudgetSummary(data, plan, data.usage) { show(page.copy(draft = data.draft())) }
            }
        }
    }
    val dismiss = { popup = null }
    when (popup) {
        Popup.MONTH,
        Popup.COPY -> {
            val copy = popup == Popup.COPY
            MonthPicker(month, data.sources.takeIf { copy }, dismiss) { selected ->
                dismiss()
                if (!copy) {
                    if (selected != month) leave(selected)
                } else if (plan == null) {
                    show(page.copy(draft = data.draft(data.sources.first { it.month == selected })))
                } else {
                    target = selected
                    popup = Popup.REPLACE
                }
            }
        }
        Popup.DELETE ->
            Confirm(
                stringResource(R.string.budget_page_delete_prompt, month.title()),
                dismiss,
                delete,
            )
        Popup.DISCARD ->
            Confirm(stringResource(R.string.budget_page_discard_prompt), dismiss) {
                show(BudgetPage(target))
            }
        Popup.REPLACE ->
            Confirm(
                stringResource(R.string.budget_page_replace_prompt, month.title(), target.title()),
                dismiss,
            ) {
                data.sources
                    .find { it.month == target }
                    ?.let { show(page.copy(draft = data.draft(it))) }
            }
        else -> Unit
    }
}

@Composable
private fun Confirm(message: String, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        text = { Text(message) },
        confirmButton = {
            TextButton({
                dismiss()
                confirm()
            }) {
                Text(stringResource(R.string.yes))
            }
        },
        dismissButton = { TextButton(dismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
internal fun BudgetCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 1.dp,
    ) {
        Column(Modifier.padding(14.dp), content = content)
    }
}

@Composable
private fun EmptyMonth(data: BudgetData, create: (Boolean) -> Unit, copy: () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
        BudgetCard {
            Column(
                Modifier.fillMaxWidth().padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    stringResource(R.string.budget_page_empty),
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    stringResource(
                        R.string.budget_page_expenses,
                        data.month.name(),
                        moneyLabel(data.spent, data.currency),
                    )
                )
                Button({ create(false) }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.budget_page_create))
                }
                TextButton(copy, enabled = data.sources.isNotEmpty()) {
                    Text(stringResource(R.string.budget_page_copy))
                }
                TextButton(
                    { create(true) },
                    enabled = data.categories.any { it.monthlyAmountMinor != null },
                ) {
                    Text(stringResource(R.string.budget_page_template))
                }
            }
        }
    }
}

@Composable
private fun Selector(
    label: String,
    previous: Boolean,
    next: Boolean,
    step: (Int) -> Unit,
    choose: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        IconButton({ step(-1) }, enabled = previous) {
            Icon(
                painterResource(R.drawable.symbol_chevron),
                stringResource(R.string.previous_period),
                Modifier.rotate(180f),
            )
        }
        if (choose == null) Text(label)
        else
            TextButton(choose) {
                Text(label)
                Icon(
                    painterResource(R.drawable.symbol_chevron),
                    null,
                    Modifier.size(16.dp).rotate(90f),
                )
            }
        TrackerIconButton(R.drawable.symbol_chevron, R.string.next_period, { step(1) }, next)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MonthPicker(
    month: YearMonth,
    sources: List<BudgetPlan>?,
    dismiss: () -> Unit,
    choose: (YearMonth) -> Unit,
) {
    val years = sources?.map { it.month.year }?.distinct()?.sorted()
    var year by rememberSaveable {
        mutableIntStateOf(years?.minByOrNull { kotlin.math.abs(it - month.year) } ?: month.year)
    }
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.padding(horizontal = 22.dp).verticalScroll(rememberScrollState())) {
            Text(
                stringResource(
                    if (sources == null) R.string.month else R.string.budget_page_source
                ),
                style = MaterialTheme.typography.titleLarge,
            )
            if (sources != null) Text(stringResource(R.string.budget_page_choose, month.title()))
            Selector(
                year.toString(),
                year > (years?.firstOrNull() ?: 0),
                year < (years?.lastOrNull() ?: 9999),
                { delta ->
                    year = if (years == null) year + delta else years[years.indexOf(year) + delta]
                },
            )
            if (sources == null) {
                for (row in 0..3) Row {
                    for (cell in 1..3) {
                        val value = YearMonth.of(year, row * 3 + cell)
                        TextButton({ choose(value) }, Modifier.weight(1f)) {
                            Text(value.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH))
                        }
                    }
                }
            } else
                sources
                    .filter { it.month.year == year }
                    .forEach { source ->
                        TextButton({ choose(source.month) }, Modifier.fillMaxWidth()) {
                            Text(source.month.name(), Modifier.weight(1f))
                            Text(moneyLabel(source.amountMinor.toBigInteger(), source.currency))
                            Icon(painterResource(R.drawable.symbol_chevron), null)
                        }
                        HorizontalDivider()
                    }
            TextButton(dismiss, Modifier.fillMaxWidth()) { Text(stringResource(R.string.cancel)) }
        }
    }
}
