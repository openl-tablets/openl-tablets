---
table: Rules Double lookupCondition(String kind, Integer age, Boolean member)
---

|              | C2             | HC1           | RET1 |
|--------------|----------------|---------------|------|
| kind == name | age >= minimum | member == key |      |
| String name  | Integer minimum | Boolean key  |      |
| Kind         | Minimum age    | Yes           | No   |
| Car          | 18             | 1             | 2    |
| Boat         | 18             | 3             | 4    |
