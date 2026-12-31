---
table: Spreadsheet SpreadsheetResult Loan(Integer n, SpreadsheetResultLoan previous)
---

| Step     | Formula                                                 |
|----------|---------------------------------------------------------|
| Rate     | `= 1.5 + 1.5`                                           |
| Payments | `= n > 0 ? add(Debt(n - 1, null).$Rests, $Rate) : null` |
