---
table: SmartRules Double byAges(String state, Integer age, Integer limit)
merges:
  - B1:C1
---

| State | Age     |         | Rate |
|-------|---------|---------|------|
| S0    | = 1 - 1 | 10      | 1    |
| S0    | 10      | 20      | 2    |
| S1    | 0       | = limit | 3    |
| S1    | 10      | 20      | 4    |
|       | 20      | 30      | 5    |
|       | = limit |         | 6    |
| S3    | 20      |         | 7    |
| S4    |         | 20      | 8    |
| S5    |         |         | 9    |
