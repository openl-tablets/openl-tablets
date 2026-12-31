# Steps that read themselves

Tables that call themselves, so their steps read each other in a circle. No step has a declared type, and each one gets
the type of its formula.

- `Loan` only passes a value on. The type comes from the first value.
- `Growth` computes a value from the step itself. The type comes from the number it adds.
- `Interest` reads the step below first. `InterestReversed` has the same steps in the other order.
- `Rate` gives two steps with no known type to `max`.
- `Year` and `Grade` read a step from a `SpreadsheetResult`, which can be the result of any table.
- `Plan` has a rule that reads a step of the circle, and two more tables of the same name.
- `Amount` is an `Integer` in one case and a `Double` in the other, so it is a `Double` in both.
- `Savings` adds a value to its own list. The list stays flat. `SavingsReport` reads the list and is compiled first.
- `Bonus` makes a list of two numbers, and one of them comes from the circle.
- `Charge` reads the `charges` Data table, and the type of its column comes from the same circle.
- `Ancestor` needs one more compilation of the circle for each step.
