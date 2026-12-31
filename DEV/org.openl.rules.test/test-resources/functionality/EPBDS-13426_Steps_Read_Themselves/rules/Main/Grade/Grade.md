---
table: Spreadsheet SpreadsheetResult Grade(Integer n)
---

| Step | Formula                                                   |
|------|-----------------------------------------------------------|
| Top  | `= n > 0 ? max(anyResult(Grade(n - 1)).$Low, 1.5) : null` |
| Low  | `= isEmpty($Top) ? 1.0 : 2.0`                             |
