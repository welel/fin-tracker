package io.github.welel.fintracker.feature.accounts

import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.TrackerRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class AccountDeletionState(
    val account: AccountEntity? = null,
    val busy: Boolean = false,
    val failed: Boolean = false,
    val done: Boolean = false,
)

internal class AccountDeletionViewModel(private val repository: TrackerRepository) : ViewModel() {
    private val mutableState = MutableStateFlow<AccountDeletionState?>(null)
    val state = mutableState.asStateFlow()

    fun open(id: String) {
        if (mutableState.value != null) return
        submit {
            val account = repository.getAccount(id)?.takeUnless { it.deleted }
            AccountDeletionState(account, failed = account == null)
        }
    }

    fun confirm() {
        val account = mutableState.value?.takeUnless { it.busy }?.account ?: return
        submit {
            val deleted = repository.deleteAccount(account.id)
            AccountDeletionState(failed = !deleted, done = deleted)
        }
    }

    fun dismiss() {
        if (mutableState.value?.busy != true) mutableState.value = null
    }

    private fun submit(action: suspend () -> AccountDeletionState) {
        mutableState.value = (mutableState.value ?: AccountDeletionState()).copy(busy = true)
        viewModelScope.launch {
            mutableState.value =
                try {
                    action()
                } catch (_: SQLiteException) {
                    AccountDeletionState(failed = true)
                }
        }
    }
}
