# EPBDS-7588: a cell left empty in a spreadsheet is told apart from a formula that returned nothing

A run result laid out as a spreadsheet carried no value for both cells, so the Run window wrote `null` in the cells
the author left empty. The layout now lists the empty cells in `emptyCells`.

The project holds one table, `EmptyCells()`, with three steps:

- `Premium` — the description is empty, in a column without a type: listed.
- `Surcharge` — the formula of the value returns nothing: not listed.
- `Discount` — the value is empty, in a column of the type `Double`: listed, though the schema of the result
  describes it like the value of `Surcharge`.
