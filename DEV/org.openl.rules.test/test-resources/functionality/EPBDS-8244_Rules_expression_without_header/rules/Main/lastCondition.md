---
table: Rules String lastCondition(Integer age, Boolean covered, String network)
---

| C1            | C2              |                | RET1   |
|---------------|-----------------|----------------|--------|
| age < limit   | covered == flag | network == name |       |
| Integer limit | Boolean flag    | String name    |        |
| Age limit     | Covered         | Network        | Result |
| 19            | Yes             | Inside         | A      |
| 99            |                 |                | B      |
