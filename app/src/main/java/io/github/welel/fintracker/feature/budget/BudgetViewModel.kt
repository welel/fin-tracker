package io.github.welel.fintracker.feature.budget

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.SetupEntity
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.budgetEntries
import io.github.welel.fintracker.data.rates.ExchangeRateState
import io.github.welel.fintracker.domain.BudgetPlan
import io.github.welel.fintracker.domain.BudgetUsage
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.budgetSpent
import io.github.welel.fintracker.domain.calculate
import io.github.welel.fintracker.domain.currentDate
import io.github.welel.fintracker.domain.editableMinorAmount
import io.github.welel.fintracker.domain.monthlyCategoryAverages
import io.github.welel.fintracker.domain.parseOpeningBalance
import java.io.Serializable
import java.math.BigInteger
import java.time.Clock
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal data class BudgetDraft(
    val currency: Currency,
    val amount: String,
    val limits: Map<String, String>,
) : Serializable {
    val total: Long?
        get() = parseOpeningBalance(amount, currency)?.takeIf { it > 0 }

    fun limit(text: String) = parseOpeningBalance(text, currency)?.takeIf { it >= 0 }

    val parsedLimits: Map<String, Long>?
        get() {
            val result = mutableMapOf<String, Long>()
            for ((id, text) in limits) {
                if (text.isNotBlank()) result[id] = limit(text) ?: return null
            }
            return result
        }
}

internal data class BudgetOptions(val enabled: Boolean, val percent: String, val months: String) :
    Serializable {
    val valid
        get() = (!enabled || percent.toIntOrNull() in 1..100) && months.toIntOrNull() in 1..12
}

internal data class BudgetPage(
    val month: YearMonth,
    val draft: BudgetDraft? = null,
    val options: BudgetOptions? = null,
) : Serializable

internal data class BudgetData(
    val month: YearMonth,
    val plan: BudgetPlan?,
    val sources: List<BudgetPlan>,
    val categories: List<CategoryEntity>,
    val setup: SetupEntity,
    val spent: BigInteger?,
    val usage: BudgetUsage?,
    val averages: Map<String, BigInteger?>,
) {
    val currency
        get() = Currency.valueOf(plan?.currencyCode ?: setup.currencyCode)

    val options
        get() =
            BudgetOptions(
                setup.budgetNotificationPercent != null,
                (setup.budgetNotificationPercent ?: 80).toString(),
                setup.budgetAverageMonths.toString(),
            )

    fun draft(source: BudgetPlan? = plan, template: Boolean = false): BudgetDraft {
        val currency = Currency.valueOf(source?.currencyCode ?: setup.currencyCode)
        val limits =
            if (template)
                categories.mapNotNull { c -> c.monthlyAmountMinor?.let { c.id to it } }.toMap()
            else source?.limits.orEmpty()
        return BudgetDraft(
            currency,
            source?.let { editableMinorAmount(it.amountMinor, currency) }.orEmpty(),
            limits.mapValues { editableMinorAmount(it.value, currency) },
        )
    }
}

internal enum class BudgetWrite {
    READY,
    SAVING,
    FAILED,
}

internal class BudgetViewModel(
    private val repository: TrackerRepository,
    private val saved: SavedStateHandle,
    initialMonth: YearMonth,
    rates: StateFlow<ExchangeRateState>,
    clock: Clock = Clock.systemUTC(),
    zone: ZoneId = ZoneId.systemDefault(),
) : ViewModel() {
    val page = saved.getStateFlow("budgetPage", BudgetPage(initialMonth))
    private val write = MutableStateFlow(BudgetWrite.READY)
    val status = write.asStateFlow()

    private val query = page.map { it.month to it.draft?.currency }.distinctUntilChanged()
    private val plans =
        combine(repository.observeSetup().filterNotNull(), repository.observeBudgets()) {
            setup,
            plans ->
            setup to plans
        }

    val data =
        combine(query, plans, repository.categories, repository.homeLedger, rates) {
                (month, editing),
                (setup, plans),
                categories,
                ledger,
                rateState ->
                val plan = plans.find { it.month == month }
                val currency = editing ?: Currency.valueOf(plan?.currencyCode ?: setup.currencyCode)
                val entries = ledger.budgetEntries(currency)
                val quotes = rateState.snapshot?.rates
                val usage = if (editing == null) plan?.calculate(entries, quotes) else null
                BudgetData(
                    month,
                    plan,
                    plans.filterNot { it.month == month }.sortedByDescending { it.month },
                    categories.filter { it.type == EXPENSE },
                    setup,
                    if (plan == null && editing == null)
                        budgetSpent(month, entries, currency, quotes)
                    else usage?.spent,
                    usage,
                    if (editing == null) emptyMap()
                    else
                        monthlyCategoryAverages(
                            entries,
                            minOf(month.atDay(1), currentDate(clock, zone)),
                            currency,
                            quotes,
                            setup.budgetAverageMonths,
                        ),
                )
            }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun show(page: BudgetPage) {
        if (write.value == BudgetWrite.SAVING) return
        write.value = BudgetWrite.READY
        saved["budgetPage"] = page
    }

    fun save(plan: BudgetPlan) = commit { repository.saveBudget(plan) }

    fun delete() = commit { repository.deleteBudget(page.value.month) }

    fun saveOptions(options: BudgetOptions) = commit {
        repository.saveBudgetSettings(
            if (options.enabled) options.percent.toInt() else null,
            options.months.toInt(),
        )
    }

    private fun commit(action: suspend () -> Unit) {
        if (write.value == BudgetWrite.SAVING) return
        write.value = BudgetWrite.SAVING
        viewModelScope.launch {
            try {
                action()
                write.value = BudgetWrite.READY
                show(BudgetPage(page.value.month))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                write.value = BudgetWrite.FAILED
            }
        }
    }
}
