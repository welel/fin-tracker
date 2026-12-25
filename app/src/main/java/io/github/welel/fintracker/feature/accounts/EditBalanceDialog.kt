package io.github.welel.fintracker.feature.accounts

import android.database.sqlite.SQLiteException
import android.os.Bundle
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.bundleOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.editableMinorAmount
import io.github.welel.fintracker.domain.parseOpeningBalance
import io.github.welel.fintracker.feature.moneyInputTransformation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class BalanceDraft(
    val accountId: String,
    val currency: Currency,
    val amount: String,
    val error: AccountFormError? = null,
    val saving: Boolean = false,
)

internal class EditBalanceViewModel(
    private val repository: TrackerRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    private val mutableDraft =
        MutableStateFlow(
            savedState.get<Bundle>("balanceDraft")?.let {
                BalanceDraft(
                    checkNotNull(it.getString("accountId")),
                    Currency.valueOf(checkNotNull(it.getString("currency"))),
                    it.getString("amount").orEmpty(),
                )
            }
        )
    val draft = mutableDraft.asStateFlow()

    fun open(account: AccountEntity) {
        val currency = Currency.valueOf(account.currencyCode)
        setDraft(
            BalanceDraft(account.id, currency, editableMinorAmount(account.balanceMinor, currency))
        )
    }

    fun changeAmount(amount: String) {
        val current = draft.value ?: return
        if (!current.saving) setDraft(current.copy(amount = amount, error = null))
    }

    fun cancel() {
        if (draft.value?.saving != true) setDraft(null)
    }

    fun save() {
        val current = draft.value ?: return
        if (current.saving) return
        val amount = parseOpeningBalance(current.amount, current.currency)
        if (amount == null) {
            mutableDraft.value = current.copy(error = AccountFormError.AMOUNT)
            return
        }
        mutableDraft.value = current.copy(saving = true, error = null)
        viewModelScope.launch {
            try {
                repository.setAccountBalance(current.accountId, amount, current.currency)
                setDraft(null)
            } catch (_: ArithmeticException) {
                mutableDraft.value = current.copy(error = AccountFormError.AMOUNT)
            } catch (_: SQLiteException) {
                mutableDraft.value = current.copy(error = AccountFormError.SAVE)
            } catch (_: IllegalStateException) {
                mutableDraft.value = current.copy(error = AccountFormError.SAVE)
            }
        }
    }

    private fun setDraft(draft: BalanceDraft?) {
        savedState["balanceDraft"] =
            draft?.let {
                bundleOf(
                    "accountId" to it.accountId,
                    "currency" to it.currency.name,
                    "amount" to it.amount,
                )
            }
        mutableDraft.value = draft
    }
}

@Composable
internal fun EditBalanceDialog(model: EditBalanceViewModel) {
    val draft by model.draft.collectAsStateWithLifecycle()
    val current = draft ?: return
    AlertDialog(
        shape = RoundedCornerShape(6.dp),
        containerColor =
            if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) Color(0xFFFAF9F4)
            else MaterialTheme.colorScheme.surfaceContainerHigh,
        onDismissRequest = model::cancel,
        title = {
            Text(
                stringResource(R.string.edit_balance_title),
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
            )
        },
        text = {
            TextField(
                colors =
                    TextFieldDefaults.colors(
                        unfocusedContainerColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent,
                    ),
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 22.sp),
                value = current.amount,
                onValueChange = model::changeAmount,
                visualTransformation = moneyInputTransformation(),
                label = { Text(stringResource(R.string.current_balance_label)) },
                suffix = { Text(current.currency.name) },
                singleLine = true,
                enabled = !current.saving,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                isError = current.error != null,
                supportingText =
                    current.error?.let { error ->
                        {
                            Text(
                                if (error == AccountFormError.AMOUNT)
                                    stringResource(
                                        R.string.balance_invalid,
                                        current.currency.minorDigits,
                                    )
                                else stringResource(R.string.balance_save_failed)
                            )
                        }
                    },
            )
        },
        dismissButton = {
            TextButton(onClick = model::cancel, enabled = !current.saving) {
                Text(stringResource(R.string.cancel))
            }
        },
        confirmButton = {
            TextButton(onClick = model::save, enabled = !current.saving) {
                Text(stringResource(R.string.edit))
            }
        },
    )
}
