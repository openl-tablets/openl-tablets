---
table: Spreadsheet SpreadsheetResult SavingsReport(Integer n)
---

| Step             | Formula                                     |
|------------------|---------------------------------------------|
| AllDeposits      | `= Savings(n).$Deposits`                    |
| Deposits         | `= n > 0 ? Savings(n - 1).$Deposits : null` |
| NumberOfDeposits | `= length($Deposits)`                       |
