---
table: Spreadsheet SpreadsheetResult RateReport(SpreadsheetResult card)
---

| Step        | Formula           |
|-------------|-------------------|
| Rate        | `= card.$Rate`    |
| TypeOfRate  | `= kindOf($Rate)` |
| DoubledRate | `= $Rate * 2`     |
