package io.github.welel.fintracker.feature.transactions

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.data.TagNameException
import io.github.welel.fintracker.data.TaggedTransaction
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.currency
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.ExchangeRates
import io.github.welel.fintracker.domain.Money
import io.github.welel.fintracker.domain.TRANSACTION_COMMENT_LIMIT
import io.github.welel.fintracker.domain.TransactionError
import io.github.welel.fintracker.domain.TransactionValidation
import io.github.welel.fintracker.domain.currentDate
import io.github.welel.fintracker.domain.editableMinorAmount
import io.github.welel.fintracker.domain.parseTransferAmount
import io.github.welel.fintracker.domain.quotedTransferAmount
import io.github.welel.fintracker.domain.sanitizeTransactionAmount
import io.github.welel.fintracker.domain.validateTransaction
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal enum class TransactionFormMode(val title: Int, val submit: Int) {
    ADD(R.string.transaction_title, R.string.transaction_add),
    EDIT(R.string.transaction_edit, R.string.save),
    COPY(R.string.transaction_title, R.string.transaction_add),
}

internal enum class TransactionAmountSide {
    OPERATION,
    ACCOUNT,
}

internal data class TransactionUiState(
    val type: String,
    val bookingDate: LocalDate,
    val accountId: String? = null,
    val amount: String = "",
    val operationCurrency: Currency? = null,
    val manualAccountAmount: String? = null,
    val manualAccountCurrency: Currency? = null,
    val categoryId: String? = null,
    val comment: String = "",
    val tagIds: Set<String> = emptySet(),
    val error: TransactionError? = null,
    val confirmExit: Boolean = false,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
) {
    fun amountCurrency(accountCurrency: Currency): Currency = operationCurrency ?: accountCurrency

    fun accountAmount(accountCurrency: Currency, rates: ExchangeRates?): String =
        manualAccountAmount?.takeIf { manualAccountCurrency == accountCurrency }
            ?: quoteAccountAmount(accountCurrency, rates).orEmpty()

    fun quoteAccountAmount(accountCurrency: Currency, rates: ExchangeRates?): String? {
        val currency = amountCurrency(accountCurrency)
        return rates.quotedTransferAmount(
            parseTransferAmount(amount, currency)?.toBigInteger(),
            currency,
            accountCurrency,
        )
    }

    fun quoteOperationAmount(accountCurrency: Currency, rates: ExchangeRates?): String? =
        rates.quotedTransferAmount(
            parseTransferAmount(accountAmount(accountCurrency, rates), accountCurrency)
                ?.toBigInteger(),
            accountCurrency,
            amountCurrency(accountCurrency),
        )
}

internal class TransactionViewModel(
    private val repository: TrackerRepository,
    private val savedState: SavedStateHandle,
    val mode: TransactionFormMode,
    initialType: String,
    initialAccountId: String?,
    source: TaggedTransaction? = null,
    sourceCurrency: Currency? = null,
    clock: Clock = Clock.systemUTC(),
    zone: ZoneId = ZoneId.systemDefault(),
) : ViewModel() {
    private val id =
        if (mode == TransactionFormMode.EDIT) checkNotNull(source).transaction.id
        else
            savedState.get<String>("id")
                ?: UUID.randomUUID().toString().also { savedState["id"] = it }
    val today: LocalDate = currentDate(clock, zone)
    private val initialDate =
        savedState.get<Long>("initialDate")?.let(LocalDate::ofEpochDay)
            ?: today.also { savedState["initialDate"] = it.toEpochDay() }
    private val initial =
        source?.let { (transaction, tags) ->
            TransactionUiState(
                type = transaction.type,
                bookingDate = LocalDate.ofEpochDay(transaction.bookingEpochDay),
                accountId = transaction.accountId,
                amount =
                    transaction.operation?.let { editableMinorAmount(it.amountMinor, it.currency) }
                        ?: editableMinorAmount(
                            transaction.amountMinor,
                            checkNotNull(sourceCurrency),
                        ),
                operationCurrency = transaction.operation?.currency,
                manualAccountAmount =
                    transaction.operation?.let {
                        editableMinorAmount(transaction.amountMinor, checkNotNull(sourceCurrency))
                    },
                manualAccountCurrency = sourceCurrency.takeIf { transaction.operation != null },
                categoryId = transaction.categoryId,
                comment = transaction.comment,
                tagIds = tags.map { it.id }.toSet(),
            )
        }
            ?: TransactionUiState(
                type = initialType,
                bookingDate = initialDate,
                accountId = initialAccountId,
            )
    private val mutableState =
        MutableStateFlow(
            initial.copy(
                type = savedState["type"] ?: initial.type,
                bookingDate =
                    savedState.get<Long>("bookingDate")?.let(LocalDate::ofEpochDay)
                        ?: initial.bookingDate,
                amount = savedState["amount"] ?: initial.amount,
                operationCurrency =
                    savedState.currency("operationCurrency", initial.operationCurrency),
                manualAccountAmount =
                    if (savedState.contains("manualAccountAmount"))
                        savedState["manualAccountAmount"]
                    else initial.manualAccountAmount,
                manualAccountCurrency =
                    savedState.currency("manualAccountCurrency", initial.manualAccountCurrency),
                accountId =
                    if (savedState.contains("accountId")) savedState["accountId"]
                    else initial.accountId,
                categoryId =
                    if (savedState.contains("categoryId")) savedState["categoryId"]
                    else initial.categoryId,
                comment = savedState["comment"] ?: initial.comment,
                tagIds = savedState.get<ArrayList<String>>("tagIds")?.toSet() ?: initial.tagIds,
            )
        )
    val state = mutableState.asStateFlow()

    fun selectType(type: String) {
        if (mutableState.value.type != type) changeDraft { it.copy(type = type, categoryId = null) }
    }

    fun changeAmount(side: TransactionAmountSide, amount: String, accountCurrency: Currency) =
        applyCalculatedAmount(side, sanitizeTransactionAmount(amount), accountCurrency)

    fun applyCalculatedAmount(
        side: TransactionAmountSide,
        amount: String,
        accountCurrency: Currency,
    ) = changeDraft {
        when (side) {
            TransactionAmountSide.OPERATION -> it.copy(amount = amount)
            TransactionAmountSide.ACCOUNT ->
                it.copy(manualAccountAmount = amount, manualAccountCurrency = accountCurrency)
        }
    }

    fun recalculate(side: TransactionAmountSide, accountCurrency: Currency, rates: ExchangeRates?) =
        changeDraft { draft ->
            when (side) {
                TransactionAmountSide.OPERATION ->
                    draft.quoteOperationAmount(accountCurrency, rates)?.let {
                        draft.copy(
                            amount = it,
                            manualAccountAmount = draft.accountAmount(accountCurrency, rates),
                            manualAccountCurrency = accountCurrency,
                        )
                    } ?: draft
                TransactionAmountSide.ACCOUNT ->
                    draft.quoteAccountAmount(accountCurrency, rates)?.let {
                        draft.copy(
                            manualAccountAmount = it,
                            manualAccountCurrency = accountCurrency,
                        )
                    } ?: draft
            }
        }

    fun selectCurrency(currency: Currency, accountCurrency: Currency) = changeDraft {
        if (currency == it.amountCurrency(accountCurrency)) it
        else
            it.copy(
                operationCurrency = currency.takeUnless { it == accountCurrency },
                manualAccountAmount = null,
                manualAccountCurrency = null,
            )
    }

    fun selectAccount(id: String?, previousCurrency: Currency, newCurrency: Currency) =
        changeDraft {
            val next = it.copy(accountId = id)
            if (previousCurrency == newCurrency) next
            else next.copy(manualAccountAmount = null, manualAccountCurrency = null)
        }

    fun discardMismatchedAccountAmount(currency: Currency) {
        if (state.value.manualAccountCurrency?.let { it != currency } == true) {
            changeDraft { it.copy(manualAccountAmount = null, manualAccountCurrency = null) }
        }
    }

    fun selectCategory(category: CategoryEntity) {
        if (category.type == mutableState.value.type)
            changeDraft { it.copy(categoryId = category.id) }
    }

    fun selectDate(date: LocalDate) = changeDraft { it.copy(bookingDate = date) }

    fun changeComment(comment: String) = changeDraft {
        it.copy(comment = comment.take(TRANSACTION_COMMENT_LIMIT))
    }

    private val mutableTagSave = MutableStateFlow(TagSaveState())
    val tagSave = mutableTagSave.asStateFlow()

    fun toggleTag(id: String) = changeDraft {
        it.copy(tagIds = if (id in it.tagIds) it.tagIds - id else it.tagIds + id)
    }

    fun clearTagError() {
        mutableTagSave.update { it.copy(error = null) }
    }

    fun createTag(name: String, onSaved: () -> Unit) =
        saveTag(onSaved) {
            val tag = repository.createTag(name)
            changeDraft { it.copy(tagIds = it.tagIds + tag.id) }
        }

    fun renameTag(id: String, name: String, onSaved: () -> Unit) =
        saveTag(onSaved) { repository.renameTag(id, name) }

    fun deleteTag(id: String, onSaved: () -> Unit) = saveTag(onSaved) { repository.deleteTag(id) }

    private fun saveTag(onSaved: () -> Unit, save: suspend () -> Unit) {
        if (mutableTagSave.value.saving) return
        mutableTagSave.value = TagSaveState(saving = true)
        viewModelScope.launch {
            try {
                save()
                onSaved()
                mutableTagSave.value = TagSaveState()
            } catch (error: CancellationException) {
                throw error
            } catch (error: TagNameException) {
                mutableTagSave.value =
                    TagSaveState(
                        error =
                            if (error.duplicate) R.string.tag_name_duplicate
                            else R.string.tag_name_required
                    )
            } catch (error: Exception) {
                Log.e("TransactionViewModel", "Could not save tag", error)
                mutableTagSave.value = TagSaveState(error = R.string.tag_save_failed)
            }
        }
    }

    fun requestExit(onExit: () -> Unit) {
        val draft = mutableState.value
        if (draft.isSaving || draft.isSaved) return
        if (
            mode != TransactionFormMode.COPY &&
                draft.copy(error = null, confirmExit = false) == initial
        ) {
            onExit()
        } else {
            mutableState.update { it.copy(confirmExit = true) }
        }
    }

    fun keepEditing() {
        mutableState.update { it.copy(confirmExit = false) }
    }

    fun save(
        accounts: List<AccountEntity>,
        categories: List<CategoryEntity>,
        defaultCurrency: Currency,
        rates: ExchangeRates?,
        showTags: Boolean,
        showComment: Boolean,
    ) {
        val draft = mutableState.value
        if (draft.isSaving || draft.isSaved) return
        val account = accounts.firstOrNull { it.id == draft.accountId }
        val category = categories.firstOrNull { it.id == draft.categoryId && it.type == draft.type }
        val currency = account?.currency ?: defaultCurrency
        val operationCurrency = draft.amountCurrency(currency)
        val validation =
            validateTransaction(draft.amount, operationCurrency, account != null, category != null)
        val enteredAmountMinor =
            when (validation) {
                is TransactionValidation.Valid -> validation.amountMinor
                is TransactionValidation.Invalid -> {
                    mutableState.update { it.copy(error = validation.error) }
                    return
                }
            }
        val operation =
            Money(enteredAmountMinor, operationCurrency).takeIf { operationCurrency != currency }
        val amountMinor =
            if (operation == null) enteredAmountMinor
            else parseTransferAmount(draft.accountAmount(currency, rates), currency)
        if (amountMinor == null) {
            mutableState.update { it.copy(error = TransactionError.INVALID_ACCOUNT_AMOUNT) }
            return
        }
        val accountId = checkNotNull(account).id
        val categoryId = checkNotNull(category).id

        mutableState.update { it.copy(isSaving = true, error = null) }
        viewModelScope.launch {
            try {
                if (mode == TransactionFormMode.EDIT) {
                    repository.updateTransaction(
                        id,
                        draft.type,
                        accountId,
                        categoryId,
                        amountMinor,
                        draft.bookingDate,
                        draft.comment.takeIf { showComment },
                        draft.tagIds.takeIf { showTags },
                        expectedCurrency = currency,
                        operation = operation,
                    )
                } else {
                    repository.addTransaction(
                        id,
                        draft.type,
                        accountId,
                        categoryId,
                        amountMinor,
                        draft.bookingDate,
                        if (showComment || mode == TransactionFormMode.COPY) draft.comment else "",
                        if (showTags || mode == TransactionFormMode.COPY) draft.tagIds
                        else emptySet(),
                        expectedCurrency = currency,
                        operation = operation,
                    )
                }
                mutableState.update { it.copy(isSaved = true) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e("TransactionViewModel", "Could not save transaction", error)
                mutableState.update { it.copy(error = TransactionError.SAVE_FAILED) }
            } finally {
                mutableState.update { it.copy(isSaving = false) }
            }
        }
    }

    private fun changeDraft(transform: (TransactionUiState) -> TransactionUiState) {
        val previous = mutableState.value
        if (previous.isSaving || previous.isSaved) return
        val changed = transform(previous)
        if (changed == previous) return
        val draft = changed.copy(error = null)
        savedState["type"] = draft.type
        savedState["bookingDate"] = draft.bookingDate.toEpochDay()
        savedState["amount"] = draft.amount
        savedState["operationCurrency"] = draft.operationCurrency?.name
        savedState["manualAccountAmount"] = draft.manualAccountAmount
        savedState["manualAccountCurrency"] = draft.manualAccountCurrency?.name
        savedState["accountId"] = draft.accountId
        savedState["categoryId"] = draft.categoryId
        savedState["comment"] = draft.comment
        savedState["tagIds"] = ArrayList(draft.tagIds)
        mutableState.value = draft
    }
}

private fun SavedStateHandle.currency(key: String, initial: Currency?): Currency? =
    if (contains(key)) get<String>(key)?.let(Currency::valueOf) else initial

internal data class TagSaveState(val saving: Boolean = false, val error: Int? = null)
