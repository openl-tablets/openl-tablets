# Rules with columns that need no header

These tables have a column without a header or with a commented one. They compile with no message:

- `comments` — a column with a commented header, one with a commented expression and one with a note.
- `lookup` — the cell over the second key has no header and no expression, as the table of EPBDS-8244 has it.
- `mergedExpression` — the expression of `C1` covers the column without a header.
