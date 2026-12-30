# DEV Module — Core Rules Engine

The foundation of OpenL Tablets. All other modules depend on this. Changes here ripple everywhere.

## Architecture

```
Application Layer (Generated Proxies)  →  Runtime (VM, Context)
  →  Binding (Type Resolution)  →  Parsing (BExGrammar)  →  Source (Excel)
```

**OpenL type system** parallels Java: `IOpenClass` / `IOpenMethod` / `IOpenField` (not Java reflection). Use OpenL types internally; convert at boundaries.

**Binding vs Execution**: compile-time (type checking, method resolution) is strictly separated from runtime. Never mix them.

## Submodules

- **org.openl.rules** — Main engine: type system, parser, binding, bytecode gen, runtime, decision table
  gap/overlap check
- **org.openl.commons** — Shared utilities (`org.openl.util`, `org.openl.message`)
- **org.openl.rules.annotations** — Annotation processing for rules
- **org.openl.rules.project** — Project model, instantiation strategies, resource resolution
- **org.openl.rules.test** — Functional test framework (test table implementations). Its
  `test-resources/functionality` holds what a user showcase cannot: regressions of specific defects, expected
  compilation errors and warnings (`.msg.txt`), Java and Groovy interop, engine internals. The messages of a source
  include those of the linter (`Linter`). Thus the `.msg.txt` of a case also lists the types, fields and imports that the
  case does not use. They include the warnings OpenL Studio adds about its calls of `msg` too (`MessageCallCheck`),
  checked against the messages of the project. A source with no `.msg.txt` is checked for errors only. A behavior users
  see is shown and tested once, in `Example-4-Reference-Guide` of `org.openl.rules.demo`, never again here.
  **A case there is never deleted because the behavior it checks changed** — not a workbook, a table, a test case
  or a line of `.msg.txt`. Its expected result is updated instead, and a workbook that now compiles gets a test
  table that shows it works, so the case keeps failing if the old behavior comes back by mistake. Update an expected
  result only when the change is intended — a fix or a feature that asks for it — never to make a regression pass.
  **A workbook that compiles with an error runs none of its test tables**, even when its `.msg.txt` expects that
  error (`RulesInFolderTestRunner`). Put a case that must compile and work in a workbook without errors, and the
  error cases in a workbook of their own. The log prints `Test Rules - OK <workbook>` either way and nothing for a
  passed test, so break an expected value once to see that a new test runs
- **org.openl.rules.demo** — Demo projects OpenL Studio offers as templates, examples and tutorials. The jar ships
  inside the OpenL Studio war only: it is installed into the local repository but never deployed.
  `DemoProjectsTest` compiles every project and runs its test tables during the build, with dispatching validation
  on as OpenL Studio does, so a demo project ships only without compilation errors and with all its tests passing.
  The `Example-4-Reference-Guide` example has a tested example of every non-deprecated table type, BEX syntax and
  public, non-deprecated built-in function, in workbooks that follow the Reference Guide chapters: a new or changed
  rules feature updates its workbook too
- **org.openl.rules.util** — Rule utility functions
- **org.openl.spring** — Spring integration (`PassCoder` for password encoding lives here) and, in `org.openl.web`,
  the servlet-side helpers OpenL Studio and OpenL Rule Services share, such as the CORS origin list and headers

## Critical Systems — Handle with Extreme Care

### Type System (`org.openl.rules/src/org/openl/types/`)

Core interfaces: `IOpenClass`, `IOpenMethod`, `IOpenField`.

Key implementations:
- `AOpenClass` (abstract base, in `types/impl/`)
- `StaticOpenClass` — wraps a Java `Class`
- `ADynamicClass` — base for types built at runtime (in `types/impl/`)
- `ComponentOpenClass` — composite type (in `binding/impl/component/`)
- `JavaOpenInterface` — a Java interface as an OpenL type:
    - **Instances** — a collection or a map is a JDK class that implements the interface; any other public, not
      sealed, exported interface gets a bean `InterfaceImplBuilder` generates from the abstract methods
      `Class.getMethods()` gives, one class per interface
    - **Accessors** — the bean keeps every property in its narrowest type, and each getter and setter reads or writes
      it (`isX()`, a wider type, a primitive for its wrapper); one of a type the value does not fit throws
      `UnsupportedOperationException`. The default methods and the methods of `Object` stay as they are, but for a
      default accessor of a property with an abstract one
    - **Class loader** — the bean lives in the nearest OpenL class loader of the interface, that of its project, so
      the project finds it by its name; the bean of an interface of the engine, of the JDK or of a library stays under
      the class loader of the interface. It is kept in a `ClassValue`, or in a map of the engine for an interface that
      may stay loaded after the engine, which would keep the engine in memory otherwise: one whose class loader and its
      parents are neither that of the engine nor one OpenL creates, such as one of the JDK or of a library
    - **Tables** — a Data or Test table fills a property without a setter on the bean (`getFieldToFill`, through
      `DataTableBindHelper.findField`); rules only read it, so `$properties` (`org.openl.rules.binding.TableProperties`)
      is an interface a test can build
    - **JSON** — a Datatype field of an interface type is written as the class of its value. `POJOByteCodeGenerator`
      sets the `XmlElement` type of such a field only for an interface with an `@XmlJavaTypeAdapter`, such as
      `IRulesRuntimeContext`: a type the value cannot widen to, such as `Object`, fails Jackson
- `JavaOpenClassCache` — keeps the OpenL type of each Java class where neither keeps the other in memory: in a
  `ClassValue` for a class of the engine or of a project, so that the type is collected with the class loader of its
  class; in a map of the engine for a class the engine depends on (the JDK, the parents of the class loader of the
  engine), which would keep the engine in memory otherwise; softly for a class of any other class loader
  (`JavaOpenInterface.mayOutliveEngine`). A lookup of a known class of the first two kinds takes no lock; the first
  lookup of a class may wait for a reset

**Rules**: Never change method signatures on `IOpenClass`/`IOpenMethod`/`IOpenField`. Add new capabilities via new interfaces.

**The order of the types of a module changes from one start of the JVM to another**: `ModuleOpenClass.getTypes()`
is a `Set.copyOf`, which the JDK walks in a random order chosen at each start. Code that walks the types must give the
same result in any order. A module takes the `SpreadsheetResult` types of its dependencies in that order
(`XlsModuleOpenClass.addDependencyTypes`, EPBDS-17330). A type combining several `SpreadsheetResult` types takes
their steps in the order of their names (`XlsModuleOpenClass.buildOrGetCombinedSpreadsheetResult`), never in the
order of a hash set.

**A step of a generic `SpreadsheetResult` is found by its name**: `result.$Premium` is looked up through
`SpreadsheetSteps`, which keeps the Spreadsheet result types of the module by the names of their steps, not in every
type of the module. A type tells the index about a step in `CustomSpreadsheetResultOpenClass.addField`: a new way to
give such a type a step goes through `addField`, or tells the index too, or the step is not found. The lookup also
binds the Spreadsheet tables that are not bound yet, in the order of the types of the module, as the search through
every type did; `RulesModuleBindingContext.hasSpreadsheetsToBind` tells the types that still have such tables.

### Parser & Grammar (`org.openl.rules/grammar/bexgrammar.jj`)

JavaCC grammar defining OpenL business expression syntax. Generated sources go to `target/generated-sources/`. After grammar changes:

```bash
./mvnw clean test -f DEV/org.openl.rules
```

**Gotchas**: Watch for shift/reduce conflicts in JavaCC output. Always test backward compatibility.

**Identifiers** follow `Character.isJavaIdentifierStart`/`isJavaIdentifierPart` of the running JDK. The `START` and
`PART` classes match ASCII exactly and take any other character but the ellipsis `…`; the lexical action
`checkIdentifier` rejects the non-ASCII ones Java does not accept with `TableNameChecker.indexOfInvalidChar`, the rule
the binders check table, field and parameter names with. A new token made of non-ASCII characters is cut out of
`START` too, or an identifier swallows it.

### Source Modules (`org.openl.rules/src/org/openl/source/`)

A source says how its content is read by its type, so no source carries a method it cannot answer:

- **`IOpenSourceCodeModule`** — what every source tells: its URI and the URI of its file. A sheet
  (`XlsSheetSourceCodeModule`), a workbook (`XlsWorkbookSourceCodeModule`) and the generated module joining other
  modules (`VirtualSourceCodeModule`) are this alone.
- **`ITextSourceCodeModule`** — a text to parse: `getCode()`. The code
  of a cell (`GridCellSourceCodeModule`), a string or a part cut from another text (`StringSourceCodeModule`, which
  keeps the text it is cut from and the position there) and the joined cells of a Method table body. The
  parser of expressions, `Tokenizer` and `OpenLManager.makeMethod` take this type.
- **`IBinarySourceCodeModule`** — the bytes of a file: `getByteStream()`. `URLSourceCodeModule`,
  `PathSourceCodeModule` and the classes extending `ASourceCodeModule`. The workbook loaders read this type;
  `XlsWorkbookSourceCodeModule.openFile()` opens the file of a workbook.
- **No source carries the parameters of a compilation.** The properties of a module and the dependencies a project
  adds are given to the compilation itself: `RulesEngineFactory.setExternalParams(...)`, which hands them to
  `OpenLManager.compileModuleWithErrors`.

`ISyntaxNode.getModule()` returns any source. Code that needs the text a node was parsed from calls
`getTextModule()`, which fails for the node of a workbook, a sheet or a table. An error or a source location
built for a source without a text has a URI and no code.

### Binding System (`org.openl.rules/src/org/openl/binding/`)

Type resolution, method binding, overload resolution. Performance-sensitive.

- `ANodeBinder` — abstract base for all node binders (in `binding/impl/`)
- `TypeBoundNode` — result of binding with type info (in `binding/impl/`)
- Node binders for XLS tables live in `org.openl.rules.lang.xls.binding/`
- `XlsDefinitions` — registry of table type definitions

**Rules**: code that runs on every rule call reads and writes array elements through `org.openl.util.ArrayElements`,
never `java.lang.reflect.Array.get`/`set`. Those are native calls the JIT cannot optimize; on a spreadsheet range or a
varargs call they cost more than the rest of the formula.

A bound node that builds the arguments of a call for that call only, as `MethodBoundNode` and `BinaryOpNode` do,
passes them through `MethodBoundNode.invokeWithOwnArguments`: a `CastingMethodCaller` then converts them in that
array instead of a copy of it. Pass an array there only when nothing else refers to it and nothing reads it after the
call.

It calls Java methods — operators, functions, the getters and setters of datatypes — through
`org.openl.types.java.MethodInvoker`, never `Method.invoke`. The invoker gives the results and failures of reflection,
but a method called often gets a generated class that calls it directly (`DirectCalls`): a hidden class for a class
the engine sees, a class in the `OpenLClassLoader` of a datatype bean or a project class. A JDK method, one of a class
that is not public and an argument reflection would convert, such as an `Integer` for a `long`, stay reflective.

A rule checks every argument of an alias type against the alias domain on each call. Casts hold no state: what an
execution has checked lives in its environment, `IRuntimeEnv.getCheckedAliasValues()`, which `SimpleRuntimeEnv`
keeps behind a `SoftReference`. The check of the arguments a service passes in (`ValidationHandler`), of the
arguments of a rule (`ExecutableRulesMethod`) and of the arguments a method caller converts (`CastingMethodCaller`),
the elements of an array (`ArrayCast`) included, goes through it, by `CheckedAliasValues.check` or
`IOpenCast.convert(from, env)`. A cast that wraps other casts, such as a chain of casts (`CastsLinkageCast`) or the
cast of a value to an array of one element, passes the environment on to them. The same text or number passed on from rule to rule is looked up once, a mutable value,
such as a `java.util.Date`, every time (`Cloner.isImmutable` tells the two apart). Other casts, such as the cast of an
expression, still look the value up. `ValidationHandler` looks only into the arguments whose type can hold a value of a vocabulary: the module answers that once for a type (`XlsModuleOpenClass.getVocabularyTypes()`), through the fields of a datatype, the datatypes that extend it and the datatypes those reach, so a project without vocabularies pays nothing for the check.

### Execution Mode

OpenL Rule Services compile a project to run it, in the execution mode (`IBindingContext.isExecutionMode()`,
`RulesEngineFactory.setExecutionMode`). A compiled project stays in memory for as long as its service runs.

**Rules**: what only OpenL Studio reads is never kept in the execution mode: the meta info of the cells, the syntax
nodes, the binding context, and anything collected only to warn the author. Collect it only outside the execution
mode, as the binders set a `MetaInfoReader` only then, or drop it in `XlsModuleOpenClass.clearForExecutionMode()`. A
kept syntax node holds the source of its table, and with it the workbook. Every table drops the syntax nodes of its
compiled expressions with `CompositeMethod.removeDebugInformation`: a Method table, the cells of a decision table and
the formulas of a Spreadsheet (`SpreadsheetBoundNode.removeDebugInformation`). An error of such an expression at run
time therefore names no place in the source.

A dependency is cleared at the end of its own compilation, before the module using it is validated. Data that a
validator of the using module reads from its dependencies, such as the `msg` calls OpenL Studio checks with
`MessageCallCheck`, is therefore not collected at all in the execution mode, rather than cleared afterwards. A validator that only warns
the author skips the execution mode too: OpenL Rule Services report only the errors of a compilation.

### Linter Checks (`org.openl.rules/src/org/openl/rules/validation/`)

A check that needs the whole project is a check of the `Linter`. `RulesEngineFactory` runs the `Linter` at the end of a
compilation outside the execution mode, where it validates the result, and adds its messages to
`ValidatedCompiledOpenClass`. A dependency compiles with the validation off (`SimpleDependencyLoader`), so the linter
runs only for the project, not for each module of it. It checks the modules of the project folder. Each check implements
`LintCheck` and is a singleton (`getInstance()`). `LintScope` holds the checked modules and their errors, found once for
all checks. There is no scope while a dependency is not found or not loaded (`XlsModuleOpenClass.isDependencyMissing()`),
as what that dependency uses and gives is not known. A new check joins the list in `Linter`.

OpenL Studio keeps the messages of the linter apart from the others (`ProjectModel`): it tells them by module
(`OpenLLintMessage.getModuleSource()`) and drops them once a module is read again. It does not call the `Linter`: the
messages come with the compilation of the project. A module compiled alone has none.

`DatatypeUsageCheck` tells about the datatypes, the vocabularies and the fields of datatypes that no table of the
project uses. A message tells what can be removed with no compilation error: a type the declaration of any datatype
names, as the type of a field or as the parent, is used, though nothing uses the field or the child, and its unused
fields are told about one by one. A datatype nothing uses or names gets one message, not one per field.

Its messages are `OpenLLintMessage`. Most are information messages (`Severity.INFO`), which count as no warning of the
project. A linter message is a warning (`Severity.WARN`) only when the check is sure that the project does not need what
it is about. Such a message counts as a warning of the project. A linter never tells an error. OpenL Studio sorts every
list of messages it answers errors first and information messages last. Thus the information messages come after the
errors and the warnings of the compilation. Its REST answers tell the linter messages by nothing but their severity. A
message keeps its place as text, not the syntax node. OpenL Studio holds the messages while the project compiles again.
A node would hold the previous compilation.

**Rules**: a field counts as used when the check reaches it through `BindingDependencies` — a field, or among the
methods a getter, a setter or the constructor that takes every field — through the path of a column of a Data or Test
table (`ColumnDescriptor.getPathFields`), or through the name of a row of a ColumnMatch table (`MatchNode.getArgument`),
which no dependency tells. A bound node that calls a member reports it in its `updateDependency`, as
`ConstructorParamsNode` does. A new `IOpenField` that wraps the field of a datatype, as `FieldChain` or
`CollectionElementField` do, is unwrapped in `DatatypeUsageCheck`, or the field is told as not used. A table is walked
with the collector of the check (`updateDependency`), never through `getDependencies()`: that one fills a collector of
its own and drops the types the expressions take. A type a table names with no expression to read it — the type of a
constant of a Constants table, the type the header of a Spreadsheet step or column names, whatever type the cell takes —
is read from the table itself, and the formulas of the constants are walked as the body of a rule: the Constants table
keeps them compiled outside the execution mode (`ConstantsTableBoundNode.getFormulas`). Only the methods and the Data
tables the checked modules declare are walked: a module holds those of the projects it depends on too. The `Linter`
checks the modules of the files of the project alone (`LintScope.modules()`): a
module of another project, which a module of this one depends on, is not read, and its errors stop nothing. A Java class
counts as the datatype of its Java name, and its fields, getters, setters and the constructor taking as many arguments
as it has properties as those of the datatype: a project may hold the beans of its datatypes compiled in a jar, and a
module that imports their package sees each as a Java class. A type an expression names, as `getValues(Region)` does, is
the type of its node wrapped in a `StaticOpenClass`, which the check unwraps.

`ImportUsageCheck` tells about the imports of the Environment tables that the project does not need. A warning tells
about an import that the project surely does not need:

- an import of no class and no package (`JavaPackages`). `JavaPackages` answers "yes" for a class path it cannot read.
  It also reads the archives that a manifest links and the versions of a multi-release archive. It counts the classes
  that the projects a module depends on generate (`OpenLClassLoader.visibleFrom`)
- an import that repeats an import above it
- an import that the module also gets from a module of the project it depends on
- an import that OpenL gives by default (`TypeResolver.isDefault`, `LibrariesRegistry.isDefault`)
- a class import that a used package import covers

An information message tells about an import that no table uses. A project that depends on this one gets the import
too, and the check does not see such a project.

A module gets the imports of the modules it depends on. Thus an import counts as used when the module that writes it
uses it, or when a module that depends on that module uses it.

`XlsModuleSyntaxNode.getImports()` is a hash set. Thus the binder looks for a short type name in the imported packages
in an order that changes with any import of the module. EPBDS-6562 wanted the written order, but the imports stayed in a
hash set before it. The check does not count on an order. It tells about an import of a class or of a package only in
one case. Each module that gets the import must still find the same class for each short type name it looks for. A
package does not give a class declared inside another class. Two packages of a module can give different classes of a
name the module looks for, with no class import of it. Two class imports of a module can give different classes of one
short name too. An imported package can also have a class of the name that does not load, such as a Groovy class that
does not compile (`ImportUsage.getFailing`). Then the removal of any import can change the class. Only a repeat of the
same text in one module leaves the imports as they are. Thus such a module gets no other message. The removal of a
package that does not exist changes the order too. A compilation with an error gets a message only about a repeated
import and an import of no class and no package. An Environment table that several modules include (`include`) is told
about only when each of these modules can do without the import. It then gets the least sure message of these modules.

**Rules**: `ImportTarget.of` is the one place that reads an import as a package, a class or the static members of a
class. The binder calls it and keeps the result in `ImportUsage`. An import of a class that exists but does not load,
such as a Groovy class that does not compile, is not kept, and the check tells nothing about it. The binder tells its
error on the cell of the import, in the module that writes the import. A module that gets the import from a dependency
tells an error only when no message of its dependencies has the same text. Such a class can fail only in the module,
as the class loader of the dependency does not see the classes of the module. The check reads
`ImportUsage` and loads no class again. `TypeResolver` records each short type name it looks for among the imports, with the class of that name in each
imported package. It only loads these classes, so a class the module does not take fails nothing. It also records the
import that gives a type, unless OpenL gives the same type by default. `LibrariesRegistry` records the class of each
method or field that a lookup by name finds among the imported classes. A new way to find a type, a method or a field
through an import records its import the same way. Otherwise the check tells that the project does not use an import it
uses. Only a compilation outside the execution mode fills the record (`XlsModuleOpenClass.getImportUsage()` is `null` in
the execution mode). The check then tells nothing about that module.

### Bytecode Generation (`org.openl.rules/src/org/openl/rules/runtime/`)

Uses ASM (version in root `pom.xml` → `asm.version`). `RulesEngineFactory` is the main entry point for compiling rules. Use `ASMifier` to verify generated bytecode when making changes.

### Project Instantiation (`org.openl.rules.project/src/.../instantiation/`)

- `RulesInstantiationStrategy` — interface for rule loading strategies
- `SimpleProjectEngineFactory` / `SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder` — builder pattern for project compilation
- `SimpleMultiModuleInstantiationStrategy` — multi-module loading

**Rules**: `InterfaceClassGenerator.exposedMembers()` is the one place that tells which members of a project its
generated interface exposes. It applies the `exposed-methods` of `rules.xml` and the deprecated `method-filter` of the
modules. It leaves out a Test table, a Run table and a member with a type that the interface cannot use.
`generateInterface` builds the interface from this check. OpenL Studio marks the tables that a service exposes with the
same check (`ExposedTables` of `studio-backend`). It gets the check from
`SimpleMultiModuleInstantiationStrategy.interfaceClassGeneratorOf`, which compiles nothing. Put a new rule of what a
project exposes into that check, so that both answer alike. One rule is outside the check: OpenL Rule Services remove
the getter of a named Properties table from a service (`RuleServiceInstantiationFactoryHelper`). `ExposedTables`
repeats that rule, because the interface of an embedded engine keeps the getter.

### Workbook Loading (`org.openl.rules/src/org/openl/rules/lang/xls/load/`)

A module's Excel workbook is held behind a `WeakReference` (`UnloadableLazyWorkbookLoader`) whenever the dependency
manager allows unloading, and `LazySheetLoader.getSheet()` reads the file again once it has been collected. What a
write changes lives only in that workbook until it is saved, so it must not be collected before then.

**Rules**: every path that changes a workbook asks for it through `XlsSheetGridModel.getSheetToWrite()` or
`getWorkbookToWrite()`, which marks it modified and keeps it in memory until
`XlsWorkbookSourceCodeModule.save()` clears the mark. Reading through `getSheet()` and writing into what it
returned loses the change whenever the workbook is collected in between.

**A moved cell keeps what it stores.** Inserting and deleting rows or columns, merging cells and moving a table
within its workbook (`TableBuilder.writeGridTable`) move a cell with `IWritableGrid.copyCellValue` and its style as it
is; a cell a merge covers stays empty. Reading a value and writing it back stores it differently:
`24` as `24.0`, a date in a new style of the default date format, a text trimmed and without the fonts of its parts.
Every moved cell then shows as changed in a diff and in a merge of the workbook. A number written anew is stored as
Excel stores it, a whole one without a fraction (`PoiExcelHelper.setNumber`, `setDate`). A number a `double` does not
hold exactly — a `BigDecimal` of more digits, a `Long` or `BigInteger` it rounds, `NaN` and the infinities — is
stored as a text that reads back as the same number; every writer of a number goes through `setNumber(Cell, Number)`.

**A moved cell takes its references along.** An Excel formula is text, so after the cells move it still names their old
addresses. Each `GridTool` insert or removal and `TableServiceImpl.moveTable` therefore end with
`IWritableGrid.moveReferences`, which rewrites the formulas of every sheet and the defined names the way Excel does: a
reference to a moved cell follows it, a reference to a cell that stays keeps its address, and a reference to a removed
cell becomes `#REF!`. A formula that refers to the sheet is computed again, since OpenL compiles the values the
formulas computed. An array formula, a formula Apache POI cannot read and a reference to a range of sheets are neither
rewritten nor computed again, and conditional formatting and data validation are not rewritten. `CellMove.Shift` describes lines
moving along a table and `CellMove.Transfer` a whole table moving; an insert of many rows reports one move for the
whole block. A new operation that moves cells reports its move the same way.

**Placing and growing tables.** `XlsSheetGridModel.findEmptyRect` places a new or moved table under the lowest table
of its sheet, in that table's left column (column B when too wide for it), with an empty row between them; cells
holding a value, merged regions and comments count, never a styled empty row. A table growing by rows makes room below first
(`OtherTables.makeRoomBelow`): the rows of the sheet under it move down (`XlsSheetGridModel.moveRows`)
unless another table runs across its bottom row, and only a table still without room is moved. A write that adds rows
one by one holds the room it expects once (`OtherTables.holdRowsBelow`) and gives back what it did not take
(`releaseRowsBelow`, rows moved up): every move rewrites the formulas of the whole workbook. The moves are Apache POI
`Sheet.shiftRows` (`MovedRows`): the rows move as they are stored, and POI itself points the formulas, the defined
names, the merges and the conditional formatting at them, so it reports no `CellMove`. `MovedRows` moves what POI
leaves behind — the comments of rows holding nothing else, the data validations of an `.xlsx` — and keeps the rows
where POI would lose or break something: an array formula, an Excel table or the auto filter, the validations of an
`.xls`, the Excel 2010 extensions (x14 validations, conditional formatting, sparklines); the table moves then. Rows
move up only over empty rows. The `OtherTables` of the edit follow the moved rows (`rowsMoved`), and so do the numbers
`TableIds` pinned to their tables (`TableIds.rowsMoved`).

A saved workbook says so (`XlsWorkbookSourceCodeModule.isSavedSinceRead()`): what was compiled from it no longer
answers for the file. A compilation reads every workbook again, so the mark belongs to one compilation, and OpenL
Studio tells by it whether what it compiled is out of date.

A save never writes over a file another program changed since the workbook was read or last saved: it throws
`WorkbookChangedOutsideException` and leaves the file alone. The workbook remembers the size and the modification
time of its file when it is compiled, and a digest of the snapshot of the file its loader read it from; a workbook
unloaded and read again from other content is not saved either. A save writes
the whole workbook beside the file and replaces the file in one step (`org.openl.util.FileReplacement`), comparing
the file once more right before; never write a workbook file through a stream of your own. A workbook built with an
explicit `WorkbookLoader` is compared by size and time only. A file the file system refuses to replace — held open by
another program, as Excel does on Windows, or read-only — is reported as `org.openl.util.FileLockedException`. A
file no other file can take the place of — in a folder that takes no new file, or mounted into a container on its
own — is written over in place. See [`changes-made-outside.md`](../Docs/architecture/changes-made-outside.md).

**One thread at a time**: a `Workbook` is an Apache POI object over an XmlBeans store, and neither is safe to
touch from two threads. A write racing a save leaves the store's cursor list with a broken link — which spins at
a whole core until the server is restarted — fails the store's own assertion halfway through the save, or writes
a cell at index -1. `ParsedGrid` hands the writable grid to the thread that took the sheet up and answers
everybody else with the sheet as it was parsed; Studio queues the writes of one session behind one another
(`WorkbookWrites`). Anything new that changes a workbook belongs inside that queue.

### Markdown Modules (`org.openl.rules/src/org/openl/excel/parser/markdown/`, `excel/grid/Markdown*`)

A module can be a folder of Markdown files, one table per file. The format is specified in
[Markdown Tables](../Docs/ref/markdown-tables.md), the design in
[Markdown Modules](../Docs/architecture/markdown-modules.md).

**Rules**: a file reads as a workbook of one sheet, laid out as Excel holds the table, so nothing above the reader
knows about Markdown — keep it so. A save writes only the keys, the description and the rows that changed
(`MarkdownTableWriter`; the description is the text above the table, `MarkdownDescription`), and what
a file cannot hold is refused with the reason (`SheetLayout`), never dropped. The syntax of a table stays in its
reader and builder (`MarkdownTableReader`, `MarkdownTableBuilder`), so the parser and the writer see rows of values.
A change of the format updates the specification, the JavaDoc of `MarkdownTableParser` and the README of
`Example-5-Markdown-Rules`.

### Decision Table Gap/Overlap Check (`org.openl.rules/src/org/openl/ie/constrainer/`)

`ValidationAlgorithm` compiles the condition formulas of a decision table with parameters of the types `IntExp`,
`IntBoolExp` and `IntBoolVar`, and `DTChecker` searches the results for gaps and overlaps. Only `Constrainer`,
these expression types, `DTChecker`, its results `Uncovered` and `Overlapping` and `SearchLimitExceeded` are public;
the rest of the package is package-private.

**Rules**: a search never runs without end. Each `Constrainer.solve` stops after a million steps with
`SearchLimitExceeded`, which `GapOverlapValidator` reports as a warning that the check is skipped. The domain of a
range condition (`ARangeIndexEvaluator.indexedDomain`) takes one value past the finite bounds of an open range such as
`<25`, never every whole number: an `Integer` domain of ±2^31 is what made a table hang its compilation (EPBDS-13219).

**Rules**: OpenL binds the operators of the formulas to the public methods of these types by name — `add`, `eq`, `lt`,
`le`, `gt`, `ge`, `and`, `or` — so no Java code calls most of them. Never rename or remove them. `CastFactory` refuses
any cast from an `IntExp`, so that an operator does not bind to an `Object` overload instead.

## Rule Utility Libraries (`org.openl.rules.util`)

**Registration**: every new class of rules functions must be added to `org.openl.conf.LibrariesRegistry` via `DEFAULT.addJavalib(YourClass.class)` in its `static` initializer. Forgetting this leaves the methods invisible to rules. A helper class that holds no rules function, such as `LikePattern`, stays unregistered, since every public static method of a registered class becomes a function.

**Compiled values**: a function takes a value that is costly to build from a simpler one, such as the pattern of `like` from its text or a matrix from an array, as a parameter of an immutable type marked `@CompiledValue` (`org.openl.rules.annotations`), like `LikePattern`, `DatePattern`, `NumberPattern` and `MessagePattern` of `org.openl.rules.util`, never as the simpler type. A compiled value is immutable in every sense: it shares nothing that a use changes. `DatePattern` holds `DateTimeFormatter`s built from the `SimpleDateFormat` letters of its text, and a type that needs a mutable formatter of `java.text`, as `NumberPattern` and `MessagePattern` do, keeps it private, never changes it and exposes functions alone, such as `format(value)`, which work on a copy. No type keeps a cache of its values or a copy for a thread: `of` builds a new value on every call. The engine keeps the values instead. A text known when the rules compile is built into the call, and `CompiledValueCast` keeps up to 256 values built from the texts that come when calls run, such as a pattern from a variable or a table cell, and forgets them all when texts never repeat. For every type it is built from, the type declares a `public static T of(S)`, which keeps nothing of a mutable argument and throws an `IllegalArgumentException` with the reason for an invalid one. A type whose function gives an empty value for an invalid argument, as `NumberPattern` does, also declares a `public static @Nullable T orNull(S)`: a value known at runtime alone is built with it, so it gives `null` in place of the failure, and a literal is still built with `of` and reported. The annotation names the value for that message: `@CompiledValue("Pattern")`. Rules pass the simpler value: the engine converts it with `of` (`CompiledValueCast`), for exactly the declared source types. For an argument the call writes as a literal, as an expression of literals or as an array of them, such as `new int[][] {{1, 2}, {3, 4}}`, `org.openl.rules.binding.CompiledArguments` builds the value once when the rules compile, keeps it in the call, and reports an invalid one as a compilation error on the argument. Each of the last arguments of a call with a variable number of them is built as an element of the last parameter. When the built values match several methods, the call keeps the method it found for the values as written (`MethodNodeBinder.callerOfBuilt`). No function needs a check of its own, and an overload with the simpler type next to the typed one is not allowed: the argument would match it and stay unbuilt.

**Constant expressions**: `org.openl.binding.impl.ConstantFolding` computes an operator whose operands are all literals when the rules compile and puts a `ConstantBoundNode` in its place, so `1000 * 0.12` costs nothing at runtime. It calls the operator method the runtime would call, so the value, its type and the handling of `null` stay the same. Only the operators and the functions marked `@Pure` (`org.openl.rules.annotations`) and the logical `and`, `or` are computed, and only into an immutable value: a text, a boolean, a number. `@Pure` on a class of rules functions says that each of them gives the same result for the same arguments and changes nothing, its arguments included; a function that reads the clock, a random number or the runtime context carries `@Pure(false)`, as `Maths.random` does. A call that converts an argument by a conversion of a project, such as an `autocast` of a library, is not computed, and an array such a conversion takes is not shared: the engine knows nothing of what that conversion reads or changes. Mark a new class of functions when that holds for it. An array written with constants only and passed to a pure function that gives a text, a number or a boolean, as in `contains(new String[] {"A", "B"}, code)`, is built once and shared by every run (`ConstantFolding.share`): the function changes no argument and its result holds no part of one. An array passed to any other function is built on every run, since the function could change it or give it back. A pure function that gives an array for types alone, as `getValues(Region)` gives the values of a vocabulary, is computed when the rules compile too: a `ConstantArrayNode` takes the place of the call and gives every run a copy of the array, since a rule could change the one it gets, and such an array is shared with a pure function like an array of constants. Only an array of immutable elements is computed, as the copies share them: an array of dates or of arrays is left to the call, and so is a call that fails, with the same warning. A pure function that gives a text, a number or a boolean still gets the same array of dates on every run. An example is `contains(getValues(Holidays), day)`. In rules compiled only to be executed, an `if` or `? :` with a constant condition and both branches is replaced by the branch it takes (`ConstantFolding.branch`); the tools that read the rules keep both branches, and a branch that is a variable stays under its condition, because a variable can be assigned to and a condition cannot. A rule is never computed. The constants of a chain of `*`, or of `+` and `-`, of one type among `int`, `long`, their wrappers, `BigInteger` and `BigDecimal` are joined: `days * 24 * 60` is `days * 1440`. A chain of `double` or `float`, of mixed types or across `/`, `%`, `**` is not joined, because another order of the operations could give another result. A constant argument of an operator or of a function is converted to the type the method takes when the rules compile, by the conversions of `CastOperators` and of the engine alone (`CastFactory.isBuiltIn`), so `rate * 2` of a `double` rate multiplies by `2.0` without a conversion on every call; `CastingMethodCaller.withConverted` gives the caller that leaves those arguments as they are. An operator that fails on its constants stays in the tree with the warning `The expression always fails: <reason>`; an operation tried only to join a chain reports nothing. A value of a Constants table of an immutable type is a constant as a literal is, so `RATE * 12` is computed and a pattern kept in the table is built and checked when the rules compile; a constant of a date or of an array is read on every run, since a rule could change it. Code that looks for a literal checks `ConstantBoundNode.isConstant(node)`, never `instanceof LiteralBoundNode` alone. The computed expression stays the child of the node unless the rules compile for execution only, so the tools still see what the author wrote. An expression that a decision table hands to the code of a project through `$Expr` is bound once more with nothing computed (`AsWrittenBindingContext`), so that code finds the operators and the literals the author wrote: a new step that computes at compilation checks `IBindingContext.isBoundAsWritten()` first.

**Reference example**: a new public function gets an example with a test in the matching `7-Functions` workbook of
`DEV/org.openl.rules.demo/src/org.openl.rules.demo.examples/Example-4-Reference-Guide`, which shows every public,
non-deprecated built-in function to users.

**Boxed-type-only public API**: never expose primitive overloads (`int`, `long`, `float`, `double`, `byte`, `short`). OpenL compiles rule variables to boxed types internally, so primitive variants add no performance benefit and bloat the method-dispatch search space. Keep primitive arithmetic in **private** helpers; public methods accept and return `Byte` / `Short` / `Integer` / `Long` / `Float` / `Double` / `BigInteger` / `BigDecimal`.

**Decimal arithmetic of doubles**: the operators `add`, `subtract`, `multiply`, `divide`, `rem`, `inc`, `dec` of
`double`/`Double` and the functions `remainder`, `quotient`, `floorDiv`, `mod` of `Double` compute with the decimals
the numbers show through `org.openl.rules.util.DecimalArithmetic`, so `0.1 + 0.2` is `0.3`. A number of 16 or 17
digits with a fraction is a computed one and counts as its double, and a result of it within the rounding it carries
of a decimal of at most 13 digits is that decimal (`DecimalArithmetic.snap`), so `1 / 3 * 3` is `1`. A function
documented to give the same result as an operator computes through it too, never with the Java operators. `sum`, `avg`
and `product` of `Double` add or multiply the values with Kahan compensation and round once (`DecimalSums`), and
`median` averages its two middle values through `DecimalArithmetic`; `Float` values stay binary.

**Exact products of doubles**: the decimal arithmetic takes the rounding error of a product and the rest of a quotient
from `ExactProduct`, never from `Math.fma`. Without the fused multiply-add instruction — x86-64 before Haswell, or a
virtual machine that hides it — the JVM computes `Math.fma` with `BigDecimal`, hundreds of times slower, while
`ExactProduct` splits the factors and runs equally fast on every processor.

**Array result types**: a function that returns an array keeps the type of the array it gets, so `int[]` gives
`int[]`. Only `add`, `addAll`, `addElement` and `flatten` change it, to the closest common type of the elements: an
added `Integer` gives `Integer[]`, a `double` gives `double[]`, and a boxed type keeps the result boxed. Write
such a function generically and mark it `@ArrayResultType` (`org.openl.rules.annotations`): the engine reports the
array type and converts the boxed result back, so no primitive overload is needed.

## After Significant Changes

Verify downstream modules still build:
```bash
./mvnw clean install -DskipTests -f STUDIO
./mvnw verify -f ITEST/itest.smoke
```

## Known Technical Debt

- `ComponentOpenClass` (`binding/impl/component/`) — calls methods in constructor
- `TypeBoundNode` (`binding/impl/`) — static method access design issue
- `TypeResolver` (`conf/`) — missing security blocking for system class access
- `CastToWiderType` (`binding/impl/`) — missing generic type support
- `NewArrayNodeBinder` (`binding/impl/`) — incomplete array dimension initialization
