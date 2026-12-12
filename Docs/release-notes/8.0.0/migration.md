---
title: "OpenL Tablets 8.0.0 Migration Notes"
---

Upgrading to OpenL Tablets 8.0.0 requires no database changes. A pattern written as text in a rule is checked when
the module compiles, as listed for the rules authors, and the rules functions take a pattern as a type of its own, as
listed for the developers.

## Rules Authors

* **An invalid pattern written as text does not compile.** A pattern of a date, of a number or of a message written
  as text in the call, such as `toString(amount, "#.#.#")`, `toDate(text, "yyyy-bb")` or `format("Hello, {name}!")`, is
  checked when the module compiles, as a pattern of `like` is. An invalid one stops the module with a message such as
  `Pattern '#.#.#' of the function 'toString' is not valid: Multiple decimal separators in pattern "#.#.#".` Before,
  such a module compiled: an invalid pattern of a date or of a message failed when the rule ran, and an invalid
  pattern of a number gave an empty value. Correct the pattern. A pattern passed through a parameter, a variable or a
  table cell works as before.
* **A pattern joined from texts in the call is checked too.** A pattern written as `"[A-D]" + "####"` is computed
  when the module compiles, so an invalid one does not compile either.
* **An operation on constants that always fails gets a warning.** An operation whose values are all written in the
  formula is computed when the module compiles. One that fails, such as `10 % 0`, is reported with the warning
  `The expression always fails: / by zero` and fails when the rule runs, as before. Correct the formula.

## Developers

* **The functions of `org.openl.rules.util` take a pattern as a type of its own.** `Strings.like`, `Strings.format`,
  `Dates.toString`, `Dates.format`, `Dates.toDate`, `Numbers.toString` and `Numbers.format` take a `LikePattern`,
  `MessagePattern`, `DatePattern` or `NumberPattern` in place of the `String` pattern, and `LikePattern.compile` is
  removed. Rules are written as before. Java code that calls the functions no longer compiles: pass the parsed
  pattern, as in `Strings.like(code, LikePattern.of("[A-D]####"))`.
