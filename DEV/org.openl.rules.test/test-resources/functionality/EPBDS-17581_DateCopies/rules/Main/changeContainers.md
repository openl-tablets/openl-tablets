---
table: Spreadsheet SpreadsheetResult changeContainers()
---

| Step       | Value                                    |
|------------|------------------------------------------|
| MoveObject | `= ((Date) DAYS[0]).setTime(0L)`         |
| MoveList   | `= ((Date) listDates(1)[0]).setTime(0L)` |
| ObjectDate | `= (Date) DAYS[0]`                       |
| ListDate   | `= (Date) listDates(1)[0]`               |
| Other      | `= (String) DAYS[1]`                     |
