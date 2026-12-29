# Compile-Time and Runtime Optimizations of Rules

How the rules engine keeps a rule call cheap. The work a rule repeats on every call is moved to the moment the
module compiles, and what is left for the call avoids copies, reflection and objects made for one use. The page
names the mechanisms, the classes that hold them and the rules a change of the engine has to keep.

## Where the work goes

A module is compiled once and called many times, so anything known from the text of the rules is computed by the
binder and kept in the bound tree. A call walks that tree.

```mermaid
flowchart LR
    S[Rule source] --> P[Parser]
    P --> B[Binder]
    B -->|constants folded, patterns built, indexes made| T[Bound tree]
    T --> C[Rule call]
    C -->|own arguments, direct calls, no copies| R[Result]
```

- **Compile time** — the binder resolves methods and types, computes what depends on constants alone, builds
  the values that are costly to build, and indexes the conditions of decision tables.
- **Run time** — a call evaluates the bound nodes. It allocates only what its result needs and calls Java methods
  without reflection once they are hot.
- **Execution mode** — OpenL Rule Services compile a project only to run it (`IBindingContext.isExecutionMode()`).
  What only OpenL Studio reads is not kept, and a few optimizations that would hide the source from the tools apply
  in this mode alone.

## Compile time

### Constant expressions

`org.openl.binding.impl.ConstantFolding` computes an expression whose operands are all constants and puts a
`ConstantBoundNode` with the value in its place.

- **What is a constant** — a literal, an expression computed already, and a value of a Constants table of an
  immutable type: a text, a boolean, a number. `ConstantBoundNode.isConstant(node)` answers it.
- **What is computed** — the operators, the logical `and` and `or`, the conversions of the engine, and the
  functions marked `@Pure` (`org.openl.rules.annotations`): `1000 * 0.12`, `"Policy" + " " + "number"`,
  `round(2.555, 2)`. Only an immutable result is kept, so every call can share it. A call that converts an
  argument by a conversion of a project is not computed: such a conversion could read what changes between runs.
- **Same result as at run time** — the binder calls the method the call would call, so the value, its type, its
  precision and the handling of `null` do not change.
- **Chains** — the constants of a chain of `*`, or of `+` and `-`, are joined when the whole chain is of one type
  among `int`, `long`, their wrappers, `BigInteger` and `BigDecimal`: `days * 24 * 60` is `days * 1440`. A chain of
  `double` or `float`, of mixed types or across `/`, `%` and `**` is left as written, because another order of the
  operations could give another result.
- **Constant operands** — a constant argument of an operator or of a function is converted to the type the method
  takes once: `rate * 2` of a `double` rate multiplies by `2.0`. `CastingMethodCaller.withConverted` gives the
  caller that converts only the arguments left.
- **Arrays of constants** — an array written with constants and passed to a pure function that gives a text, a
  number or a boolean, as in `contains(new String[] {"A", "B"}, code)`, is built once (`ConstantFolding.share`).
  An array that a conversion of a project takes first is built on every call, since that conversion could change it.
- **Values of a vocabulary** — the values of a vocabulary never change after the rules compile, so
  `getValues(Colors)` is computed when the rules compile and a `ConstantArrayNode` with the array takes the place
  of the call (`ConstantFolding.fold`). Every run copies that array, as a rule may change the one it gets. Only an
  array of texts, numbers or booleans is computed, since the copies share its elements; a vocabulary of dates
  gathers its values on every call. If a pure function that gives a text, a number or a boolean takes the array,
  all runs use one array without a copy. An example is `contains(getValues(Colors), code)`. This applies to a
  vocabulary of dates too.
- **Constant conditions** — in the execution mode an `if` or `? :` with a constant condition is replaced by the
  branch it takes (`ConstantFolding.branch`). A branch that is a variable stays under its condition: a variable
  can be assigned to and a condition cannot.
- **Failures** — an expression that fails on its constants, such as `10 % 0`, stays in the tree, fails when the
  rule runs and gets the warning `The expression always fails: <reason>`. Only an operation the author wrote is
  reported, never one tried while joining a chain.
- **Tools** — outside the execution mode the computed expression stays the child of the `ConstantBoundNode`, so
  OpenL Studio still shows what the author wrote.
- **Code that reads an expression** — an expression a decision table hands to the code of a project through
  `$Expr` is bound once more with nothing computed (`AsWrittenBindingContext`), in any mode, so that code finds the
  operators and the literals the author wrote. Every step that computes at compilation checks
  `IBindingContext.isBoundAsWritten()`.

### Compiled values

A function that needs a value costly to build from a simpler one takes it as a type of its own, marked
`@CompiledValue`: `LikePattern`, `DatePattern`, `NumberPattern` and `MessagePattern` of `org.openl.rules.util`.

- **Written as a constant** — `org.openl.rules.binding.CompiledArguments` builds the value when the module
  compiles and keeps it in the call. An invalid one is a compilation error on the argument:
  `Pattern '#.#.#' of the function 'toString' is not valid: …`. Each argument of a call with a variable number of
  them is built on its own. The call takes the built values only when exactly one method takes them; otherwise it
  keeps the method found for the values as written.
- **Known at run time only** — a pattern from a parameter, a variable or a table cell is converted by
  `CompiledValueCast`, which keeps up to 256 values built from texts and forgets them all when texts never repeat.
- **Immutable** — a compiled value shares nothing that a use changes and keeps no cache of its own, so every
  thread uses the same one. `DatePattern` holds `DateTimeFormatter`s; `NumberPattern` and `MessagePattern` keep
  their `java.text` formatter private and format on a copy.

### Parsing of formulas

Every formula, method header and type name of a table is parsed by the JavaCC parser `BExGrammar`.

- **Buffers of the text's size** — `JavaCC30Grammar` gives the parser a character stream whose buffers are as long
  as the text. The stream JavaCC makes by default takes 4096 characters and two arrays of 4096 numbers, forty
  kilobytes for a formula of a few characters; that was more than half of the memory a compilation allocated.
- **End of the text** — the parser learns of the end by an `IOException`. The reader of the text throws one
  shared exception without a stack trace, so the stream of JavaCC does not create one for every text.
- **A lexer the JVM compiles** — JavaCC writes the states of all tokens into one method, `jjMoveNfa_0`, of more
  than 20 000 bytes of bytecode for this grammar. HotSpot only interprets a method above 8 000 bytes
  (`-XX:HugeMethodLimit`), so every character of every formula went through the interpreter, a fifth of the time
  of a compilation. `grammar/LexerSplitter.java` runs in the build right after JavaCC and moves the cases of the
  states into methods small enough to be compiled; `CompilableByJitTest` fails when a method of the lexer or of the
  parser grows above the limit again. A new token of the grammar needs nothing else.
- **Short lookahead** — the parser tells a function call by its name and the bracket after it, two tokens. A
  lookahead of a whole rule of the grammar, as `LOOKAHEAD(function())`, reads the call to its closing bracket, and
  again for every call around it: the time grows with the square of the nesting. A rule of the grammar asks for no
  more tokens than it needs to choose.
- **One parser for all texts** — a new parser and its lexer allocate eight kilobytes of tables before they read a
  character. `Parser` keeps the parser of the last text and gives it to the next one, so the tables are made once.
  Every module has a `Parser` of its own that lives as long as the module, so the one kept is shared by all of
  them. Two threads never share it: a thread that finds the parser taken makes its own. A parser that read a text of
  more than 4096 characters is not kept, as it holds the buffers of that text.

### Reading of tables

- **The first word of a table** — the first word of the first cell tells what a table is, and
  `XlsHelper.createTableSyntaxNode` reads no more of the cell. The words after it are read only for the rules
  tables that may `Collect`. Every word read becomes a node with an interned text, and the first cell of a table
  that is no rules table is often a long text.
- **The merged regions in one pass** — `ParsedGrid` finds the regions while it goes through the cells once: a merged
  cell takes the top left cell of its region from the cell before it. A walk from every merged cell to that top left
  one took time of the number of the cells times the size of the region, five seconds for one sheet of a real project.
- **Styles by index** — `SheetHandler` asks for the indent and the number format of the style of every cell of a
  sheet. `MinimalStyleTable` keeps the indents and the formats in lists by the index of the style, so the question
  costs no boxed key, no lookup and no new object.
- **The place of a cell in two numbers** — a sheet has many times more cells than values, as Excel writes every cell
  that has a style. `SheetHandler` reads the reference of a cell, such as `AB12`, character by character into the row
  and the column. A `CellAddress` of Apache POI cuts the text into parts, a quarter of the memory a compilation of
  large workbooks allocated.
- **A cell without a value is passed over** — the place, the type and the format of a cell are read when its value
  comes, so nothing is read for the cells that hold a style only.
- **Names of a sheet as they are written** — all the elements of a sheet usually have one namespace, declared by the
  first of them, and a parser that resolves namespaces looks every name up in them. The sheets are read with that
  switched off, and `SpreadsheetNames` follows the declarations: a name with a prefix and an element of another
  namespace are told apart as before.
- **Merged cells read once** — `LogicalTableHelper` finds where the columns and the rows of a table start in one pass
  over its first row and its first column. It is done anew for each row and column taken from a table with merged cells.
- **Shared strings as plain texts** — `SharedStringsHandler` reads the texts of the cells into a list. The table of
  Apache POI makes an XML tree of every text with its fonts first, 29% of the compile time of a project of 1128 small
  workbooks. The fonts are read only for a table that is shown with them.
- **One XML parser for a workbook** — `SAXReader` reads the workbook part, the styles, the shared strings and every
  sheet with one XML parser. Making a parser costs more than reading a small sheet, and a workbook of rules has many
  of them.

### Regular expressions

A regular expression is compiled once and kept, never compiled for each module or each name.

- **Validators of the properties** — the validators of `RulesCompileContext` keep nothing of the module they check,
  so one set of them serves all the compile contexts. A context of its own for each module compiled the expressions
  of five property validators every time.
- **Names of the Spreadsheet steps** — `JavaKeywordUtils.toJavaIdentifier` runs for every row and column name of
  every Spreadsheet table. It makes the identifier in one pass over the name, without an expression for the spaces.

### Reading of Markdown tables

- **The files are ordered by their paths in the folder** — `MarkdownFolderModule` reads the files of a module
  folder in one order on every file system. The path of a file in the folder is made once and is what the files
  are ordered by, where each comparison made the whole path of both files again and compared the path of the
  folder, which all the files share, before anything else.
- **One set of YAML rules** — the front matter of every table file is YAML. A `Yaml` of SnakeYAML is made for one
  thread and prepares all that loading and dumping of objects needs, eight kilobytes that reading the nodes of a
  front matter never uses. `YamlNodes` keeps the options and the rules of the value types once for all threads and
  makes only the reader of a text.

### Casts between types

`CastFactory` keeps the cast it found for every pair of types of a module. A pair met for the first time asks the
libraries for the methods `autocast`, `cast` and `distance` of exactly these two types, for the wrapper types and
for their primitives.

- **Methods by their parameter types** — each of these names has hundreds of methods, one for a pair of types.
  `LibrariesRegistry.asMethodFactory()` groups the methods of a name by their parameter types when the name is first
  asked for, so the next pair of types finds its method by a key and not by comparing the types of every method.

### Dependencies between modules

A module of a project depends on other modules, each named `Project/Module`, and a formula may name a project or a
module too.

- **Modules by their names** — `AbstractDependencyManager` finds a project or a module by an index of the names they
  may be called by. It tried every name on every module it knew, so the work grew with the square of the number of
  modules: a quarter of the compilation of a project of 1128 modules. Only a name with a wildcard is still tried on
  all of them.
- **Context values of a rule** — a rule taken from another module puts the values of its arguments into the runtime
  context there too. Its `ContextPropertiesInjector` passes on the list of these values, and the module looks up only
  its own conversions of them. A rule without such values has one injector in all modules. The fields of its arguments
  were searched in every module.
- **Names without wildcards** — a dependency may hold `*` and `?`, and a slash stands for one with spaces around
  it. A name with a wildcard is matched in time of its length times the length of the name tried, after the plain
  characters at its two ends are compared: they tell most names from it. A name without one, as that of a module is,
  is compared character by character, in time of its length. The slash alone sent every module name the long way, a
  twentieth of the time of a compilation of thirty modules.
- **The modules a module depends on are gathered once** — converting a Spreadsheet result type to the type of another
  module asks whether the one module depends on the other. `ModuleOpenClass.isDependencyModule` keeps the set of all
  the modules it reaches, made when asked for first. A walk through the dependencies with a new map for each
  question was a sixth of the memory a compilation of a project of 69 modules allocated.
- **A name asked once** — a name of a formula that is no variable and no type, as `Math` of `Math.max`, may be a
  project or a module, and the dependency manager answers "not found" with two exceptions. `DependencyBindingContext`
  keeps the answer for each name while its module is bound.

### Headers of Smart and Simple rules tables

A Smart or a Simple rules table has no header rows, so `DecisionTableHelper` writes them itself and puts them over
the body of the table.

- **A grid in memory** — the rows are written into a `VirtualGrid`, lists of texts and of merged ranges. They were
  written into a new Apache POI workbook for every table, about a hundred kilobytes and a tenth of the time of a
  compilation of a project of such tables, for three rows of a few cells. A grid the engine fills for itself holds
  no workbook.
- **A header wider than its table** — each parameter of a Returns table takes one column of the header. Thus the header
  of a lookup can be wider than the body below it. A row of a `VirtualGrid` continues to the last column of its merged
  ranges, although the last cells have no text. The composed table is as wide as its widest part. The body continues
  with blank cells there. The cells to the right of the table on the sheet are not a part of the composed table.

- **Titles compared with fields word by word** — `OpenLFuzzyUtils` compares every title of a table with the names of all
  the fields it may stand for. A text that is split into words already is not split again, a `Token` keeps its words,
  and a name that shares at most one word with the title needs no search for the best pairs of words.
  The highest similarity of a word is kept with it, so a name without a similar word, as most of them are, is passed
  over.

### Context properties of rule parameters

- **A parameter of a JDK type is not searched for context properties** — each rule is wrapped with the fields of
  its parameters that put their values into the runtime context. Only an annotation of OpenL makes a property of a
  Java class a context one, so `ContextPropertiesInjector` does not list the fields of a class of the JDK, as
  `Double` or `String`. Listing them gathered the properties of the class and of all its super types into a new
  map for every such parameter of every rule, in every module that takes the rule from a dependency.

### Checks against a vocabulary

A value of a Data or Test table, and a literal given to a parameter, is checked against the values of the vocabulary of
its type by the text the value is written as.

- **A text is found by its hash** — `OpenClassUtils.belongsToEnum` asks the domain for the text first. A text that
  is not found so is compared with the values one by one, as they may be of another type or arrays. The list of them
  is never copied.

### Types looked up as classes

The type of a name is looked up in the module first, and then as a Java class of the project. Most names of a formula
are no class, so what a failed lookup costs counts: every library of the application is asked.

- **No class has a space in its name** — `TypeResolver` does not look up the name of a combined type of Spreadsheet
  results, such as `SpreadsheetResultA & SpreadsheetResultB`, as a class.
- **A missing Groovy source is remembered** — `JaxrsBeanSkippingResourceLoader` keeps the names no source was found
  for, so the next module of the project that asks for the same name searches nothing. The names are forgotten when a
  library or a class loader is added and when a module is reset, so a source another program has written meanwhile is
  found by the next compilation.

### Combined types of Spreadsheet results

A step that holds the result of one of several Spreadsheet tables has the type that combines their types, and a
step that the tables share under one name is merged from the step of each table. Results that hold the results of
each other make as many combined types as there are tables, each with the steps of all the tables under it.

- **A merged step names its two parts** — `CastingCustomSpreadsheetResultField` keeps the two steps it is merged
  of. The types of the steps and the types declaring them are gathered when they are asked for. A copy of all the
  steps merged so far at every merge made the merging of *n* steps cost *n²*.
- **A merged step remembers the types of its parts** — it keeps them once each is known for good, and a step merged
  with it takes them from there. The walk through all the parts, repeated for every merged step, was half of the
  compilation of a project of many modules with common step names. A step in the middle of a recursive compilation
  has a temporary type, so nothing merged from it is remembered.
- **The types of a module are listed once** — a step read from a generic `SpreadsheetResult` is looked for in the
  result types of all the Spreadsheet tables of the module. `ModuleOpenClass.getTypes` keeps the set of the types
  until a type is added, where it gathered a new set for each step.
- **A step of a generic result is found by its name** — the module keeps which Spreadsheet result types have a
  step of a name (`SpreadsheetSteps`), told by each type as a step is added to it. A step read from a generic
  `SpreadsheetResult`, as in `result.$Premium`, is looked up only in those types and in the types whose tables are
  not bound yet, in the order of the types of the module, so the merged step and the messages are those of a
  search through every type. That search made a module of *n* Spreadsheet tables and *n* such steps cost *n²*:
  6 400 tables compiled in 30 s and now compile in 1.3 s. The index is dropped in the execution mode.
- **A combined type is resolved once** — after the tables are bound, `XlsBinder` resolves the types of the steps of
  the combined types. A resolved step may make one more combined type, so the binder goes on while new types
  appear, and takes only the new ones each time.

### Rows of Data and Test tables

- **The path of a column is made once** — a column of a Data or Test table that fills a field of a nested object,
  as `_res_.$Premium` or `driver.address.city`, is a `FieldChain`. Each row asks every such column for the path of
  the object its field belongs to, to tell which objects the row gives a value to. The chain keeps that path
  (`getOwnerPath`), where every row joined the names of the fields again for every column.

### Indexes of decision tables

A condition of a decision table is turned into a lookup structure when the table compiles, so a call does not
check every rule. [Decision Table Condition Indexing](decision-table-condition-indexing.md) describes the kinds
of indexes. For the cost of a call it matters that:

- a condition that holds a formula in some of its cells is still indexed by its value rules and by its bounds;
- the rules of an index are gathered in arrays of numbers (`DecisionTableRuleNodeBuilder`), without an object for each;
- a range index keeps the rules of all its bounds in one array and the blank rules of an equality condition as a
  set of bits;
- a call makes no map and no array it does not use, and a rule that returns a plain value makes no object for the
  rule: only a formula reads the rule it runs for;
- a table of several return columns calculates no return column after the one that gave the result
  (`ActionInvoker`). When no action column follows it either, no rule after the one that returned is checked; an
  action column still runs for every rule that matches, and so checks the rest of the rules.

The conditions of a rule are checked when an action first asks for that rule, not before the first action runs. A
condition must therefore not read what an action of the same table changes: which rules such a table matches is not
defined.

### Validation of tables

After a module is bound, the validators of `RulesCompileContext` check it.

- **One collection of the tables** — the validators of the tables (`TablesValidator`: the unique `name` and `id`,
  the patterns of the property values, the active versions, the gaps and overlaps of decision tables) are
  registered with `TablesValidator.together`. It collects the tables of the module and of its dependencies once
  and gives the same array to each validator. Registered one by one, each of the nine validators collected the
  tables again into a set of its own. The array lives for one validation of one module and is kept nowhere.
- **The same messages** — the validators run in the order they are registered and their messages come in that
  order, as before. A validator must not change the array it is given.

### What a compiled module keeps

- **Execution mode** — the meta info of the cells, the syntax nodes of compiled expressions and the binding
  context are dropped (`XlsModuleOpenClass.clearForExecutionMode()`, `CompositeMethod.removeDebugInformation`). A
  kept syntax node holds the source of its table, and with it the workbook.
  The values of a decision table are walked through only for a parameter that has formulas: a lookup table repeats
  each value of a condition for a whole row or column of its results.
- **Generated classes** — the bytecode of a generated class is kept only for the `generate` goal of the OpenL
  Maven Plugin.
- **Small types and steps** — a module that merges the results of many Spreadsheet tables keeps hundreds of thousands of
  steps and tens of thousands of array types. So all array types share the map with their own field `length`, make
  their Java name when asked for it, and a step makes the array of the types declaring it only for a caller. A type
  holds its maps in `volatile` fields, not in an `AtomicReference` for each of them.
- **Repeated texts** — the tables of a project repeat the names of steps, columns, fields and types, and each workbook
  brings its own copy of the same values. A name the engine makes itself, such as `drivers[0]` or `$Value$Total`, a
  text loaded from a cell and a text literal of a formula go through `String.intern()`. An entry of that pool takes 16
  bytes outside the heap and is dropped with its text. A pool of the engine's own took five times more in the heap,
  and one lock. A call reads the whole text, about five times slower than a lookup in a map, so a name that is only
  looked up is not interned, nor is a text of a cell longer than 500 characters, which seldom repeats.
- **Answers asked once** — what a call would look up again is read when the module compiles: the cell of a
  Spreadsheet step, the types that can hold a value of a vocabulary (`XlsModuleOpenClass.getVocabularyTypes()`),
  the parameter annotations of a service method.

## Run time

### Calls

- **Own arguments** — a node that builds the arguments of a call for that call alone passes them through
  `MethodBoundNode.invokeWithOwnArguments`, and `CastingMethodCaller` converts them in that array, not in a copy.
- **Direct calls** — Java methods are called through `org.openl.types.java.MethodInvoker`. A method called often
  gets a generated class that calls it directly (`DirectCalls`), so the JIT inlines an operator into the formula.
- **Operators, conversions and functions** — a static Java method of one or two parameters takes the arguments
  themselves (`StaticCall`, `MethodInvoker.invokeStatic`), so no array is made for them. Such are the operators, the
  conversions of an argument such as `Integer` to `Double`, and functions such as `round(x, 2)` and `isEmpty(x)`. The
  arrays of the operands were a quarter to 40% of the memory the tests of real projects allocated, and those of the
  functions 5% of the rest. Without them five additions alone take 50 ns longer, and the tests of the projects run as
  fast as before or a few percent faster.
- **Array elements** — code on the path of a call reads and writes elements through `org.openl.util.ArrayElements`,
  never `java.lang.reflect.Array`.
- **Return** — the `return` that ends a method body gives its value without an exception.
- **Callers, not methods** — an operator is bound to a `MethodCaller`, also when no conversion is left: a call
  through the method object itself measured about 12 ns slower per operator.
- **Types of Java classes** — `JavaOpenClass.getOpenClass` reads the type of a class it has met before without a
  lock: such a lookup takes 10 to 15 ns from any number of threads. The first lookup of a class registers it for a
  reset and may wait for one that is running. Where a type is kept depends on how long its class lives:
    - a class of the engine or of a project — in a `ClassValue`, collected with the class loader of the class;
    - a class the engine depends on, such as one of the JDK or of a library of the server — in a map of the engine:
      kept with the class, the type would keep the engine in memory after an undeploy;
    - a class of any other class loader, which may be closed before the engine or stay after it — softly, behind a
      lock, so that neither keeps the other in memory.

  `JavaOpenClassCache.resetClassloader` drops the types of a class loader earlier.

### Environment of a call

- **Runtime context** — `SimpleRuntimeEnv` makes the default runtime context when a rule first reads it, and its
  stacks start small. A call that passes its own context, or reads none, pays nothing for the default one.
- **Alias values** — a value of an alias type is checked against its domain once per execution
  (`IRuntimeEnv.getCheckedAliasValues()`), and only the arguments whose type can hold a vocabulary value are
  looked through.

### Spreadsheets

- A Spreadsheet gives its calculated cells as its result, not a copy of them.
- A Spreadsheet that returns one step or an array of steps keeps its cells in one array, with no row arrays.
- A formula cell is calculated before it is checked for an empty one, and the method that reads a cell is split
  so that its common path is small enough to be inlined.
- An empty step of a result is converted without a shared lock, so threads do not wait on each other.

### Beans of Spreadsheet results

A Spreadsheet result leaves OpenL Rule Services as a bean: a generated class with a property for a cell.

- **The bean takes the cells of the result** — `CustomSpreadsheetResultOpenClass.beanValues` walks the cells of
  the result and keeps the converted value of each cell the bean class has a property for. A cell without a value
  takes no place in the bean.
- **The work does not grow with the module** — the bean of a result of no certain table, `AnySpreadsheetResult`,
  has a property for every cell of every Spreadsheet of the module. Looking each property up in the result, as
  the generated code did, cost a lookup, a conversion and a map entry for each of them: 10 nested results took
  25 µs to convert in a module of 3 Spreadsheets and 9.4 ms in a module of 200 more. They take 10 µs in both.
- **A bean class has no code for each cell** — one method gathers the values for all the bean classes, so the
  class of a bean is its properties and one line of `valueOf`.
- **A bean is written by its values** — Jackson reads every property of a bean to write it, each through a
  reflective call of its getter, and finds the thousands of properties of `AnySpreadsheetResult` empty.
  `SpreadsheetResultBeanSerializer` reads the properties of the cells the bean has values for
  (`SpreadsheetResultBean.filledCells`), in the order Jackson writes them: the same 10 nested results
  took 37 ms to write in the module of 200 more Spreadsheets and take 33 µs. It leaves the work to the serializer
  of Jackson when empty properties are written too (`jackson.serializationInclusion=ALWAYS`), for a view and for
  a bean that has values for half of its properties or more.

### Functions

- **Dates** — dates are read, written, compared and moved without a `Calendar` or a `SimpleDateFormat` made for
  the call.
- **Numbers** — `round` works on the binary value without making its decimal digits; sums and products of whole
  numbers do not box each step; a number is written as a text and read back without a format per call.
- **Arrays** — `contains` and `intersection` look long arrays up in a set; `small`, `big` and `median` select the
  value without sorting, dividing the array by values taken at places that no order of the array foresees, so that
  a sorted array costs what a shuffled one does; `order by` is one stable sort; many elements are removed in one pass; `transform to`
  gathers its values in a list of the size of the array, which never grows; `add` and `addAll` copy an array
  whose elements fit the result as they are in one move; `flatten` gathers the elements of all levels in one
  list.
- **Results of array functions** — a function declared for any type, as `removeNulls`, `slice` or `sort`, gives
  an `Object[]` to Java, which `ArrayCast` turns into the array of the caller. When the array holds the type of
  the caller already, it is copied in one move, and not element by element through a cast each.
- **Texts** — `textJoin` and `toString` of an array read an array of objects directly: a read through
  `java.lang.reflect.Array` is a native call of some 65 ns for each element, which the JIT compiler cannot remove.

Some of these trade memory for time: `contains` of long arrays builds a set and `small` works on a copy, so they
allocate more per call and return many times sooner.

### Test runs

- **One environment for a comparison** — a test case compares each tested field of the result with the expected
  one. `BaseTestUnit` reads all the fields of a test case through one runtime environment, where it made a new
  one, with its stacks, for each of the two values of each field.
- **The cell of a step in the result and in the expected one** — a field of a Spreadsheet result keeps the cell it
  found in the result read last and uses it for every result of the same map of cells. A test reads a step from
  the result of the table and from the expected result in turns, and those keep their cells in different maps, so
  `CustomSpreadsheetResultField` keeps the two cells found last. With one, every read looked the step up by name.
- **Arrays compared element by element** — the comparator of arrays read both elements through
  `java.lang.reflect.Array`: 12 µs for two arrays of 100 numbers, 0.14 µs with `ArrayElements`.

## Rules for a change of the engine

- **Measure before and after.** A change of a hot path comes with a JMH benchmark next to the code
  (`InterpreterBenchmark`, `ConstantExpressionBenchmark`, `DecisionTableBenchmark`, `DatesBenchmark` and others in
  the `test` folders), run with `-prof gc` for the bytes allocated per call.
- **Compare both ways.** Less memory is not always less time: the lazy runtime context halved the allocation of a
  call and made the smallest Spreadsheet slower. Report both numbers.
- **Compute nothing that can change.** Only an immutable result is shared between calls. A date or an array of a
  Constants table is read on every call, because a rule could change it.
- **Keep the result.** A compile-time computation calls the same method the run time calls. A function that reads
  the clock, a random number or the runtime context is marked `@Pure(false)`.
- **Read and write the elements of an array of any type with `ArrayElements`**, never with
  `java.lang.reflect.Array`, whose `get` and `set` are native calls of some 65 ns each that the JIT compiler cannot
  remove. Data tables with array columns compile a third faster for it.
- **Keep nothing for the tools in the execution mode**, and hide nothing from them outside it.
- **Mark a new library.** A new class of rules functions is marked `@Pure` when every function gives the same
  result for the same arguments and changes nothing, its arguments included.
