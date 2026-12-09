---
title: "OpenL Tablets 7.2.0 Fixes Without Tickets"
---

The fixes of OpenL Tablets 7.2.0 made without a Jira ticket, grouped as the **Bug Fixes** section of the release notes.

## Rules Engine

* Fixed `removeElement` returning an `Object[]` for an array of another type, which failed a Java caller with
  `ClassCastException`.
* Fixed a Conditions, Actions or Returns definition dropped as a duplicate of another one that differs only in a later
  parameter or in its titles.
* Fixed the read of a rule name of a decision table failing with `IllegalMonitorStateException`, which hid the cause.
* Fixed rare failures of compilations running at once, and of rules calling the rules of another module from several
  threads, caused by caches shared without a lock.

## Server Locale and Charset

* Fixed field names, decision table headers, repository setting keys and the user mode not found under a Turkish
  server locale, which maps `I` to a dotless `i`.
* Fixed the type names of Spreadsheet columns and rows, the table versions of OpenL Studio, the operation ids of the
  OpenAPI schema of a service and the field paths of the `rules.xml` errors written in the digits of the server
  locale, such as Arabic digits.
* Fixed ids and credentials sent in Base64, text sources and the migrated `.version` file read or written in the
  charset of `-Dfile.encoding` instead of UTF-8.

## OpenL Studio

* Fixed a merge of branches with no commit in common failing instead of showing the conflicts.
* Fixed the workbooks of the other branch and of the base left open after a merge that had nothing to combine.
* Fixed a `500` error when a file of a closed project kept as an archive is written.
* Fixed stopping the compilation of a module also stopping a module of the same name in another project or branch.
* Fixed the deployments of a deployment repository not listed while it holds a folder named with a `#` and no number
  after it, such as `claims#beta`.
* Fixed `NumberFormatException` comparing versions whose revision is all digits and longer than an `int` holds, such
  as a Git commit id made of digits only.
* Fixed the profile of a signed-in user cleared from the screens when a repeated read of it failed.

## OpenL Rule Services

* Fixed a service deployment hanging in an endless loop when a method parameter without a JAX-RS annotation took a name
  that the annotated parameters used with an index already, and two parameters sharing one name.
* Fixed an interrupted wait for a compilation raising the number of projects compiled at once above the limit.
* Fixed the OpenTelemetry agent extension raising and swallowing a `NullPointerException` on each rule call that no
  span covers.
