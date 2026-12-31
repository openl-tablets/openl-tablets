---
table: Spreadsheet SpreadsheetResult Growth(Integer n)
---

| Step          | Formula                                        |
|---------------|------------------------------------------------|
| Height        | `= n > 0 ? Growth(n - 1).$Height + 1.5 : null` |
| DoubledHeight | `= $Height * 2`                                |
