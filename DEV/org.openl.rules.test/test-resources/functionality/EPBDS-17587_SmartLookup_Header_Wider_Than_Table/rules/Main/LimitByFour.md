---
table: SmartLookup Double LimitByFour(String name, String pack, String plan, String coverage, String state)
merges:
  - A2:A5
  - C2:E2
  - F2:H2
  - C3:E3
  - F3:H3
  - C4:E4
  - F4:H4
  - C5:E5
  - F5:H5
---

> The engine writes a header of nine columns. The last three columns are for the return parameters. The table has eight columns.

| Returns MinMaxStep |          |      |    |     |      |    |     |
|--------------------|----------|------|----|-----|------|----|-----|
| Name               | Pack     | P1   |    |     | P1   |    |     |
|                    | Plan     | Low  |    |     | High |    |     |
|                    | Coverage | ACC  |    |     | ACC  |    |     |
|                    | State    | NY   |    |     | NY   |    |     |
| Rate               |          | 1    | 10 | 0.5 | 2    | 20 | 0.5 |
