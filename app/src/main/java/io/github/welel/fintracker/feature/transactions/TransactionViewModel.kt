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
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.TRANSACTION_COMMENT_LIMIT
import io.github.welel.fintracker.domain.TransactionError
import io.github.welel.fintracker.domain.TransactionValidation
import io.github.welel.fintracker.domain.currentDate
import io.github.welel.fintracker.domain.sanitizeTransactionAmount
import io.github.welel.fintracker.domain.validateTransaction
import java.math.BigDecimal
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

internal data class TransactionUiState(
    val type: String,
    val bookingDate: LocalDate,
    val accountId: String? = null,
    val amount: String = "",
    val categoryId: String? = null,
    val comment: String = "",
    val tagIds: Set<String> = emptySet(),
    val error: TransactionError? = null,
    val confirmExit: Boolean = false,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
)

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
                    BigDecimal.valueOf(
                            transaction.amountMinor,
                            checkNotNull(sourceCurrency).minorDigits,
                        )
                        .stripTrailingZeros()
                        .toPlainString(),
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
        showTags: Boolean,
        showComment: Boolean,
    ) {
        val draft = mutableState.value
        if (draft.isSaving || draft.isSaved) return
        val account = accounts.firstOrNull { it.id == draft.accountId }
        val category = categories.firstOrNull { it.id == draft.categoryId && it.type == draft.type }
        val currency = account?.let { Currency.valueOf(it.currencyCode) } ?: defaultCurrency
        val validation =
            validateTransaction(draft.amount, currency, account != null, category != null)
        val amountMinor =
            when (validation) {
                is TransactionValidation.Valid -> validation.amountMinor
                is TransactionValidation.Invalid -> {
                    mutableState.update { it.copy(error = validation.error) }
                    return
                }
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
        val draft = transform(previous).copy(error = null)
        savedState["type"] = draft.type
        savedState["bookingDate"] = draft.bookingDate.toEpochDay()
        savedState["amount"] = draft.amount
        savedState["accountId"] = draft.accountId
        savedState["categoryId"] = draft.categoryId
        savedState["comment"] = draft.comment
        savedState["tagIds"] = ArrayList(draft.tagIds)
        mutableState.value = draft
    }
}

internal data class TagSaveState(val saving: Boolean = false, val error: Int? = null)
