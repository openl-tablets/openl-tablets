# OpenL Tablets — Table Types

An OpenL Rules Table or just a Table is a tabular representation of business logic.

## How a Table Is Built

A table is a rectangular block of cells on a worksheet. Rows are read top to bottom, in a fixed order.

| Row              | Presence                        | Contains                                                    |
|------------------|---------------------------------|-------------------------------------------------------------|
| Header           | always, first row               | Keyword, return type, name, parameters — one merged cell     |
| Properties       | optional, right after header    | `properties` \| `<propertyName>` \| `<value>`, one per row   |
| Structure        | per table type                  | Column roles: `C1`, `RET1`, field names, argument paths      |
| Titles           | per table type                  | Business names of the columns, shown to the author           |
| Body             | always                          | The data: one rule, field, step, test case or value per row  |

- **A blank row or column ends the table.** OpenL reads the block until the first empty line, so a blank line inside
  a table splits it and drops everything below. A row with nothing under the cells read above it ends the table too:
  under a header of one cell, that is a row whose first cell is empty.
- **The header cell is merged across the full width** of the table. The header is what identifies the table: its
  first word must be a keyword from [Table Type Keywords](#table-type-keywords), or the block is not a table at all.
- **A block whose first cell is not a keyword is kept as-is** and shown under a shortened form of that cell's text.
  It compiles to nothing.
- **Merged cells carry meaning**, not just formatting. Merged down rows, a cell groups the rows it spans; merged
  across columns, it declares one condition over several columns — a range, or a group of columns beneath one
  title. In a lookup the two directions say different things: the top-left cell's **height** covers the rows of the
  arguments written across the top, its **width** the arguments written down the left.
- **A cell starting with `=` is an expression**, evaluated against the table's parameters and the module's rules.

### Reading the Examples

Each line below is one worksheet row and `|` separates cells. A comment after `<-` explains the row. A cell that
belongs to a merge is marked with the direction it continues from:

- `←` — merged with the cell to its **left** (the merge runs across columns)
- `↑` — merged with the cell **above** (the merge runs down rows)

```
| Datatype Policy | ←   | ←  |  <- the header, one cell merged across the whole table
| String          | id  |    |  <- body: one field per row
| Integer         | age | 18 |
```

The header is always one cell merged across the full width, so later examples write it as a single wide cell
without repeating the `←`.

## Header Syntax

```
TBasic <returnType> <tableName>(<param1Type> <param1>, <param2Type> <param2>, ...)
Method <returnType> <tableName>(<param1Type> <param1>, <param2Type> <param2>, ...)
Spreadsheet <returnType> <tableName>(<param1Type> <param1>, <param2Type> <param2>, ...)
Rules <returnType> <tableName>(<param1Type> <param1>, <param2Type> <param2>, ...)
SimpleRules [Collect [as <type> [and <type>]]] <returnType> <tableName>(<param1Type> <param1>, <param2Type> <param2>, ...)
SmartRules [Collect [as <type> [and <type>]]] <returnType> <tableName>(<param1Type> <param1>, <param2Type> <param2>, ...)
SimpleLookup [Collect [as <type> [and <type>]]] <returnType> <tableName>(<param1Type> <param1>, <param2Type> <param2>, ...)
SmartLookup [Collect [as <type> [and <type>]]] <returnType> <tableName>(<param1Type> <param1>, <param2Type> <param2>, ...)
Environment [<tableName>]
Properties [<tableName>]
Run <executableTableName> [<tableName>]
Test <executableTableName> [<tableName>]
Data <dataType> <tableName>
Datatype <tableName> [extends <parentType>]
Datatype <tableName><<enumerationType>>
Constants [<tableName>]
```

`Collect` returns all matching results as an array or a collection. `as <elementType>` names the element type of a
`List`, `Set` or `Collection`, and `as <keyType> and <valueType>` the types of a `Map`.

> [!Note]
> All names in the header (table name, parameter names, datatype names) must follow Java identifier rules: start with
> a letter of any script, `_` or `$`, followed by letters, digits, or underscores. No spaces or special characters
> allowed.

### Table Type Keywords

* `Datatype` - defines a custom data type (generates a Java Bean class)
* `Constants` - defines named constants of non-custom types (primitive or standard Java types)
* `Environment` - defines the imports and the dependencies of a module. The modules and projects that depend on the
  module get its imports too
* `Properties` - defines inherited properties for a scope (worksheet, workbook, or module)
* `Rules` - decision table with standard condition and return column structure
* `SimpleLookup` - decision table with vertical and horizontal conditions (lookup-style)
* `SimpleRules` - decision table with auto-inferred equality conditions (simplified Rules)
* `SmartLookup` - decision table with smart condition matching (ranges, collections, patterns) and vertical/horizontal
  conditions
* `SmartRules` - decision table with smart condition matching (ranges, collections, patterns) and auto-inferred
  conditions (simplified Rules)
* `Spreadsheet` - calculation table with named rows and columns, supporting cell references and expressions
* `Method` - executes a block of OpenL/Java code and returns a result; DEPRECATED, use Spreadsheet or Groovy scripts
  instead
* `TBasic` - structured programming table with explicit control flow (loops, conditionals) in cells; DEPRECATED, use
  Spreadsheet or Groovy scripts instead
* `Data` - relational data table defining a named collection of typed records; supports nested structures and
  foreign-key-style references to other Data tables
* `Test` - unit test table for any rule table, with special columns for expected results, descriptions, and error
  expectations
* `Run` - table for executing a rule table multiple times with different inputs, like Test table but without result
  validation; useful for batch execution and benchmarking
* `TablePart` - DEPRECATED, use xlsx file format which supports more rows and columns instead
* `ColumnMatch` - DEPRECATED, use Combination of Rules and Spreadsheet instead

## Properties and Metadata

Every table except Properties and Environment can hold properties of its own, in a properties section:

- **Right after the header**, before the rows of the table itself, one property per row.
- **The first cell holds the keyword `properties`**, in lower case, merged down over all the property rows.
- **The property name goes in the second column, its value in the third.** A table narrower than three columns is
  widened for them: its other rows merge their last cell across the added columns.
- **A row without the keyword is no property.** Right under the header it is the first row of the table itself, so a
  `<propertyName> | <value>` row becomes its titles or its first rule, step or record.
- **A table property overrides the inherited one** — set by a [Properties](#properties-properties) table for a
  worksheet, workbook or module, or by the file or folder name. See the [Properties Reference](#properties-reference).

```
| Spreadsheet SpreadsheetResult Quote(Policy policy)         |
| properties | description   | Main rating entry point        |  <- the keyword, merged down over both properties
| ↑          | tags          | Rating                         |
| Step       | Formula       | ←                              |  <- titles: Formula widened over the third column
| Premium    | = policy.rate | ←                              |
```


## Table Type Details

### Decision Table (`DT` / `Rules`)

Evaluates multiple conditions and returns a result. The most common table type.

- **Header:** `Rules Double getPremium(Policy p, String region)`
- **Condition columns:** `C1`, `C2`, ... — each maps to an input parameter expression
- **Return column:** `RET` — the return value
- **Action columns:** `A1`, `A2`, ... — side-effect actions (no return)
- **Comment columns:** no header, or a header that starts with `//` — ignored. An expression under an empty header
  gets a warning, unless the expression starts with `//` too
- **Horizontal conditions:** `HC1`, `HC2`, ... — conditions along the column axis (lookup-style), after the vertical
  conditions; an `HC` header takes one column
- A lookup part in the first column, with no `C` or Rule column before it: the `HC` values take one row per `HC`, and
  a value may be merged down only within these rows
- A column past the last whole group of a `RET` merged over several columns is left out when it holds no values or
  has no `HC` value above it, such as a note; otherwise the table is an error
- A lookup returns all the values under an `HC` value merged across columns as one array when its `RET` column is one
  column wide and declares an array parameter, or has none and no expression in a table returning an array
- Supports merged cells for multi-row grouping
- A `CRET` return column collects all matching results into an array; the `Collect` keyword is an error here

```
| Rules String Greeting1(Integer hour)                                |
| C1                         | ←           | RET1                    |  <- roles; C1 covers two columns
| min <= hour and hour < max | ←           | greeting + ", World!"   |  <- expressions
| Integer min                | Integer max | String greeting         |  <- declared parameters
| From                       | To          | Greeting                |  <- titles
| 0                          | 12          | Good Morning            |
| 12                         | 18          | Good Afternoon          |
```

> [!Note] `SimpleRules` and `SmartRules` are DT variants with simplified column declarations — they share `XLS_DT` as
> the node type.

### Simple Rules (`SimpleRules`)

Decision table with auto-inferred equality conditions. No explicit `C1`/`RET` column rows needed.

- **Header:** `SimpleRules String getCategory(String productType, Integer age)`
- Condition columns are inferred from parameter names
- Only equality matching (`==`) is supported
- Ideal for flat lookup-style tables with simple inputs

```
| SimpleRules Integer AmPmTo24(Integer ampmHr, String ampm) |
| AM/PM hour | AM or PM | 24 hour                           |  <- titles only, roles are inferred
| 12         | AM       | 0                                 |
| 1-11       | AM       | =ampmHr                           |
| 12         | PM       | 12                                |
```

### Smart Rules (`SmartRules`)

Decision table with smart condition matching — supports ranges, collections, and patterns.

- **Header:** `SmartRules Double getDiscount(Integer age, String region)`
- Conditions can be ranges (`18-65`), comma-separated values (`US, CA`), or `*` (wildcard/any)
- No explicit condition row declarations needed
- A column without a title before the result column hides the result of each rule where it has a value. When this
  occurs in each rule, it gets the error `Smart table has unmatched title ''.` Otherwise, it gets a warning
- Best for human-authored tables with natural value expressions

```
| SmartRules String Greeting4(Integer hour) |
| Hour | ←  | Greeting                      |  <- one argument merged over two columns: a range
| 0    | 12 | Good Morning                  |
| 18   | 22 | Good Evening                  |
```

### Simple Lookup (`SimpleLookup`)

Decision table with both vertical (left) and horizontal (top) conditions.

- **Header:** `SimpleLookup Double getRate(String country, String currency)`
- Left columns: vertical conditions (like `C1`, `C2`)
- Top row(s): horizontal conditions (like `HC1`)
- Intersection cell: the return value
- An argument across the top takes one row, or the rows its values are merged down over; merge the values of every
  column the same way, as OpenL counts the arguments down the last column
- A value across the top merged over several columns applies to each of them
- In a table that returns an array from one column and does not collect, it returns all those columns' values as one
  array, left to right, without the empty cells at its end
- Each of those columns holds one element: commas in its cell separate no values, so `1, 2` is no `Double`
- **One argument has no second axis, so the table carries no title row**: every row from the first is a rule,
  the argument value on the left and the result beside it. A title row written above them is read as a rule too.

```
| SimpleLookup Integer OneArg(String a) |
| Text1 | 1 |  <- already rule R1, not a header
| Text2 | 2 |
```

```
| SimpleLookup Double IsAdequate(CountryCode country, Boolean adequate) |
| Country Code/Adequate | True | False |  <- corner caption; a Simple table binds by position, not by title
| DE                    | 1    | 1     |
| IT                    | 1    | 0.7   |
```

### Smart Lookup (`SmartLookup`)

Same as Simple Lookup but with smart condition matching (ranges, wildcards, collections).

- **Header:** `SmartLookup Double getRate(String country, String currency)`
- Leading arguments run down the left, trailing ones across the top
- The top-left cell spans the rows of the arguments across the top, and as many columns as there are arguments down
  the left
- OpenL counts the arguments across the top by the values down the last column under the corner; a merged one
  counts once
- **How the arguments split between the two axes is the author's**: OpenL reads the split off that corner, so
  three arguments work as one down and two across, or as two down and one across
- A corner title of the form `<vertical>/<horizontal>` names both axes in one cell

```
| SmartLookup Double CoverageRate(CoverageForm form, Integer staff, String area) |
| Coverage Type | Limit    | <= 14 | ←        | >= 15 | ←        |  <- staff, each value over its two areas
| ↑             | ↑        | Low   | High     | Low   | High     |  <- area; the two titles reach down to here
| Basic         | 100      | 20    | 30       | 30    | 66       |
| Basic         | >= 500.0 | 35    | 60       | 60    | 99       |
```

```
| SmartLookup Double Deductible(String coverage, String region, String tier) |
| Coverage      | North | ←       | South | ←       |  <- region, merged down over two rows
| ↑             | ↑     | ↑       | ↑     | ↑       |
| ↑             | Basic | Premium | Basic | Premium |  <- tier
| Collision     | 500   | 250     | 1000  | 500     |
| Comprehensive | 250   | 100     | 500   | 250     |
```

```
| SmartLookup Double[] DeductibleOptions(String coverage, String region, String tier) |
| Coverage      | North | ←   | ←    | ←       | South | ←    | ←       |  <- region, merged down over two rows
| ↑             | ↑     | ↑   | ↑    | ↑       | ↑     | ↑    | ↑       |
| ↑             | Basic | ←   | ←    | Premium | Basic | ←    | Premium |  <- tier, over the values it returns
| Collision     | 250   | 500 | 1000 | 100     | 500   | 1000 | 250     |  <- North, Basic: [250, 500, 1000]
| Comprehensive | 100   | 250 | 500  | 50      | 250   | 500  | 100     |  <- South, Basic: [250, 500]
```

### Spreadsheet (`Spreadsheet` / `Calc`)

Calculation table with named rows and columns; cells reference each other via `$name` syntax.

- **Header:** `Spreadsheet SpreadsheetResult calcLoanPayment(Double principal, Double rate, Integer term)`
- Rows and columns have names; cells may contain expressions or literals
- Cell reference syntax: `$ColumnName$RowName`, `$ColumnName` (current row), `$RowName` (current column)
- Return type can be `SpreadsheetResult` (full result object) or a specific cell type
- `autoType` property (default `true`) infers cell types from values
- A row name merged over every titled column is a caption: no step, no result field, no OpenAPI property, and
  `$Caption` in a formula is not found; merged over some of them, it stays a step

```
| Spreadsheet SpreadsheetResult Premium(Double base) |
| Steps    | Formula                                 |  <- column names, written by the author
| BaseRate | = base                                  |
| Discount | = $BaseRate * 0.1                       |
| Final    | ←                                       |  <- a caption: merged over every titled column
| Total    | = $BaseRate - $Discount                 |  <- last row is the result of a typed return
```

> [!Note] A Spreadsheet can return a `SpreadsheetResult` object, which exposes all named cells as fields — useful for
> complex multi-value outputs.

### Data (`Data`)

Relational data table — defines a named collection of typed records.

- **Header:** `Data Address addressBook`
- Row 1: field names (matching `Address` datatype fields)
- Row 2: descriptive titles (optional)
- Row 3+: data rows
- Use `this` as a field name to reference the data type itself (for scalar arrays)
- Supports nested structures and foreign-key-style references to other Data tables

```
| Data Address addressBook          |
| city   | zip   | country.code     |  <- field names, nested by path
| City   | ZIP   | Country          |  <- titles
| Prague | 11000 | CZ               |
| Vienna | 1010  | AT               |
```

### Datatype (`Datatype`)

Defines a custom Java-like data type (generates a Java class at compile time).

- **Header:** `Datatype Policy`
- **Columns:** `Type`, `Name` (required); `Default`, `Description`, `Mandatory`, `Example` (optional; need column header
  row)
- Supports inheritance: `Datatype AutoPolicy extends Policy`
- Types can be primitive, Java types, or other Datatypes
- Default column header row is omitted when only Type and Name are used

```
| Datatype USState |
| String | name    |  <- Type and Name only: no column header row needed
| String | code    |
```

With more than two columns the roles are named in a header row:

```
| Datatype Policy                                       |
| Type    | Name  | Default | Mandatory | Description   |
| String  | id    |         | true      | Policy number |
| Integer | age   | 18      |           |               |
```

> [!Note] Generated classes are placed in the package defined by the `datatypePackage` property, by default
> `org.openl.generated.beans`. Each part of the package is Latin letters, digits and `_`, does not start with a digit
> and is not a word Java reserves, such as `enum`, `class` or `true`; another value does not compile.

### Vocabulary (`Datatype` with a base type)

Names the values one scalar type may take — an alias datatype. Written with the `Datatype` keyword and the base
type in angle brackets; OpenL Studio calls this table type `Vocabulary`.

- **Header:** `Datatype CountryCode <String>`
- **Body:** one accepted value per row, no columns and no titles
- The base type must be a simple type (`String`, `Integer`, `Double`, `Date`, ...), never a datatype
- Used as a type anywhere a simple type is: a field of a datatype, a rule argument, a return type
- A value outside the list is a compilation error wherever it is written

```
| Datatype CountryCode <String> |
| DE                            |
| BE                            |
| NL                            |
```

### Configuration (`Environment`)

Declares the imports and the dependencies of a module.

- **Header:** `Environment` (no signature)
- **Commands (column 1 = command, column 2 = value, one per row):**
    - `dependency <moduleName>` — include another module's rules
    - `include <path>` — read the tables of another workbook, the path relative to the folder of this one
    - `import <package>` — the types of a package; `<package>.*` is the same
    - `import <fully.qualified.ClassName>` — one Java class
    - `import <fully.qualified.ClassName>.*` — the static methods of the class, called without the class name
    - `language <ruleSetName>` — parsed and ignored; support was dropped
- **Import scope:** the modules that depend on the module get its imports too. The modules that depend on them get the
  imports as well. A module depends on another one through `dependency` or through a project dependency of `rules.xml`.
- **Import check:** OpenL Studio tells about an import the project does not need, on its cell. A warning tells about an
  import of no class and no package, an import that repeats another one, and an import OpenL gives by default. An
  information message tells about an import no table of the project uses. A dependent project can still use it.

```
| Environment                          |
| dependency | AutoPolicyCalculation   |
| import     | org.openl.rules.helpers |
```

> [!Note] For project-level dependencies (cross-project), use `<dependencies>` in `rules.xml` instead. `Environment`
> handles within-project module-to-module dependencies.

### Method (`Method` / `Code`)

Executes a block of OpenL/Java code and returns a result.

- **Header:** `Method String formatAddress(Address a)`
- Body: one or more OpenL expressions; the **last** expression is the return value (no `return` keyword)
- Can call any other rule table or Java method
- Useful for helper logic too complex for a decision table

```
| Method String formatAddress(Address a)  |
| a.city + ", " + a.country               |
```

### Test (`Test` / `Testmethod`)

Unit test table for any rule table. Executed by the Maven plugin's `test` goal and in OpenL Studio.

- **Header:** `Test calculatePremium testPremiumScenarios`
- Input columns: one per parameter of the tested rule
- **Special columns:**
    - `_res_` — expected result
    - `_description_` — human-readable test case description
    - `_error_` — expected error message (for negative tests)
    - `_context_` — runtime context values (date, locale, etc.)
- Rows without `_res_` are skipped in validation but still execute

```
| Test IsAdequate IsAdequateTest       |
| countryCode | isAdequate | _res_    |  <- argument paths, then the expectation
| Country     | Adequate   | Score    |  <- titles
| CH          | True       | 1        |
| IT          | False      | 0.7      |
```

An argument of a datatype takes one column per field, addressed by path: `policy.driver.age`.

A collection in a path takes an index, or an element in each row of the test case. The expected result takes both forms
too: `_res_.$Rates[1].$Premium` checks one element, `_res_.$Rates.$Premium` checks all the elements in their order.

### Run (`Run` / `Runmethod`)

Executes a rule table multiple times with different inputs; no result validation.

- **Header:** `Run calculatePremium runPremiumBatch`
- Same column structure as Test but without `_res_`
- Used for batch execution, benchmarking, and integration scenarios

```
| Run IsAdequate IsAdequateBatch |
| countryCode | isAdequate      |
| Country     | Adequate        |
| CH          | True            |
```

### Column Match (`ColumnMatch`)

Decision tree that scores or matches inputs against weighted criteria.

- **Header:** `ColumnMatch SCORE Double assessRisk(RiskInput input)`
- **Algorithms:** `MATCH`, `SCORE`, `WEIGHTED`
- **Mandatory columns:** `Names` (argument references), `Operations` (`match`, `min`, `max`), `Values`
- `SCORE` and `WEIGHTED` also require a `Weight` column
- `MATCH` maps conditions to a single return; `SCORE` computes a weighted sum

```
| ColumnMatch SCORE Double assessRisk(RiskInput input) |
| Names        | Operations | Values | Weight         |
| input.age    | match      | 18-25  | 10             |
| input.claims | match      | >= 3   | 25             |
```

### TBasic (`TBasic` / `Algorithm`)

Structured programming table with explicit control flow (loops, conditionals) in cells.

- **Header:** `TBasic Double computeAmortization(Double principal, Double rate, Integer n)`
- Table rows correspond to algorithm steps; control flow via cell values: `IF`, `FOR`, `WHILE`, `RETURN`
- Supports user-defined subroutines and precondition/postcondition sections
- Best for complex iterative algorithms that cannot be expressed as a decision table

```
| TBasic Double Amortize(Double principal, Integer n) |
| Operation | Condition | Action    | Return          |
| WHILE     | n > 0     | n = n - 1 |                 |
| RETURN    |           |           | principal       |
```

### Properties (`Properties`)

Sets inherited properties for a scope: worksheet, workbook, or module.

- **Header:** `Properties` (no signature)
- Row 1: `scope` value — `Worksheet`, `Workbook`, or `Module`
- Subsequent rows: `<propertyName>` | `<value>` pairs
- At most **one** Module-scoped Properties table per module
- Properties cascade: Module → Workbook → Worksheet → Table

```
| Properties                  |
| scope         | Module      |  <- required: the scope the properties apply to
| effectiveDate | 2024-01-01  |
| lob           | Auto, Home  |
```

> [!Note] Properties defined here are inherited by all tables in the scope. A table-level property always overrides
> inherited values. See the [Properties Reference](#properties-reference) below.

### Constants (`Constants`)

Defines named constants of non-custom types accessible across the module.

- **Header:** `Constants` (no signature, optional name)
- **Columns:** `Type`, `Name`, `Value` (or expression)
- Types must be primitive or standard Java types (not user-defined Datatypes)
- Use `_DEFAULT_` as the value to represent an empty string constant

```
| Constants                     |
| Integer | MAX_AGE     | 65    |
| String  | DEFAULT_LOB | Auto  |
```

### Table Part (`TablePart`)

Splits a large table across multiple worksheets in the **same workbook**.

- **Header:** `TablePart myLargeTable row 1 of 3`
- Split types: `row` (vertical split) or `column` (horizontal split)
- All parts must be in the same Excel file
- Applicable to: Decision Table, Data, Test, Run tables
- For `column` splits, the header row is repeated in each part

```
| TablePart myLargeTable row 1 of 3 |
| ... the first slice of rows ...   |
```

---

## Properties Reference

All 41 properties from `DefaultPropertyDefinitions.java`, ordered by group.

| Property                   | Display Name               | Group    | Type                        | Applicable Tables        | Notes                                                          |
|----------------------------|----------------------------|----------|-----------------------------|--------------------------|----------------------------------------------------------------|
| `name`                     | Name                       | Info     | String                      | ALL                      | Deprecated — removed                                           |
| `category`                 | Category                   | Info     | String                      | ALL                      | Format: `Category-Subcategory`                                 |
| `createdBy`                | Created By                 | Info     | String                      | ALL                      | sys: set on first save                                         |
| `createdOn`                | Created On                 | Info     | Date                        | ALL                      | sys: set on first save                                         |
| `modifiedBy`               | Modified By                | Info     | String                      | ALL                      | sys: updated on each edit                                      |
| `modifiedOn`               | Modified On                | Info     | Date                        | ALL                      | sys: updated on each edit                                      |
| `description`              | Description                | Info     | String                      | ALL                      | Free-text documentation                                        |
| `tags`                     | Tags                       | Info     | String[]                    | ALL                      | Comma-separated search tags                                    |
| `version`                  | Version                    | Version  | String                      | DT, SPR, TBASIC, CM, MTH | Format: `N.N.N`, three numbers; another form warns             |
| `active`                   | Active                     | Version  | Boolean                     | DT, SPR, TBASIC, CM, MTH | Default: `true`; one active per group                          |
| `effectiveDate`            | Effective Date             | Business | Date                        | DT, SPR, TBASIC, CM, MTH | Rule active from this date                                     |
| `expirationDate`           | Expiration Date            | Business | Date                        | DT, SPR, TBASIC, CM, MTH | Rule inactive after this date                                  |
| `startRequestDate`         | Start Request Date         | Business | Date                        | DT, SPR, TBASIC, CM, MTH | Production usage start date                                    |
| `endRequestDate`           | End Request Date           | Business | Date                        | DT, SPR, TBASIC, CM, MTH | Production usage end date                                      |
| `caRegions`                | Canada Region              | Business | CaRegionsEnum[]             | DT, SPR, TBASIC, CM, MTH | CA region filter                                               |
| `caProvinces`              | Canada Province            | Business | CaProvincesEnum[]           | DT, SPR, TBASIC, CM, MTH | CA province filter                                             |
| `country`                  | Countries                  | Business | CountriesEnum[]             | DT, SPR, TBASIC, CM, MTH | Country filter                                                 |
| `region`                   | Region                     | Business | RegionsEnum[]               | DT, SPR, TBASIC, CM, MTH | Economic region filter                                         |
| `currency`                 | Currency                   | Business | CurrenciesEnum[]            | DT, SPR, TBASIC, CM, MTH | Currency filter                                                |
| `lang`                     | Language                   | Business | LanguagesEnum[]             | DT, SPR, TBASIC, CM, MTH | Language filter                                                |
| `lob`                      | LOB                        | Business | String[]                    | DT, SPR, TBASIC, CM, MTH | Line of business filter                                        |
| `origin`                   | Origin                     | Business | OriginsEnum                 | DT, SPR, TBASIC, CM, MTH | Rule origin hierarchy                                          |
| `usregion`                 | US Region                  | Business | UsRegionsEnum[]             | DT, SPR, TBASIC, CM, MTH | US region filter                                               |
| `state`                    | US States                  | Business | UsStatesEnum[]              | DT, SPR, TBASIC, CM, MTH | US state filter                                                |
| `nature`                   | Nature                     | Business | String                      | DT, SPR, TBASIC, CM, MTH | Nature/type filter                                             |
| `id`                       | ID                         | Dev      | String                      | DT, SPR, TBASIC, CM, MTH | Unique ID; pattern `[a-zA-Z_][a-zA-Z0-9_]*`                    |
| `buildPhase`               | Build Phase                | Dev      | String                      | Removed in 6.0.0         | Values: `common`, `vocabulary[N]`, `main[N]`                   |
| `validateDT`               | Validate DT                | Dev      | ValidateDTEnum              | DT                       | On/Off DT validation mode                                      |
| `failOnMiss`               | Fail On Miss               | Dev      | Boolean                     | DT                       | Default: `false`; error if no rows match                       |
| `scope`                    | Scope                      | Dev      | String                      | PROP                     | `Worksheet`, `Workbook`, or `Module`                           |
| `priority`                 | Priority                   | Dev      | Integer                     | PROP                     | Default: `0`; for global properties ordering                   |
| `datatypePackage`          | Datatype Package           | Dev      | String                      | DTA                      | Default: `org.openl.generated.beans`                           |
| `spreadsheetResultPackage` | Spreadsheet Result Package | Dev      | String                      | PROP                     | Default: `org.openl.generated.spreadsheetresults`              |
| `cacheable`                | Cacheable                  | Dev      | Boolean                     | Removed in 6.0.0         | Cache results for variations                                   |
| `recalculate`              | Recalculate                | Dev      | RecalculateEnum             | Removed in 6.0.0         | Recalculation strategy for variations                          |
| `emptyResultProcessing`    | Empty Result Processing    | Dev      | DTEmptyResultProcessingEnum | DT                       | Default: `SKIP`                                                |
| `precision`                | Precision                  | Dev      | String                      | TEST                     | Decimal precision for result comparison                        |
| `tableStructureDetails`    | Table Structure Details    | Dev      | Boolean                     | SPR                      | Default: `false`; adds structure metadata to output            |
| `autoType`                 | Auto Type Discovery        | Dev      | Boolean                     | SPR                      | Default: `true`; infers Spreadsheet cell types                 |
| `calculateAllCells`        | Calculate All Cells        | Dev      | Boolean                     | SPR                      | Default: `true`; calculate all cells regardless of return type |
| `parallel`                 | Concurrent Execution       | Dev      | Boolean                     | DT, SPR, TBASIC, CM, MTH | Default: `false`; enable parallel row evaluation               |

The `Business` properties are the built-in ones. A project adds its own and changes their values in its folder
`business-properties`, see [Business Properties](business-properties.md).

**Table abbreviations:** DT = Decision Table, SPR = Spreadsheet, TBASIC = TBasic, CM = Column Match, MTH = Method,
DTA = Datatype, TEST = Test, PROP = Properties, ALL = all table types.

## Property Applicability Matrix

Rows = key business dimension and dev properties. Columns = applicable table types. ✓ = applicable.

| Property                | DT | SPR | TBASIC | CM | MTH | PROP | DTA | TEST |
|-------------------------|----|-----|--------|----|-----|------|-----|------|
| `effectiveDate`         | ✓  | ✓   | ✓      | ✓  | ✓   | ✓    |     |      |
| `expirationDate`        | ✓  | ✓   | ✓      | ✓  | ✓   | ✓    |     |      |
| `startRequestDate`      | ✓  | ✓   | ✓      | ✓  | ✓   | ✓    |     |      |
| `endRequestDate`        | ✓  | ✓   | ✓      | ✓  | ✓   | ✓    |     |      |
| `caRegions`             | ✓  | ✓   | ✓      | ✓  | ✓   | ✓    |     |      |
| `caProvinces`           | ✓  | ✓   | ✓      | ✓  | ✓   | ✓    |     |      |
| `country`               | ✓  | ✓   | ✓      | ✓  | ✓   | ✓    |     |      |
| `region`                | ✓  | ✓   | ✓      | ✓  | ✓   | ✓    |     |      |
| `currency`              | ✓  | ✓   | ✓      | ✓  | ✓   | ✓    |     |      |
| `lang`                  | ✓  | ✓   | ✓      | ✓  | ✓   | ✓    |     |      |
| `lob`                   | ✓  | ✓   | ✓      | ✓  | ✓   | ✓    |     |      |
| `origin`                | ✓  | ✓   | ✓      | ✓  | ✓   | ✓    |     |      |
| `usregion`              | ✓  | ✓   | ✓      | ✓  | ✓   | ✓    |     |      |
| `state`                 | ✓  | ✓   | ✓      | ✓  | ✓   | ✓    |     |      |
| `nature`                | ✓  | ✓   | ✓      | ✓  | ✓   | ✓    |     |      |
| `version`               | ✓  | ✓   | ✓      | ✓  | ✓   |      |     |      |
| `active`                | ✓  | ✓   | ✓      | ✓  | ✓   |      |     |      |
| `id`                    | ✓  | ✓   | ✓      | ✓  | ✓   |      |     |      |
| `validateDT`            | ✓  |     |        |    |     | ✓    |     |      |
| `failOnMiss`            | ✓  |     |        |    |     | ✓    |     |      |
| `scope`                 |    |     |        |    |     | ✓    |     |      |
| `datatypePackage`       |    |     |        |    |     | ✓    | ✓   |      |
| `cacheable`             | ✓  | ✓   | ✓      | ✓  | ✓   | ✓    |     |      |
| `recalculate`           | ✓  | ✓   | ✓      | ✓  | ✓   | ✓    |     |      |
| `emptyResultProcessing` | ✓  |     |        |    |     | ✓    |     |      |
| `tableStructureDetails` |    | ✓   |        |    |     | ✓    |     |      |
| `autoType`              |    | ✓   |        |    |     | ✓    |     |      |
| `calculateAllCells`     |    | ✓   |        |    |     | ✓    |     |      |
| `parallel`              | ✓  | ✓   | ✓      | ✓  | ✓   | ✓    |     |      |
| `precision`             |    |     |        |    |     | ✓    |     | ✓    |

> [!Note] Info group properties (`category`, `description`, `tags`, system properties) apply to **all** table types and
> are omitted from this matrix for brevity. `buildPhase` also applies to all table types.
