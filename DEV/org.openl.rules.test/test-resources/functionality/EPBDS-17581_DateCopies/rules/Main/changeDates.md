---
table: Spreadsheet SpreadsheetResult changeDates()
---

| Step        | Value                                             |
|-------------|---------------------------------------------------|
| Days        | `= holidays()`                                    |
| MoveHoliday | `= $Days[0].setTime(0L)`                          |
| MoveStart   | `= START.setTime(0L)`                             |
| Changed     | `= $Days[0].getTime() == 0L`                      |
| HolidayDate | `= holidays()[0]`                                 |
| Known       | `= contains(getValues(Holiday), Date(2026, 1, 1))` |
| StartDate   | `= START`                                         |
