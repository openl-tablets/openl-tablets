#### Test Table

This section describes test tables and context variables available in these tables. The following topics are included:

-   [Understanding Test Tables](#understanding-test-tables)
-   [Context Variables Available in Test Tables](02-context-variables-available-in-test-tables.md#context-variables-available-in-test-tables)
-   [Creating a Test Table for a Spreadsheet or Decision Table with SpreadsheetResult as Input Parameter](03-creating-a-test-table-for-a-spreadsheet-or-decision-table-with-spreadsheetresult-as-input-parameter.md#creating-a-test-table-for-a-spreadsheet-or-decision-table-with-spreadsheetresult-as-input-parameter)

##### Understanding Test Tables

A **test table** is used to perform unit and integration tests on executable rule tables, such as decision tables and spreadsheet tables. It calls a particular table, provides test input values, and checks whether the returned value matches the expected value.

For example, in the following diagram, the table on the left is a decision table but the table on the right is a unit test table that tests data of the decision table.

![Decision table and its unit test table](../../../ref-guide-images/decisionTableItsUnitTestTable.png)

*Decision table and its unit test table*

A test table has the following structure:

1.  The first row is the table header, which has the following format:

    `Test <rule table name> <test table name>`

    **Test** is a keyword that identifies a test table. The second parameter is the name of the rule table to be tested. The third parameter is the name of the test table and is optional.

1.  The second row provides a separate cell for each input parameter of the rule table followed by the **\_res\_** column, which typically contains the expected test result values.
2.  The third row contains display values intended for business users.
    Each column has a display value of its own: a display value merged over several columns is reported as an error.
3.  Starting with the fourth row, each row is an individual test case.

For more information on how to specify values of input parameters and expected test results of complex constructions, see [Specifying Data for Aggregated Objects](../07-data-table/04-specifying-data-for-aggregated-objects.md#specifying-data-for-aggregated-objects) and [Ensuring Data Integrity](../07-data-table/05-ensuring-data-integrity.md#ensuring-data-integrity).

An input parameter or an expected result of a Java interface type takes its values the same way, even when the interface has getters only. The test builds an object of the interface and sets the values of its cells on it. For example, **\_res\_.state** checks the **state** property of the **TableProperties** that a rule returns with **$properties**.

If a test table field is a list or a map, it can be used to create a data table or test table in the same way as for data tables as described in [Specifying Data in Data Tables with List and Map Fields](../07-data-table/03-specifying-data-in-data-tables-with-list-and-map-fields.md#specifying-data-in-data-tables-with-list-and-map-fields).

**Note for experienced users:** Test tables can be used to execute any Java method. In this case, a spreadsheet table that calls the method must be used as a proxy.

When a test table is called, the OpenL Tablets engine calls the specified rule table for every row in the test table and passes the corresponding input parameters to it.

If there are several rule tables with a different number of parameters but identical names and a test table is applicable to all rule tables, the test table is matched with the rule table which list of test input parameters matches exactly the list of rules input parameters in the test table. If there are extra parameters in all rule tables, or input parameters of multiple rule tables match test input parameters exactly, the **Method is ambiguous** message is displayed.

Application runtime context values are defined in the runtime environment. Test tables for a table, overloaded by business dimension properties, must provide values for the runtime context significant for the tested table. Runtime context values are accessed in the test table through the **\_context\_** prefix. An example of a test table with the context value Lob follows:

![An example of a test table with a context value](../../../ref-guide-images/exampleTestTableContextValue.png)

*An example of a test table with a context value*

For a full list of runtime context variables available, their description, and related Business Dimension versioning properties, see [Context Variables Available in Test Tables](02-context-variables-available-in-test-tables.md#context-variables-available-in-test-tables).

Tests are numbered automatically. In addition to that, ID (*id*) can be assigned to the test table thus enabling a user to use it for running specific test tables by their IDs as described in [OpenL Studio Guide > Running the Tests of a Table](../../../../openl-studio/editing-testing.md#running-the-tests-of-a-table).

The **\_description\_** column can be used for entering useful information.

The **\_error\_** column of the test table can be used for a test algorithm where the **error** function is used. The OpenL Tablets Engine compares an error message to the value of the **\_error\_** column to decide if test is passed.

![An example of a test table with an expected error column](../../../ref-guide-images/exampleTestTableExpectedErrorColumn.png)

*An example of a test table with an expected error column*

When the **error** function is called with an object, the test table checks the fields of that object, such as **\_error\_.errors[0].theCode**. A step of a spreadsheet result is checked by its name, such as **\_error\_.$Code** or **\_error\_.errors[0].$Code**. A field or step that the object does not have fails the test case with a message such as **Field 'BlaBla' is not found in the error of type 'String[]'.**

###### Checking the Elements of an Array Result

A result can hold an array or a list of objects, such as the `vehicles` field of a datatype or a spreadsheet step that calls a rule for each vehicle. A test table checks the elements in one of the following ways:

-   **By index** — `_res_.$Rates[1].$Premium` checks the `Premium` step of the second element of the `Rates` step. The other elements are not checked.
-   **By rows** — `_res_.$Rates.$Premium` has no index, so each row of the test case gives the expected value of the next element.

The following test case expects two elements in the `Rates` step. The `ID` cell is merged over the two rows:

| \_id\_ | vehicles.make | vehicles.year | \_res\_.$Rates.$Make | \_res\_.$Rates.$Premium | \_res\_.$Total |
|---|---|---|---|---|---|
| ID | Make | Year | Make | Premium | Total |
| 1 | Ford | 2020 | Ford | 100 | 250 |
| | Audi | 2022 | Audi | 150 | |

The following rules apply to the columns without an index:

-   The elements are compared in their order, and all of them are compared. A missing element, an extra element or another order fails the test case.
-   Each row is an element of its own, even if its values equal the values of the row above.
-   A blank cell in a row of an element expects no value in that field, even if the field has a default value.
-   A row without values expects an element without values if a row with values follows it. The blank rows after the last value expect no elements. An element without a value at the end of the array is the same as a missing element.
-   A cell merged over several rows gives one element if the other cells of the element are blank or merged in these rows. If another cell has a value there, each row is an element, and all of them take the value of the merged cell.
-   A column of an array field, such as `_res_.$Rates.$Tags`, can take several rows of one element: leave the other cells of the element blank or merge them.
-   A column of an array in an array, such as `_res_.$Rates.$Coverages.$Limit`, groups the rows by the columns of the outer element, such as `_res_.$Rates.$Make`. The rows of one outer element have the outer cells merged, blank or equal. If two outer elements next to each other have equal values, add the `_res_.$Rates._PK_` column and give each element its own key. The key is not compared with the result.
-   A field of the result that is not in an array, such as `_res_.$Total`, takes its expected value from the first row of the test case.
-   A precision, such as `_res_.$Rates.$Premium (2)`, applies to each element. The precision `(sf)` takes the figures of the cell of each value.
-   If several overloaded rules fit the test table, a rule whose result has the field itself is selected before a rule that returns an array of such results.

If OpenL Tablets projects are accessed and modified through OpenL Studio, UI provides convenient utilities for running tests and viewing test results. For more information on using OpenL Studio, see [OpenL Studio Guide](../../../../openl-studio/index.md).
