# Steps in a circle

The formulas read each other in a circle: `Grades` reads `Highest`, `Highest` reads `ReferenceRate`, `ReferenceRate`
reads `Reference` of `GradeRate`, and `Reference` reads `Grades`. No step has a declared type.

A table comes before the tables that it calls. `EPBDS-13426_Steps_In_Circle_Reverse_Order` has the other order.
