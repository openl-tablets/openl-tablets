---
table: Spreadsheet SpreadsheetResult Loan(Integer n)
---

| Step           | Formula                                  |
|----------------|------------------------------------------|
| Balance        | `= n > 0 ? Loan(n - 1).$Balance : 100.5` |
| DoubledBalance | `= $Balance * 2`                         |
