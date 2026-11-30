package io.github.welel.fintracker.feature.accounts

import android.database.sqlite.SQLiteException
import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.TransferEntity
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.TRANSACTION_COMMENT_LIMIT
import io.github.welel.fintracker.domain.currentDate
import io.github.welel.fintracker.domain.editableMinorAmount
import io.github.welel.fintracker.domain.parseOpeningBalance
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class TransferDraft(
    val date: LocalDate,
    val fromAccountId: String? = null,
    val toAccountId: String? = null,
    val amount: String = "",
    val comment: String = "",
) {
    fun amountMinor(currency: Currency): Long? =
        parseOpeningBalance(amount, currency)?.takeIf { it > 0 }

    fun toBundle() =
        bundleOf(
            "date" to date.toEpochDay(),
            "from" to fromAccountId,
            "to" to toAccountId,
            "amount" to amount,
            "comment" to comment,
        )
}

private fun Bundle.toTransferDraft() =
    TransferDraft(
        date = LocalDate.ofEpochDay(getLong("date")),
        fromAccountId = getString("from"),
        toAccountId = getString("to"),
        amount = getString("amount").orEmpty(),
        comment = getString("comment").orEmpty(),
    )

internal data class TransferFormState(
    val draft: TransferDraft,
    val confirmExit: Boolean = false,
    val saving: Boolean = false,
    val saved: Boolean = false,
    val saveFailed: Boolean = false,
) {
    val editable: Boolean
        get() = !saving && !saved
}

internal class TransferFormViewModel(
    private val repository: TrackerRepository,
    private val savedState: SavedStateHandle,
    val currency: Currency,
    original: TransferEntity? = null,
    val editing: Boolean = false,
    clock: Clock = Clock.systemUTC(),
    zone: ZoneId = ZoneId.systemDefault(),
) : ViewModel() {
    private val id =
        original?.id?.takeIf { editing }
            ?: savedState.get<String>("draftTransferId")
            ?: UUID.randomUUID().toString().also { savedState["draftTransferId"] = it }
    val originalForEdit = original?.takeIf { editing }
    private val initialDraft =
        savedState.get<Bundle>("initialDraft")?.toTransferDraft()
            ?: (original?.let {
                    TransferDraft(
                        LocalDate.ofEpochDay(it.bookingEpochDay),
                        it.fromAccountId,
                        it.toAccountId,
                        editableMinorAmount(it.fromAmountMinor, currency),
                        it.comment,
                    )
                } ?: TransferDraft(currentDate(clock, zone)))
                .also { savedState["initialDraft"] = it.toBundle() }
    private val mutableState =
        MutableStateFlow(
            TransferFormState(savedState.get<Bundle>("draft")?.toTransferDraft() ?: initialDraft)
        )
    val state = mutableState.asStateFlow()

    fun changeDraft(change: (TransferDraft) -> TransferDraft) {
        val current = state.value
        if (!current.editable) return
        val draft = change(current.draft)
        savedState["draft"] = draft.toBundle()
        mutableState.value = current.copy(draft = draft, saveFailed = false)
    }

    fun selectSource(account: AccountEntity, recipient: AccountEntity?) {
        changeDraft {
            it.copy(
                fromAccountId = account.id,
                toAccountId =
                    recipient
                        ?.takeIf { it.id != account.id && it.currencyCode == account.currencyCode }
                        ?.id,
            )
        }
    }

    fun changeComment(comment: String) {
        changeDraft { it.copy(comment = comment.take(TRANSACTION_COMMENT_LIMIT)) }
    }

    fun requestExit(onExit: () -> Unit) {
        val current = state.value
        if (!current.editable) return
        if (current.draft == initialDraft) onExit()
        else mutableState.value = current.copy(confirmExit = true)
    }

    fun keepEditing() {
        mutableState.value = state.value.copy(confirmExit = false)
    }

    fun save(currency: Currency) {
        val current = state.value
        if (!current.editable) return
        val draft = current.draft
        val fromId = draft.fromAccountId ?: return
        val toId = draft.toAccountId ?: return
        val amountMinor = draft.amountMinor(currency) ?: return
        if (fromId == toId) return

        val transfer =
            TransferEntity(
                id = id,
                fromAccountId = fromId,
                toAccountId = toId,
                fromAmountMinor = amountMinor,
                toAmountMinor = amountMinor,
                bookingEpochDay = draft.date.toEpochDay(),
                comment = draft.comment.trim(),
            )
        mutableState.value = current.copy(saving = true, saveFailed = false)
        viewModelScope.launch {
            val saved =
                try {
                    if (editing) repository.updateTransfer(transfer, currency)
                    else repository.saveTransfer(transfer, currency)
                } catch (_: SQLiteException) {
                    false
                } catch (_: ArithmeticException) {
                    false
                }
            mutableState.value = current.copy(saved = saved, saveFailed = !saved)
        }
    }
}
