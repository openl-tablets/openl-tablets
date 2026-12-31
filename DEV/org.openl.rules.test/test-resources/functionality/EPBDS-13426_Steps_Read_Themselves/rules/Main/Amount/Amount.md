---
table: Spreadsheet SpreadsheetResult Amount(Integer n)
---

| Step        | Formula                                              |
|-------------|------------------------------------------------------|
| Total       | `= n > 1 ? Amount(n - 1).$Total : (n > 0 ? 1.5 : 2)` |
| TypeOfTotal | `= kindOf($Total)`                                   |
