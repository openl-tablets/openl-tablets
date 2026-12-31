# Steps in a circle, reverse order

The formulas read each other in a circle: `Grades` reads `Highest`, `Highest` reads `ReferenceRate`, `ReferenceRate`
reads `Reference` of `GradeRate`, and `Reference` reads `Grades`. No step has a declared type.

A table comes after the tables that it calls: the folders set the order. `EPBDS-13426_Steps_In_Circle` has the other
order.
