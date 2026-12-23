# A merge of branches keeps what OpenL reads from the cells

Each scenario writes `base.xlsx` on master, branches from it, writes `theirs.xlsx` on the side branch and `yours.xlsx`
on master, and receives the side branch into master. The merge has no conflicts. After it every table compiles and
every test of the project passes, as they do in each branch before the merge.

- **`020-number-formats`** — each branch adds its first custom number format, and Excel gives the id 164 to both.
  Master adds a date format, and the side branch adds `0 "pts"` for whole numbers. The merge used to copy the id
  alone, so the whole numbers of the side branch became dates, and the tables `points` and `fee` did not compile. The
  sheet `Rules` changes in both branches, and the sheet `Fees` is taken whole from the side branch.
- **`030-formula-results`** — the workbook has the Excel option **Set precision as displayed**. With it Excel stores
  999.99 as the expected value of `paidTest`. Apache POI does not know the option and calculates 1000. The merge used
  to store the result of Apache POI, though no branch changed the formula or the cells it reads, and the test failed.
  The expected value of `pointsTest` is a formula too. It reads a cell the side branch changed, so it gets a new
  result.
