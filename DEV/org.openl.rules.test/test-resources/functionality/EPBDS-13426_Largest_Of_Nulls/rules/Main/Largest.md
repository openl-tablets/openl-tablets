---
table: Spreadsheet SpreadsheetResult Largest(Double value)
---

| Step            | Formula                         |
|-----------------|---------------------------------|
| OfNulls         | `= max(null, null)`             |
| OfNullsAndValue | `= max(max(null, null), value)` |
| PlusValue       | `= $OfNulls + value`            |
