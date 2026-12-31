---
table: Spreadsheet SpreadsheetResult Savings(Integer n)
---

| Step     | Formula                                               |
|----------|-------------------------------------------------------|
| Deposits | `= n > 0 ? add(Savings(n - 1).$Deposits, 1.5) : null` |
