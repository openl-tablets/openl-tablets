#### Constants Table

A **constants** table allows defining constants of different non-custom types. These constants can be then used across the whole project and they do not have to be listed as input parameter in the table header.

A rule can change a date it reads from a constant without changing the stored date. This also applies to dates
in nested date arrays and mixed `Object[]` arrays. Spreadsheet cells that name a constant without `=`,
ColumnMatch results and decision table results also give the rule its own dates. This includes lists and
arrays that combine constants and formulas.

Assigning a new date to `TERMS[0]` changes only the copy. To use the changed array later in the rule, first
store `TERMS` in a variable and update the element of that variable. A Data table row that stores a date from
a constant keeps its own value. Changing that value can affect later reads of the row. The constant stays unchanged.

An example of a constants table and constants usage is as follows.

![Constants table and usage example](../../../ref-guide-images/constantsTableUsageExample.png)

*Constants table and usage example*

In this example, users can create names for some values and use those in rule cells without the “=” symbol. Constants are used in the body of the table but are not listed in the header as input.

The format of the constants table is as follows:

1.  The first row is a table header, which has the following format:

    Constants \<optional table name\>

1.  The second row contains cells with a type, name, and value of the constant.

An expression can be used for a constant, for example, 1/3. To define an empty string, use the \_DEFAULT\_ value.
