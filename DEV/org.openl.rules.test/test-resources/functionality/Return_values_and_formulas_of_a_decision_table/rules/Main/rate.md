---
table: Rules Double rate(String plan, Integer age)
---

> A value is returned as it is; a formula reads the parameters of the table, of its rule and the number of the rule.

| C1           | C2           | RET1                 |
|--------------|--------------|----------------------|
| plan == code | age >= from  | rate                 |
| String code  | Integer from | Double rate          |
| Plan         | Age          | Rate                 |
| Basic        | 60           | 2.5                  |
| Basic        | 18           | = $C2.from + age     |
| Gold         | 18           | = $RuleId            |
| Silver       | 18           |                      |
