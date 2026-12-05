---
table: Test compare compareTest
---

| first  | second | _res_.$Less | _res_.$LessOrEqual | _res_.$Greater | _res_.$GreaterOrEqual |
|--------|--------|-------------|--------------------|----------------|-----------------------|
| First  | Second | <           | <=                 | >              | >=                    |
| AGENT  | DIRECT | true        | true               | false          | false                 |
| DIRECT | AGENT  | false       | false              | true           | true                  |
| BROKER | BROKER | false       | true               | false          | true                  |
