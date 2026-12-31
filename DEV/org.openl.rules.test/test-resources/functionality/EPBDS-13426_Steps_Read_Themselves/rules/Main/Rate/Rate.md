---
table: Spreadsheet SpreadsheetResult Rate(Integer n)
---

| Step  | Formula                                           |
|-------|---------------------------------------------------|
| Upper | `= n > 0 ? Rate(n - 1).$Lower : 2`                |
| Lower | `= n > 0 ? max(Rate(n - 1).$Upper, $Upper) : 1.5` |
