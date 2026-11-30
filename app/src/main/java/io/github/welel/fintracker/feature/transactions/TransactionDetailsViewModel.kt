package io.github.welel.fintracker.feature.transactions

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.welel.fintracker.data.TaggedTransaction
import io.github.welel.fintracker.data.TrackerRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal enum class TransactionDeletion {
    IDLE,
    DELETING,
    DELETED,
    FAILED,
}

internal data class TransactionDetails(val record: TaggedTransaction?)

internal class TransactionDetailsViewModel(
    private val repository: TrackerRepository,
    private val transactionId: String,
) : ViewModel() {
    val details = repository.observeTransaction(transactionId).map(::TransactionDetails)
    private val mutableDeletion = MutableStateFlow(TransactionDeletion.IDLE)
    val deletion = mutableDeletion.asStateFlow()

    fun delete() {
        if (
            mutableDeletion.value == TransactionDeletion.DELETING ||
                mutableDeletion.value == TransactionDeletion.DELETED
        )
            return
        mutableDeletion.value = TransactionDeletion.DELETING
        viewModelScope.launch {
            try {
                repository.deleteTransaction(transactionId)
                mutableDeletion.value = TransactionDeletion.DELETED
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e("TransactionDetails", "Could not delete transaction", error)
                mutableDeletion.value = TransactionDeletion.FAILED
            }
        }
    }
}
