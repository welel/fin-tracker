# Financial fields and totals

Use exact decimal arithmetic. Amounts are decimal strings with an optional
minus sign and a dot for the fractional part. Write plain decimal digits with
no exponent or thousands separator. RUB, USD and EUR allow up to two fractional
digits and USDT allows up to eight. Each stored amount must fit a signed 64-bit
integer after conversion to the currency's smallest unit. Preserve the difference
between zero and an absent or null value. Display rounding has no effect on
stored values.

`date` and `openingDate` use calendar dates in `YYYY-MM-DD` form, with no time
zone. A missing or null opening date means it is unknown. The snapshot's
`exportedAt` and each transaction's `createdAt` are UTC timestamps ending in
`Z`. Preserve the original creation timestamp when editing a transaction.

## Transactions and budgets

An `income` or `expense` has a positive `amount` in the account's currency.
The type determines its sign in the balance. `operation`, where present, stores
the original positive amount in a different currency. `baseAmount` holds the historical
equivalent with its own currency. Some older or imported transactions lack one
or both values. Preserve a stored equivalent even if the snapshot's
`baseCurrency` differs. Category `monthlyAmount` is a nonnegative template
in `baseCurrency` that users can apply when creating a monthly plan.

For income and expense statistics, filter transactions by `date` and group by
`type`, `categoryId`, account or tags as needed. For the base-currency value,
use `baseAmount` when its currency matches, or `amount` when the account is in
the base currency. An explicit `operation` in the base currency can also supply
the historical value for offline analysis if no matching equivalent exists.
Otherwise, report subtotal by currency and identify the missing equivalents.
An exact consolidated historical total can be unavailable. The app can show
an estimate using its available quotes. The archive carries no rate cache,
so leave stored equivalents untouched. Include a transaction only once in
an overall total even if several tags match.

## Monthly plans

Version 2 contains a `budgets` array with one entry per planned calendar month.
For example, the following entry assigns a zero limit to one expense category.

```json
{"month":"2026-02","currency":"EUR","amount":"500.00","limits":[{"categoryId":"expense-food","amount":"0.00"}]}
```

Use a unique `YYYY-MM` and a positive `amount`. Each plan retains its own
currency even when the ledger base currency changes. Each limit refers to an
existing expense category at most once per month. Its amount is nonnegative
and uses the plan currency. Omit the limit entry for an unlimited category.
Limits may add up to more than the plan. Unallocated funds equal the plan
amount minus all limits. The actual balance equals the plan amount minus
all expenses in that calendar month, including expenses from excluded and
deleted accounts. Use matching historical `baseAmount` values or convert the
account amounts to the plan currency with available rates. The app derives
actual spending from transactions, so the file stores only planned amounts.

## Transfers, adjustments and balances

A regular transfer has two different accounts. `fromAmount` and `toAmount` are the
positive amounts in the respective account currencies. For a transfer between
accounts of the same currency, use equal amounts. Preserve both sides of a
currency exchange. Keep new transaction and transfer comments within 4096 UTF-16
code units. A balance adjustment has a signed `amount` in its
account's currency. Transfers, adjustments and opening balances do not count
as income or expenses.

A historical internal transfer between merged accounts uses the same ID in
`fromAccountId` and `toAccountId`. Its original account names are preserved in
`originalFromAccountName` and `originalToAccountName`. Keep both names, amounts,
date and comment intact. The two sides of an internal transfer normally cancel
each other when reconciling balances. A merged account's opening balance is
stored in `balanceAdjustments` with `isInitial: true`, its signed amount and its
original date, which may be `null` if unknown. Keep this entry as part of the
opening balance history. For other adjustments, `isInitial` is false or omitted
and the date is required.

Reconcile each account over the whole ledger in its own currency. Start
with `openingBalance`, add income and incoming transfers, subtract expenses
and outgoing transfers, then add all signed adjustments. The result must
equal the account's recorded `balance`. When changing a movement, update
the affected accounts' control balances. Use arbitrary precision for
intermediate totals. Preserve `hasPostedMovements`, which records whether
past activity has locked the account's currency.

Keep deleted accounts and their links so their historical movements and
transfer counterparts remain intact. `deletedByUser` records whether a
deleted account can be restored. For an overall current balance, omit
deleted accounts and normally those with `excludeFromTotal`. Group balances
by currency or value them using separately supplied quotes at a stated time.
The archive preserves the account flag. The app's interface preferences
determine whether global statistics also exclude these accounts.

## Validation

Check the shape with [schema.json](../schema.json). The app also checks ID
uniqueness, category types, account and label references, exact currency
precision and balance reconciliation. An account with a `folderId` must
refer to an existing folder. Keep the optional `legacy` array unchanged.
It describes specific inherited exceptions, including old balance discrepancies,
and does not authenticate the file. Changing an affected balance or movement
may require reconciling that account. The import reports discrepancies before
replacing the ledger.
