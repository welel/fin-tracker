"""Example: select, relabel and check a fin-tracker v1 or v2 data.json using Python 3."""

import argparse
from collections import Counter
from copy import deepcopy
from decimal import Decimal
import json
from pathlib import Path
import re
from uuid import uuid4


COLLECTIONS = (
    "accountFolders", "accounts", "categories", "tags", "transactions",
    "transfers", "balanceAdjustments",
)
DIGITS = {"RUB": 2, "USD": 2, "EUR": 2, "USDT": 8}
INT64_MIN = -(2 ** 63)
INT64_MAX = 2 ** 63 - 1


def require(condition, message):
    if not condition:
        raise ValueError(message)


def index(records):
    result = {record["id"]: record for record in records}
    require(len(result) == len(records), "Duplicate record ID")
    return result


def minor(text, currency):
    # Use Decimal to parse money exactly and Python integers to sum minor units.
    digits = DIGITS[currency]
    require(isinstance(text, str) and re.fullmatch(r"-?[0-9]+(?:\.[0-9]+)?", text),
            "Expected a decimal monetary string")
    require(len(text.partition(".")[2]) <= digits, "Excess money precision")
    numerator, denominator = Decimal(text).as_integer_ratio()
    amount = numerator * 10 ** digits // denominator
    require(INT64_MIN <= amount <= INT64_MAX, "Money outside signed 64-bit range")
    return amount


def validate(data):
    """Check IDs, references, money and balances; app checks the full contract."""
    require(data["format"] == "fin-tracker" and data["version"] in (1, 2),
            "Expected fin-tracker version 1 or 2")
    require(("budgets" in data) == (data["version"] == 2), "Unexpected or missing budgets")
    records = {key: index(data[key]) for key in COLLECTIONS}
    accounts = records["accounts"]
    categories = records["categories"]
    tags = records["tags"]
    balances = {}
    for key in COLLECTIONS[:-1]:
        require(all(isinstance(id_, str) and id_.strip() for id_ in records[key]),
                f"Invalid ID in {key}")
    for id_, account in accounts.items():
        folder = account.get("folderId")
        require(folder is None or folder in records["accountFolders"], "Unknown folder")
        balances[id_] = minor(account["openingBalance"], account["currency"])
    for category in categories.values():
        if category.get("monthlyAmount") is not None:
            minor(category["monthlyAmount"], data["baseCurrency"])
    months = set()
    for plan in data.get("budgets", []):
        month = plan["month"]
        require(re.fullmatch(r"[0-9]{4}-(0[1-9]|1[0-2])", month) and month not in months,
                "Invalid or duplicate budget month")
        months.add(month)
        require(minor(plan["amount"], plan["currency"]) > 0, "Invalid budget amount")
        seen = set()
        for limit in plan["limits"]:
            category = limit["categoryId"]
            require(category not in seen and category in categories and
                    categories[category]["type"] == "expense", "Invalid or duplicate limit category")
            seen.add(category)
            require(minor(limit["amount"], plan["currency"]) >= 0, "Negative category limit")
    for tx in data["transactions"]:
        require(tx["type"] in ("expense", "income") and
                categories[tx["categoryId"]]["type"] == tx["type"], "Category type mismatch")
        require(len(set(tx["tagIds"])) == len(tx["tagIds"]) and
                all(tag in tags for tag in tx["tagIds"]), "Unknown or duplicate tag")
        amount = minor(tx["amount"], accounts[tx["accountId"]]["currency"])
        balances[tx["accountId"]] += -amount if tx["type"] == "expense" else amount
        for key in ("baseAmount", "operation"):
            money = tx.get(key)
            if money is not None:
                minor(money["amount"], money["currency"])
    for transfer in data["transfers"]:
        source, target = transfer["fromAccountId"], transfer["toAccountId"]
        original_names = (transfer.get("originalFromAccountName"),
                          transfer.get("originalToAccountName"))
        require(all(isinstance(name, str) for name in original_names) if source == target
                else all(name is None for name in original_names),
                "Only a historical internal transfer may use the same account")
        balances[source] -= minor(transfer["fromAmount"], accounts[source]["currency"])
        balances[target] += minor(transfer["toAmount"], accounts[target]["currency"])
    for adjustment in data["balanceAdjustments"]:
        id_, account = adjustment["id"], adjustment["accountId"]
        require(type(id_) is int and INT64_MIN <= id_ <= INT64_MAX and id_ != 0,
                "Invalid balance adjustment ID")
        require(adjustment.get("date") is not None or adjustment.get("isInitial") is True,
                "Only a merged opening balance may have an unknown date")
        balances[account] += minor(adjustment["amount"], accounts[account]["currency"])
    mismatches = [id_ for id_, account in accounts.items()
                  if balances[id_] != minor(account["balance"], account["currency"])]
    # Existing inherited balance discrepancies can be imported with exact legacy
    # fingerprints. Preserve them; the app, not this example, checks the hashes.
    require(not mismatches or data.get("legacy"), "Account balances do not reconcile")
    return mismatches


def select(data, prefix):
    groups = Counter((tx["type"], tx["categoryId"], tx["comment"])
                     for tx in data["transactions"] if tx["comment"].startswith(prefix))
    examples = []
    for tx in data["transactions"]:
        if tx["comment"].startswith(prefix) and len(examples) < 20:
            examples.append({key: tx[key] for key in ("id", "type", "categoryId", "comment", "tagIds")})
    print(json.dumps({"categories": data["categories"], "tags": data["tags"],
                      "topGroups": groups.most_common(20), "examples": examples},
                     ensure_ascii=False, indent=2))


def ensure_label(data, collection, name, **fields):
    require(name and name == name.strip(), "Use a nonempty label name without surrounding spaces")
    matches = [record for record in data[collection]
               if record["name"].casefold() == name.casefold()
               and all(record[key] == value for key, value in fields.items())]
    require(len(matches) <= 1, "Ambiguous existing label; choose IDs explicitly")
    if matches:
        return matches[0]["id"]
    id_ = str(uuid4())
    data[collection].append({"id": id_, "name": name, **fields})
    return id_


def merge_limits(plan, source, target):
    limits = {limit["categoryId"]: limit for limit in plan["limits"]}
    if source not in limits:
        return
    if target not in limits:
        limits[source]["categoryId"] = target
        return
    currency = plan["currency"]
    total = sum(minor(limits[key]["amount"], currency) for key in (source, target))
    require(total <= INT64_MAX, f"Merged limit out of range in {plan['month']}")
    limits[target]["amount"] = format(Decimal(total).scaleb(-DIGITS[currency]), "f")
    plan["limits"].remove(limits[source])


def merge(data, collection, source, target):
    labels = index(data[collection])
    require(source != target and source in labels and target in labels, "Invalid merge IDs")
    if collection == "categories":
        require(labels[source]["type"] == labels[target]["type"], "Different category types")
        require(labels[source].get("monthlyAmount") is None,
                "Resolve the source category's monthly template before merging")
        for plan in data.get("budgets", []):
            merge_limits(plan, source, target)
        for tx in data["transactions"]:
            if tx["categoryId"] == source:
                tx["categoryId"] = target
    else:
        for tx in data["transactions"]:
            tx["tagIds"] = list(dict.fromkeys(target if id_ == source else id_ for id_ in tx["tagIds"]))
    data[collection].remove(labels[source])


def assignment(tx):
    return tx["categoryId"], tuple(tx["tagIds"])


def unrelated(data, merge_category):
    # Preserve all unrelated limits and the combined amount of the two merged categories.
    budgets = []
    for plan in data.get("budgets", []):
        other = [limit for limit in plan["limits"] if limit["categoryId"] not in merge_category]
        merged = [minor(limit["amount"], plan["currency"]) for limit in plan["limits"]
                  if limit["categoryId"] in merge_category]
        budgets.append({**plan, "limits": (other, sum(merged) if merged else None)})
    return {**{key: value for key, value in data.items()
               if key not in ("categories", "tags", "transactions", "budgets")},
            "budgets": budgets,
            "transactions": [{key: value for key, value in tx.items()
                              if key not in ("categoryId", "tagIds")}
                             for tx in data["transactions"]]}


def read(path):
    # All JSON number fields in v1 and v2 are integers. Accept equivalent integral
    # spellings such as 1.0 without rounding through a binary float.
    def integer_decimal(text):
        number = Decimal(text)
        require(number == number.to_integral_value(), "Expected an integral JSON number")
        return int(number)

    def unique_keys(pairs):
        result = dict(pairs)
        require(len(result) == len(pairs), "Duplicate JSON object key")
        return result

    def reject_constant(text):
        raise ValueError(f"Invalid JSON constant: {text}")

    return json.loads(path.read_text(encoding="utf-8"), parse_float=integer_decimal,
                      object_pairs_hook=unique_keys, parse_constant=reject_constant)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input", type=Path, help="Full data.json from the latest pass")
    parser.add_argument("--prefix", default="", help="Comment prefix to select (and relabel when editing)")
    parser.add_argument("--output", type=Path, help="New full JSON; without this, only show a selection")
    parser.add_argument("--category", help="Category name for matching expenses")
    parser.add_argument("--tag", help="Tag name to add to matching expenses")
    parser.add_argument("--merge-category", nargs=2, metavar=("SOURCE_ID", "TARGET_ID"))
    parser.add_argument("--merge-tag", nargs=2, metavar=("SOURCE_ID", "TARGET_ID"))
    args = parser.parse_args()
    data = read(args.input)
    inherited = validate(data)
    if not args.output:
        require(not any((args.category, args.tag, args.merge_category, args.merge_tag)),
                "Editing requires --output")
        select(data, args.prefix)
        return
    before = deepcopy(unrelated(data, args.merge_category or ()))
    original_assignments = [assignment(tx) for tx in data["transactions"]]
    if args.category or args.tag:
        require(args.prefix, "Specify a nonempty comment prefix for relabeling")
        matches = [tx for tx in data["transactions"]
                   if tx["type"] == "expense" and tx["comment"].startswith(args.prefix)]
        require(matches, "No matching expenses")
        category = ensure_label(data, "categories", args.category, type="expense") if args.category else None
        tag = ensure_label(data, "tags", args.tag) if args.tag else None
        for tx in matches:
            if category:
                tx["categoryId"] = category
            if tag and tag not in tx["tagIds"]:
                tx["tagIds"].append(tag)
    if args.merge_category:
        merge(data, "categories", *args.merge_category)
    if args.merge_tag:
        merge(data, "tags", *args.merge_tag)
    require(before == unrelated(data, args.merge_category or ()), "Unrelated data changed")
    require(validate(data) == inherited, "Balance discrepancies changed")
    changes = [(tx["id"], original, assignment(tx))
               for tx, original in zip(data["transactions"], original_assignments)
               if original != assignment(tx)]
    print(json.dumps({"changedAssignments": len(changes), "examples": changes[:20],
                      "inheritedBalanceDiscrepancies": inherited}, ensure_ascii=False, indent=2))
    # Exclusive creation protects the input and previously saved passes.
    with args.output.open("x", encoding="utf-8") as destination:
        json.dump(data, destination, ensure_ascii=False, separators=(",", ":"), allow_nan=False)
        destination.write("\n")


if __name__ == "__main__":
    main()
