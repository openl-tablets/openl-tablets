---
table: Spreadsheet SpreadsheetResult DepartmentPremium(SpreadsheetResultDepartmentPremium previous, Double factor)
---

| Step             | Formula                                     |
|------------------|---------------------------------------------|
| Lowest           | `= GradeRate(previous, factor)`             |
| ReferenceRate    | `= $Lowest.$Reference.$Rate`                |
| Highest          | `= GradeRate(previous, $ReferenceRate + 1)` |
| Grades           | `= add($Lowest, $Highest)`                  |
| RateOfFirstGrade | `= $Grades[0].$Rate`                        |
