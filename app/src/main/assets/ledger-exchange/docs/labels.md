# Categories and tags

For relabeling, use the README, this page, and a selection of records from
`data.json`. Leave financial fields, unrelated records, existing appearance,
and the optional root `legacy` metadata as they are.

- IDs are opaque and unique within each collection. Folders, accounts,
  categories, tags, transactions and transfers use JSON strings. Balance
  adjustments use JSON integers in the signed 64-bit range, excluding zero.
  Use an integer-aware parser to keep large adjustment IDs exact.
- Keep existing IDs character for character, including standard and imported
  IDs. Use UUID v4 strings for new categories and tags.
- Give new or renamed categories and tags nonempty names without surrounding
  whitespace. Category names are unique within each type ignoring case.
  Tag names are unique across all tags ignoring case. Leave inherited name
  exceptions intact unless correcting them.
- Use `expense` or `income` as the category type. A transaction's
  `categoryId` must resolve to a category of its own type. Each `tagIds`
  element must resolve to an existing tag. Use an empty array for an untagged
  transaction and list each tag ID at most once.
- Keep the order of accounts and categories unless explicitly changing it.
  The category array determines order within each type. New categories can go
  at the end of the array. Existing transaction order need not change.
- To rename a label, change its `name` and keep its ID. To merge categories,
  choose a target of the same type, move all references to the target, and
  remove the source when it is unused. When merging tags, replace the source
  ID and deduplicate each resulting tag list before removing the source.
- New categories can omit `iconKey` and `colorArgb`. The app uses `other`
  and sage (ARGB `4284845433`). Leave `monthlyAmount` absent for a category
  without a budget. Open [icons.json](icons.json) only for styling.

Append this object to `categories` for a new expense category.

```json
{"id":"933dbfeb-cee5-4d3e-a21c-b1ebbb866595","type":"expense","name":"Bike repairs"}
```

Append this object to `tags`.

```json
{"id":"94616ea7-4601-4f34-8aad-17ab68e0eecc","name":"Commute"}
```

On an existing expense, set `categoryId` to
`933dbfeb-cee5-4d3e-a21c-b1ebbb866595` and append
`94616ea7-4601-4f34-8aad-17ab68e0eecc` to its `tagIds`. Keep its other tags
and fields. Save the complete edited `data.json` for import.
