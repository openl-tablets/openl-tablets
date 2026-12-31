---
table: Spreadsheet SpreadsheetResult Debt(Integer n, SpreadsheetResultLoan previous)
---

| Step   | Formula                                         |
|--------|-------------------------------------------------|
| Rests  | `= n > 0 ? Debt(n - 1, previous).$Totals : 1.5` |
| Totals | `= previous == null ? 3 : previous.$Payments`   |
