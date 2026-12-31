---
table: Spreadsheet SpreadsheetResult CarDebt(Integer n, SpreadsheetResultCarLoan previous)
---

| Step   | Formula                                            |
|--------|----------------------------------------------------|
| Rests  | `= n > 0 ? CarDebt(n - 1, previous).$Totals : 1.5` |
| Totals | `= previous == null ? 3 : previous.$Payments`      |
