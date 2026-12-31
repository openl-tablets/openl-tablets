---
table: SmartRules SpreadsheetResult Plan(Integer n, Double limit)
---

| N | Return                                              |
|---|-----------------------------------------------------|
| 1 | `= isEmpty(Plan(n).$Base) ? Plan(n) : OtherPlan(n)` |
| 2 | `= OtherPlan(n)`                                    |
