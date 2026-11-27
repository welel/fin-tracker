package io.github.welel.fintracker.feature.transactions

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.TRANSACTION_COMMENT_LIMIT
import io.github.welel.fintracker.domain.TransactionError
import io.github.welel.fintracker.domain.TransactionValidation
import io.github.welel.fintracker.domain.currentDate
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

internal const val TRANSACTION_TYPE_ARGUMENT = "initialType"

internal data class TransactionUiState(
    val type: String,
    val bookingDate: LocalDate,
    val accountId: String? = MAIN_ACCOUNT_ID,
    val amount: String = "",
    val categoryId: String? = null,
    val comment: String = "",
    val error: TransactionError? = null,
    val confirmExit: Boolean = false,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
)

internal class TransactionViewModel(
    private val repository: TrackerRepository,
    private val savedState: SavedStateHandle,
    clock: Clock = Clock.systemUTC(),
    zone: ZoneId = ZoneId.systemDefault(),
) : ViewModel() {
    private val id =
        savedState.get<String>("id") ?: UUID.randomUUID().toString().also { savedState["id"] = it }
    val today: LocalDate = currentDate(clock, zone)
    private val initialDate =
        savedState.get<Long>("initialDate")?.let(LocalDate::ofEpochDay)
            ?: today.also { savedState["initialDate"] = it.toEpochDay() }
    private val initial =
        TransactionUiState(
            type = checkNotNull(savedState[TRANSACTION_TYPE_ARGUMENT]),
            bookingDate = initialDate,
        )
    private val mutableState =
        MutableStateFlow(
            initial.copy(
                type = savedState["type"] ?: initial.type,
                bookingDate =
                    savedState.get<Long>("bookingDate")?.let(LocalDate::ofEpochDay) ?: initialDate,
                amount = savedState["amount"] ?: "",
                accountId =
                    if (savedState.contains("accountId")) savedState["accountId"]
                    else initial.accountId,
                categoryId = savedState["categoryId"],
                comment = savedState["comment"] ?: "",
            )
        )
    val state = mutableState.asStateFlow()

    fun selectType(type: String) {
        if (mutableState.value.type != type) changeDraft { it.copy(type = type, categoryId = null) }
    }

    fun changeAmount(amount: String) = changeDraft {
        it.copy(amount = sanitizeTransactionAmount(amount))
    }

    fun applyCalculatedAmount(amount: String) = changeDraft { it.copy(amount = amount) }

    fun selectAccount(id: String?) = changeDraft { it.copy(accountId = id) }

    fun selectCategory(category: CategoryEntity) {
        if (category.type == mutableState.value.type)
            changeDraft { it.copy(categoryId = category.id) }
    }

    fun selectDate(date: LocalDate) = changeDraft { it.copy(bookingDate = date) }

    fun changeComment(comment: String) = changeDraft {
        it.copy(comment = comment.take(TRANSACTION_COMMENT_LIMIT))
    }

    fun requestExit(onExit: () -> Unit) {
        val draft = mutableState.value
        if (draft.isSaving || draft.isSaved) return
        if (
            draft.type == initial.type &&
                draft.amount.isEmpty() &&
                draft.accountId == initial.accountId &&
                draft.categoryId == null &&
                draft.bookingDate == initial.bookingDate &&
                draft.comment.isEmpty()
        ) {
            onExit()
        } else {
            mutableState.update { it.copy(confirmExit = true) }
        }
    }

    fun keepEditing() {
        mutableState.update { it.copy(confirmExit = false) }
    }

    fun add(
        accounts: List<AccountEntity>,
        categories: List<CategoryEntity>,
        defaultCurrency: Currency,
    ) {
        val draft = mutableState.value
        if (draft.isSaving || draft.isSaved) return
        val account = accounts.firstOrNull { it.id == draft.accountId }
        val category = categories.firstOrNull { it.id == draft.categoryId && it.type == draft.type }
        val currency = account?.let { Currency.valueOf(it.currencyCode) } ?: defaultCurrency
        val validation =
            validateTransaction(draft.amount, currency, account != null, category != null)
        if (validation is TransactionValidation.Invalid) {
            mutableState.update { it.copy(error = validation.error) }
            return
        }

        mutableState.update { it.copy(isSaving = true, error = null) }
        viewModelScope.launch {
            try {
                repository.addTransaction(
                    id = id,
                    type = draft.type,
                    accountId = checkNotNull(account).id,
                    categoryId = checkNotNull(category).id,
                    amountMinor = (validation as TransactionValidation.Valid).amountMinor,
                    bookingDate = draft.bookingDate,
                    comment = draft.comment,
                )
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
        val draft = transform(previous).copy(error = null)
        savedState["type"] = draft.type
        savedState["bookingDate"] = draft.bookingDate.toEpochDay()
        savedState["amount"] = draft.amount
        savedState["accountId"] = draft.accountId
        savedState["categoryId"] = draft.categoryId
        savedState["comment"] = draft.comment
        mutableState.value = draft
    }
}
