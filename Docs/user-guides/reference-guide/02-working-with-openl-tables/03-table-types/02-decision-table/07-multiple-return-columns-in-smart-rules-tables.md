###### Multiple Return Columns in Smart Rules Tables

A smart rules table can contain up to three return columns. If the first return column contains a non-empty result, it is returned, otherwise, the next return column is scanned until the non-empty result is found or the last return column is verified. A return column after the one that gave the result is not calculated, so a formula or a rule call in it does not run.

A return column can have no title. If a return column without a title has a value in a rule, the table never returns the value of the columns after it for this rule. OpenL Tablets shows a warning for such a column before the first return column with a title, but only when it hides a value of a later return column in the same rule. A column that hides the result of each rule is most likely a condition with a missing title. OpenL Tablets reports the error `Smart table has unmatched title ''.` A formula in the column causes no message, because it can give an empty result.

The following example illustrates a table with multiple return columns.

![Example of a smart rules table with multiple return columns](../../../ref-guide-images/exampleSmartRulesTableMultipleReturn.jpeg)

*Example of a smart rules table with multiple return columns*

In this example, the **QuoteVolume** rule has one condition, **Coverage Type,** and two return columns, **Volume 1** and **Volume 2.** An example of the test table for this rule table is as follows.

![Example of the test table for a rule table with multiple return columns](../../../ref-guide-images/exampleTestTableRuleTableMultiple.png)

*Example of the test table for a rule table with multiple return columns*

In the test table, **Plan 1** is not of the **Medical** coverage type, so the second rule line is applied. In the test table, for the first test case, both **History Premium** and **History Rate** are provided, so **Volume** is calculated as 480 by the rule of **Volume 1** column. For the second and third test case, one of inputs is missing, so **Volume 1** returns an empty result, and the second return column calls another rule causing the result of 500 returned.

**Note for experienced users:** In case of a complex return object, only one compound return consisting of several return columns is allowed. All other returns can be defined using the formulas, that is, the `new() `operator or by calling another rule that returns the object of the corresponding type. For more information on complex return objects, see [Result of Custom Data Type in Smart and Simple Rules Tables](06-result-of-custom-data-type-in-smart-and-simple-rules-tables.md#result-of-custom-data-type-in-smart-and-simple-rules-tables).
