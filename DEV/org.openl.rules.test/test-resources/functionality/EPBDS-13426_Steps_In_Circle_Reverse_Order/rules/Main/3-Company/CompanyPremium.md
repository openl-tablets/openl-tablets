---
table: Spreadsheet SpreadsheetResult CompanyPremium(Double factor)
---

| Step                 | Formula                                   |
|----------------------|-------------------------------------------|
| First                | `= DepartmentPremium(null, factor)`       |
| Second               | `= DepartmentPremium($First, factor + 1)` |
| LastGrade            | `= $Second.$Grades[1].$Rate * 2`          |
| ReferenceOfLastGrade | `= $Second.$Highest.$Reference.$Rate * 2` |
