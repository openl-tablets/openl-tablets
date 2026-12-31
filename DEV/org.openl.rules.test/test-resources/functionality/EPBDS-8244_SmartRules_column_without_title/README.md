# SmartRules with a column without a title

A column without a title stands before the result column and has a value in each rule. The table never returns the
values of the result column, so the title gets an error:

- `beforeResult` — the title of the last condition is missing.
- `twoBeforeResult` — two titles are missing.
- `oneCondition` — one condition has a title, and it is a text.
- `numericCondition` — two titles are missing, and the condition with a title is a number.
- `rangeTitleNotMerged` — the title of a range stands over its lower limit only.
- `collect` — the table collects the values of its rules.
- `twoTitleRows` — the titles take two rows, and both cells of one title are empty.
- `mergedColumn` — the column without a title covers two columns.
- `mergedResult` — the title of the result covers two columns, and only the second one has values.
