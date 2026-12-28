# EPBDS-15871 — the list of tables tells the tables a service of the project exposes

An agent had to guess the entry point of a project by its name, or read `rules.xml`. The list of tables now marks the
tables that a service exposes as its API. It applies the check of OpenL Rule Services for the interface of the project.

`010-setup` creates a project whose `rules.xml` exposes the methods named `myRule*`, opens it and adds the rule
`helperFactor`, which the filter leaves out. The workbook holds the Spreadsheet `myRule7` and a Test table of it.

`020-exposed-tables` reads the tables:

- `010-every-table-tells-whether-a-service-exposes-it` — `myRule7` has `exposed`, the rule the filter leaves out and
  the Test table do not.
- `020-only-the-exposed-tables` — `exposed=true` lists `myRule7` alone, and counts it alone.
- `030-only-the-other-tables` — `exposed=false` lists the other two.

`999-tierdown` closes the project without saving and deletes it.
