---
title: "OpenL Tablets 7.2.0 Performance Notes"
---

The findings of a static review and of micro-benchmarks of the rules engine, the built-in functions and OpenL Rule
Services, made on 12 December 2026 after the optimizations of EPBDS-14141. Each finding names the code, what it costs
and how to reproduce the number. Nothing is fixed yet: the notes are the backlog to fix from.

## How It Was Measured

- **Machine** — Apple M1 Pro, 8 cores, JDK 21 (Zulu 21.0.12), default collector.
- **Benchmarks** — JMH, one fork, 3–4 warm-up and 4–5 measured iterations of one second, with `-prof gc` for the
  bytes allocated per call. The numbers are indicative, within about 10%.
- **Rules** — synthetic tables compiled by `RulesEngineFactory` in the execution mode and called through the
  generated interface by `Method.invoke`. A rule that does nothing costs 160 ns and 744 B that way; every number of a
  rule below includes them.
- **Profiles** — JFR through `-prof jfr` with `jdk.ExecutionSample` every millisecond. Add
  `-XX:+UnlockDiagnosticVMOptions -XX:+DebugNonSafepoints`: without them the samples land on call sites, such as
  `SimpleRunner.runExpression` or the reflective call of the benchmark itself.
- **Heap** — the used heap after garbage collection, before and after the compilation of a generated project, and the
  class histogram of the `gcClassHistogram` diagnostic command.
- **Not measured** — the findings of OpenL Rule Services but one come from reading the code. They are marked so.

The benchmark sources are not in the repository. A fix ships with a benchmark of its own, as
`DecisionTableBenchmark` and `SpreadsheetFieldBenchmark` do, built from the case its finding describes.

## Engine: Calls

| # | Finding | Measured | Reference |
|---|---------|----------|-----------|
| 1 | Every call checks all objects of its datatype arguments | 138 µs, 65 KB for 2,000 objects | 0.16 µs, a `Double` |
| 2 | A blank cell in an equality condition | 22.3 µs, 50 KB on 5,000 rules | 0.2 µs without blanks |
| 3 | A formula cell in a range condition | 12.5 µs, 11.8 KB on 1,000 rules | 0.23 µs without it |
| 4 | An element of a Data table by its key | 6.1 µs on 1,000 rows | a hash look-up |
| 5 | `return` in a Method table | 757 ns | 200 ns as a Spreadsheet |
| 6 | The environment of a call | 744 B, about 22% of a trivial call | — |
| 7 | The step of a Spreadsheet, the call of a rule | 110 ns a step, 200–580 ns a call | about 5 ns of arithmetic |

### 1. Arguments Are Checked for Vocabulary Values They Cannot Hold

- **Code** — `ValidationHandler.validateArguments`, called by `OpenLRulesMethodHandler.invoke` on every call of a
  rule from outside.
- **Cause** — `mayHoldVocabulary` answers yes for every datatype, so `doValidateDatatype` walks each object and each
  element of each array of datatypes, and asks every field of every object for its type again. A project without a
  single vocabulary pays the same.
- **Cost** — about 69 ns and 32 B an object. A policy of 1,000 drivers and 1,000 vehicles costs 138 µs before the rule
  starts; a policy of 6 drivers and 2 vehicles 1.0 µs, half of the time of a rule of five steps.
- **Case** — a datatype `Policy` with arrays of `Driver` and `Vehicle`, none with a vocabulary field, and a
  Spreadsheet `Double firstPoints(Policy policy)` of one step `= policy.drivers[0].points`.
- **Direction** — decide once for a type whether a vocabulary is reachable from it, through its fields and the types
  that extend it, and skip the value otherwise. Keep the list of the fields worth reading with the type.

### 2. Blank Cells Make an Equality Condition Merge Its Rules on Every Call

- **Code** — `EqualsIndexV2.findNode`, chosen by `DecisionTableOptimizedAlgorithm` when a condition has more than one
  blank cell (`getNumberOfEmptyRules(0) > 1`).
- **Cause** — the rules of the blank cells never change, yet `combineSortedArrays(rules, emptyRules)` merges them with
  the rules of the value on each call into a new array, and `intersectionSortedArrays` makes two more. The node
  between two conditions is converted from an array to a `BitSet` and back
  (`EqualsIndexDecisionTableRuleNode.getRuleSet`, `RangeIndexDecisionTableRuleNode.getRules`).
- **Cost** — 110 times the time and 65 times the memory of the same table without blank cells.
- **Case** — `SmartRules Double blanky(String state, String type, Integer code)` of 5,000 rules, each condition blank
  in 40% of them, against the table with every cell filled.
- **Direction** — merge the blank rules into the rules of each value when the index is built, and keep one form of
  the rule set between the conditions.

### 3. One Formula Cell Takes the Index Off a Condition

- **Code** — `ConditionToEvaluatorHolder.isIndexed` in `DecisionTableOptimizedAlgorithm`:
  `evaluator.isIndexed() && !condition.hasFormulas()`; the rules are then checked one by one in `RangeSelector`,
  `EqualsSelector`, `ContainsInArraySelector` and `ContainsInOrNotInArraySelector`.
- **Cause** — a formula in any cell of a condition makes the whole condition unindexed, and each selector makes an
  array of the parameters of the rule it checks.
- **Cost** — 54 times the time of the indexed table, growing with the number of rules.
- **Case** — a SmartRules table of 1,000 rules with a range of ages in two merged columns and a state, the lower
  bound of the first rule written as `= 1 - 1`.
- **Direction** — index the rules whose cells are values and check only the rules with a formula one by one.

### 4. An Element by Its Key Is Searched Through the Whole Array

- **Code** — `ArrayFieldIndex.getValue`, built by `DynamicArrayAggregateInfo.getIndex`, called by `IndexNode`.
- **Cause** — `vehicleData["Model900"]` reads the key of every element until it finds the one asked for.
- **Case** — a Data table of 1,000 rows and a Spreadsheet step `= vehicleData[model].price`.
- **Direction** — keep a map of the keys with the Data table, which never changes after the compilation.

### 5. `return` Leaves a Method Table by an Exception

- **Code** — `ReturnNode.evaluateRuntime` throws `ControlSignalReturn`, `CompositeMethodInvoker.invoke` catches it and
  calls `log.debug` with it.
- **Cost** — about 550 ns a call.
- **Case** — `Method Double addReturn(Double a, Double b)` with the body `return a + b;` against a Spreadsheet of the
  step `= a + b`.
- **Direction** — a body that ends with its only `return` is the expression of that `return`.

### 6. Each Call Builds an Environment and a Context It Mostly Throws Away

- **Code** — `RulesEngineFactory.runtimeEnvBuilder`, `SimpleRuntimeEnv`, `RulesRuntimeContextFactory`.
- **Cause** — a call makes a `SimpleRulesVM`, a `SimpleRuntimeEnv` with three `ArrayDeque` and a
  `DefaultRulesRuntimeContext` whose `setLocale` fills a `HashMap`. A call that brings its own context drops the
  default one at once.
- **Cost** — 744 B and about 22% of the time of a rule that does nothing. It matters for services of small rules.
- **Direction** — make the default context only for a call without one, and size the stacks for what a call uses.

### 7. Interpreting a Step Costs More Than Its Arithmetic

- **Measured** — a Spreadsheet of five steps `= $S0 + 1.0` takes 110 ns a step; a Spreadsheet calling it ten times
  takes 580 ns a call; a rule called for each of 1,000 elements of an array takes 200 ns and 189 B an element.
  Selecting, transforming and ordering 1,000 elements take 50–80 ns an element.
- **Cause** — the bound nodes call each other through `IBoundNode.evaluate`, which the JIT cannot inline where many
  node types meet, and every operator and call builds an `Object[]` of its arguments. A profile of nested calls shows
  39% of the samples in `SimpleRunner.runExpression` itself, 12% in `Operators.add`, and 5% in
  `SpreadsheetResultCalculator.clonePrecalculatedResults`.
- **Smaller costs on the way** — a whole number next to a `Double`, as in `a * 2`, converts the `2` on every
  evaluation through `MethodBasedCast` (48 B more than `a * 2.0`, no time difference); `OrderByIndexNode` sorts through
  a `TreeMap` of lists and a stream; `MultiCallOpenMethod` converts the arguments that do not change for every element.
- **Direction** — a structural change, as EPBDS-14141 noted: a call protocol without the argument array for one and
  two arguments, and constants converted when the rule is bound.

## Built-In Functions

| Function | Measured | Reference |
|----------|----------|-----------|
| `contains(int[1000], int[1000])` | 1.56 ms, 8 MB | — |
| `intersection(String[500], String[500])` | 486 µs | 10 µs with a `HashSet` |
| `contains(String[500], String[500])` | 237 µs | — |
| `removeElement(String[1000], 50 values)` | 27 µs, 6 KB | — |
| `sum(Integer[1000])` | 3.7 µs, 16 KB | 0.5 µs, 0 B in a loop |
| `sum(Long[1000])` | 3.5 µs, 24 KB | — |
| `small(Double[10000], 1)`, `median(Double[10000])` | 651 µs, 501 µs | one pass |
| `dayDiff(Date, Date)` | 634 ns, 1.4 KB | — |
| `dateDif(Date, Date, "D")` | 668 ns, 1.5 KB | — |
| `yearDiff(Date, Date)` | 395 ns, 1.0 KB | 80 ns with `java.time` |
| `date + 30` | 357 ns, 0.6 KB | — |
| `Date(2026, 12, 12)` | 327 ns, 1.2 KB | — |
| `year(Date)` | 32 ns, 88 B | 18 ns of it copy the time zone |
| `like(String, String)` | 556 ns, 1.5 KB | 97 ns with a kept pattern |
| `format(Double)` | 772 ns, 1.1 KB | — |
| `toString(Double, "#,##0.00")` | 836 ns, 1.3 KB | — |
| `toNumber("1,234.50")` | 572 ns, 1.1 KB | — |
| `format("{0} of {1}", a, b)` | 265 ns, 1.0 KB | — |
| `toString(Double)` | 161 ns, 272 B | 70 ns for `Double.toString` |
| `contains(IntRange[3], Integer)` | 98 ns, 224 B | 2 ns in a loop |

- **Arrays of primitives** — `ArrayTool.containsAll(int[], int[])` and its overloads of the other primitive types
  look each element up with the generic `contains(Object, Object)`, which boxes every element it compares. Compare
  the primitives, and look up in a set past a few elements.
- **`intersection`, `contains` of two arrays, `removeElement`** — a linear search for each element
  (`ArrayTool.intersection`, `ArrayTool.containsAll`, `Arrays.removeElement`). Use a hash set of the larger side.
- **Sums of whole numbers** — `Sum.sum` of `Integer`, `Long`, `Short`, `Byte` and `Float` keeps the total boxed in an
  anonymous result object and makes a new number for each element; `Product` and `Avg` have the same shape. Add
  primitives and box once.
- **`small`, `big`, `median`** — `MathUtils` removes the nulls, copies and sorts the whole array to take one element.
- **Differences of dates** — `DateInterval.between` makes a `GregorianCalendar` for each date in `CalendarWrapper`,
  clones it and steps it day by day. `DateTool.dayDiff`, `monthDiff`, `yearDiff` and `Dates.dateDif` go through it.
  The fields of a date are already read without a calendar (`DateTool.field`); the differences can be too.
- **New dates and date arithmetic** — `Dates.Date(...)`, `Operators.add(Date, int)`, `DateTool.lastDayOfMonth` and the
  quarter and week functions call `Calendar.getInstance()` for each call.
- **The time zone** — `DateTool.field` calls `TimeZone.getDefault()`, which copies the zone on every call: 18 of the
  32 ns and 56 of the 88 B of `year(Date)`.
- **`like`** — `Strings.like` translates and compiles the pattern on every call (`LikePattern.compile`). The binder
  already checks a pattern written as text; it can keep the compiled pattern, and a small cache serves the others.
- **Formats** — `Numbers.toString(Number, String)` and `Numbers.format` make a `DecimalFormat`, `Strings.toNumber` a
  `NumberFormat` and `Strings.format` a `MessageFormat` for each call. `Numbers.toString(Double)` goes through the
  text of the number and a `BigDecimal`.
- **Ranges in an array** — `RulesUtils.contains(IntRange[], Integer)` and its overloads of the other ranges build a
  stream and two lambdas for one to five ranges; the overloads taking an array of values do so for each value.

## Memory in the Execution Mode

| Generated project | Kept | Per unit |
|-------------------|------|----------|
| 300 Spreadsheets of 50 formula steps | 32.6 MB | 2.2 KB a step |
| The same, the syntax nodes of the cells dropped | 18.3 MB | 1.2 KB a step |
| 300 SmartRules of 100 rules and 5 columns | 15.3 MB | 508 B a rule |
| 600 versions of a rule of 5 rules by state and dates | 6.0 MB | 10 KB a table |
| 300 Spreadsheets of 50 steps, not the execution mode | 60.2 MB | 4.0 KB a step |
| 300 SmartRules of 100 rules, not the execution mode | 47.2 MB | 1.6 KB a rule |

### The Cells of a Spreadsheet Keep Their Syntax Nodes

- **Code** — `SpreadsheetBoundNode.removeDebugInformation` clears the structure builder and the binding context,
  but not the cells. `TableMethod.clearForExecutionMode` and `FunctionalRow` call
  `CompositeMethod.removeDebugInformation` for a Method table and the cells of a decision table, which sets the
  syntax node of every bound node to `null`.
- **Kept for 15,000 cells** — 132,000 `JavaCC30Position`, 66,000 `TextInterval`, 96,000 syntax nodes
  (`IdentifierNode`, `NaryNode`, `BinaryNode`, `UnaryNode`, `LiteralNode`), 15,000 `CellSourceCodeModule` and as many
  `SubTextSourceCodeModule`, the text of each formula, and the address of each cell as a text of about 150 bytes
  (2.2 MB; longer with the path of a deployed project).
- **Saving** — calling `CompositeMethod.removeDebugInformation` for the method of each cell after the compilation
  drops 44% of what the Spreadsheets keep (32.6 MB to 18.3 MB). It contradicts the rule of the execution mode that no
  syntax node is kept.
- **To decide** — an error of a cell at run time then has no place in the source, as an error of a decision table
  cell or of a Method table has none in the execution mode already.

### What Else a Table Keeps

- **A Spreadsheet step** — nine `HashMap` entries, three `SpreadsheetCellField` and two
  `CustomSpreadsheetResultField`: about 0.5 KB of the 1.2 KB left after the syntax nodes.
- **A range condition** — an `ARangeIndexEvaluator.IndexNode` and an `int[]` of one or two rules for each bound: 93,000
  nodes and 98,000 arrays for 30,000 rules, 5.2 MB of 15.3 MB. One array of the rules with the offsets of the bounds
  would hold the same.
- **Generated classes** — `DatatypeOpenClass` and the bean of a `CustomSpreadsheetResultOpenClass` keep the bytecode of
  the class they generated; only the `generate` goal of the OpenL Maven Plugin reads it. Not measured.

## OpenL Rule Services

- **Annotations of parameters, measured** — `ServiceInvocationAdvice` asks each `Parameter` of the called method for
  `ExternalParam` and `BeanToSpreadsheetResultConvert` and `JAXRSMethodHandler` for `Context` on every request.
  `Parameter.isAnnotationPresent` takes a monitor of the `Parameter`, which all threads calling one rule share: the
  three parameters of a method take 28 ns on one thread and about 800 ns on eight. Read the annotations once when the
  service is deployed.
- **The result of a Spreadsheet, not measured** — `SPRToPlainConverterAdvice` copies every result into a generated
  bean backed by a `HashMap`, a cell at a time, before Jackson reads each cell back through its getter. A `null` cell
  of a type outside the built-in ones takes the read lock of `JavaOpenClassCache`.
- **The redeploy lock, not measured** — `RuleServicesFilter` takes the read lock of `RuleServiceRedeployLock` around
  every request, and a redeploy holds the write lock for all of its work: the requests of every service wait while one
  service is deployed.
- **The type cache of Jackson, not measured** — `JacksonObjectMapperFactoryBean` makes the type factory of a service
  by `TypeFactory.defaultInstance().withClassLoader(...)`, which shares the cache of 200 types of the default factory
  between all services and keeps the classes of an undeployed service reachable until they are pushed out.
- **The request wrapper, measured, small** — `JAXRSMethodHandler` finds the `_args` method of the wrapper by
  `Class.getMethod` on every request: 48 ns against 9 ns for a kept `Method`.
- **Other code read, not measured** — the store of request logs creates the beans of `@PrepareStoreLogData` and scans
  their fields on every call; the Kafka publisher turns a message into a text, a tree and then the arguments; every
  service has a Spring context and a copy of the OpenAPI object mapper of its own.

## Checked and Left

- **`contains` of a `DateRange`, a `CharRange` or an `IntRange`** — 2–3 ns: the JIT removes the objects the code
  makes.
- **`==` of two `BigDecimal`** — 14 ns and 40 B against 6 ns for `compareTo`.
- **Rules chosen by dimension properties** — a Spreadsheet calling two such rules, of 18 and of 3 versions, takes
  170 ns and 216 B more than a rule that does nothing.
- **A rule taking a vocabulary value** — no cost found beyond the call.
- **The index of a decision table without blank cells and formulas** — 200 ns for 5,000 rules of three conditions.
- **Compilation** — 5–10 ms a table for the generated projects above.
