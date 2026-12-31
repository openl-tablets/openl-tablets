# Steps that read any result

Steps of a table that takes a `SpreadsheetResult`, which can be the result of any table. Each step has the name of the
step it reads, so it reads itself too.

- `RateReport` gets the type of `Rate` from `RateCard`. A value given for it in a Test table has that type as well.
- `PolicyPremium` reads the step of each result of an array. The name is written in the right letter case, so there is
  no warning about it.
