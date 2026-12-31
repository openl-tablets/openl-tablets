---
table: Spreadsheet SpreadsheetResult changeResults()
---

| Step         | Value                               |
|--------------|-------------------------------------|
| MoveMatch    | `= matchDate(1).setTime(0L)`         |
| MoveWeighted | `= weightedDate(1).setTime(0L)`      |
| MoveMixed    | `= mixedDates(1)[0].setTime(0L)`     |
| MatchDate    | `= matchDate(1)`                     |
| WeightedDate | `= weightedDate(1)`                  |
| StoredDate   | `= mixedDates(1)[0]`                 |
| FormulaDate  | `= mixedDates(1)[1]`                 |
