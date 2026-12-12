---
table: SmartRules Double byAge(String state, Integer age, Integer limit)
---

| State | Age                     | Rate |
|-------|-------------------------|------|
| S0    | = new IntRange(0, limit) | 1    |
| S0    | 0-9                     | 2    |
| S1    | 10-19                   | 3    |
|       | = new IntRange(limit, 99) | 4    |
