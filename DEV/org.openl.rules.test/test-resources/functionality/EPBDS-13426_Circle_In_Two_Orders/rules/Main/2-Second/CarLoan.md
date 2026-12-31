---
table: Spreadsheet SpreadsheetResult CarLoan(Integer n, SpreadsheetResultCarLoan previous)
---

| Step     | Formula                                                    |
|----------|------------------------------------------------------------|
| Rate     | `= 1.5 + 1.5`                                              |
| Payments | `= n > 0 ? add(CarDebt(n - 1, null).$Rests, $Rate) : null` |
