# Module Dependency Graph

How the modules a project is compiled with depend on each other
([EPBDS-16554](https://jira.eisgroup.com/browse/EPBDS-16554)).

- **Quotes** — module `Quote` uses modules of `Rates` by the name `EPBDS-16554-Rates/Zone*`, uses `Discount`, and names
  the module `Nowhere`, which does not exist. `Discount` uses `Quote`, which makes a cycle. The project includes
  `Common` automatically and names the project `Lost`, which does not exist.
- **Rates** — module `ZoneRates` uses `Types` of `Common`. Nothing uses `AgeRates`, so the graph of
  `Quotes` does not hold it.
- **Common** — module `Types`. It uses nothing, so its graph holds the project alone.
