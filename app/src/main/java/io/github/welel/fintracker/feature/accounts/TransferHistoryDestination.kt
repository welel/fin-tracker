package io.github.welel.fintracker.feature.accounts

import android.database.sqlite.SQLiteException
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.TransferHistoryEntry
import io.github.welel.fintracker.feature.settings.BalanceVisibilityViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal const val TRANSFER_HISTORY = "transfer-history"
private const val TRANSFER_DETAILS = "transfer-details"
private const val TRANSFER_ID = "transferId"

internal fun NavGraphBuilder.transferHistoryDestination(
    repository: TrackerRepository,
    navController: NavHostController,
    onOpenForm: (id: String, editing: Boolean) -> Unit,
    loading: @Composable () -> Unit,
) {
    composable(TRANSFER_HISTORY) {
        val model: BalanceVisibilityViewModel =
            viewModel(
                factory =
                    viewModelFactory { initializer { BalanceVisibilityViewModel(repository) } }
            )
        val history by repository.balanceHistory.collectAsStateWithLifecycle(initialValue = null)
        val transfers by repository.transfers.collectAsStateWithLifecycle(initialValue = null)
        val adjustmentsVisible by model.visible.collectAsStateWithLifecycle(initialValue = null)
        val saveState by model.saveState.collectAsStateWithLifecycle()
        TransferHistoryScreen(
            history,
            transfers,
            adjustmentsVisible,
            saveState,
            onToggleAdjustments = model::setVisible,
            onTransferDetails = { id ->
                navController.navigate("$TRANSFER_DETAILS/${Uri.encode(id)}") {
                    launchSingleTop = true
                }
            },
            onBack = { navController.popBackStack() },
            loading = loading,
        )
    }
    composable(
        route = "$TRANSFER_DETAILS/{$TRANSFER_ID}",
        arguments = listOf(navArgument(TRANSFER_ID) { type = NavType.StringType }),
    ) { entry ->
        val id = requireNotNull(entry.arguments?.getString(TRANSFER_ID))
        val model: TransferDetailsViewModel =
            viewModel(
                factory =
                    viewModelFactory { initializer { TransferDetailsViewModel(repository, id) } }
            )
        val details by model.details.collectAsStateWithLifecycle(initialValue = null)
        val deletion by model.deletion.collectAsStateWithLifecycle()
        val onBack: () -> Unit = {
            if (navController.currentBackStackEntry == entry) navController.popBackStack()
        }
        val missing = details != null && details?.record == null
        BackHandler(enabled = deletion == TransferDeletion.DELETING) {}
        LaunchedEffect(deletion, missing) {
            if (
                deletion == TransferDeletion.DELETED ||
                    (missing && deletion != TransferDeletion.DELETING)
            ) {
                onBack()
            }
        }
        TransferDetailsScreen(
            details?.record,
            deletion,
            onBack = onBack,
            onEdit = { onOpenForm(id, true) },
            onCopy = { onOpenForm(id, false) },
            onDelete = model::delete,
            loading = loading,
        )
    }
}

internal enum class TransferDeletion {
    IDLE,
    DELETING,
    DELETED,
    FAILED,
}

private data class TransferDetails(val record: TransferHistoryEntry?)

private class TransferDetailsViewModel(
    private val repository: TrackerRepository,
    private val id: String,
) : ViewModel() {
    val details = repository.observeTransfer(id).map(::TransferDetails)
    private val mutableDeletion = MutableStateFlow(TransferDeletion.IDLE)
    val deletion = mutableDeletion.asStateFlow()

    fun delete() {
        val status = mutableDeletion.value
        if (status == TransferDeletion.DELETING || status == TransferDeletion.DELETED) return
        mutableDeletion.value = TransferDeletion.DELETING
        viewModelScope.launch {
            val deleted =
                try {
                    repository.deleteTransfer(id)
                } catch (_: SQLiteException) {
                    false
                } catch (_: ArithmeticException) {
                    false
                }
            mutableDeletion.value =
                if (deleted) TransferDeletion.DELETED else TransferDeletion.FAILED
        }
    }
}
