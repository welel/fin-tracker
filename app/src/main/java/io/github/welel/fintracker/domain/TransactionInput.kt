package io.github.welel.fintracker.domain

internal const val TRANSACTION_COMMENT_LIMIT = 4096

internal enum class TransactionError {
    INVALID_AMOUNT,
    INVALID_ACCOUNT_AMOUNT,
    SELECT_ACCOUNT,
    SELECT_CATEGORY,
    SAVE_FAILED,
}

internal sealed interface TransactionValidation {
    data class Valid(val amountMinor: Long) : TransactionValidation

    data class Invalid(val error: TransactionError) : TransactionValidation
}

internal fun sanitizeTransactionAmount(text: String): String =
    text.replace("-", "").replace("−", "")

internal fun validateTransaction(
    amount: String,
    currency: Currency,
    accountSelected: Boolean,
    categorySelectedForType: Boolean,
): TransactionValidation {
    val amountMinor = parseOpeningBalance(amount, currency)
    return when {
        amountMinor == null || amountMinor <= 0 ->
            TransactionValidation.Invalid(TransactionError.INVALID_AMOUNT)
        !accountSelected -> TransactionValidation.Invalid(TransactionError.SELECT_ACCOUNT)
        !categorySelectedForType -> TransactionValidation.Invalid(TransactionError.SELECT_CATEGORY)
        else -> TransactionValidation.Valid(amountMinor)
    }
}
