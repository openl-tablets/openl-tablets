---
table: Spreadsheet SpreadsheetResult Plan(Integer n)
---

| Step  | Formula                              |
|-------|--------------------------------------|
| Base  | `= n > 0 ? Plan(n - 1).$Extra : 1.5` |
| Extra | `= numberOf($Base)`                  |
