package io.github.welel.fintracker

import android.app.Application
import android.database.sqlite.SQLiteException
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import io.github.welel.fintracker.data.SetupEntity
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.rates.ExchangeRateRepository
import io.github.welel.fintracker.data.rates.appExchangeRateFeed
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.parseOpeningBalance
import io.github.welel.fintracker.feature.budget.observeBudgetNotifications
import io.github.welel.fintracker.feature.widget.MonthlyExpenseWidget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface LaunchState {
    data object Loading : LaunchState

    data object Unavailable : LaunchState

    data object SetupRequired : LaunchState

    data class Ready(val setup: SetupEntity) : LaunchState
}

internal enum class BalanceError {
    INVALID_AMOUNT,
    SAVE_FAILED,
}

internal data class SetupUiState(
    val currency: Currency,
    val search: String = "",
    val balance: String = "",
    val isSaving: Boolean = false,
    val error: BalanceError? = null,
)

internal class TrackerViewModel(
    application: Application,
    private val savedState: SavedStateHandle,
) : AndroidViewModel(application) {
    private val database = TrackerDatabase.open(application)
    val repository = TrackerRepository(database)
    private val rates =
        ExchangeRateRepository(database.exchangeRateDao()) { appExchangeRateFeed(application) }
    val exchangeRates = rates.state

    private val mutableLaunchState = MutableStateFlow<LaunchState>(LaunchState.Loading)
    val launchState = mutableLaunchState.asStateFlow()

    private val mutableSetupState =
        MutableStateFlow(
            SetupUiState(
                currency =
                    savedState.get<Currency>("currency")
                        ?: Currency.forLocale(application.resources.configuration.locales[0]),
                search = savedState["search"] ?: "",
                balance = savedState["balance"] ?: "",
            )
        )
    val setupState = mutableSetupState.asStateFlow()

    private val budgetChecks = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    fun checkBudget() {
        budgetChecks.tryEmit(Unit)
    }

    init {
        viewModelScope.launch {
            try {
                observeBudgetNotifications(application, database, repository, budgetChecks)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("TrackerViewModel", "Could not observe budget data", e)
            }
        }

        loadSetup()
        viewModelScope.launch {
            try {
                database.invalidationTracker
                    .createFlow("setup", "accounts", "transactions", "exchange_rates")
                    .collect { MonthlyExpenseWidget.refresh(application, database) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w("TrackerViewModel", "Could not observe widget data", error)
            }
        }
    }

    fun loadSetup() {
        mutableLaunchState.value = LaunchState.Loading
        viewModelScope.launch {
            try {
                mutableLaunchState.value =
                    repository.getSetup()?.let(LaunchState::Ready) ?: LaunchState.SetupRequired
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e("TrackerViewModel", "Could not load saved setup", error)
                mutableLaunchState.value = LaunchState.Unavailable
            }
        }
    }

    fun refreshExchangeRates() {
        viewModelScope.launch {
            try {
                rates.refresh()
            } catch (error: SQLiteException) {
                Log.w("TrackerViewModel", "Could not read or save exchange rates", error)
            }
        }
    }

    fun selectCurrency(currency: Currency) {
        savedState["currency"] = currency
        mutableSetupState.update { it.copy(currency = currency, error = null) }
    }

    fun changeSearch(search: String) {
        savedState["search"] = search
        mutableSetupState.update { it.copy(search = search) }
    }

    fun changeBalance(balance: String) {
        savedState["balance"] = balance
        mutableSetupState.update { it.copy(balance = balance, error = null) }
    }

    fun finishSetup() {
        val state = mutableSetupState.value
        if (state.isSaving) return

        val balance = parseOpeningBalance(state.balance, state.currency)
        if (balance == null) {
            mutableSetupState.update { it.copy(error = BalanceError.INVALID_AMOUNT) }
            return
        }

        mutableSetupState.update { it.copy(isSaving = true, error = null) }
        viewModelScope.launch {
            try {
                repository.initialize(state.currency, balance)
                mutableLaunchState.value = LaunchState.Ready(checkNotNull(repository.getSetup()))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e("TrackerViewModel", "Could not save initial setup", error)
                mutableSetupState.update { it.copy(error = BalanceError.SAVE_FAILED) }
            } finally {
                mutableSetupState.update { it.copy(isSaving = false) }
            }
        }
    }

    fun markTransactionHintShown() {
        val current = mutableLaunchState.value as? LaunchState.Ready ?: return
        if (current.setup.transactionHintSeen) return
        mutableLaunchState.value = LaunchState.Ready(current.setup.copy(transactionHintSeen = true))
        viewModelScope.launch {
            try {
                repository.markTransactionHintSeen()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e("TrackerViewModel", "Could not save transaction hint", error)
            }
        }
    }

    override fun onCleared() {
        database.close()
        super.onCleared()
    }
}
