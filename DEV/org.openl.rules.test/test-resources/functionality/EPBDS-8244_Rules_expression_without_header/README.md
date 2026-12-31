# Rules with an expression without a header

A column with an expression but no header gets a warning, because the table ignores the column:

- `condition` — a condition has no header, so only the age selects the rule.
- `lastCondition` — the last of three conditions has no header, so the network does not select the rule.
- `lookupCondition` — the first condition of a lookup has no header, so the kind does not select the rule.
- `transposed` — the same table with its rules in columns.
- `horizontalCondition` — `HC1` is missing, so the table is no lookup and returns the values of the last column.
