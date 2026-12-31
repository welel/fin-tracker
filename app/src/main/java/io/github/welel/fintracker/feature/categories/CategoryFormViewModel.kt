package io.github.welel.fintracker.feature.categories

import android.database.sqlite.SQLiteException
import android.os.Bundle
import androidx.annotation.StringRes
import androidx.core.os.bundleOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.BudgetLimitOverflowException
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.data.CategoryNameException
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.editableMinorAmount
import io.github.welel.fintracker.domain.parseOpeningBalance
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class CategoryDraft(
    val type: String,
    val name: String = "",
    val iconKey: String = "",
    val colorArgb: Long = 0L,
    val monthlyAmount: String = "",
) {
    fun toBundle() =
        bundleOf(
            "type" to type,
            "name" to name,
            "icon" to iconKey,
            "color" to colorArgb,
            "monthly" to monthlyAmount,
        )
}

private fun Bundle.toCategoryDraft() =
    CategoryDraft(
        type = requireNotNull(getString("type")),
        name = getString("name").orEmpty(),
        iconKey = requireNotNull(getString("icon")),
        colorArgb = getLong("color"),
        monthlyAmount = getString("monthly").orEmpty(),
    )

internal data class CategoryFormState(
    val draft: CategoryDraft,
    val saving: Boolean = false,
    val saved: Boolean = false,
    @get:StringRes val nameError: Int? = null,
    @get:StringRes val operationError: Int? = null,
)

internal class CategoryFormViewModel(
    private val repository: TrackerRepository,
    private val savedState: SavedStateHandle,
    initialType: String,
    val currency: Currency,
    val source: CategoryEntity?,
) : ViewModel() {
    private val id =
        source?.id
            ?: savedState.get<String>("categoryId")
            ?: UUID.randomUUID().toString().also { savedState["categoryId"] = it }
    private val initialDraft =
        source?.let {
            CategoryDraft(
                it.type,
                it.name,
                it.iconKey,
                it.colorArgb,
                it.monthlyAmountMinor
                    ?.let { amount -> editableMinorAmount(amount, currency) }
                    .orEmpty(),
            )
        } ?: CategoryDraft(initialType)
    private val mutableState =
        MutableStateFlow(
            CategoryFormState(savedState.get<Bundle>("draft")?.toCategoryDraft() ?: initialDraft)
        )
    val state = mutableState.asStateFlow()
    val categories = repository.categories
    val usage = source?.let { repository.observeCategoryUsage(it.id) }

    val hasChanges: Boolean
        get() = state.value.draft != initialDraft

    fun changeDraft(change: (CategoryDraft) -> CategoryDraft) {
        val current = state.value
        if (current.saving || current.saved) return
        val draft = change(current.draft)
        savedState["draft"] = draft.toBundle()
        mutableState.value =
            current.copy(
                draft = draft,
                nameError = current.nameError.takeIf { current.draft.name == draft.name },
                operationError = null,
            )
    }

    fun save() =
        submit(R.string.category_save_failed) { draft ->
            val monthly =
                draft.monthlyAmount
                    .takeIf { it.isNotBlank() }
                    ?.let {
                        requireNotNull(
                            parseOpeningBalance(it, currency)?.takeIf { value -> value >= 0 }
                        )
                    }
            require(draft.iconKey.isNotEmpty() && draft.colorArgb != 0L)
            if (source == null) {
                repository.createCategory(
                    id,
                    draft.type,
                    draft.name,
                    draft.iconKey,
                    draft.colorArgb,
                    monthly,
                )
            } else {
                repository.updateCategory(id, draft.name, draft.iconKey, draft.colorArgb, monthly)
            }
        }

    fun delete(replacementId: String?) =
        submit(R.string.category_delete_failed) { repository.deleteCategory(id, replacementId) }

    private fun submit(@StringRes failure: Int, operation: suspend (CategoryDraft) -> Unit) {
        val current = state.value
        if (current.saving || current.saved) return
        val pending = current.copy(saving = true, nameError = null, operationError = null)
        mutableState.value = pending
        viewModelScope.launch {
            mutableState.value =
                try {
                    operation(pending.draft)
                    pending.copy(saving = false, saved = true)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: CategoryNameException) {
                    pending.copy(
                        saving = false,
                        nameError =
                            if (error.duplicate) R.string.category_name_duplicate
                            else R.string.category_name_required,
                    )
                } catch (_: BudgetLimitOverflowException) {
                    pending.copy(saving = false, operationError = R.string.category_limit_overflow)
                } catch (_: SQLiteException) {
                    pending.copy(saving = false, operationError = failure)
                } catch (_: IllegalArgumentException) {
                    pending.copy(saving = false, operationError = failure)
                } catch (_: IllegalStateException) {
                    pending.copy(saving = false, operationError = failure)
                }
        }
    }
}
