package io.github.welel.fintracker.feature.accounts

import android.database.sqlite.SQLiteException
import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.welel.fintracker.data.AccountCurrencyLockedException
import io.github.welel.fintracker.data.AccountDetails
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.canChangeCurrency
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.editableMinorAmount
import io.github.welel.fintracker.domain.parseOpeningBalance
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class AccountFormError {
    NAME,
    ICON,
    COLOR,
    AMOUNT,
    CURRENCY,
    SAVE,
}

internal data class AccountDraft(
    val currency: Currency,
    val name: String = "",
    val amount: String = "",
    val iconKey: String? = null,
    val colorArgb: Long? = null,
    val note: String = "",
    val excludeFromTotal: Boolean = false,
) {
    fun toBundle() =
        bundleOf(
            "currency" to currency.name,
            "name" to name,
            "amount" to amount,
            "icon" to iconKey,
            "color" to colorArgb,
            "note" to note,
            "excluded" to excludeFromTotal,
        )
}

private fun Bundle.toAccountDraft(initialCurrency: Currency) =
    AccountDraft(
        currency = getString("currency")?.let(Currency::valueOf) ?: initialCurrency,
        name = getString("name").orEmpty(),
        amount = getString("amount").orEmpty(),
        iconKey = getString("icon"),
        colorArgb = getLong("color").takeIf { it != 0L },
        note = getString("note").orEmpty(),
        excludeFromTotal = getBoolean("excluded"),
    )

internal data class AccountFormState(
    val draft: AccountDraft,
    val error: AccountFormError? = null,
    val saving: Boolean = false,
    val saved: Boolean = false,
)

internal class AccountFormViewModel(
    private val repository: TrackerRepository,
    private val savedState: SavedStateHandle,
    currency: Currency,
    source: AccountEntity?,
) : ViewModel() {
    val isNew = source == null
    val canChangeCurrency = source?.canChangeCurrency ?: true
    private val initialCurrency =
        savedState.get<String>("initialCurrency")?.let(Currency::valueOf)
            ?: currency.also { savedState["initialCurrency"] = it.name }
    private val id =
        source?.id
            ?: savedState.get<String>("accountId")
            ?: UUID.randomUUID().toString().also { savedState["accountId"] = it }
    private val initialBalance =
        savedState.get<Long>("initialBalance")
            ?: source?.balanceMinor?.also { savedState["initialBalance"] = it }
    private val initialDraft =
        source?.let {
            AccountDraft(
                currency = initialCurrency,
                name = it.name,
                amount = editableMinorAmount(it.balanceMinor, initialCurrency),
                iconKey = it.iconKey,
                colorArgb = it.colorArgb,
                note = it.note,
                excludeFromTotal = it.excludeFromTotal,
            )
        } ?: AccountDraft(currency = initialCurrency)
    private val mutableState =
        MutableStateFlow(
            AccountFormState(
                savedState.get<Bundle>("draft")?.toAccountDraft(initialCurrency) ?: initialDraft
            )
        )
    val state = mutableState.asStateFlow()

    fun changeDraft(change: (AccountDraft) -> AccountDraft) {
        val current = state.value
        if (current.saving || current.saved) return
        val draft = change(current.draft)
        savedState["draft"] = draft.toBundle()
        mutableState.value = AccountFormState(draft)
    }

    fun save() {
        val current = state.value
        if (current.saving || current.saved) return
        val draft = current.draft
        val amount = parseOpeningBalance(draft.amount, draft.currency)
        val error =
            when {
                draft.name.isBlank() -> AccountFormError.NAME
                draft.iconKey == null -> AccountFormError.ICON
                draft.colorArgb == null -> AccountFormError.COLOR
                amount == null -> AccountFormError.AMOUNT
                else -> null
            }
        if (error != null) {
            mutableState.value = current.copy(error = error)
            return
        }

        mutableState.value = current.copy(saving = true, error = null)
        val details =
            AccountDetails(
                name = draft.name.trim(),
                balanceMinor = checkNotNull(amount),
                iconKey = checkNotNull(draft.iconKey),
                colorArgb = checkNotNull(draft.colorArgb),
                note = draft.note,
                excludeFromTotal = draft.excludeFromTotal,
                currency = draft.currency,
            )
        viewModelScope.launch {
            mutableState.value =
                try {
                    repository.saveAccount(
                        id,
                        isNew,
                        details,
                        updateBalance = amount != initialBalance,
                        expectedCurrency = initialCurrency,
                    )
                    current.copy(saved = true, error = null)
                } catch (_: AccountCurrencyLockedException) {
                    current.copy(error = AccountFormError.CURRENCY)
                } catch (_: ArithmeticException) {
                    current.copy(error = AccountFormError.AMOUNT)
                } catch (_: SQLiteException) {
                    current.copy(error = AccountFormError.SAVE)
                } catch (_: IllegalStateException) {
                    current.copy(error = AccountFormError.SAVE)
                }
        }
    }
}
