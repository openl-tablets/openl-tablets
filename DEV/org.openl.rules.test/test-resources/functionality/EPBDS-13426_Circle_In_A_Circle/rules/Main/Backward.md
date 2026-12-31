---
table: Spreadsheet SpreadsheetResult Backward(Integer n)
---

| Step   | Formula                                                                       |
|--------|-------------------------------------------------------------------------------|
| Kind   | `= kindOf($Fourth)`                                                           |
| Sum    | `= $Fourth + 1.5`                                                             |
| Fourth | `= $Third`                                                                    |
| Third  | `= n > 0 ? Backward(n - 1).$Second : null`                                    |
| Second | `= n > 0 ? (n > 1 ? Backward(n - 1).$Third : Backward(n - 1).$First) : null`  |
| First  | `= n > 0 ? (n > 1 ? Backward(n - 1).$Second : Backward(n - 1).$Fourth) : 1.5` |
