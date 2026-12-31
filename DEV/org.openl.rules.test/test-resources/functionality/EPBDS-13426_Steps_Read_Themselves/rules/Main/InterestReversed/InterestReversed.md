---
table: Spreadsheet SpreadsheetResult InterestReversed(Integer n)
---

| Step | Formula                                         |
|------|-------------------------------------------------|
| Paid | `= $Due * 2`                                    |
| Due  | `= n > 0 ? InterestReversed(n - 1).$Paid : 1.5` |
