---
table: Spreadsheet SpreadsheetResult CompanyPremium(Double factor)
---

| Step   | Formula                                   |
|--------|-------------------------------------------|
| First  | `= DepartmentPremium(null, factor)`       |
| Second | `= DepartmentPremium($First, factor + 1)` |
| Grades | `= $Second.$Grades`                       |
