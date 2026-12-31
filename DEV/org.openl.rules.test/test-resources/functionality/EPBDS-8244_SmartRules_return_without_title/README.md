# SmartRules with a return column without a title

These tables have a return column without a title. They compile with no message and give their results:

- `lastColumn` — the last column has no title.
- `firstReturn` — the first of two return columns has no title.
- `twoFirstReturns` — the first two of three return columns have no title.
- `collectFirstReturn` — the first of two return columns of a table that collects its results has no title.
- `betweenReturns` — a column between two return columns has no title.
- `keyOfMap` — the column of the keys of a collected map has no title.
- `unusedParameter` — an input parameter has no condition.
- `formulas` — only the formulas of the return columns use an input parameter.
- `fieldOfSameName` — a condition title fits an input parameter and a field of another one.
- `isTrue` — the condition column contains formulas.
- `formulaInBraces` — the formulas of the column without a title can give an empty value.
- `emptyConstant` — the column without a title contains a constant with an empty value.

These tables have a title that is easy to miss:

- `titleInSecondRow` — the title of a return column is in the second title row, below an empty cell.
- `rangeTitleMerged` — the title of a range covers both of its columns.

These tables have their rules in columns:

- `transposed` — the empty cell of the first row is a condition for any gender.
- `transposedFlags` — the values of the first row are `true` and `false`.
