package io.github.welel.fintracker.feature.accounts

import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.welel.fintracker.data.AccountDeletionPreview
import io.github.welel.fintracker.data.TrackerRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class AccountDeletionStep {
    START,
    HISTORY,
    BALANCE,
    RECIPIENT,
    CONFIRM_TRANSFER,
    FAILED,
    DONE,
}

internal data class AccountDeletionState(
    val step: AccountDeletionStep,
    val preview: AccountDeletionPreview? = null,
    val recipientId: String? = null,
    val busy: Boolean = false,
)

internal class AccountDeletionViewModel(private val repository: TrackerRepository) : ViewModel() {
    private val mutableState = MutableStateFlow<AccountDeletionState?>(null)
    val state = mutableState.asStateFlow()

    fun open(id: String) {
        if (state.value != null) return
        val starting = AccountDeletionState(AccountDeletionStep.START)
        runOperation(starting) {
            starting.copy(preview = checkNotNull(repository.previewAccountDeletion(id)))
        }
    }

    fun close() {
        if (state.value?.busy != true) mutableState.value = null
    }

    fun confirmAccount() {
        val current = state.value ?: return
        val preview = current.preview ?: return
        if (current.busy) return
        if (preview.hasHistory) {
            mutableState.value = current.copy(step = AccountDeletionStep.HISTORY)
        } else {
            runOperation(current) {
                val full =
                    checkNotNull(repository.previewAccountDeletion(preview.account.id, false))
                check(!full.hasHistory)
                afterHistory(full)
            }
        }
    }

    fun selectHistory(keepHistory: Boolean) {
        val current = state.value ?: return
        val preview = current.preview ?: return
        if (current.busy || preview.keepHistory == keepHistory) return
        runOperation(current) {
            current.copy(
                preview =
                    checkNotNull(repository.previewAccountDeletion(preview.account.id, keepHistory))
            )
        }
    }

    fun confirmHistory() {
        val current = state.value ?: return
        val preview = current.preview ?: return
        runOperation(current) { afterHistory(preview) }
    }

    private suspend fun afterHistory(preview: AccountDeletionPreview): AccountDeletionState =
        if (preview.account.balanceMinor == 0L) save(preview, null)
        else AccountDeletionState(AccountDeletionStep.BALANCE, preview)

    fun selectRecipient() {
        val current = state.value ?: return
        if (!current.busy) mutableState.value = current.copy(step = AccountDeletionStep.RECIPIENT)
    }

    fun confirmRecipient(id: String) {
        val current = state.value ?: return
        if (!current.busy) {
            mutableState.value =
                current.copy(step = AccountDeletionStep.CONFIRM_TRANSFER, recipientId = id)
        }
    }

    fun delete(transfer: Boolean, creditMinor: Long? = null) {
        val current = state.value ?: return
        val preview = current.preview ?: return
        runOperation(current) {
            save(preview, if (transfer) checkNotNull(current.recipientId) else null, creditMinor)
        }
    }

    private suspend fun save(
        preview: AccountDeletionPreview,
        recipientId: String?,
        creditMinor: Long? = null,
    ): AccountDeletionState {
        check(repository.deleteAccount(preview, recipientId, creditMinor))
        return AccountDeletionState(AccountDeletionStep.DONE)
    }

    private fun runOperation(
        current: AccountDeletionState,
        operation: suspend () -> AccountDeletionState,
    ) {
        if (current.busy) return
        mutableState.value = current.copy(busy = true)
        viewModelScope.launch {
            mutableState.value =
                try {
                    operation()
                } catch (_: ArithmeticException) {
                    AccountDeletionState(AccountDeletionStep.FAILED)
                } catch (_: SQLiteException) {
                    AccountDeletionState(AccountDeletionStep.FAILED)
                } catch (_: IllegalStateException) {
                    AccountDeletionState(AccountDeletionStep.FAILED)
                }
        }
    }
}
