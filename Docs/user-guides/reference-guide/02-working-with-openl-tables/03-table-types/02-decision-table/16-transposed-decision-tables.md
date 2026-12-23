##### Transposed Decision Tables

Sometimes decision tables look more convenient in the transposed format where columns become rows and rows become columns. For example, an initial and transposed version of decision table resembles the following:

![Transposed decision table](../../../ref-guide-images/transposedDecisionTable.png)

*Transposed decision table*

OpenL Tablets automatically detects transposed tables and is able to process them correctly.

The direction of a table is told as follows:

- **Rules table** — by the headers, such as `C1` or `RET1`, which stand in the first row of a table written as usual
  and in the first column of a transposed one.
- **Lookup table** — by the place of the horizontal condition values.
- **Smart and Simple rules table** — a table is read as it is written first, and transposed when that fails and the
  table is at most 100 rows long.
- **Table of 100 or more columns that is wider than tall** — a table that wide is usually a transposed one with a
  column per rule, so it is read transposed. A Smart rules table that wide is read as it is written when more titles
  of its first row than of its first column name a parameter or a field of one, such as `Driver Age` for the field
  `driverAge`. Keep such titles in a wide table: when none of them names a parameter or a field, the values of
  its first row are taken for titles and reported as unmatched.

When a table has errors in both directions, the errors of the first reading are shown. The errors of the other one
are shown for a Smart or a Simple rules table when it has fewer of them.
