---
table: SmartLookup Double LimitByState(String name, String plan, String state)
properties:
  category: Limits
merges:
  - A1:A7
  - B1:C1
  - B2:B4
  - C2:C4
  - B5:B7
  - C5:C7
---

> The property row moves the table away from the diagonal of the sheet. There, the row and the column have the same number.

| Returns MinMaxStep | Name |    | Rate | Fee |
|--------------------|------|----|------|-----|
|                    | Low  | NY | 1    | 101 |
|                    |      |    | 10   | 10  |
|                    |      |    | 0.5  | 0.5 |
|                    | High | NY | 2    | 102 |
|                    |      |    | 20   | 20  |
|                    |      |    | 0.5  | 0.5 |
