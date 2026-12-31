##### Auto Type Discovery Usage

OpenL Tablets determines the cell data type automatically without its definition for a row or column. A user can turn on or off this behavior using the **autoType** property. If any row or column contains explicit data type definition, it supersedes automatically determined data type. The following example demonstrates that any data type can be correctly determined in auto mode. A user can put the mouse cursor over the “=” symbol to check the type of the cell value in OpenL Studio.

![Auto Type Discovery Property Usage inside Spreadsheet table](../../../ref-guide-images/autoTypeDiscoveryPropertyUsageInside.png)

*Auto Type Discovery Property Usage inside Spreadsheet table*

The SpreadsheetResult cell type is automatically determined if a user refers to it from another table according to the following logic:

1.  Search for a cell with the same name is performed through all spreadsheets, and its type is set for the current cell.
2.  If several spreadsheets have cells with the same name but different types, the nearest common type is set for the current cell.

**Recommendation:** To ensure the system identifies types correctly, within the project, use data of the same type in the steps with the same name.

This logic also works when a user explicitly defines the type of the value as common SpreadsheetResult, for instance, in the following input parameter definition:

![Defining the value type as SpreadsheetResult](../../../ref-guide-images/definingValueTypeSpreadsheetresult.jpeg)

*Defining the value type as SpreadsheetResult*

However, there are several limitations of auto type discovering when the system cannot possibly determine the cell data type:

-   Type identification algorithm cannot correctly identify the cell type when a cell refers to another cell with the same name because of occurred circular dependencies.

    ![Limitation for referring to another cell with the same name](../../../ref-guide-images/autoTypeDiscoveryUsage.png)

    *Limitation for referring to another cell with the same name*

-   A user explicitly defines the return type of other Rules tables, such as Decision tables, as common SpreadsheetResult as follows:

    ![Explicitly defining the return type of other rules tables](../../../ref-guide-images/autoTypeDiscoveryUsage_1.png)

    *Explicitly defining the return type of other rules tables*

    The type of undefined cells must be explicitly defined as a custom spreadsheet result type or any other suitable type to avoid uncertain Object typing.

-   Steps refer to each other in a circle, for example, when a spreadsheet table calls itself, or when steps of several spreadsheet tables read each other. OpenL Tablets compiles the formulas of the circle several times, until the types of all its steps are known. The order of the tables and of the steps does not matter. The type of a step comes from the values its formula gives besides the steps of the circle. For example, `= year > 0 ? CalculatePremium(year - 1).$Premium : 1.5` gives the Double type to the **Premium** step.

    A step needs an explicitly defined type when nothing in the circle tells its type, for example, `= CalculatePremium(year - 1).$Premium` in the **Premium** step. Such a step is of the Object type. A formula that computes a value from it gets an error, such as `Operator 'multiply(java.lang.Object, int)' is not found.`

    An explicitly defined type also sets the type when the circle gives another one than expected. In the example below, the **Premium** step is always Double:

    ![Defining a cell type explicitly](../../../ref-guide-images/autoTypeDiscoveryUsage_2.png)

    *Defining a cell type explicitly*
