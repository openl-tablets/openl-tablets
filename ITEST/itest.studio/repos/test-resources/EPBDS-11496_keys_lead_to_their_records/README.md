# EPBDS-11496 — a key of a record leads to the cell that holds it

A cell of a column that refers to a data table, such as a column titled `>policies`, holds keys of records of that
table. Each key is reported among the usages of its cell as a `data` usage, with the data table and the cell that
holds the key in the row of the record. A screen draws the key as a link that opens the data table with that cell
picked. The cell keeps its editor: a choice among the keys of the data table.

`010-setup` creates a project, opened, and captures the ids of its tables:

- the data table `ruleSetUps`, whose records have the keys `RSU1` to `RSU4`;
- the data table `policies`, whose column `current` refers to one record of `ruleSetUps` and whose column `previous`
  refers to several of them, written in one cell and separated by commas;
- the Test table `currentNameTest` and the Run table `currentNameRun`, whose column `policy` refers to the records
  of `policies`;
- the datatype `Policy`, which the header of `policies` leads to.

`020-links` reads each table that refers to another one with its meta info:

- in `policies`, `RSU1` leads to the cell `B9` of `ruleSetUps`, and `RSU2, RSU3` holds two links, to `B10` and `B11`;
- in the Test table, `P1` and `P2` lead to the cells `B23` and `B24` of `policies`;
- in the Run table, `P2` leads to the cell `B24` of `policies`.
