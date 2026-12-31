---
table: Spreadsheet SpreadsheetResult Bonus(Integer n, SpreadsheetResult previous)
---

| Step      | Formula                                                    |
|-----------|------------------------------------------------------------|
| Bonuses   | `= n > 0 ? add(Bonus(n - 1, null).$BaseBonus, 1.5) : null` |
| BaseBonus | `= n > 0 ? Bonus(n - 1, previous).$BonusRate : 3`          |
| BonusRate | `= isEmpty($Bonuses) ? 1.0 : 2.0`                          |
