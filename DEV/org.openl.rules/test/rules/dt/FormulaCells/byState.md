---
table: SmartRules Double byState(String state, Integer age)
---

| State     | Age   | Rate |
|-----------|-------|------|
| = "S" + 0 | 0-9   | 1    |
| S0        | 0-9   | 2    |
| S1        | 0-9   | 3    |
| = "S" + 1 | 0-9   | 4    |
|           | 10-19 | 5    |
| = "S" + 2 |       | 6    |
