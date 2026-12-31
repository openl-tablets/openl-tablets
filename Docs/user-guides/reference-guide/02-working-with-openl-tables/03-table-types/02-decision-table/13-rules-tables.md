##### Rules Tables

A **rules table** is a regular decision table with vertical and optional horizontal conditions where the structure of the condition and return columns is explicitly declared by a user by starting column headers with the characters specific for each column as described in [Decision Table Structure](01-decision-table-overview-and-structure.md#decision-table-structure).

By default, each row of the decision table is a separate rule. Even if some cells of condition columns are merged, OpenL Tablets treats them as unmerged. This is the most common scenario.

Vertical conditions are marked with the Cn and MC1 characters. The MC1 column plays the role of the Rule column in a table. It determines the height of the result value list. An example is as follows.

![A Decision table with merged condition values](../../../ref-guide-images/decisionTableMergedConditionValues.png)

*A Decision table with merged condition values*

Earthquake Coverage for Brand Y and Brand X has a different list of values, so they are not merged although their first condition is the same.

![A list of values as a result](../../../ref-guide-images/listValuesResult.png)

*A list of values as a result*

The horizontal conditions are marked as HC1, HC2 and so on. Every lookup matrix must start from the HC or RET column. The first HC or RET column must go after all vertical conditions, such as C, Rule, and comment columns. There can be no comment column in the horizontal conditions part. The RET section can be placed in any place of the lookup headers row. HC columns do not have the Titles section.

A comment column has no header, or a header that starts with `//`, such as `//C2`. The table ignores such a column. When a column has an expression but its header is empty, OpenL Tablets shows this warning on the expression: `The table ignores this column: it has an expression but no header. Write a header, such as 'C1' or 'RET1', or remove the expression.` To keep the expression and to stop the warning, start the header or the expression with `//`. In the horizontal conditions part, only the expression can start with `//`.

In a lookup table, the HC and RET headers do not belong to the columns under them. An empty cell between or after these headers is correct when it has no expression under it.

![A lookup table example](../../../ref-guide-images/lookupTableExample.jpeg)

*A lookup table example*

The first cell of column titles must be merged on all rows that contain horizontal condition values. The height of the titles row is determined by the first cell in the row. For example, see the **Country** cell in the previous example. Each horizontal condition takes one of these rows, or several rows when its values are merged down. A table that declares as many HC columns as there are rows of horizontal condition values reads each row as a horizontal condition of its own, whatever values are merged down.

A horizontal condition value merged across several columns returns the values of all these columns as one array when the RET column is one column wide and either its parameter is declared as an array, or it has neither a parameter nor an expression and the table returns an array. A CRET column, which collects the results, keeps a rule for each column. For more information, see [Merged Horizontal Condition Values](08-lookup-tables-overview.md#merged-horizontal-condition-values).

A table can start its lookup part, an HC or RET column, in the first column, with no vertical condition or Rule column before it. Then the horizontal condition values take one row for each horizontal condition, as the first of them sets, and a value merged down over these rows applies to each condition. When a value is merged down into the rule values, or the rows of the values are not one for each horizontal condition, OpenL Tablets reports `Vertical condition is mandatory for Lookup table.`

If the RET column is merged over several columns, each rule takes as many columns of values as the RET column. The values under the horizontal conditions must fill whole groups of such columns: when the last group is narrower, OpenL Tablets reports the table as an error. A column after the last whole group is left out when it holds no values or has no horizontal condition value above it, such as a note written beside the values.

A title cell of a vertical condition must not be merged into the horizontal conditions part. OpenL Tablets reports such a cell as an error, names the vertical condition and the horizontal condition it spans, and points to the cell. This error also appears when a row that belongs elsewhere, such as the properties row, is placed in the titles row.

To use multiple column parameters for a condition, return, or action, merge the column header and expression cells. Use this approach if a condition cannot be presented as a simple AND combination of one-parameter conditions.

![Example of the merged column header and expression cells](../../../ref-guide-images/exampleMergedColumnHeaderExpressionCells.png)

*Example of the merged column header and expression cells*

Any type of decision tables described previously, that is, Simple Rules, Smart Rules, Simple Lookup, and Smart Lookup, can be transformed into a Rules table with a detailed condition and return column declaration. Rules table is the most generic but least frequently used table type because other table types have simplified syntax and inbuilt logic satisfying specific business needs in a more user-friendly way.

Colors identify how values are related to conditions. The same table represented as a decision table is as follows:

![Lookup table representation as a decision table](../../../ref-guide-images/lookupTableRepresentationDecisionTable.jpeg)

*Lookup table representation as a decision table*
