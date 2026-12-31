---
table: Spreadsheet SpreadsheetResult Year(Integer n, SpreadsheetResult previous)
---

| Step      | Formula                                            |
|-----------|----------------------------------------------------|
| YearTotal | `= n > 0 ? max(Year(n - 1, null).$Bonus, 1.5) : 2` |
| Bonus     | `= previous == null ? 1.5 : previous.$YearTotal`   |
