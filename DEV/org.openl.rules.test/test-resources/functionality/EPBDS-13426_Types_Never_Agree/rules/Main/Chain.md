---
table: Spreadsheet SpreadsheetResult Chain(Integer n)
---

| Step     | Formula                         |
|----------|---------------------------------|
| Previous | `= n > 0 ? Chain(n - 1) : null` |
| Value    | `= kind($Previous.$Value)`      |
