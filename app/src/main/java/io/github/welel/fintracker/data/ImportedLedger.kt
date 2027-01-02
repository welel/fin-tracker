package io.github.welel.fintracker.data

import io.github.welel.fintracker.domain.BudgetPlan
import io.github.welel.fintracker.domain.Currency

internal data class ImportedLedger(
    val baseCurrency: Currency,
    val accounts: List<AccountEntity>,
    val categories: List<CategoryEntity>,
    val transactions: List<TransactionEntity>,
    val balanceAdjustments: List<BalanceAdjustmentEntity>,
    val transfers: List<TransferEntity>,
    val tags: List<TagEntity>,
    val transactionTags: List<TransactionTagEntity>,
    val accountFolders: List<AccountFolderEntity> = emptyList(),
    val budgets: List<BudgetPlan> = emptyList(),
)
