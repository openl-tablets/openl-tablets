---
table: Spreadsheet SpreadsheetResult Policy(Integer lives)
---

| Step    | Formula                                                           |
|---------|-------------------------------------------------------------------|
| Classes | `= new SpreadsheetResult[]{ClassPremium(lives), ClassPremium(2)}` |
| Total   | `= PolicyPremium($Classes).$AnnualPremium`                        |
