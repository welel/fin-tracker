package io.github.welel.fintracker.data

import java.math.BigInteger

internal data class AccountDeletionPreview(
    val account: AccountEntity,
    val keepHistory: Boolean,
    val hasHistory: Boolean,
    val recipients: List<AccountEntity>,
    val balanceChanges: List<AccountDeletionBalanceChange>,
) {
    fun balanceAfterTransfer(recipient: AccountEntity, creditMinor: Long): BigInteger =
        (balanceChanges.firstOrNull { it.account.id == recipient.id }?.balanceMinor
            ?: recipient.balanceMinor.toBigInteger()) + creditMinor.toBigInteger()
}

internal data class AccountDeletionBalanceChange(
    val account: AccountEntity,
    val balanceMinor: BigInteger,
)
