---
table: Spreadsheet SpreadsheetResult Forward(Integer n)
---

| Step   | Formula                                                                     |
|--------|-----------------------------------------------------------------------------|
| First  | `= n > 0 ? (n > 1 ? Forward(n - 1).$Second : Forward(n - 1).$Fourth) : 1.5` |
| Second | `= n > 0 ? (n > 1 ? Forward(n - 1).$Third : Forward(n - 1).$First) : null`  |
| Third  | `= n > 0 ? Forward(n - 1).$Second : null`                                   |
| Fourth | `= $Third`                                                                  |
| Sum    | `= $Fourth + 1.5`                                                           |
| Kind   | `= kindOf($Fourth)`                                                         |
