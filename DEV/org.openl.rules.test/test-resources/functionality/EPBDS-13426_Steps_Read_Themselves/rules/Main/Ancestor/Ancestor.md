---
table: Spreadsheet SpreadsheetResult Ancestor(Integer n)
---

| Step                  | Formula                                                                                                                                  |
|-----------------------|------------------------------------------------------------------------------------------------------------------------------------------|
| Ancestor1             | `= n > 0 ? (isEmpty(Ancestor(n - 1).$Ancestor2) ? Ancestor(n - 1) : Ancestor(n - 1)) : null`                                             |
| Ancestor2             | `= n > 0 ? (isEmpty(Ancestor(n - 1).$Ancestor3) ? Ancestor(n - 1).$Ancestor1.$Ancestor1 : Ancestor(n - 1).$Ancestor1.$Ancestor1) : null` |
| Ancestor3             | `= n > 0 ? (isEmpty(Ancestor(n - 1).$Ancestor4) ? Ancestor(n - 1).$Ancestor2.$Ancestor1 : Ancestor(n - 1).$Ancestor2.$Ancestor1) : null` |
| Ancestor4             | `= n > 0 ? (isEmpty(Ancestor(n - 1).$Ancestor5) ? Ancestor(n - 1).$Ancestor3.$Ancestor1 : Ancestor(n - 1).$Ancestor3.$Ancestor1) : null` |
| Ancestor5             | `= n > 0 ? (isEmpty(Ancestor(n - 1).$Ancestor6) ? Ancestor(n - 1).$Ancestor4.$Ancestor1 : Ancestor(n - 1).$Ancestor4.$Ancestor1) : null` |
| Ancestor6             | `= n > 0 ? (isEmpty(Ancestor(n - 1).$Ancestor7) ? Ancestor(n - 1).$Ancestor5.$Ancestor1 : Ancestor(n - 1).$Ancestor5.$Ancestor1) : null` |
| Ancestor7             | `= n > 0 ? (isEmpty(Ancestor(n - 1).$Ancestor8) ? Ancestor(n - 1).$Ancestor6.$Ancestor1 : Ancestor(n - 1).$Ancestor6.$Ancestor1) : null` |
| Ancestor8             | `= n > 0 ? Ancestor(n - 1).$Ancestor7.$Ancestor1 : null`                                                                                 |
| Generation            | `= n`                                                                                                                                    |
| GenerationOfAncestor2 | `= $Ancestor2.$Generation`                                                                                                               |
