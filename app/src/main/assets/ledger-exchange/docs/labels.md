# Categories and tags

For relabeling, use the README, this page, and a selection of records from
`data.json`. Leave financial fields, unrelated records, existing appearance,
and the optional root `legacy` metadata as they are.

- IDs are opaque and unique within each collection. Folders, accounts,
  categories, tags, transactions and transfers use JSON strings. Balance
  adjustments use JSON integers in the signed 64-bit range, excluding zero.
  Use an integer-aware parser to keep large adjustment IDs exact. For example,
  Python `json` preserves integer IDs such as `9047199254740993`. JavaScript
  `JSON.parse` with ordinary `Number` can round that ID, and spreadsheets
  can silently convert IDs, dates and amounts.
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
- Keep the order of account folders, accounts and categories unless explicitly changing it.
  The category array determines order within each type. New categories can go
  at the end of the array. Existing transaction order need not change.
- To rename a label, change its `name` and keep its ID. To merge categories,
  choose a target of the same type, move all references to the target, and
  remove the source when it is unused. In each monthly budget move the source
  limit to the target, adding the two amounts in that plan's currency if both
  categories have limits. Keep explicit zero limits. Leave the budget total
  intact. For a source with a `monthlyAmount` template (including zero),
  agree on the target template before deleting the source.
  When merging tags, replace the source
  ID and deduplicate each resulting tag list before removing the source.
- New categories can omit `iconKey` and `colorArgb`. The app uses `other`
  and sage (ARGB `4284845433`). Leave `monthlyAmount` absent for a category
  without a template. Open [icons.json](icons.json) only for styling.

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

## Runnable example

Extract the archive into a working directory and run these commands from that
directory with Python 3. The included `docs/relabel.py` uses only the standard
library. Replace the illustrative prefix, names and merge IDs with values you
have reviewed in your own selection.

```sh
python docs/relabel.py data.json --prefix "Bike repair"
python docs/relabel.py data.json --prefix "Bike repair" --category "Bike repairs" --tag Commute --output pass1.json
python docs/relabel.py pass1.json
python docs/relabel.py pass1.json --merge-category mm:old-transport expense-other --merge-tag mm:old-tag tag-trip --output pass2.json
```

The first command prints category and tag records, up to 20 grouped comment
counts and up to 20 matching operation examples. The second applies the rule to
all matching expenses, preserving other tags. Existing labels of the same name
and type are reused, so repeating the rule is safe. The third command reads the
latest full result and provides the IDs for a subsequent merge. The fourth
merges the selected categories and tags, deduplicates assignments, and saves a
new complete snapshot. Category merges move monthly limits and stop if a
combined limit exceeds the signed 64-bit range in minor units. Resolve any
source `monthlyAmount` template before merging and set the source field to
null. Relabeling individual transactions leaves limits unchanged.

Each editing pass displays the number of changed assignments and examples of
old and new IDs. It checks references, exact amounts, balance reconciliation and
preservation of unrelated data. It refuses to overwrite an existing file.
Inherited balance discrepancies are reported and preserved when legacy metadata
is present; the app checks each fingerprint on import. The example illustrates
local checks, and the schema and the app provide full validation.

To check the resulting file against the included JSON Schema, install an optional
validator and run it using the same latest snapshot.

```sh
python -m pip install jsonschema
python -c "import json,jsonschema; jsonschema.Draft202012Validator(json.load(open('schema.json', encoding='utf-8')), format_checker=jsonschema.Draft202012Validator.FORMAT_CHECKER).validate(json.load(open('pass2.json', encoding='utf-8')))"
```

Review the changes and import `pass2.json` from Settings → Data. Keep both the
original archive and the latest result for later sessions.
