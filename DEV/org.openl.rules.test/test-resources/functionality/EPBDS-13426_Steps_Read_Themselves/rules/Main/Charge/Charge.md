---
table: Spreadsheet SpreadsheetResult Charge(Integer n)
---

| Step          | Formula                              |
|---------------|--------------------------------------|
| Charge        | `= n > 0 ? charges[0].$Charge : 0.5` |
| DoubledCharge | `= $Charge * 2`                      |
