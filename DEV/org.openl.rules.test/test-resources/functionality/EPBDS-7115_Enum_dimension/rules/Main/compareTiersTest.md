---
table: Test compareTiers compareTiersTest
---

| first | second | _res_.$Less | _res_.$Greater |
|-------|--------|-------------|----------------|
| First | Second | <           | >              |
| LOW   | HIGH   | true        | false          |
| HIGH  | MEDIUM | false       | true           |
