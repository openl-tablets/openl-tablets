---
title: "OpenL Tablets 7.2.0 Migration Notes"
---

Upgrading to OpenL Tablets 7.2.0 requires no database changes and no Java version change. Fixes of the rules engine
change how an existing project names its modules and how it runs, and the rules no longer read the names of the old
value types, as listed for the rules authors. The table properties
that rules read through `$properties` and `$dispatchingProperties` have an interface type now, which affects the Java
code that uses that type, as listed for the developers.

## Rules Authors

* **Workbooks of one name in different folders are modules of their own.** When `rules/FL/calc.xlsx` and
  `rules/NY/calc.xlsx` are read as modules by a pattern, by default or without a declared name, they are `calc (FL)`
  and `calc (NY)`: the last folders of the path, as few as tell them apart, follow the name in brackets. Before, both
  were `calc`, and only one of them was compiled, tested and depended on, without a message. An `Environment` table
  that depends on `calc` finds no module now and stops with `Dependency 'calc' is not found.`: write `calc*` to
  depend on every version. Two modules declared under one name in `rules.xml` stop the project with
  `Several modules are named 'calc': 'FL/calc.xlsx', 'NY/calc.xlsx'.`: give each module a name of its own.
* **An array operator over `SpreadsheetResult[]` reads a step the element does not have from its spreadsheet.** In a
  spreadsheet, the condition or the expression of an operator applied to an array of the general `SpreadsheetResult`
  type, such as `results[select first having $Code == $Wanted]`, reads `$Wanted` of an element without a `Wanted`
  step from the `Wanted` step of the spreadsheet with the operator. That happens when no other spreadsheet has a
  `Wanted` step, and the step and the steps it reads come before the operator. Before, such an element gave an
  empty value, so the operator found no element. A step an element has is read from it as before, the results of the
  same spreadsheet passed to it as `SpreadsheetResult[]` included. Write `this.$Wanted` to read the step of the
  spreadsheet for every element, or name the element, as in
  `results[(result) select first having result.$Code == result.$Wanted]`, to keep the empty value of an element
  without the step.

* **The names of the old value types are no longer read.** `DoubleValue`, `IntValue` and the other value types of
  `org.openl.meta`, which have stood for the Java types since OpenL Tablets 5.26.0, are not found now: a table that
  names one, as `Method DoubleValue premium(IntValue age)`, stops with `Type 'DoubleValue' is not found.`, and
  `DoubleValue.class` with `Identifier 'DoubleValue' is not found.` Write the Java type instead, with the same
  results. The `rules.value-types` step of `openl:migrate` replaces the names, the qualified ones such as
  `org.openl.meta.IntValue` included, where the compiler rejects them: in the headers of the tables, in the types of
  the fields, the steps and the parameters, and in the code of the cells. A step or a Datatype of the project named
  like one of these types keeps its name.

  | Before                              | After        |
  |-------------------------------------|--------------|
  | `DoubleValue`, `DoubleValuePercent` | `Double`     |
  | `FloatValue`                        | `Float`      |
  | `BigDecimalValue`                   | `BigDecimal` |
  | `BigIntegerValue`                   | `BigInteger` |
  | `LongValue`                         | `Long`       |
  | `IntValue`                          | `Integer`    |
  | `ShortValue`                        | `Short`      |
  | `ByteValue`                         | `Byte`       |
  | `StringValue`                       | `String`     |
  | `ObjectValue`                       | `Object`     |

## Developers

* **`org.openl.rules.binding.TableProperties` is an interface.** `$properties` and `$dispatchingProperties` return
  objects of `TablePropertiesImpl`, which implements it, so that a Test table can build the properties it expects. The
  getters are the same, and so is the JSON of a service that returns the properties, unless the
  `jackson.defaultTypingMode` of the service writes the type of such a value: the type is
  `org.openl.rules.binding.TablePropertiesImpl` then. Recompile the Java code that uses the type, such as a client of
  the service. Code that created it with `new TableProperties(properties)` no longer compiles: the properties come
  from rules only.
* **`org.openl.meta.StringValue` is removed.** It was the last of the value types with meta information, and the
  engine no longer used it for the values of rules. Java code that uses the class, such as a field of a bean, no
  longer compiles: use `String`. `org.openl.meta.ValueMetaInfo` is removed with it.
  `TableSyntaxNode.getHeaderLineValue()` returns the text of the header as a `String`.
