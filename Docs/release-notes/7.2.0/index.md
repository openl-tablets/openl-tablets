---
title: OpenL Tablets 7.2.0 Release Notes
description: OpenL Tablets 7.2.0 fixes defects of the rules engine, OpenL Studio, OpenL Rule Services and the OpenL
    Maven Plugin, and compiles projects, saves files and reads tables faster.
---

OpenL Tablets **7.2.0** fixes defects of the rules engine, OpenL Studio, its built-in MCP server, OpenL Rule Services
and the OpenL Maven Plugin, and makes compilation, saving and reading of projects faster.

## Improvements

### Rules Engine

* A rule called through a module that does not define it no longer searches for it on every call.
* A project whose dependencies hold many Data tables and constants compiles faster.
* A project of many Datatypes compiles faster.
* Every project compiles faster, a project of many formulas by a quarter: the JVM now compiles the code that reads the
  text of a formula, a method header or a type name, which it only interpreted before because of its size.
* A formula of function calls inside function calls is parsed up to three times faster: the parser no longer reads
  a call to its closing bracket before it parses it, once more for every call around it. A syntax error in the
  arguments of a call, as in `contains(values, 1 2)`, is now reported at the wrong argument, not at the opening
  bracket.
* A compilation allocates a quarter less memory: the texts of the tables are parsed by one parser, not by a new one
  for each formula, method header and type name.
* A project of large tables split into table parts, or with many merged cells, compiles faster: a cell finds its
  merged region four times faster.
* A project whose sheets hold large merged regions compiles many times faster: a project of five workbooks in 0.2 s
  instead of 5 s.
* A large decision table compiles faster: when it finds the rules its values depend on, it reads only the columns that
  hold formulas. A table of 786,368 rules takes 0.01 ms for it instead of 50 ms.
* A decision table whose column titles are matched to input fields compiles faster.
* A Simple or Smart rules table of many merged cells compiles faster.
* Large lookup tables compile faster: a project of them takes 1.0 s instead of 1.2 s.
* A call of a function taking a variable number of generic arguments compiles faster.
* A value of an alias type is checked once per execution also when it passes a chain of casts or goes into a one-element
  array.
* A two-dimensional decision table with a single vertical rule is indexed now, so it runs faster.
* A decision table of several return columns no longer calculates the return columns after the one that gave the
  result, so it runs faster. A formula in such a column that changed data or wrote a log no longer runs.
* A call that converts its arguments to the types of the parameters, such as a whole number passed for a `Double`,
  allocates less memory.
* The operators of formulas, such as `+` and `==`, and functions of one or two arguments, such as `round` and `isEmpty`,
  no longer put their arguments into an array: the rules of real projects allocate a quarter to 40% less memory.
* The `getValues` function gathers the values of a vocabulary when the rules compile instead of on every call, so it
  runs faster. For a vocabulary of dates, this applies only when a function reads the values, as in
  `contains(getValues(Holidays), day)`.
* Decision tables run faster: reading a field of a rule row no longer copies all the fields of the row.
* A decision table where many rules leave a condition blank runs many times faster.
* Rules with many versions overloaded by business dimension properties compile faster.
* Rules taking large datatypes or arrays of numbers start faster on every call.
* A rule taking datatypes starts faster on every call in a project where they hold no vocabulary value: the
  arguments are no longer looked through for such values.
* A rule called through the Java interface of a project starts faster on every call.
* OpenL Rule Services call one rule from many threads without waiting on each other for the annotations of its
  parameters.
* A Method table whose body ends with a `return` of a value runs several times faster.
* A Spreadsheet runs its steps 10–20% faster, and a Spreadsheet that returns one of its steps is called from
  another rule a third faster.
* Rules read and write the fields of Java classes several times faster.
* `contains` of two arrays and `intersection` look long arrays of primitive numbers and of texts up many times
  faster.
* `sum` of `Byte`, `Short`, `Integer`, `Long` and `Float` numbers and `product` of `Long` numbers no longer create a
  number for every element.
* `dayDiff`, `monthDiff`, `yearDiff` and `dateDif` in whole days, months or years count them several times faster.
* Adding days to a date and subtracting them, as `date + 30`, is three times faster.
* `Date(year, month, day)` makes a date four times faster.
* `setDate`, `setTime`, `isLeap`, `lastDayOfMonth`, `weekOfYear`, `weekOfMonth`, `firstDateOfQuarter` and
  `lastDateOfQuarter` are two to seven times faster.
* `removeElement` removes many elements of a long array in one pass.
* `order by` of an array takes a third of the memory it took and runs faster.
* `transform to` of an array creates less garbage: 16% less for an array of 1000 numbers.
* `add`, `addAll` and `flatten` join arrays about three times faster.
* Functions that give an array of the type of their argument, as `removeNulls`, `slice` and `sort`, return it up to
  four times faster.
* `textJoin` and `toString` of an array of texts are five to eight times faster.
* `toString` of a `Double` or a `Float` is two to four times faster, and `toNumber` four times.
* `small`, `big` and `median` find their value without sorting the whole array, several times faster on long
  arrays, whatever the order of their values.
* A call of a rule makes its default runtime context only when a rule reads it or changes a context, so a call
  that needs none takes less memory.
* `contains` of an array of ranges and a value no longer creates a stream for each call.
* A formula in a cell of an indexed condition that compares texts, whole numbers or dates for equality, or with
  the two bounds of a range written in two columns, no longer makes the decision table check all its rules one by
  one: only the rules with a formula are checked so.
* A decision table with conditions on ranges takes about a tenth less memory.
* A row of a long Data table taken by its key, as `vehicles[model]`, is found by a map of the keys instead of a
  search through all the rows.
* Decision tables run faster: a call no longer collects the fired rules into a list of objects, and a condition creates
  no extra object for a cell without a formula.
* Reading dates written in cells and default values takes less time.
* Reading LocalDate, LocalDateTime, LocalTime, ZonedDateTime and Instant values from cells takes less time.
* Reading numbers written as text in cells, such as 1,500 or 17.5%, takes less time.
* A compiled project whose Data tables share a workbook with large tables takes less memory.
* A compiled project with decision tables takes less memory.
* Reduced the memory of a compiled project whose tables and workbooks repeat the same names and texts.
* A compiled project no longer keeps the bytecode of the classes generated for its Datatype tables and for the
  results of its Spreadsheet tables: about 6 KB for a Datatype of 20 fields and 11 KB for a Spreadsheet of 50 steps.
* A compiled project with Spreadsheet tables takes less memory in OpenL Rule Services: a formula no longer keeps the
  text and the place of its cell. An error of a formula at run time names no cell there.
* A workbook of many sheets, cells and texts is read faster when a project is compiled.
* A compiled project whose Spreadsheet tables hold the results of each other takes less memory, 84 MB instead of 103 MB
  for a project of 69 modules.
* Reading of large workbooks takes a tenth less time and a quarter less memory.
* A project of many small workbooks compiles faster, 1.4 s instead of 1.6 s for 1128 workbooks: the texts of the cells
  are read without their fonts.
* A workbook of many tables, and of many notes between them, is read faster: only the first word of a table is
  read to tell what the table is.
* A project of many modules compiles faster: the validators of the table properties are made once for all
  modules.
* A project of many tables is validated faster after it is compiled and allocates half the memory for it: the
  tables are collected once for all the validators of the tables, not once for each of them.
* A project of many Markdown table files is read faster and allocates less memory when it is compiled.
* A project of many Spreadsheet tables compiles faster.
* A project whose Spreadsheet tables return SpreadsheetResult with the results of each other in the steps
  compiles many times faster and takes far less memory to compile: 300 such tables in 0.13 s instead of 1.2 s.
* A project of many Spreadsheet tables whose rules read the steps of a generic SpreadsheetResult compiles many
  times faster, and its compilation time no longer grows with the square of the number of tables: 6 400 such
  tables in 1.3 s instead of 30 s.
* A project of many modules that depend on each other compiles faster: a chain of 400 modules in 1.4 s instead of
  2.4 s.
* A project of hundreds of modules compiles faster, one of 1128 modules by a quarter: a module is found by its name,
  not by a search through all the modules.
* Data and Test tables of many rows whose columns fill the fields of nested objects or check the steps of a
  Spreadsheet result compile up to a quarter faster.
* OpenL Rule Services answers faster when a response holds Spreadsheet results of no certain table, as the elements
  of a `SpreadsheetResult[]` step are. Converting and writing such a result took time for every step of every
  Spreadsheet of the module: 10 nested results of a module of 200 Spreadsheets take 10 µs to convert instead of
  9.4 ms and 33 µs to write as JSON instead of 37 ms. Results of a certain table convert a third faster.
* Test tables that check many fields or steps of a result run faster: 4 000 test cases of 20 checked steps in
  5.5 ms instead of 7.1 ms.
* Test tables that check arrays compare them up to ninety times faster, and Data tables that fill the elements
  of arrays compile a third faster.
* A project with many versions of one rule compiles faster.
* A project of many modules compiles faster: finding the modules a module depends on no longer takes time that
  grows with the square of the length of their names.
* A module whose formulas name Java classes, as in `Math.max(a, b)`, compiles faster.
* A module whose formulas mix values of many types compiles faster: the conversion between two types is found by
  the types, not by a search through all conversions.
* A sheet with a wide table and many narrow ones takes much less memory once compiled.
* A project with many spreadsheet results builds the beans of its combined spreadsheet result types faster.
* Decision tables without headers (Smart and Simple Rules) compile faster, a project of such tables by up to a tenth:
  the engine no longer makes an Excel workbook in memory for each of them.
* A module of many spreadsheets compiles faster.
* A module of many tables compiles faster.
* Reading a step of the result of another spreadsheet, such as quote.$Total, is twice as fast.
* A decision table call creates less garbage: a rule of the table no longer makes a map for fields it never sets, and
  a single fired rule or a single return value needs no array.
* A decision table condition of ranges, such as an age band, finds its rules several times faster, and a large one
  dozens of times faster.
* Reading dates from text in rules, such as toDate("12/12/2026"), and taking the year, the month or the day of a date
  are several times faster and create less garbage.
* Rounding a number to decimal places, such as round(x, 2) or round(x, 2, HALF_EVEN), is many times faster, also for
  a number rounded already, and creates less garbage.
* A rule that takes a context property from a field of its argument no longer copies the runtime context when the
  context already has that value.
* A Spreadsheet call creates less garbage: the values of its cells are no longer copied into its result.
* Operators and functions whose arguments are converted, such as an Integer added to a Double, create less garbage
  when rules run.
* The warning "Ambiguous definition of properties values" writes a date property in its format, such as 12/31/2019 11:59
  PM, instead of the server time zone text Tue Dec 31 23:59:59 CET 2019.
* A Datatype whose name another Datatype of the package already has is reported as "Type 'D' has already been defined.",
  as an alias Datatype is, instead of "Duplicate type definition: D".
* An unknown table property is reported as "Property 'foo' is not found." instead of "Field 'foo' is not found in type
  'org.openl.rules.table.properties.TableProperties'."
* An unknown context attribute in a Test table, such as _context_.foo, is reported as "Context attribute 'foo' is not
  found." instead of naming the Java class of the context.
* An array written without its type, such as {1, 2} as an argument, is reported as "An array needs its type, such as
  'new Integer[] {1, 2}'." instead of "Array has always to be initialized with a type".
* A field named twice in a constructor call, such as new T(a = 1, a = 2), is reported as "Field 'a' is set twice."
  instead of "Field 'a' has already used."
* An operation on values written in a formula, such as `1000 * 0.12` or `"Policy" + " " + "number"`, is computed once,
  when the module compiles, instead of on every call.
* The constants of a multiplication, or of additions and subtractions, of whole numbers are joined: `days * 24 * 60`
  multiplies by `1440` once.
* A constant of another type than its operation takes, such as `2` in `rate * 2`, is converted once.
* A text, a number or a boolean of a Constants table counts as a value written in the formula.
* A call of a built-in function that depends on its arguments alone, such as `round(2.555, 2)`, is computed once when
  all its arguments are written in the formula and it gives a text, a number or a boolean.
* A list of values written in the call of a lookup, as in `contains(new String[] {"A", "B"}, code)`, is built once
  instead of on every call.
* OpenL Rule Services run only the branch that a choice with a constant condition takes, as in
  `MONTHS > 6 ? a + 1 : b + 1`.
* The like, format, toString and toDate functions read a pattern written as text in the call once, when the module
  compiles, instead of on every call.
* The OpenL type of a Java class that was met before is found without a lock: threads that run or compile rules at
  once no longer wait for each other on it.
* A project of many formulas compiles with less than half of the memory: the parser no longer takes forty kilobytes
  of buffers for every formula, method header and type name it reads.
* The copy function no longer makes concurrent calls wait for each other: eight threads copy beans three times
  faster.
* Added a warning when an expression compares a variable, a field or a literal with itself. An example is
  `myData == MYDATA`, where `myData` is a parameter. The warning is "The comparison always returns true: both sides are
  the same." Before, OpenL Tablets checked only the conditions of choices, loops and array selections, and the warning
  was "Condition is always true."

### OpenL Studio

* A project of many files is saved faster to a file system repository.
* The files of two versions of a project of many files are compared faster on a save.
* A CSV export of one page of the audit log no longer counts all the matching events.
* A workbook of many tables uploads faster when its tables are formatted on save.
* A paged read of a table lays out only the rows of the page, not one more.
* Reading the cells of a table with many date values is faster.
* The built-in MCP server tells the old and the current value of the cells of a table changed since a version of the
  local history, so an AI agent puts one value back without restoring the whole module.
* The built-in MCP server reads the counts of a test run without a page of failed tests.
* The project status of the built-in MCP server needs one request fewer when the project has unsaved changes.
* The projects list checks fewer permissions to tell whether a project can be copied.
* The tracer redraws its parameter and watch trees less often while stepping.
* The comparison tree opens its folders at once instead of animating them.
* Opening a comparison of a revision reads the project history once instead of twice.
* Starting or closing a comparison no longer makes the open windows read their data again.
* The confirmation of deleting a tag type is translated and names the tag type.
* Opening or refreshing the projects of a local design repository reads each project folder once instead of twice when
  its revision is checked.
* Test results of Test tables with a map parameter and many test cases are exported faster.
* Saving the groups of a user takes one database query instead of one per group.
* Reading projects and deployments from an AWS S3 repository takes less processor time.
* Reading an earlier version of a file from an AWS S3 repository sends one request less.
* Copying or deploying a large project into a repository that keeps projects as archives takes less memory.
* Deploying a project kept as an archive, or to a repository that keeps the projects as archives, no longer holds the
  archive of the project in memory.
* The versions of the projects of a repository with a long history are indexed faster, and the design revisions of the
  deployed projects are found faster.
* After a change in a design repository, OpenL Studio reads only the new versions of the changed projects to index them.
  Before, it read the history of every project in every branch.
* Merging Excel files whose sheets have many cells and many styles is much faster.
* Running, tracing and benchmarking rules no longer take more memory with every call until the project is compiled
  again.
* Checking a project of many rules against its OpenAPI file is faster.
* Comparing and merging Excel sheets with many merged cells is faster.
* Finding the changes and the conflicts of large Excel files in a merge is faster.
* Added a search of the rows of a table by the values of named columns for AI agents, several columns and several values
  in one call. The built-in MCP server finds the value of a merged cell in every row the cell covers, not only in the
  first one.
* The built-in MCP server compares two versions of a long text file line by line when few lines changed, and faster; it
  answered such a file as too long to compare.
* Comparing two long versions of a text file that differ in a few lines is faster and no longer refused as too large.
* Coming back to the tab of OpenL Studio after a while reads the shown projects or project once rather than twice.
* A local repository is no longer refreshed when only an ignored file changes, such as the lock file Excel keeps beside
  an open workbook or a growing log.
* Listing the projects of a local repository is faster.
* Saving a project of many files to a Git repository is about twice as fast.
* The server log tells why a file, branch or OpenAPI file could not be read or written when OpenL Studio answers with a
  conflict.
* A settings file that exists but cannot be read, such as one without read permission, is now reported in the log as a
  warning instead of being skipped silently.
* The Create Table and Copy Table dialogs open without asking the server again for the modules of the project.
* Previewing and filling project tags from the name templates is faster for many projects.
* A Boolean cell being edited can be emptied: its check box shows an empty cell partly selected, a click goes from
  `true` to `false` to empty, and **Delete** or **Backspace** empties the cell.
* The module tree of Rules Editor keeps the groups the user unfolded when another table is opened, instead of folding
  every group but the ones holding the open table.
* Running the tests of a project without errors no longer looks through all its tables for the errors of each tested
  table: finding the errors of 3,000 tables takes 1.5 ms instead of 38 ms.

### OpenL Rule Services

* A Kafka service called with differently spaced method parameter headers no longer keeps an entry for each spelling in
  memory.
* Removing a deployment whose services were published to Java only and never called no longer compiles them first.
* A Kafka service reads the arguments of a rule from a message faster and with less garbage: a message of several
  arguments takes a third less time and 40% less memory.
* Responses that hold spreadsheet results are built faster and with less garbage.
* Responses whose spreadsheet results have many empty steps no longer slow each other down under concurrent
  requests.
* Responses with many floating point numbers are written to JSON twice as fast and with less garbage.
* Storing the request logs to a database takes less processor time.
* A service method with `@PrepareStoreLogData` prepares its log record in half the time and with a tenth of the
  garbage.
* The OpenL Studio and OpenL Rule Services Docker images run Java with compact object headers: the heap holds less and
  garbage collection pauses are shorter.
* Sending a large response takes less memory when a request log is stored synchronously.
* A rule called through the Java API of `RulesFrontend` or `OpenLService` no longer looks through the methods of the
  service on every call, the JSON calls of `OpenLService` included.
* A log storage converter is created without looking for its constructor again for every value it converts: a request
  log entity with converted values is filled fifteen times faster.
* A service argument converted from a bean to a spreadsheet result reads each field of the bean without searching
  the bean class again: a field is read eighty times faster.
* A rule called by GET no longer searches every library for a static page of the same path after the first call, which
  took 40 us for 120 libraries.
* OpenL Rule Services can deploy the services in the background, after the server is up: with
  `ruleservice.deploy.background = true` the startup probe answers at once and the readiness probe fails until all
  services are deployed. The setting is off by default.

### OpenL Maven Plugin

* The OpenL Maven Plugin opens each dependency archive once per goal instead of up to three times, which speeds up
  packaging of projects with many dependencies.

## Bug Fixes

### Rules Engine

* Fixed the error of two rules whose parameters differ only in types that are one Java type, such as an alias
  datatype and its base type or two combinations of custom spreadsheet results, naming one signature for both: it now
  names both rules and the parameter whose types clash.
* Fixed `removeElement` returning an `Object[]` for an array of another type, which failed a Java caller with
  `ClassCastException`.
* Fixed two spreadsheet results with different step names counting as equal, so a set or a map kept only one of them.
* Fixed a Conditions, Actions or Returns definition dropped as a duplicate of another one that differs only in a later
  parameter or in its titles.
* Fixed the read of a rule name of a decision table failing with `IllegalMonitorStateException`, which hid the cause.
* Fixed rare failures of compilations running at once, and of rules calling the rules of another module from several
  threads, caused by caches shared without a lock.
* Fixed a `null` argument of a generic function shifting the arguments its type is read from, so that
  `addElement(null, 0, "a")` failed with `ClassCastException`.
* Fixed the common type of two values, such as the branches of a condition, found as `Object` or an interface instead
  of their common superclass when that superclass is reached through a type of the rules over a Java class.
* Fixed a Rules table comparing an input with `>` or `<=` against a text, a decimal or a date that skipped a matching
  rule or picked a wrong one, such as `"abcd" > "abc"` or a date with a time of day against the same date.
* Fixed the gap and overlap check of a decision table showing two of three blocking rules and miscounting the rules it
  did not show.
* Fixed a table header ending after `Collect as <type>`, such as one still being typed, failing the whole workbook
  instead of its table only.
* Fixed a SmartLookup table with two or more horizontal conditions that read the cells to its right on the sheet as its
  own values. The table returned a value for a key that it does not have, or it did not compile.
* Fixed an array parameter of a Returns table that took too many columns in a Smart Rules table. This occurred when a
  value cell covered two or more columns, or when the Returns table had two array parameters.
* Fixed a transposed SmartLookup table with the title of a Returns table. In most locations on a sheet, the table
  returned no value for all keys, or it did not compile.
* Fixed a Float `NaN` value found in a number range with no upper bound, such as `>= 5`.
* Fixed a Data table declared in two dependencies and referenced in another letter case reported as not found instead of
  ambiguous.
* Fixed false "Duplicated key" and "Foreign table has errors" messages on a reference to a Data table whose first column
  is the key of a nested level, such as `drivers._PK_`.
* Fixed an internal `ClassCastException` for `NaN`, `Infinity` or `-Infinity` in a BigDecimal or BigInteger cell, which
  reports now that the value cannot be converted to a number.
* Fixed a rare corruption of the cache that picks the version of a rule to call when the rules call it from parallel
  threads or clone the runtime context.
* Fixed an index error on a Data table whose field row has a cell of separators only, such as `.`, which reports now
  that the field cannot be parsed.
* Fixed the error of a Datatype Java class without a default constructor reported twice and with a stray `" + "` in its
  text.
* Fixed a Collect rules table with a wrong number of parameters naming the element type instead of the return type, such
  as `Map$Entry` instead of `Map`.
* Fixed a numeric formula cell of an `.xls` workbook taking the indent of the cell before it instead of its own.
* Fixed a `NullPointerException` reading an `.xls` workbook with a number cell whose custom number format is missing
  from the file.
* Fixed texts that compare as equal but are written with digits of different scripts, such as `1` and the Arabic-Indic
  `١`, taken as different values in sets and lookups.
* Fixed a `NullPointerException` compiling a project when the dispatching validation parameter is passed without a
  value.
* Fixed `msg()` giving garbled numbers or dates, or failing, when parallel requests format the same message at the same
  time.
* Fixed the code excerpt of an error underlining a later line when the code has blank lines.
* Fixed a number outside the values of an alias Datatype reported three times instead of once.
* Fixed reading a large workbook failing when a cell uses the last cell style of the workbook.
* Fixed an `.xlsx` workbook running out of memory when a sheet keeps empty cells far below or to the right of its
  tables — spaces, an empty merged region, or a used range Excel stretched to the whole sheet.
* Fixed reading a large workbook written by a tool other than Excel failing with `Cannot parse null string` on a style
  without a number format.
* Fixed the default value of a date or time field of a Datatype losing its fractions of a second.
* Fixed a Spreadsheet returning an array of numbers, such as `double[]`, failing on an empty return cell.
* Fixed an error naming a combined Spreadsheet result type whose first Spreadsheet has a name longer than 150
  characters.
* Fixed a lookup of a Datatype array element by its key, such as `people["John"]`, failing on an empty element or one
  without that key; a text that is no whole number used for a number key finds nothing now.
* Fixed a compilation error when two dependencies of equal priority give different values of one global property.
* Fixed a call of a table whose formula has a syntax error failing with `NullPointerException`, or with `Method cannot
  be invoked` for a Method table, instead of the error of running a code with a compile error.
* Fixed wrong or failing lookups of the cells in columns 128 to 255 of a table.
* Fixed `contains` of one range in another judging the bounds by their kind only, so that `[5..10]` was said to contain
  `[1..6]`.
* Fixed duplicate versions of a table going undetected when the project redefines the dimensions or a dimension value is
  empty.
* Fixed a FUNCTION subroutine of an Algorithm table returning void always giving `null` instead of its result.
* Fixed cell addresses from column AAA on, such as those of trace highlights and table addresses, printed as `[A1` and
  alike.
* Fixed a compilation error from an unusual type cast failure crashing and hiding the original error, or showing a
  garbled `Class 'Cannot' cannot be cast` message.
* Fixed the ON ERROR handler of an Algorithm table never running and failing with `NullPointerException` instead.
* Fixed FOR EACH of an Algorithm table over an array of primitives, such as `int[]`, failing with `ClassCastException`.
* Fixed the error of a text cell read as a date reporting `Cannot get a NUMERIC value from a STRING cell` instead of
  naming the text.
* Fixed a module path pattern with `**/`, such as `rules/**/calc/*.xlsx`, also matching a folder whose name only ends
  with the next name, such as `rules/oldcalc`.
* Fixed a file name pattern whose date format has a dot, such as `%effectiveDate:dd.MM.yyyy%`, matching no module and
  setting no properties.
* Fixed `like` never matching a pattern with `^` and reading `&&` in a set of characters specially; both stand for
  themselves now, as the Reference Guide describes.
* Fixed a `StackOverflowError` building an engine from projects that depend on each other.
* Fixed trace and error texts printing a second object equal to an earlier one as a reference `(id=..)` instead of its
  values.
* Fixed printed values of objects leaving out the fields named `s`, `ss`, `ass` or `lass`.
* Fixed `substr` returning an empty text for a very large length instead of the rest of the text.
* Fixed a stray quote ending the "Field '...' is not found" error of a spreadsheet range with an unknown cell.
* Fixed `correl` and `rsq` returning an empty value instead of 0 for varying but uncorrelated data, such as `correl({1,
  2, 1}, {1, 2, 3})`.
* Fixed `round(x, n)` changing the last digit of a value with fewer decimal places than `n`: `round(0.1, 17)` gave
  0.10000000000000002.
* Fixed `roundStrict` returning -9223372036854775807 instead of the smallest Long value for a number at or below -2^63.
* Fixed `median` returning Infinity when the sum of the two middle values overflows, as in `median(1.7e308, 1.7e308)`.
* Fixed Rules tables failing to compile with "The element is null" when a condition takes a flag and a list (in or not
  in the list); such a condition now selects the right rules, also when a "not in" rule comes before an "in" rule of the
  same value.
* Fixed a rule whose list cell repeats a value, such as "A, A", being run or collected twice for that value.
* Fixed a NullPointerException in OpenL Rule Services for a condition such as `contains(codes, code) or contains(codes,
  linkedCode)` when the other column holds a formula.
* Fixed the context fields of a rule argument being ignored when another field of the same argument maps to a context
  property the project does not have.
* Fixed the merging of global properties: a priority that was set no longer loses to the default value 0.
* Fixed a service method declared `void` for a rule returning `Void` failing with an error after the rule had run.
* Fixed rules not finding a constant that a Java class inherits from its superclass, such as `GregorianCalendar.YEAR`.
* Fixed a Test table failing to compile with "Failed to parse an array index." when it expects the elements of an array
  result in several rows, such as `_res_.$Rates.$Premium` for a step that holds an array of spreadsheet results. Each
  row now gives the expected value of the next element, as it does for the inputs.
* Fixed the "Ambiguous expectation in the test case" error of a Test table pointing at a cell left of the test case
  instead of its expected error cell.
* Fixed the error for an index out of range reading "There is no index Index 5 out of bounds for length 3 in the
  sequence" instead of "There is no index 5 in the sequence".
* Fixed a rare hang or failure of concurrent rule calls after the garbage collector cleared cached Java types.
* Fixed a rare hang or failure when several projects that refer to the steps of SpreadsheetResult compiled at the same
  time.
* Fixed rare failures of the first calls of a module that ran at the same time and converted a value to a datatype, or
  called a rule that was not called before.
* Fixed the error of a text that is not a Boolean value reading "Cannon convert" instead of "Cannot convert".
* Fixed a Test table of a rule in a module that is not found, such as ``Test `Unknown`.calc``, reporting "The element is
  null." instead of the table that is not found.
* Fixed the memory of a project not freed after it is recompiled in OpenL Studio or redeployed to OpenL Rule Services
  when its tables convert cell values to its own Java classes or Datatypes.
* Fixed a rare `ConcurrentModificationException` in a rule or a compilation when the type of a spreadsheet result of
  another module was built at the same time.
* Fixed a Data table failing with "The element is null" on a field of the `Collection` type filled from the rows its key
  cell is merged over.
* Fixed a Data table failing with "argument type mismatch" on a field of the `Set` type.
* Fixed a Data table failing with a cast error on a field of the `Set` or `Collection` type filled by foreign keys.
* Fixed a jar or a folder of the project classpath being ignored when its name or path had a space or a percent sign.
* Fixed a class found in several jars of the project classpath being taken from any of them instead of the first one
  declared in rules.xml.
* Fixed a project failing to compile with the error "NullPointerException" when a module of its rules.xml had no
  rules-root path; such a module is now skipped with a warning.
* Fixed a Test table with a precision passing two different whole numbers above 9,007,199,254,740,992 that a double
  cannot tell apart.
* Fixed textJoin writing an array passed beside other values, such as textJoin(", ", names, "Smith"), as an unreadable
  `[Ljava.lang.String;@…` instead of its elements.
* Fixed a number typed as text with a plus-signed exponent, such as `1.5E+3`, failing to compile in a cell and giving
  null from toNumber, while a formula reads it as 1500.
* Fixed a Test table with a precision comparing the elements of a `List` field exactly, while it compares the elements
  of an array within the precision.
* Fixed a Test table with a precision comparing the values of a `Map` field exactly, while it compares the elements
  of an array within the precision.
* Fixed copy and the arguments of a Test table losing the elements of a collection or a map of a class OpenL does not
  know, such as a `Vector`, and failing on a JDK list or set such as one of `Arrays.asList` or
  `Collections.singletonList`.
* Fixed toLocale giving an empty locale for a locale written with underscores, as Java writes it, such as `en_US`; it
  now gives the same locale as `en-US`.
* Fixed Date, setDate, setTime and toDate with a format giving an empty result for a time that the clocks skip in the
  time zone of the server, such as Date(2024, 4, 26) in Cairo, where summer time starts at midnight; the time is now
  moved forward by the skipped hour.
* Fixed a project hanging on open or deploy when a path or method pattern of its rules.xml has many * wildcards.
* Fixed a project hanging on compilation when a dependency it names in an Environment table has many * wildcards.
* Fixed `like` running for minutes when its pattern has many `*` wildcards or `+` signs. A few such calls stopped
  OpenL Studio or OpenL Rule Services.
* Fixed the error of a Test, Run or Properties table without a body calling it a 'Data' table.
* Fixed the wording of the warning about a Spreadsheet table without a body.
* Fixed the errors of a Constants table that showed an empty constant name as nothing, did not tell the expected type of
  a wrong value, and marked the whole row of a duplicate constant instead of its name.
* Fixed the error about a property that a table or a properties level cannot define marking the whole table instead of
  the cell that names the property.
* Fixed the messages about a Datatype field that its parent type declares too marking the whole table instead of the
  cell that names the field.
* Fixed a Markdown table file whose front matter gives a key or a property twice silently using the last value; it is
  now reported as a problem.
* Fixed the error of a Properties table with an unknown scope, which did not show the scope and read "is neither ...
  or".
* Fixed the error about a module property that the file name pattern already gives pointing at no table; it now marks
  the property in the Properties table.
* Fixed the warnings about a Spreadsheet description that names no step marking the whole table and calling a
  description row a column.
* Fixed reading a list element at a negative index, such as list[-1], failing with IndexOutOfBoundsException; it now
  gives no value, as for an array.
* Fixed an empty key in a comma-separated list of references in a Data table, such as 'Ann,,Bob', failing with "Index
  Key 'null' is not found"; it is skipped, as an empty row of references is.
* Fixed a property such as lob in an Environment table failing with "cannot be defined in 'Environment' table" while the
  warning says it is ignored; it is only ignored now.
* Fixed the warnings about an unknown keyword or properties in an Environment table marking the whole table; they now
  mark the ignored row.
* Fixed a dimension property value that cannot be parsed, such as an unknown state, adding six "Failed to execute
  validator ... NullPointerException" errors to the parse error.
* Fixed the grammar of the errors "Properties for module ... already exist." and "Properties for category ... already
  exist.", which read "exists".
* Fixed a Datatype whose parent type is not found getting a second error "Failed to load a class for datatype".
* Fixed the error about an unknown base type of an alias Datatype, such as Datatype Gender <NoType>, marking the first
  letters of the header instead of the type.
* Fixed a value that cannot be parsed in a list of int or other primitive values, such as an alias Datatype of int,
  adding a second error "IllegalArgumentException" for the whole table.
* Fixed a Data table of an unknown type getting a second error "Type ... is defined with errors." after "Type ... is not
  found."
* Fixed the messages "Incorrect value ... for property" and "Found non-unique value ... for table property" marking the
  whole table; they now mark the property in it.
* Fixed the warning "TablePart number ... has height = ... instead of ..." pointing at no table; it now marks the header
  of the part.
* Fixed the error about a Datatype header of a wrong form, which listed only one form for a header without a name and
  wrote the others as "[Datatype %typename%]".
* Fixed a Spreadsheet cell that refers to itself, directly or through other cells, failing with StackOverflowError; it
  now fails with "The cell '$Other$B' of the Spreadsheet 's' needs its own value."
* Fixed a constant of an unknown type also reporting "Cannot parse cell value ... Expected value of type 'null-Class'."
  for its value.
* Fixed a Data table of a type such as Double whose columns are all unknown also reporting "java.lang.Double.<init>()"
  or "RuntimeException" on the whole table.
* Fixed the errors about the parent of a Datatype, such as "Parent class '...' is not found.", marking the whole table;
  they now mark the parent name, and an alias Datatype parent is reported as a domain type instead of a final class.
* Fixed the header "Datatype A <>" reporting the parser error "Encountered "<EOF>" at line 0, column 0."; it now lists
  the Datatype header forms.
* Fixed a Datatype field of an abstract type such as Number with the default value _DEFAULT_ compiling and then failing
  every new instance with "java.lang.RuntimeException: java.lang.Number"; it is a compilation error now.
* Fixed a project failing with "Failed to read project descriptor." when rules.xml declared a module without a path next
  to a module with a wildcard path.
* Fixed a project reporting several modules of one name when rules.xml declared a workbook with a path starting with ./
  and a wildcard module matched the same workbook.
* Fixed a dependency of rules.xml whose name was written with spaces or line breaks around it failing with "Dependency
  is not found", while the name of the project itself was read without them.
* Fixed the OpenAPI file, model module or algorithm module of rules.xml not being found when written with spaces or line
  breaks around it.
* Fixed the properties-file-name-processor class of rules.xml failing with "is not found" when written with spaces or
  line breaks around it.
* Fixed a partial copy of a workbook or an uploaded file left in the temporary folder when its content could not be
  read.
* Fixed a NullPointerException reported instead of a read error when a workbook inside an archive could not be read.
* Fixed the "Unknown file format" error not naming the file of the project that is not an Excel workbook.
* Fixed the error of a custom file name processor that failed on a module naming the exception type instead of the
  processor class and the module file.
* Fixed the error of a Data table whose datatype object could not be created, such as when the constructor of its parent
  class failed, naming the table instead of the datatype and hiding the reason.
* Fixed the startup information log reporting more elements than shown for a list of exactly 10 items or listing 51
  entries of a map it says it cut at 50.
* Fixed the startup information log with `OPENL_INFO=all` listing no libraries for the application class loader.
* Fixed an import of a Groovy class that does not compile, which told nothing about the cause: the rules only said "Type
  'Calc' is not found". The import now has the error of the Groovy compiler with the file, the line and the cause.
* Fixed `toMap()` and the copy constructor of a SpreadsheetResult failing with a NullPointerException when the result
  was built by its setters or read back by JAXB, Jackson or Java deserialization.
* Fixed a range of whole numbers finding a number it does not hold: `contains` of an `IntRange` cut a fraction off
  first, so `3.5` was in `1-3` and `NaN` in `0-5`, cut a whole number beyond the `Long` range to another number, and
  an `IntRange` used for a decimal number lost its open borders, so `<5` held `5.0`.
* Fixed a decision table with an index never finding the largest `Long` number in a range of whole numbers that holds
  it, such as `7+`.
* Fixed `==` of two `Double` or `Float` numbers depending on their order next to a power of two:
  `1.0 == 0.9999999999999998` was `true` and `0.9999999999999998 == 1.0` was `false`, and neither `<` nor `>` held for
  the pair. The numbers are now equal in any order.
* Fixed a decision table with an index and one that checks each rule choosing different rules for a `Double` or `Float`
  input one rounding below the limit of `input >= limit` or `input < limit`.
* Fixed `substr` with a negative position returning an empty text when the substring reached the end of the text or
  went beyond it: `substr("abcdef", -2, 2)` was empty while `substr("abcdef", -3, 2)` was `de`. It is `ef` now.
* Fixed a SmartRules table that returned the values of a condition column when this column had no title and stood
  directly before the result column. The table gave no message. The empty title is an error now when the column hides
  the result of each rule, and a warning when it hides the result of some rules.
* Fixed a Rules table that ignored a condition without a header and gave no message. A column with an expression but no
  header has a warning now.

### Server Locale and Charset

* Fixed field names, decision table headers, repository setting keys and the user mode not found under a Turkish
  server locale, which maps `I` to a dotless `i`.
* Fixed the type names of Spreadsheet columns and rows, the table versions of OpenL Studio, the operation ids of the
  OpenAPI schema of a service and the field paths of the `rules.xml` errors written in the digits of the server
  locale, such as Arabic digits.
* Fixed ids and credentials sent in Base64, text sources and the migrated `.version` file read or written in the
  charset of `-Dfile.encoding` instead of UTF-8.

### OpenL Studio

* Fixed wrong answers without an error when one client sent requests to two projects at the same time. A request got the
  tables of the other project, no tables or no tests. This happened to agents with one token and in single-user mode.
  OpenL Studio now answers each request for the project it names, or refuses it with an error.
* Fixed a false error of a trace that waited at a table while another project was opened. A rule failed when it needed a
  class of a project library for the first time. The library now stays open until the trace ends.
* Fixed the SAML sign-in answered with HTTP 401 when two tabs of one browser were at the sign-in page of the identity
  provider at once: a session kept one pending sign-in, so the second tab replaced the one of the first. A session now
  keeps the last ten sign-ins it started and finds each by its relay state.
* Fixed the cells of a table still opening the editor of the type the table was compiled with after its header was
  changed and not saved yet, so that a number field dropped the letters typed into a parameter turned into a String.
* Fixed **Within Current Module Only** of the Test panel staying selected and locked after a table was saved,
  though the project had compiled, when the page was busy as the compilation ended.
* Fixed a deployment to a database repository of a project that cannot be read from Design repository failing with
  "Access denied" instead of naming the project that cannot be read.
* Fixed a table copied or created while **Verify on Edit** was cleared answered with "Failed to copy the table"
  though it was written, so that trying again wrote it twice; the module is compiled for the new table.
* Fixed the table creation window offering a **Class** column for a Datatype that extends a Java class, which
  made the created table fail with "Field 'class' is not writable"; only the fields a table may set are offered.
* Fixed the example values of a new Data table cleared when another **Datatype** was selected for it.
* Fixed a new table with a datatype or an array that did not compile when it was created without changes. Its example
  value was a reference to a row that did not exist. The cell of such a value is now empty.
* Fixed the example value of a new Rules, Smart Rules, Simple Rules or lookup table that kept the previous type when
  **Result Type** or the type of an argument changed. Such a table did not compile, or **Create** stayed disabled.
* Fixed a new project from an archive suggesting the name of a dependency when its `rules.xml` lists the
  dependencies before the name of the project.
* Fixed typing a part of a name into **Tested Table** of a new Test or Run table finding no table.
* Fixed a merge of branches with no commit in common failing instead of showing the conflicts.
* Fixed the workbooks of the other branch and of the base left open after a merge that had nothing to combine.
* Fixed a `500` error when a file of a closed project kept as an archive is written.
* Fixed stopping the compilation of a module also stopping a module of the same name in another project or branch.
* Fixed the deployments of a deployment repository not listed while it holds a folder named with a `#` and no number
  after it, such as `claims#beta`.
* Fixed `NumberFormatException` comparing versions whose revision is all digits and longer than an `int` holds, such
  as a Git commit id made of digits only.
* Fixed the profile of a signed-in user cleared from the screens when a repeated read of it failed.
* Fixed a branch name of one character, such as `a`, and a pattern of new branch names of one character refused as
  starting with `.` or `/`, and an unknown placeholder in that pattern reported twice.
* Fixed an intermittent error, or two local workspaces of one user, when several users opened OpenL Studio at the same
  moment.
* Fixed a database repository listing in a folder with `_` in its name the files of another folder whose name differs
  only at that character.
* Fixed a damaged project archive unpacked in part without an error, which deleted the project files it did not reach;
  the unpacking fails now and keeps the files.
* Fixed a rare `NullPointerException` reading the files of a project that another request refreshed at the same time.
* Fixed a failed save or deletion of several files in a database repository keeping a part of the change with a driver
  that commits on close, such as Oracle.
* Fixed a `NullPointerException` instead of a "not found" error copying a project whose archive the source repository no
  longer holds.
* Fixed two requests opening a module at the same time, with auto-compile turned off, reading its file twice and losing
  an edit.
* Fixed the hint over a field of several spreadsheet results showing a wrong or negative number of the tables left out,
  such as `(-1) more`.
* Fixed the hint and the link of a constructor call such as `new Foo (1)` covering the spaces before the brackets.
* Fixed the OpenAPI validation of a project failing with an internal error when a parameter or response schema refers to
  a schema that does not exist; it reports the invalid `$ref` now.
* Fixed the errors of the OpenAPI generation about a service class showing its name wrapped in `Optional[...]`.
* Fixed an Azure Blob repository listing a folder once for every project it holds.
* Fixed the paged history search of a repository accepting a path outside the repository, and its merge check accepting
  an invalid branch name.
* Fixed a `${random.int(5,5)}` property with an empty range failing with an unclear message instead of `Illegal range`.
* Fixed the `/rest/public/info/http.json` endpoint giving back the session cookie and the `Authorization` and
  `Proxy-Authorization` credentials of the request, which let a script read the HttpOnly session cookie; their values
  show as `***` now.
* Fixed the status of a project not updated live on a branch whose name has `!`, `'`, `(` or `)`.
* Fixed a failed or timed-out creation of a project from a ZIP archive removing the lock of another user, so that two
  creations of one project could run at once.
* Fixed resolving merge conflicts with a resolution without a strategy or with a blank file path answering an internal
  server error instead of 400 with the field errors.
* Fixed a trace of a test table started for a test case the table does not have answering an internal server error
  instead of 400 naming the case, as Run Tests and Benchmark do.
* Fixed the Run and Trace REST endpoints answering 404 for an empty `fromModule` parameter instead of running against
  the whole project.
* Fixed resolving merge conflicts reordering the modules of `rules.xml` when the resolution adds a module, and failing
  after the merge was committed when `rules.xml` of the branch cannot be read.
* Fixed deleting the OpenAPI file of a project, or the folder that holds it, leaving `rules.xml` pointing at the deleted
  file, or failing, when the project name differs from its folder.
* Fixed the local history of a module failing to open when its history folder exists but is empty.
* Fixed copying a rule whose parameter type has the name of the rule renaming the parameter type instead of the rule.
* Fixed filtering the files of a project by an extension with a capital `I`, such as `INI`, finding nothing on a server
  running in a Turkish locale.
* Fixed the upgrade from 5.23 or older leaving without a local folder a production Git repository configured by its
  class name.
* Fixed the upgrade from 5.23 or older replacing the local folder set for a design Git repository configured by its
  class name.
* Fixed a deployment failing with an unclear internal error instead of naming the project missing from the design
  repository.
* Fixed a table moved or resized in the editor keeping the address of its old cell range.
* Fixed editing a property of a table whose header is merged over several rows.
* Fixed an error of a table edit splitting a merged cell one row high.
* Fixed the editor not knowing the type of a property value for a property the project declares or whose list of values
  it replaces.
* Fixed a temporary file left behind each time a merge met a workbook it could not open.
* Fixed an interrupted bulk overwrite of access rights reporting success although nothing was written.
* Fixed resending a verification email failing with a server error for an unknown user or a user without an email
  address, instead of answering that the user is not found or has no address.
* Fixed the API documentation sending its "try it" requests to the host, port and scheme of whoever opened it first,
  which failed when OpenL Studio is reached at several addresses.
* Fixed the built-in MCP server answering 401 to a client of the 2025 protocol once its access token was renewed: the
  calls kept the token of the first request.
* Fixed the test results of the built-in MCP server reporting all tests passed while test tables that do not compile
  were skipped; the results name those tables now.
* Fixed the built-in MCP server listing notes and other cells outside OpenL tables as changed tables of a workbook
  comparison.
* Fixed cells left watched by a failed watch run of the built-in MCP server and captured again by every later trace.
* Fixed a wrong file path or a missing base revision of a file comparison of the built-in MCP server reported as an
  internal error.
* Fixed the built-in MCP server accepting two resolutions of one file in a merge, which kept either; such a call is
  refused now.
* Fixed the built-in MCP server listing no deployments of a production repository named by its name instead of its id.
* Fixed the Data tables of a module generated from an OpenAPI file showing dates with a time and date-times as raw
  numbers.
* Fixed `?` of a project name template acting as a regular expression quantifier instead of standing for any single
  symbol as documented, so that a template starting with `?` broke filling tags for every project.
* Fixed creating a project from an OpenAPI file leaving an empty module without an error when the workbook could not be
  written.
* Fixed an OAuth2 sign-in storing a list-valued claim, such as the email, as `[a@x]` instead of its first value.
* Fixed every Active Directory sign-in leaving an LDAP connection open.
* Fixed an Active Directory user name lowercased in the language of the server, so that `ADMIN` became `admın` on a
  Turkish system.
* Fixed generating modules from an OpenAPI file failing on a data type or a spreadsheet whose name or signature has `$`.
* Fixed the batch update of repository settings accepting a repository without a type or a name, answering an internal
  error or saving an empty name instead of a validation error.
* Fixed deleting the last design repository showing the raw message code `openl.error.403.At least one repository
  configuration should be present`, and deleting an unknown repository answering 403 instead of not found.
* Fixed uploading or creating a project leaving a file open for each renamed `rules.xml`.
* Fixed an error of the SAML sign-in handling while the identity provider cannot be reached.
* Fixed exported test parameters writing the values held in a map as grey text in the header style instead of as values.
* Fixed the table search of the Rules Editor hiding the matching tables of a sheet or group other than that of the open
  table.
* Fixed the Table Properties pane saying that the table declares no properties when it failed to read them.
* Fixed the breakpoint picker of the tracer staying empty for the whole session after one failed read of the tables.
* Fixed the tracer showing "No parameters" and "No result" for a step whose values failed to load.
* Fixed the error lists of test runs and of the tracer dropping or repeating a message when two messages share a
  summary.
* Fixed the Save dialog of a project page replacing the comment being typed with the suggested one on each background
  refresh of the project.
* Fixed the file preview keeping the text of the previous file when the next one failed to read, which Edit and Save
  then wrote into the new file.
* Fixed Enter in the Add Access dialog granting the role to the name typed so far instead of the highlighted suggestion.
* Fixed the branch switcher listing the branches read when it was first opened, without those created or deleted since.
* Fixed the New Project dialog in the copy mode reading the whole project list again on every refresh of the projects
  page.
* Fixed the revision lists showing no author for a commit whose author has a blank display name; they show the email
  now.
* Fixed the project history listing a revision twice after Load more when someone committed meanwhile.
* Fixed the project settings showing an error and empty rules after a successful save when a refresh started before the
  save failed.
* Fixed the project tree showing an older project list when an earlier read answered last.
* Fixed the folder picker of a repository listing the folders of the previously chosen repository when its read answered
  last.
* Fixed a screen opened while the connection to the server was lost, by a server restart or a network drop, crashing
  with "Something went wrong".
* Fixed the access-rights dialog of a user or a group crashing when the deployment repositories failed to load.
* Fixed the Users and Groups pages showing "Default group: none" when the default group failed to load.
* Fixed an existing default group marked as not found when the list of groups failed to load.
* Fixed a failed load of the groups replacing any administration page with the error page; the Users and Groups pages
  show their own retry message now.
* Fixed a created or changed group missing from the list when an older, slower load answered last.
* Fixed the project list of the access-rights dialog offering only the first 500 projects.
* Fixed the administration menu selecting no item for the System page opened at `/administration`.
* Fixed an empty failure message over the sign-in page when the session expired during the deletion of a project or a
  branch or the upload of a project.
* Fixed Sign Out and the audit log and Personal Access Tokens menu items vanishing until a reload when a re-read of the
  system settings failed.
* Fixed a trace duration just under a second shown as "1000 ms" instead of "1.0 s".
* Fixed a file size just under 10 kB shown as "10.0 kB" instead of "10 kB".
* Fixed the OK button of the field information dialog not following the language of the interface.
* Fixed the "Access denied" page when a user with a role on the project only creates a branch. The Contributor or
  Manager role on the project is enough now.
* Fixed the refusal to delete a branch for such a user. The user can now delete a branch if the user can edit all its
  unmerged changes.
* Fixed the permission check of a merge through the REST API. The permission to write to one file of the project is not
  enough now.
* Fixed saving a group, such as after an edit of its description only, taking away its role on all design or all
  deployment repositories.
* Fixed the access rights of a group or a user whose name has a character such as `&`, `+` or `#` read and saved for
  another group or user.
* Fixed the user and group editor closing as saved when the server refused some role changes; it stays open now and
  names the failed changes.
* Fixed the user and group editor reading the design repositories over and over when there are none, and failing when
  they could not be read.
* Fixed the user editor showing, and saving against, the access rights of the user opened before when the server
  answered slowly.
* Fixed saving, deleting, resending the verification email to, and listing the unmatched external groups of a user whose
  name has `/`, `#` or `%`.
* Fixed the Users table loading forever when the users could not be read.
* Fixed the Deploy dialog reading the deployment repositories over and over when there are none, and failing to open
  when they could not be read.
* Fixed the Deploy dialog listing, and deploying into, the deployments of the previously picked repository when the
  repository was switched quickly.
* Fixed refused changes of the email server settings, Clear all history and Restore defaults reported as done and
  reloading the page, which hid the error.
* Fixed the profile completion dialog saying that the save failed when only a required field was left empty.
* Fixed the Security settings switching back to the previously picked user mode when the mode was changed quickly.
* Fixed the Deployments link of a deployment page opening the deployments of the first repository instead of the
  repository of the deployment.
* Fixed a new tag type created twice, with an error, when Enter was pressed and the field then left.
* Fixed the merge-conflict dialog listing the files of both projects under each of two projects of one name in different
  folders.
* Fixed the Copy Table dialog closing with an error when a business property of the project uses a Java-only regular
  expression, such as `(?i)`.
* Fixed the Sync dialog showing the status and buttons of a previously picked branch when the target branch was changed
  quickly.
* Fixed a failed load or save in the merge-conflict and Fill Tags dialogs replacing the whole screen with an error page
  instead of showing the error in the dialog.
* Fixed the Add Key dialog of the Localization screen opening with a key offered or added before instead of the key it
  was opened for.
* Fixed the Run and Tests panels letting a second run start while the first one was still starting or being saved to a
  file.
* Fixed Within Current Module Only of the Run and Trace panels keeping the case page and the case picked in the whole
  project.
* Fixed the input typed in the JSON tab of the Run panel not carried over to the next Trace or Benchmark panel of the
  table.
* Fixed the Localization screen showing and compiling the modules of the previous branch after a branch switch.
* Fixed renaming a tag value applying to another value when the list changed while the field was open.
* Fixed Create Test putting the new test on the first sheet of the module instead of the sheet named after the tested
  table.
* Fixed a project created from an OpenAPI file losing the media types of the request bodies and responses defined as
  reusable components.
* Fixed creating a project from an OpenAPI file failing when a response header refers to a header the file does not
  declare.
* Fixed the merge of Excel files ignoring a change of strikeout, superscript, subscript or a half-point font size, and
  losing the strikeout of a sheet taken whole from the other branch.
* Fixed the merge of an Excel file failing on a sheet with two pictures of one name, as files written by Apache POI
  have.
* Fixed a merge that takes a whole sheet from the other branch fixing the height of every row, which cut off wrapped
  text and large fonts.
* Fixed the merge of `.xls` files seeing changes and conflicts in blank cells of the default style.
* Fixed uploading a ZIP archive made by macOS creating an empty project when the name of the project folder sorts after
  `__MACOSX`.
* Fixed copying a project into a JDBC or JNDI repository wiping the tags of the copy.
* Fixed the Active Directory connection check refusing a password with a colon and showing the encoded credentials in
  its error.
* Fixed the project version cache keeping its database connections open after the settings were saved and OpenL Studio
  reloaded.
* Fixed the verification email showing a first name with `<`, `>` or `&` garbled or as HTML markup.
* Fixed the error of an oversized file in a ZIP upload naming a 100MB limit instead of the real 1000 MB one.
* Fixed the error of importing a broken OpenAPI file losing the reason the file was refused.
* Fixed a repository renamed in the settings saved with the spaces around its new name.
* Fixed updating a Spreadsheet table keeping the removed steps and columns on the sheet with their old values.
* Fixed SimpleRules and SmartRules tables losing their column titles when an update removed their last rule.
* Fixed an internal error writing or appending a SmartLookup or SimpleLookup row that gives no values for a grouped
  column.
* Fixed a new Spreadsheet table reserving room on the sheet by its number of steps instead of its columns, which could
  make it grow into the cells next to it or fail to be created near the last column.
* Fixed inserting several empty rows or columns at once inside a merged cell, such as a table header, refused after the
  first line.
* Fixed Enter or Space on a load, retry or more link of a parameter value in the list of test cases picking or unpicking
  the case instead of reading the value.
* Fixed the comparison of a conflicted file drawn as one table showing the previously picked table, with no spinner or
  error, while the next one loaded or after it failed.
* Fixed the trace debugger showing the variables of the previous frame after a step when a large value expanded before
  the step finished loading.
* Fixed the merge window showing empty tables and a row range such as "250–200" for a table whose conflicting cells all
  lie past its first 200 rows.
* Fixed a trace watch that the server failed to apply staying in the watch list with no message.
* Fixed the table editor saving a merge again after a block that included an earlier merge was merged and then taken
  apart.
* Fixed the table editor not offering the indent buttons in Column Match tables while the Excel formatting is hidden.
* Fixed merges made in the table editor saved other than drawn after rows or columns were added or removed around them.
* Fixed the built-in MCP server reading a conflicted text file whose conflict is too large for one answer returning only
  the lines before the conflict and pointing back at the same page.
* Fixed progress notifications of the built-in MCP server repeating the same value during long waits, while MCP requires
  it to grow.
* Fixed REST responses filtered with the `fields` parameter: a field asked for both whole and with a sub-selection, as
  in `owner,owner(contact(phone))`, lost the nested fields the sub-selection left out below its first level.
* Fixed deploying under a name that differs from an existing deployment only in letter case: it skipped the Create
  permission check and added a new deployment.
* Fixed uploading files or a ZIP archive into a project, which replaced files and added files to folders even where the
  access settings denied the user that right.
* Fixed uploading a ZIP archive with `createFolders=false`, which created a missing target folder instead of refusing
  the upload.
* Fixed copying or moving a folder onto an existing file or folder, which merged the two folders or left them partly
  copied; it is now refused and nothing changes.
* Fixed resolving merge conflicts, which failed with an error when the `rules.xml` of one branch could not be read.
* Fixed resolving the conflicts of a merge that sends the current branch, which did not declare again a module that only
  the user's own `rules.xml` declared.
* Fixed a file deletion that failed before it started, which could leave later saves of files and tables waiting
  forever.
* Fixed OpenL Studio logging the same authentication error with a stack trace on every request of a session after one
  sign-in failed because the user directory was unavailable.
* Fixed creating a personal access token with an expiration date in the past failing with an internal server error; it
  is now refused as a bad request.
* Fixed the column widths of workbooks generated from an OpenAPI file, which were fitted only to the last 100 rows of a
  sheet or to the last data table.
* Fixed every project of a design repository disappearing from OpenL Studio for 30 minutes after one failed read of the
  repository.
* Fixed REST list requests with a very large page number and page size, such as `page=50000&size=50000`, failing with
  error 500 instead of returning an empty page.
* Fixed the files of a project staying locked after archiving the project as a zip failed.
* Fixed a database connection leaking when creating the tables of a database repository failed.
* Fixed copying a missing file in a database repository reporting success.
* Fixed saving a project whose file another program deleted during the save failing with an unexplained internal error
  instead of a "file not found" message.
* Fixed the OpenAPI check failing the whole project with an error when a parameter of the OpenAPI file refers to a
  component that does not exist; it now reports the invalid reference.
* Fixed OpenAPI generation and the OpenAPI check showing "Failed to create an object mapper" or failing the project when
  `rules-deploy.xml` names a data binding class that does not exist; the message now names the missing class.
* Fixed other OpenL Studio nodes not noticing an S3 batch save or delete that failed part-way, though some files had
  already changed.
* Fixed a file read from an AWS S3 repository returning the content of a version saved meanwhile, described as the
  earlier version with its size and author.
* Fixed false "Unexpected path parameter" and "Expected path parameter … is not found" errors of the OpenAPI check when
  a path parameter is not the first parameter of the method.
* Fixed editing a date cell resetting its date format to m/d/yy and adding a new cell style to the workbook on every
  edit.
* Fixed exported test results leaving out a field when "skip empty parameters" is on, one test case has no value in it
  and another holds the text "null".
* Fixed the OpenL Studio API document listing uploaded files as optional: file uploads, workbook comparison and other
  multipart requests now mark the file parts as required, and a form field with a default value is no longer required.
* Fixed path errors showing other message texts in place of the `{…}` text the entered path holds.
* Fixed a user without the right to create projects, or with project creation turned off, creating a project by
  uploading its archive with `overwrite=true`.
* Fixed the creation of projects at the same moment. Two projects could get the same name, or one project could go into
  another one or replace its files. OpenL Studio now creates the projects of one repository one after another.
* Fixed the refusal to create or copy a project into a folder that already exists. The refusal applied to Excel files, a
  template, an OpenAPI file and a copy.
* Fixed a project creation request that added files to an existing project. The request had an Excel file or a template
  and `overwrite=true`. Only a ZIP archive overwrites a project.
* Fixed an uploaded ZIP archive that declares more than 2 GB being able to exhaust the memory of OpenL Studio with a
  workbook that unpacks to more than its recorded size.
* Fixed a sign-in through Active Directory, SAML or OAuth2 failing when another user signed in at the same moment and
  the default group did not exist yet.
* Fixed a sign-in through SAML or OAuth2 keeping the session id the browser had before, so an id planted before the
  sign-in opened the session of the user.
* Fixed a first sign-in through Active Directory, SAML or OAuth2 failing when another sign-in of the same new user, such
  as a parallel API call with a new token, stored the user at the same moment.
* Fixed copying or deploying a project kept as an archive writing a file outside the project folder when a file of the
  archive was named with `..` or an absolute path.
* Fixed a rare `ConcurrentModificationException` when the design repository was refreshed while a session of a user
  ended.
* Fixed merging a branch deleted meanwhile failing with an internal `NullPointerException` text instead of naming the
  missing branch.
* Fixed saving a project into a Git repository writing through a symbolic link committed to the repository, which
  changed files outside the local copy of the repository.
* Fixed a rare hang or failure of tracing when several users traced rules at the same time.
* Fixed a rare wrong read of a setting by a request served while an administrator saved the settings.
* Fixed OpenL Studio losing all its saved settings when the settings file in the OpenL home folder held a character not
  written in UTF-8, such as one saved by a text editor in another encoding.
* Fixed projects created from an OpenAPI file treating text results as data types after another OpenAPI file with a
  schema named after a simple type, such as String, had been imported.
* Fixed the design revision of a deployed project not being found when it was committed while OpenL Studio indexed the
  design repository.
* Fixed the REST API and the MCP server reporting a commit of another project as the design revision of a deployed
  project, when that commit was the latest one of the Git branch.
* Fixed a user not being able to sign in when the identity provider reported one of the user's groups twice.
* Fixed the pages no longer refreshing on the changes of a workspace when a folder of the workspaces could not be read.
* Fixed the downloaded Maven dependencies never being removed when a folder of the local Maven repository could not be
  read.
* Fixed the projects list sometimes not showing a change of the repository made within a second of a change of the user.
* Fixed OpenL Studio reloading twice after its settings changed, which signed the users out and recorded the restart in
  the audit log a second time.
* Fixed the memory of a compiled project growing with each edit of a table that combines spreadsheet results.
* Fixed the error of generating an OpenAPI file for a project whose annotation template class is neither an interface
  nor an abstract class repeating the class name in a second, misleading message.
* Fixed the OpenAPI generation, which failed when a Groovy script used a module that only OpenL Rule Services ship.
  OpenL Studio now downloads such a module from the Maven repository when the `pom.xml` of the project declares it as
  `provided`.
* Fixed the deployment of a project from OpenL Studio, which included a library that the dependency management of the
  `pom.xml` makes `provided` when another library needs it.
* Fixed the service interface generated from an OpenAPI file failing to compile when a path or a parameter name has a
  quote or a backslash.
* Fixed the user name and password written in the URL of a Git repository showing in the error and the log when the host
  is unknown or the remote repository does not exist.
* Fixed a sign-in through SAML or OAuth2 following the `from` parameter of the request, which could send the user to
  another site after the sign-in.
* Fixed a signed-in user being able to show any text as the notification of an administrator on the screens of all
  users, and to listen to the session messages of another user whose session id was known.
* Fixed the value choices of a cell formatted as a fraction in Excel, which showed a number between -1 and 1, such as
  0.5, by its denominator only.
* Fixed the built-in MCP server deleting the whole project when a table deletion named the table `..`; an id of `.`,
  `..` or nothing is refused now.
* Fixed the built-in MCP server answering an unknown repository, a path leaving the project or a project of the local
  repository it cannot open or close as an internal error of the call, logged as such in OpenL Studio.
* Fixed a file write of the built-in MCP server whose commit OpenL Studio refused telling only the status code of the
  refusal instead of its reason.
* Fixed the built-in MCP server answering no call for seconds while it compared a workbook holding a table header of
  thousands of characters.
* Fixed the built-in MCP server writing to its log a token sent in the Authorization header without a scheme when OpenL
  Studio refused it.
* Fixed the built-in MCP server refusing a conflicted file named by its path within the project, which several projects
  of the merge hold, as no conflicted file instead of listing the files it names.
* Fixed a closed or recompiled project staying in memory because its OpenAPI schema had been checked.
* Fixed the merge dialog of a project showing the unresolved conflicts of another project when it was closed and opened
  again for another project before the conflicts were read.
* Fixed a failed read, creation or deletion of a personal access token replacing the Personal Access Tokens page with an
  error page, and an expired session showing an empty error over the sign-in.
* Fixed a refused save of the repository, security, system, e-mail or tag template settings or of the user profile, or a
  refused restore of the system defaults or deletion of the local history, such as deleting the last design repository,
  replacing the page with an error page and losing the form, and an expired session showing an empty error over the
  sign-in.
* Fixed the e-mail verification page sending its request to another address of OpenL Studio when the token in its link
  holds a path, and a refused verification replacing the page with an error page.
* Fixed deleting a user that another administrator had deleted meanwhile replacing the Users page with the Not Found
  page; the error is told over the list, which is read again.
* Fixed a failed read or CSV export of the audit log replacing the Audit Log page with an error page; the failure is
  told over the page, which keeps its filters.
* Fixed a refused read or change of the access rights of a project, such as of a project deleted meanwhile, replacing
  the project page with an error page instead of telling it in the Access panel or the Add Access dialog.
* Fixed a refused or failed save, upload, creation, move, copy or deletion of a project file, or read of its history,
  replacing the project page with an error page, which lost a file being edited, instead of telling it in its pane or
  dialog.
* Fixed a failed read of the history of a project, in its History panel or a dialog listing its revisions, replacing the
  page with an error page instead of telling it there.
* Fixed a refused or failed listing of the folders of a repository in the folder picker of a project dialog replacing
  the page with an error page instead of telling it over the picker.
* Fixed a failed save of the localization texts, which lost the texts not saved, a failed OpenAPI write or table
  generation, and a failed migration of a project replacing the page with an error page instead of telling it there.
* Fixed the table graph naming the business dimensions of a table as another project names them when it was opened for
  that project just before.
* Fixed a failed read of the project templates in the New Project dialog replacing the Projects page with an error page
  instead of offering no template.
* Fixed the notification an administrator sends to all users never showing, and the Notify button sending nothing, for
  the whole session when the live connection to the server took longer than 8 seconds to open, as while the server
  starts.
* Fixed the administration menu items, such as the audit log and Personal Access Tokens, sometimes missing after signing
  in until a reload, when the system settings read before the profile was known answered last.
* Fixed a deployment deleted meanwhile, or a failed read of the deployments, replacing the page with an error page
  instead of the message and the way back the Deployments screen offers.
* Fixed renaming or deleting a tag or a tag type, or adding a tag to one, that another administrator had deleted
  meanwhile replacing the Tags page with a Not Found page instead of a message over the refreshed catalog.
* Fixed a failed read of the branch and comment rules of a repository replacing the page with an error page when the New
  Project, Save, Copy or Delete dialog opened, instead of leaving the dialog without the suggested values.
* Fixed the project dialogs marking a branch as protected, or not, unlike the server when a protected-branch pattern
  used a character set holding a backslash or a leading bracket, a negated set before a slash, or a closing brace
  outside a choice.
* Fixed saving a user or a group that another administrator had deleted or renamed meanwhile replacing the Users or
  Groups page with a Not Found page instead of a message over the open form.
* Fixed a failed read of the deployment repositories in the Deploy dialog, or of the repositories and roles in the user
  and group form, replacing the page under the dialog with an error page instead of a message over it.
* Fixed a failed search of external groups in the group form breaking the form, the matches of an earlier search text
  replacing those of the text typed last, and a failed read of the unmatched external groups of a user replacing the
  Users page with an error page.
* Fixed a failed read of the settings template of the user mode chosen on the Security page replacing the page with an
  error page instead of a message over the form.
* Fixed a failed read of the settings template of a repository, when adding a repository or changing its type, replacing
  the Repositories page with an error page and leaving the add button disabled with no repository added.
* Fixed a refused or failed deletion of a group replacing the Groups page with an error page instead of a message over
  the list.
* Fixed taking the lock of a project failing with "Cannot create a lock … Invalid argument" on macOS when
  another user released a lock in the same repository at that moment.
* Fixed the file of a table being named with a space in place of a plus sign when the name of its workbook holds a plus
  sign.
* Fixed a StackOverflowError when the OpenAPI file of a project has references that point to each other or a schema
  composed of itself.
* Fixed closing the trace window of one project stopping the trace of another project open in another window.
* Fixed breakpoints and watches set in the trace of one project being shown, applied or cleared in the trace of
  another project.
* Fixed a project path or a repository base path holding a `.git` folder being accepted, while Git cannot store such a
  path.
* Fixed creating a branch such as `foo` when a branch `foo/bar` exists failing in Git instead of being refused with an
  explanation.
* Fixed uploading a project archive while another user uploads the same project failing with an internal error instead
  of telling that the project is locked.
* Fixed a change of access rights that failed and was undone still applying until the access rights cache expired.
* Fixed the letters of a text file not written in UTF-8, such as a properties file in ISO-8859-1, shown and saved as
  replacement characters when the file was opened or edited on the page of its project.
* Fixed a table found in a project the project depends on that OpenL Studio cannot open being opened, or shown under its
  line, as a table of the searched project.
* Fixed a compilation problem of a project the project depends on that OpenL Studio cannot open leading to a missing
  table or file of the project itself.
* Fixed the trace showing an error and stopping its spinner for a run started while the trace was still opening, when
  the opening failed.
* Fixed the Deployments page sometimes showing the list of a repository as it was before a deployment, when the list
  read before it answered after the list read after it.
* Fixed a link in a cell to a table of a project dependency staying in the current module, instead of opening the table
  in the dependency, when the module of the dependency has the same name.
* Fixed the Copy dialog silently offering only a new branch, until the page was reloaded, after the list of repositories
  to copy into failed to load once; the failure is now reported and the list is read again at the next opening.
* Fixed the From template step of the Create project dialog showing an empty list, with no explanation, when the project
  templates failed to load; the failure is now reported.
* Fixed the highlight of a step in the trace ending too early when the same step was jumped to twice in a row.
* Fixed a repository added in OpenL Studio being refused as not found, and left out of the list of repositories, by an
  MCP client that had stayed connected since before it was added.
* Fixed requests reading the default settings, or all settings lost until a restart after a failed save, while the
  administrator saved the settings.
* Fixed a save or a branch change that sometimes waited a long time and then left the projects of the branch out of
  date.
* Fixed a rare error listing the files of a project while another request of the same user added or deleted a file in
  it.
* Fixed OpenL Studio starting again in the background when it was stopped shortly after its settings were saved.
* Fixed an earlier revision of a project in an Azure Blob repository showing the content of a file saved after it for a
  few seconds after the save.
* Fixed a NullPointerException when the history of a project was shown on a Git branch that another user had deleted.
* Fixed the history of a JDBC or JNDI repository naming the author and the comment of the last save instead of those of
  the deletion.
* Fixed saving a project of a local repository failing with NoSuchFileException when the save deleted a file another
  program had deleted already.
* Fixed erasing a project from an Azure Blob repository erasing also the projects whose names start with its name, such
  as "Bank Rating 2" with "Bank Rating".
* Fixed saving or deploying a project kept as an archive to an Azure Blob repository failing with "Stream closed"
  after its first file.
* Fixed saving a project from a folder, as an uploaded project whose tables are formatted, keeping every file of it
  open until the memory is freed, which left the temporary folder behind on Windows.
* Fixed the search in the project history failing with an error when the searched text is no regular expression and
  holds "\E", such as "Fix \E(".
* Fixed a user or a group saved twice, with a "username already exists" error for a new user, when Save was pressed
  again while the save was going on.
* Fixed My Profile keeping the passwords typed after a password change, so the next save of the profile was refused with
  a wrong current password.
* Fixed a new branch named with one character refused as invalid when creating or copying a project.
* Fixed a new folder named with a forbidden character shown in the project tree, so that adding a file to it failed
  later; the New folder window now refuses such a name.
* Fixed a Personal Access Token named with spaces alone refused by the server instead of under the name, and a name kept
  with the spaces typed around it.
* Fixed a tag or a tag type named with a space before or after it refused as an invalid name; the spaces typed around a
  name are dropped.
* Fixed a table created in a new module whose name holds an apostrophe, a percent sign, a semicolon or a square bracket
  refused as an invalid file name.
* Fixed the projects list showing no project when filtered by a tag whose value holds a comma.
* Fixed a group name typed with a space around it saved with the space, and a group name of spaces only accepted.
* Fixed the projects list showing the tags of another project when two projects of one name are stored in different
  folders of a repository.
* Fixed saving a Data or a Test table whose header is merged down several rows writing the field names into the header
  and losing them.
* Fixed creating or copying a table into a sheet whose name is longer than 31 characters failing with an invalid sheet
  name error when Excel had already shortened that name for an earlier table.
* Fixed the design version of deployed projects not being found when a commit author of a design repository has a name
  longer than 50 characters.
* Fixed the table API losing array values of a Data or Test table record that takes several rows, or misreading a
  transposed table, and overwriting the records below when the table was written back; such a table is now read as a
  grid of cells.
* Fixed the localization messages API answering with an internal error for a page of the largest size that starts past
  the first key.
* Fixed the table API losing the values of a Spreadsheet with a merged cell under its header, and writing them back into
  the wrong cells; such a table is now read as a grid of cells.
* Fixed saving or appending to a SimpleRules table through the table API losing the columns after a column titled over
  several cells.
* Fixed the table API reading the values of a SmartLookup or SimpleLookup table under the wrong columns when a column of
  values takes several sheet columns, and losing a column when writing them back; such a table is now read as a grid of
  cells.
* Fixed the table API answering with an internal error for a SmartRules table with a column titled over more than two
  cells; such a table is now read as a grid of cells.
* Fixed saving a SmartRules, SimpleRules, SmartLookup or SimpleLookup table through the table API losing its first rule,
  or unmerging its titles, when the column titles are merged down several rows.
* Fixed saving a SmartRules table through the table API with a range column made a single one leaving its title merged
  over the next title, which then was lost.
* Fixed saving a SmartLookup or SimpleLookup table through the table API with its column headers regrouped leaving the
  old merged titles over the new ones, which then were lost.
* A trace restarted through the API without input now runs on the input last sent for its own table, not on the
  input of a table traced since in another project or window.
* Writing a simple spreadsheet whose steps stand across the columns through the API no longer laid them out down the
  rows.
* Writing a spreadsheet through the API with fewer cells than its steps and columns was answered with 500 instead of
  400.
* Writing SimpleRules through the API no longer split a list of values merged over several rules into one cell for each
  rule.
* Writing a simple spreadsheet through the API no longer replaced the titles of its steps, such as Step and Formula,
  with Steps and Value.
* SimpleRules, SmartRules and lookup tables with two columns titled alike are read through the API as a grid, so a write
  no longer puts the value of one of them in both.
* Writing a test table without a name through the API no longer named it after the table it tests.
* Writing SmartRules through the API no longer lost a changed value of a rule whose cell was merged with the rules
  around it.
* Writing SmartRules through the API no longer took out the second column of a range column, or of a column titled over
  two columns, that no rule gave a value.
* Lookup tables with several rows of horizontal conditions, or with columns of values under no title, are read through
  the API as a grid, so a write no longer adds or takes out columns.
* Rules, lookup and spreadsheet tables whose header says more than a name, a return type and arguments, such as Collect
  as, are read through the API as a grid, so a write no longer cuts the header.
* Writing SmartRules through the API no longer cut a range title merged down several rows to its first row.
* Reading a table through the API no longer failed when a cell held several values of a field typed as an array of
  LocalDate, LocalDateTime, LocalTime, ZonedDateTime or Instant.
* SimpleRules and SmartRules tables with a column of values under no title are read through the API as a grid, so a
  write no longer takes that column out.
* A text such as TRUE merged over several rules is read through the API as the same value for each of them, so a write
  no longer unmerges it.
* A cell of a LocalTime is read through the API as the time of the day, not as a date of 1899, so a write keeps it a
  time.
* A Datatype without fields or a Vocabulary without values, written back through the API as it was read, is kept instead
  of failing with an internal error.
* A lookup written through the API unmerges a key or a value merged over rows or columns the write gives different
  values, instead of hiding the new values under the merge.
* A value written through the API into a cell that holds an Excel formula, such as a filled-down TRUE(), replaces the
  formula instead of being computed back to the formula's value.
* Fixed a project creation from an OpenAPI file failing with an internal error when the file refers to a schema it does
  not declare; such a type is read as Object.
* Fixed a project creation from an OpenAPI file failing on a cookie parameter when the server runs with a Turkish or
  Azerbaijani locale.
* Fixed a project creation from an OpenAPI file failing with an internal error when its schemas inherit from each other
  in a cycle.
* Fixed a project creation from an OpenAPI file failing with an internal error when an array schema holds itself as its
  items; such a type is read as an array of Object.
* Fixed a project created from an OpenAPI file taking the error response of an operation as its result when the
  operation answers with a success code other than 200, such as 201.
* Fixed a StackOverflowError when a project is compiled in OpenAPI reconciliation mode and its OpenAPI file has schemas
  that extend each other in a cycle.
* Fixed OpenAPI reconciliation checking a project without its legacy intercepting template class when rules-deploy.xml
  also has an empty annotation template class.
* Fixed an error reported for a change saved while its repository was being closed or reconfigured.
* Fixed a number too large for Excel, typed for a cell when resolving a merge conflict, turning into a #DIV/0! error
  instead of staying text.
* Fixed a negative wait time shown after a failed Git login when the delay before the next attempt is set to 25 days or
  more.
* Fixed copying an earlier version of a project deleted from a Git repository, which wrote one unreadable file instead
  of the files of the project.
* Fixed the fields of a datatype, the columns of a data table and the parameters of a spreadsheet created from an
  OpenAPI file coming in a random order instead of the declared one when the schema used allOf, anyOf or oneOf.
* Fixed a datatype created from an OpenAPI file extending the missing type UNKNOWN_PARENT_NAME when its allOf referred
  to a schema the file does not declare.
* Fixed a project staying in compilation for good, with nothing in the log, when its compilation failed with an
  unexpected error.
* Fixed a failure to read or post the system notification leaving nothing in the server log.
* Fixed a deployment logging an error that a project was skipped when the project's rules-deploy.xml could not be read,
  though the project was deployed.
* Fixed the built-in MCP server following a redirect of OpenL Studio to another address with the secret of its run and
  without the credentials of the user.
* Fixed the MCP tool openl_project_status answering every changed file, far over the size of an answer, and comparing
  every changed workbook when a project had thousands of unsaved files.
* Fixed the MCP tool openl_get_test_results answering past the size of an answer when a failed test compared a large
  expected or actual value.
* Fixed the built-in MCP server stopping for every client, until OpenL Studio restarted, after a failure no request
  handled.
* Fixed the log of a failed MCP tool call writing an answer of OpenL Studio of an unknown shape whole, sensitive values
  and long error pages included.
* Fixed the MCP table tools refusing a table named by its name, such as Factor, when the project had more than 50 tables
  whose names hold it and sort before it, such as AgeFactor.
* Fixed the MCP test tools answering past the size of an answer when a compile error left hundreds of test tables out of
  a run.
* Fixed the MCP preview of a restore from the local history answering past the size of an answer when the restore
  changed hundreds of tables.
* Fixed the "Cannot open source file or file is corrupted" error not naming the workbook that could not be opened.
* Fixed the custom scripts of the pages running again each time My Profile was opened or saved.
* Fixed a group losing its role on all design or deployment repositories when it was saved while those roles had not
  been read or could not be read.
* Fixed the folder picker of the project path reloading its folders without end and folding the folders opened in it.
* Fixed Enter or Space pressed on a button or the branch switcher of a row of the projects list opening the project
  instead of the button.
* Fixed the Deploy dialog offering no deployment repository until the page was reloaded once their read had failed, and
  not offering one added meanwhile.
* Fixed a message key or a language added, or a key removed, while the messages were being saved, disappearing unsaved
  once the save ended.
* Fixed the error of a failed save of project tags staying under the tags after Cancel.
* Fixed the text typed in a file of the project page, and a dialog opened for it, lost when the page read the project
  again after a change made elsewhere or a return to the tab.
* Fixed a panel whose edge was dragged by touch, and the drag taken over by the browser, resizing to where the screen
  was touched next.
* Fixed the control that removes a project role of a user or a group unreachable by keyboard and unnamed for screen
  readers.
* Fixed Copy as a new branch refusing every retry with "branch already exists" when the branch was created but the
  project could not move onto it; the dialog now closes and says so.
* Fixed the found cycles and the tables of one name in the table graph unreachable by keyboard.
* Fixed + Add Tag and the renaming of a tag value in the Tags settings unreachable by keyboard.
* Fixed the Add User form showing the display name as required in red before anything was typed.
* Fixed a step of the executed tree in the tracer spinning for good, and no longer opening, when the trace finished
  while its sub-calls were being read.
* Fixed a trace run again from the top showing the tables as they were read in the earlier run, before the rules were
  edited.
* Fixed a tag type that the server refuses to create replacing the whole Tags page with an error page instead of showing
  a message over the tag types.
* Fixed a role of a user or group that cannot be saved being reported twice, the second time in an untranslated
  technical message.
* Fixed a new user or group whose access rights failed to save being refused as an existing name when saved again; the
  drawer now saves its access rights, and the list shows the new user or group at once.
* Fixed saving the project settings failing with "OpenAPI upload failed" when the OpenAPI file picked from the computer
  has the name of a file the project already has.
* Fixed the results window showing an earlier Run, Test or Benchmark that started slowly instead of the one clicked
  last.
* Fixed a long input without spaces, or a large input opened as a tree, moving the result out of sight in the results
  window: the text wraps, and the result stays at the top of its row.
* Fixed a trace step that answers after the trace was run again showing the earlier run's tables over the new run.
* Fixed opening a project for editing failing with "Cannot create a lock" when another user released a lock at the same
  moment on macOS.
* Fixed OpenL Studio threads that could hang for good when several users opened tables with many number formats at the
  same time.
* Fixed an error notification covering the sign-in prompt when the session expired: while saving a project, a file,
  access rights, a deployment configuration, a table or a deployment, while sending a verification e-mail, on the
  project, history, branch, folder picker, OpenAPI, migration, localization and table dialogs, and in the trace.
* Fixed the groups of the tables tree folding back after a table was saved, the project changed or Refresh was pressed.
* Fixed the Localization screen listing the modules the project had before another revision was opened, the project was
  synchronized or Refresh was pressed.
* Fixed a module opened as compiled, with no compilation asked for, after switching to another branch and back.
* Fixed breakpoints set or cleared in quick succession in the trace being lost when one of the changes was refused or
  the server took them out of order.
* Fixed the trace running past the chosen row, or restarting twice, when Run to here or a replay was clicked again
  before the first click took effect.
* Fixed the connection check of the database and Active Directory settings changing an error message that holds braces,
  such as a server address, into another text.
* Fixed the project migration reporting "Failed to update the resource" when it could not read the `rules.xml` or
  `rules-deploy.xml` of the project.
* Fixed a Git repository whose address changed from a server to a local folder of the same path reusing the local copy
  of the server repository.
* Fixed a new branch such as `foo/bar` being accepted while a branch `Foo` existed, or `foo` while `Foo/Bar` existed,
  although branch names are compared without the letter case.
* Fixed a project deleted from its own page staying in the Projects list and tree until the page was reloaded.
* Fixed the Tables panel of a module of a closed project showing a loading animation that never ended; it now says to
  open the project.
* Fixed every revision of a repository with a tag prefix shown as the prefix alone, such as Rules_, in Revision ID, on
  the Revisions tab and in Open Revision; a revision named by a tag is shown whole.
* Fixed a cell of an array of dates, such as Date[], shown in the table as ISO date-times instead of in the Date Format
  of the user.
* Fixed a right-click beside the checkbox of a Boolean cell being edited closing the cell instead of opening the
  **Switch to** list.
* Fixed a long formula opened for editing in a one-line field that hid its beginning; the field now wraps the formula
  over as many lines as it takes.
* Fixed a date in the key column of a Data table, such as its first column, shown as stored instead of in the Date
  Format of the user.
* Fixed a table created through the API or the MCP server in a module the project does not have being refused as an
  invalid project identifier; the refusal now names the module and asks for the path of a new one.
* Fixed removing the value of a language that does not give the key being refused as if no localization file had the
  key; the refusal now says that the key has no value in that language.
* Fixed a table run or traced with an input name that matches no parameter, such as a misspelt name or one in other
  letter case, running with the parameter empty; the input is now refused with the names of the parameters.
* Fixed the cell a problem message leads to staying marked in every table opened after it from the tree.
* Fixed text pasted into a project file open for viewing being taken into the file and offered for saving after
  **Edit**.
* Fixed the **Cancel** button touching the **Copy** or **Create** button of the table dialogs once a new module is
  named.
* Fixed the comparison of two local changes of a module naming them **File 1** and **File 2** instead of the
  versions picked.
* Fixed opening the **Sync** or the **Save** dialog of a project with no merge in progress logging a `404` error in
  the browser; `GET /merge/conflicts?optional=true` answers `204` for such a project.
* Fixed a compared cell whose comment or value type changed reading the same value twice, such as **R3 → R3**; the
  cell now tells the old and the new comment or value type.
* Fixed a column added or removed in the compared Excel files being only tinted; it is now marked with **+** or
  **−** above the table, as rows are.
* Fixed `pom.xml` of a project deployed with it from a Git repository that maps its folders, though a deployment
  leaves it out.
* Fixed **Open Revision** of the last change of a project doing nothing when the branch moved on with other projects
  only; that revision is now marked as the one the project is on.
* Fixed a closed project switched to a branch naming it differently not switching back: the branch chosen was kept
  under the name of the other branch.
* Fixed `openl_open_project` of the built-in MCP server leaving the dependencies of the project closed, so their
  names read as unknown: they now open with it unless `openDependencies` is false, and `openl_project_status` names a
  dependency closed or missing.
* Fixed a comparison open in one tab answering **No such comparison found.** once another tab or request of the same
  user started a comparison: a session now holds up to 4 comparisons at once.
* Fixed the REST API and the MCP server letting a user work without an email and a display name. The screens already
  refused this. Both now refuse the work too and name the empty fields. The MCP server also gives the agent the address
  of **My Profile** for the user.
* Fixed a project with a path longer than 766 characters failing to be created on a MySQL user database with **Data
  too long for column 'object_id_identity'**, which left the project without access rights.

### OpenL Rule Services

* Fixed a service deployment hanging in an endless loop when a method parameter without a JAX-RS annotation took a name
  that the annotated parameters used with an index already, and two parameters sharing one name.
* Fixed an interrupted wait for a compilation raising the number of projects compiled at once above the limit.
* Fixed a deployment deleted from an AWS S3 or JDBC production repository being taken as still deployed, so the
  deployment of the classpath archives set to `IF_ABSENT` skipped it on the next start.
* Fixed the OpenTelemetry agent extension raising and swallowing a `NullPointerException` on each rule call that no
  span covers.
* Fixed the deployer reading the files or URLs that the external entities of `rules.xml` or `rules-deploy.xml` of an
  uploaded archive refer to.
* Fixed a service failing that returns or takes a two-dimensional array of spreadsheet results, typed as a
  one-dimensional array.
* Fixed the annotation template not applied to a method whose `@ExternalParam` parameter comes before a `@RulesType`
  parameter.
* Fixed a Kafka dead-letter record carrying the header of the original message key twice.
* Fixed a failed send to a Kafka dead-letter topic stored in the logs as delivered when the ERROR logging is off.
* Fixed a Kafka request of several parameters read as UTF-8 whatever encoding the deserializer is configured with.
* Fixed the error answer of the `OpenLService` API being invalid JSON when the message has line breaks or control
  characters.
* Fixed a service skipped when the groups listed in `rules-deploy.xml` have spaces after the commas.
* Fixed a connection pool of the store-log database left open when logs were saved concurrently or during an
  undeployment.
* Fixed the OpenAPI generation failing on a type listed in `@JsonSubTypes` of a parent without `@JsonTypeInfo`.
* Fixed the warning about an invalid `@Name` parameter naming `java.lang.reflect.Method` instead of the service class.
* Fixed an error of the `jackson.propertyNamingStrategy` setting naming the setting instead of the class that failed; an
  unknown `jackson.jsonTypeInfoId` value is reported now as a configuration error listing the allowed values.
* Fixed a date field with a JSON format of an explicit locale writing and reading the names of months and days in the
  default locale of the server.
* Fixed a named Properties table losing the business dimensions the project declares.
* Fixed the OpenAPI generation failing for a service whose annotation template puts the Swagger `@Parameter` annotation
  on a method or a parameter.
* Fixed requests failing when they ran while their service was removed from the deployment repository.
* Fixed an uploaded archive writing outside its deployment folder when its project name, deployment name or service
  version held a path such as `../`; such an archive is now refused.
* Fixed a service published to Java only ignoring the settings of its `rules-deploy.xml`, or taking those of another
  service being deployed at the same time, when it was compiled on its first call.
* Fixed a rule called without a token when JWT authentication was on and the last path parameter of the call ended in
  `openapi.json` or `openapi.yaml`.
* Fixed store log records of the services being lost to the database when another service was undeployed while they were
  saved.
* Fixed the beans of the Spring configuration of a project, with their threads and connections, staying alive after its
  service failed to deploy because an interceptor could not be created.
* Fixed the start-up log with OPENL_INFO=all writing the password of a JNDI data source and opening a database
  connection it never closed.
* Fixed rare failures of rules reading Data or Properties tables when many requests run at once.
* Fixed a date field whose JSON format names the en_US locale writing and reading the names of months and days in the
  default language of the server when that language is another one.
* Fixed a spreadsheet result failing to be written with the lower or upper camel case naming strategy when a step or a
  column is named by symbols only, such as `%`.
* Fixed an empty response of a service method that returns an image or `application/octet-stream` content when requests
  are logged to a storage synchronously.
* Fixed the default record of a call being stored to the database although a store-log advice ignores it with
  `StoreLogDataHolder.get().ignore(DefaultEntity.class)`.
* Fixed an undeployed service staying in memory because its OpenAPI schema had been generated.
* Fixed OpenL Rule Services stopped in a servlet container leaving the threads that served Kafka records running.
* Fixed OpenL Rule Services stopped in a servlet container leaving the thread that stores the data of calls running.
* Fixed an unexpected failure of storing a request log in the background printed to the standard error stream instead of
  the log.
* Fixed the request log storing a response written as text with the log headings, the address and the content type
  around its body.
* Fixed a Kafka message that could not be read sent to the dead-letter topic with each exception header twice.
* Fixed a Kafka service without `in.topic.name` or `method.name` in `kafka-deploy.yaml` failing with an unclear error
  instead of naming the missing setting.
* Fixed a Kafka message without a value, such as a tombstone, failing with a NullPointerException and never reaching the
  dead-letter topic.
* Fixed REST services moving under the `REST/` path when `ruleservice.publishers` names the Kafka publisher in lower
  case, such as `RESTFUL,kafka`.
* Fixed a deployment failing with a StringIndexOutOfBoundsException when rules-deploy.xml sets the service URL to /; the
  error now tells that the URL has no path.
* Fixed a Kafka service failing to deploy with a NullPointerException when kafka-deploy.yaml has an empty methods key.
* Fixed the list of services, the UI and the readiness probe failing with an internal error when called while a
  deployment was being redeployed.
* Fixed POST /admin/deploy/{name} answering "Invalid prefix or suffix" or failing with an internal error when the name
  had a slash or was very long; the archive is now deployed under the name of its project.
* Fixed a rule taking one decimal number (Double, Float, BigDecimal) or one date answering 400 Bad Request when the
  text/plain request body ended with a line break or had surrounding spaces.
* Fixed OpenLService.call, callJSON and callJSONArgs reporting a service that failed to compile as not found or failing
  with a NullPointerException; they now tell that the service failed to initialize, with the cause.
* Fixed a RuleServiceWrapperException thrown by a service interceptor, such as a VALIDATION error, being answered as a
  500 SYSTEM error instead of its own type and status.
* Fixed a REST service failing to deploy when three or more parameters of one method had the same name, such as the same
  @Name in an annotation template.
* Fixed a rule called through RulesFrontend or an OpenLServiceFactoryBean proxy failing when its deployment was
  redeployed during the call; the redeployment now waits for the call to end, as for REST calls.
* Fixed calls in progress failing, and a redeployment running at the same time breaking, when OpenL Rule Services was
  stopped; the services are now undeployed once the calls in progress end.
* Fixed a rule called without a token when JWT authentication was on and the last path parameter of the call was
  openapi.json or openapi.yaml, or ended with /openapi.json; only the OpenAPI schema of a deployed service is open now.
* Fixed a RuleServiceWrapperException of the BAD_REQUEST type answered with status 500 instead of 400.
* Fixed a GET method of a service interface taking an @Context parameter, such as HttpServletRequest, expecting an extra
  path segment or query parameter for it.
* Fixed ruleservice.datasource.deployments loading only the named deployments when a single * was written among them
  without spaces, such as foo,*; it now loads all deployments, as foo, * did.
* Fixed a POST request without a body answering 500 with a NullPointerException for a rule of several parameters one of
  which is a primitive, such as int; the empty body is read as an empty JSON object, as {} is.
* Fixed OpenLService.callJSON, tryJSON and callJSONArgs failing with a NullPointerException when no value was given for
  a primitive parameter, such as int, of a rule with several parameters; the parameter is read as JSON null, which is 0.
* Fixed the stored log record of a Kafka message without a value, such as a tombstone, being lost with an error in the
  log.
* Fixed a downloaded deployment of several projects naming the deployment wrongly when its name has '#' or ': '.
* Fixed a service failing to deploy, or a parameter getting the type of another one, when a parameter with
  @ExternalParam comes before an array or Object parameter.
* Fixed a log storage annotation placed on a boolean getter named isX leaving the value unset with an error in the log.
* Fixed a project taking its OpenAPI file or rules-deploy.xml from the libraries of the application when a file of that
  name was on its classpath.
* Fixed Kafka messages processed again after a consumer group rebalance in which a Rule Services instance failed to
  commit its offsets or lost its partitions.
* Fixed a Kafka message sent to the dead-letter topic with a NullPointerException when its request id, reply topic,
  reply partition or method name header has no value.
* Fixed a Kafka dead-letter record carrying the request id header twice when the failed message had one.
* Fixed a Kafka message with an empty methodParameters header failing with 'Method ... is not found' for a rule without
  parameters.
* Fixed the memory of a redeployed Kafka service not being released while other Kafka services keep receiving messages.
* Fixed `@SkipFault` skipping every request instead of the failed ones only, so nothing of such a service was stored.
* Fixed a Kafka message that failed while no dead-letter topic is set missing from the stored request logs.
* Fixed the OpenAPI document of a service missing the request object description from the OpenAPI file of the project.

### OpenL Maven Plugin

* Fixed the `openl:test` goal failing when `threadCount` is 0 or a per-core value such as `0.5C` gives less than one
  thread; it runs with one thread now.
* Fixed `openl:test` writing a truncated JUnit report and counting an extra error for a test failing with an exception
  without a message.
* Fixed the JUnit reports of `openl:test` showing arrays as `[I@1b6d…` instead of their elements and times over 1000
  seconds as `1,234.5`, which report readers cannot parse.
* Fixed `openl:pomless` converting a project whose `rules.xml` is in `src/main/openl`, which changed its published
  coordinates or failed; such a project is now reported as blocked.
* Fixed `openl:migrate` without an SCM connection rewriting every file and still succeeding; it now fails before
  changing anything unless `dryRun` is set.
* Fixed the OpenL Maven Plugin compiling and testing against the old rules of a dependent OpenL project when the build
  ran without `clean`.
* Fixed the deployment BOM listing deployment archives that are never built: for a module whose
  `src/main/openl/rules-deploy.xml` has empty publishers, or for an OpenL dependency in test or provided scope.
* Fixed the OpenL Maven Plugin packaging into a deployment a dependent project whose archive holds an entry that leads
  out of its folder.
* Fixed `openl:migrate` failing with `MalformedInputException` on a Groovy script saved in an encoding other than UTF-8;
  the script keeps its encoding.
* Fixed a pom-less build failing with "Cannot read rules.xml" on a `rules.xml` saved in an encoding other than UTF-8.
* Fixed `openl:test` stopping with "Invalid null character in text to output" when a failed test reports a value or a
  message with a control character; the JUnit report shows the character as its code, such as `&#0;`.
* Fixed `openl:pomless` and the installed pom of a pom-less project garbling the non-ASCII characters of a pom that
  declares an encoding other than UTF-8.
* Fixed packaging of a project with `META-INF/MANIFEST.MF` among its resources failing with a duplicate entry error;
  that manifest now becomes the manifest of the classes jar.
* Fixed the report of a Test table replacing the report of another one whose name differs in case only, on Windows and
  macOS.
* Fixed the application that the verify goal starts for a check being reachable from other machines of the network,
  where anyone could deploy rules into it while the build ran.
* Fixed openl:pomless deleting the pom.xml of a project that declares dependency management, plugin management or build
  extensions, which the converted project lost.
* Fixed the "Workspace is not a directory with projects" error not naming the workspace folder.

## Breaking Changes

This section summarizes changes that may require action before or after upgrading.

* **A return column after the one that gave the result is not calculated** — in a decision table of several return
  columns, a formula of a later return column that changed data or wrote a log no longer runs once an earlier column
  has returned.
* **An import of a Groovy class that does not compile is an error** — a project with such an import no longer compiles.
  The same applies when no rule uses the class.
* **Reading an AWS S3 repository needs `s3:GetObjectVersion`** — OpenL reads a file at the version it listed, so
  credentials that allow `s3:GetObject` alone get `AccessDenied` on every file read from the bucket.
* **A merge through the REST API needs a role on the project** — a user who can write only to some files of the project
  gets `403 Forbidden`. Before, the permission on one file was enough.
* **OpenL Studio refuses a user without an email or a display name** — all work of this user gets `409`, also the read
  operations. The rule applies to the REST API and to the tools of the MCP server. Before, only the screens asked for
  these values.
* **Only a ZIP archive overwrites a project** — `PUT /rest/repos/{repo-name}/projects/{project-name}` with an Excel
  file or a template and `overwrite=true` returns `409` when the project exists.
* **A Test table is no `ExecutableRulesMethod` in the Java API** — `TestSuiteMethod` extends `ExecutableMethod` and
  implements `ITablePropertiesMethod` and `IModuleInfo`, so it keeps its table properties, module name and syntax node.
  Java code that reads the table properties of rules and tests alike checks `instanceof ITablePropertiesMethod`, and
  code that looks for tests checks `instanceof TestSuiteMethod`, in place of `instanceof ExecutableRulesMethod`.
  `TestSuiteMethod.clearForExecutionMode()`, `getSingleExpression()` and `isAlias()` are gone, and
  `ExecutableRulesMethod.getBoundNode()` returns an `AMethodBasedNode`. The OpenTelemetry agent no longer opens a span
  for a call of a Test table. Rules, their results and the services stay as they were.
* **`====` finds equal texts of the rules equal** — two equal texts written in formulas, such as
  `"abc" ==== "abc"`, or in cells, up to 500 characters long, are strictly equal, and `!===` is `false` for them. A rule
  that told them apart gets another result.
* **`IDomain` has a new method `toArray`** — Java code with its own implementation of `org.openl.domain.IDomain` no
  longer compiles until it adds this method.
* **`org.openl.util.StringPool` is removed** — Java code that calls `StringPool.intern(text)` no longer compiles.
