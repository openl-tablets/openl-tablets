# Steps in a circle

The formulas of `DepartmentPremium` and `GradeRate` read each other in a circle. In `openapi.json`, `Reference` is an
array of `GradeRate`, as the service returns it. The rules agree with the file.
