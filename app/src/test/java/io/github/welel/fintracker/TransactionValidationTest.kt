package io.github.welel.fintracker

import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.TransactionError
import io.github.welel.fintracker.domain.TransactionValidation
import io.github.welel.fintracker.domain.sanitizeTransactionAmount
import io.github.welel.fintracker.domain.validateTransaction
import org.junit.Assert.assertEquals
import org.junit.Test

class TransactionValidationTest {
    @Test
    fun zeroAndExcessPrecisionAreInvalid() {
        for (amount in listOf("", "0", "10.251", "10.250")) {
            assertEquals(
                TransactionValidation.Invalid(TransactionError.INVALID_AMOUNT),
                validate(amount),
            )
        }
    }

    @Test
    fun bothSeparatorsPreserveTheExactAmount() {
        assertEquals(TransactionValidation.Valid(1_025L), validate("10,25"))
        assertEquals(TransactionValidation.Valid(1_025L), validate("10.25"))
    }

    @Test
    fun minusIsDiscardedWhileEditing() {
        for (input in listOf("-10,25", "−10,25")) {
            val edited = sanitizeTransactionAmount(input)
            assertEquals("10,25", edited)
            assertEquals(TransactionValidation.Valid(1_025L), validate(edited))
        }
    }

    @Test
    fun validAmountRequiresAnAccountAndCategoryOfTheSelectedType() {
        assertEquals(
            TransactionValidation.Invalid(TransactionError.SELECT_ACCOUNT),
            validate("10", accountSelected = false),
        )
        assertEquals(
            TransactionValidation.Invalid(TransactionError.SELECT_CATEGORY),
            validate("10", categorySelectedForType = false),
        )
    }

    private fun validate(
        amount: String,
        accountSelected: Boolean = true,
        categorySelectedForType: Boolean = true,
    ) = validateTransaction(amount, Currency.RUB, accountSelected, categorySelectedForType)
}
