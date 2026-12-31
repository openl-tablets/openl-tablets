---
table: Spreadsheet SpreadsheetResult DepartmentPremium(SpreadsheetResultDepartmentPremium previous, Double factor)
---

| Step    | Formula                                                          |
|---------|------------------------------------------------------------------|
| Lowest  | `= GradeRate(previous, factor)`                                  |
| Highest | `= GradeRate(previous, isEmpty($Lowest.$Reference) ? 1.0 : 2.0)` |
| Grades  | `= add($Lowest, $Highest)`                                       |
