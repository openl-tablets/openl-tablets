---
table: Spreadsheet SpreadsheetResult readDates()
---

| Step | Value |
| --- | --- |
| MoveStart | `= start().setTime(0L)` |
| MoveTerm | `= terms()[0].setTime(0L)` |
| MoveRule | `= startFor(1).setTime(0L)` |
| Local | START |
| ChangeLocal | `= $Local.setTime(0L)` |
| Grid | GRID |
| MoveGridCopy | `= $Grid[0][0].setTime(0L)` |
| MoveGrid | `= GRID[0][0].setTime(0L)` |
| MoveIndexed | `= TERMS[0].setTime(0L)` |
| StartDate | `= start()` |
| Term | `= terms()[0]` |
| RuleDate | `= startFor(1)` |
| GridDate | `= GRID[0][0]` |
| ObjectEqual | `= OBJ ==== OBJ` |
| ArrayEqual | `= TERMS ==== TERMS` |
| ArrayDiff | `= TERMS !=== TERMS` |
| CopyChanged | `= $Local.getTime() == 0L` |
