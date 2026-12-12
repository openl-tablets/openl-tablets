---
title: OpenL Tablets 8.0.0 Release Notes
description: OpenL Tablets 8.0.0 computes the constant parts of rules once, when a module compiles, and reports an
    invalid pattern written as text as a compilation error.
---

OpenL Tablets **8.0.0** computes the constant parts of rules once, when a module compiles, instead of on every call.

## Improvements

### Rules Engine

* An operation on values written in a formula, such as `1000 * 0.12` or `"Policy" + " " + "number"`, is computed once,
  when the module compiles, instead of on every call. The constants of a multiplication or of additions and
  subtractions of whole numbers are computed together: `days * 24 * 60` multiplies by `1440` once.

* The like, format, toString and toDate functions read a pattern written as text in the call once, when the module
  compiles, instead of on every call, and report an invalid pattern of a date, a number or a message as a compilation
  error on the pattern.
