# Bean named as a type only

The module `Check` sees the datatype `Dog` as the class of its bean, which `classes` holds as a Groovy source, and names
it only as the type of a parameter. The class counts as the datatype, so the linter tells about its fields one by one,
not about the datatype.
