---
table: Rules Double comments(Integer age, Integer duration)
---

| C1            | //C2              |                     |           | RET1   |
|---------------|-------------------|---------------------|-----------|--------|
| age == value  | duration == limit | //duration == other |           |        |
| Integer value | Integer limit     | Integer other       |           |        |
| Age           | Duration          | Duration            | Note      | Result |
| 25            | 4                 | 6                   | As agreed | 10     |
