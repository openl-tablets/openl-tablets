---
table: Rules Double lookup(Integer age, String coverage)
---

| C1            | HC1             |          | RET1   |
|---------------|-----------------|----------|--------|
| age == value  | coverage == key |          |        |
| Integer value | String key      |          |        |
| Age           | Accident        | Sickness | Injury |
| 25            | 1               | 2        | 3      |
| 30            | 4               | 5        | 6      |
