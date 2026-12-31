---
table: Spreadsheet SpreadsheetResult Interest(Integer n)
---

| Step | Formula                                 |
|------|-----------------------------------------|
| Due  | `= n > 0 ? Interest(n - 1).$Paid : 1.5` |
| Paid | `= $Due * 2`                            |
