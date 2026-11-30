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
import io.github.welel.fintracker.data.TransferHistoryEntry
import io.github.welel.fintracker.data.currency
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.ExchangeRates
import io.github.welel.fintracker.domain.TRANSACTION_COMMENT_LIMIT
import io.github.welel.fintracker.domain.currentDate
import io.github.welel.fintracker.domain.editableMinorAmount
import io.github.welel.fintracker.domain.parseTransferAmount
import io.github.welel.fintracker.domain.quotedTransferAmount
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class TransferSide {
    SOURCE,
    RECIPIENT,
}

internal data class TransferDraft(
    val date: LocalDate,
    val fromAccountId: String? = null,
    val toAccountId: String? = null,
    val fromCurrency: Currency? = null,
    val toCurrency: Currency? = null,
    val amount: String = "",
    val manualCredit: String? = null,
    val comment: String = "",
) {
    val isCrossCurrency: Boolean
        get() = fromCurrency != null && toCurrency != null && fromCurrency != toCurrency

    fun credit(rates: ExchangeRates?): String = manualCredit ?: quoteCredit(rates).orEmpty()

    fun quoteCredit(rates: ExchangeRates?): String? {
        val from = fromCurrency ?: return null
        val to = toCurrency ?: return null
        return rates.quotedTransferAmount(
            parseTransferAmount(amount, from)?.toBigInteger(),
            from,
            to,
        )
    }

    fun quoteDebit(rates: ExchangeRates?): String? {
        val from = fromCurrency ?: return null
        val to = toCurrency ?: return null
        return rates.quotedTransferAmount(
            parseTransferAmount(credit(rates), to)?.toBigInteger(),
            to,
            from,
        )
    }

    fun toBundle() =
        bundleOf(
            "date" to date.toEpochDay(),
            "from" to fromAccountId,
            "to" to toAccountId,
            "fromCurrency" to fromCurrency?.name,
            "toCurrency" to toCurrency?.name,
            "amount" to amount,
            "manualCredit" to manualCredit,
            "comment" to comment,
        )
}

private fun Bundle.toTransferDraft() =
    TransferDraft(
        date = LocalDate.ofEpochDay(getLong("date")),
        fromAccountId = getString("from"),
        toAccountId = getString("to"),
        fromCurrency = getString("fromCurrency")?.let(Currency::valueOf),
        toCurrency = getString("toCurrency")?.let(Currency::valueOf),
        amount = getString("amount").orEmpty(),
        manualCredit = getString("manualCredit"),
        comment = getString("comment").orEmpty(),
    )

internal data class TransferFormState(
    val draft: TransferDraft,
    val pendingPair: TransferDraft? = null,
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
    private val defaultCurrency: Currency,
    original: TransferHistoryEntry? = null,
    private val editing: Boolean = false,
    clock: Clock = Clock.systemUTC(),
    zone: ZoneId = ZoneId.systemDefault(),
) : ViewModel() {
    private val id =
        original?.transfer?.id?.takeIf { editing }
            ?: savedState.get<String>("draftTransferId")
            ?: UUID.randomUUID().toString().also { savedState["draftTransferId"] = it }
    val originalForEdit = original?.transfer?.takeIf { editing }
    private val initialDraft =
        savedState.get<Bundle>("initialDraft")?.toTransferDraft()
            ?: (original?.let {
                    val transfer = it.transfer
                    val from = Currency.valueOf(it.fromCurrencyCode)
                    val to = Currency.valueOf(it.toCurrencyCode)
                    TransferDraft(
                        date = LocalDate.ofEpochDay(transfer.bookingEpochDay),
                        fromAccountId = transfer.fromAccountId,
                        toAccountId = transfer.toAccountId,
                        fromCurrency = from,
                        toCurrency = to,
                        amount = editableMinorAmount(transfer.fromAmountMinor, from),
                        manualCredit =
                            if (it.isCrossCurrency) editableMinorAmount(transfer.toAmountMinor, to)
                            else null,
                        comment = transfer.comment,
                    )
                } ?: TransferDraft(currentDate(clock, zone)))
                .also { savedState["initialDraft"] = it.toBundle() }
    private val mutableState =
        MutableStateFlow(
            TransferFormState(
                savedState.get<Bundle>("draft")?.toTransferDraft() ?: initialDraft,
                savedState.get<Bundle>("pendingPair")?.toTransferDraft(),
            )
        )
    val state = mutableState.asStateFlow()

    fun changeDraft(change: (TransferDraft) -> TransferDraft) {
        val current = state.value
        if (!current.editable || current.pendingPair != null) return
        val draft = change(current.draft)
        savedState["draft"] = draft.toBundle()
        mutableState.value = current.copy(draft = draft, saveFailed = false)
    }

    fun changeAmount(side: TransferSide, amount: String) {
        changeDraft {
            when (side) {
                TransferSide.SOURCE -> it.copy(amount = amount)
                TransferSide.RECIPIENT -> it.copy(manualCredit = amount)
            }
        }
    }

    fun recalculate(side: TransferSide, rates: ExchangeRates?) {
        val draft = state.value.draft
        val quote =
            when (side) {
                TransferSide.SOURCE -> draft.quoteDebit(rates)
                TransferSide.RECIPIENT -> draft.quoteCredit(rates)
            }
        if (quote == null) return
        when (side) {
            TransferSide.SOURCE ->
                changeDraft { it.copy(amount = quote, manualCredit = it.credit(rates)) }
            TransferSide.RECIPIENT -> {
                if (draft.manualCredit != null) changeAmount(side, quote)
            }
        }
    }

    fun selectAccount(side: TransferSide, account: AccountEntity) {
        val current = state.value
        if (!current.editable || current.pendingPair != null) return
        val draft = current.draft
        val oldCurrency =
            if (side == TransferSide.SOURCE)
                draft.fromCurrency ?: defaultCurrency.takeIf { draft.amount.isNotBlank() }
            else draft.toCurrency
        val currencyChanged = oldCurrency != null && oldCurrency != account.currency
        val next =
            when (side) {
                TransferSide.SOURCE -> {
                    val clearRecipient = account.id == draft.toAccountId
                    draft.copy(
                        fromAccountId = account.id,
                        fromCurrency = account.currency,
                        toAccountId = draft.toAccountId.takeUnless { clearRecipient },
                        toCurrency = draft.toCurrency.takeUnless { clearRecipient },
                        amount = if (currencyChanged) "" else draft.amount,
                        manualCredit = draft.manualCredit.takeUnless { clearRecipient },
                    )
                }
                TransferSide.RECIPIENT ->
                    draft.copy(
                        toAccountId = account.id,
                        toCurrency = account.currency,
                        manualCredit = draft.manualCredit.takeUnless { currencyChanged },
                    )
            }.let { if (it.isCrossCurrency) it else it.copy(manualCredit = null) }
        if (currencyChanged) {
            savedState["pendingPair"] = next.toBundle()
            mutableState.value = current.copy(pendingPair = next)
        } else {
            changeDraft { next }
        }
    }

    fun resolvePair(confirmed: Boolean) {
        val current = state.value
        val next = current.pendingPair ?: return
        savedState.remove<Bundle>("pendingPair")
        mutableState.value = current.copy(pendingPair = null)
        if (confirmed) changeDraft { next }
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

    fun save(rates: ExchangeRates?) {
        val current = state.value
        if (!current.editable || current.pendingPair != null) return
        val draft = current.draft
        val fromId = draft.fromAccountId ?: return
        val toId = draft.toAccountId ?: return
        val from = draft.fromCurrency ?: return
        val to = draft.toCurrency ?: return
        if (fromId == toId) return
        val debit = parseTransferAmount(draft.amount, from) ?: return
        val credit =
            if (draft.isCrossCurrency) parseTransferAmount(draft.credit(rates), to) ?: return
            else debit

        val transfer =
            TransferEntity(
                id = id,
                fromAccountId = fromId,
                toAccountId = toId,
                fromAmountMinor = debit,
                toAmountMinor = credit,
                bookingEpochDay = draft.date.toEpochDay(),
                comment = draft.comment.trim(),
            )
        mutableState.value = current.copy(saving = true, saveFailed = false)
        viewModelScope.launch {
            val saved =
                try {
                    if (editing) repository.updateTransfer(transfer, from, to)
                    else repository.saveTransfer(transfer, from, to)
                } catch (_: SQLiteException) {
                    false
                } catch (_: ArithmeticException) {
                    false
                }
            mutableState.value = current.copy(saved = saved, saveFailed = !saved)
        }
    }
}
