# Imports of two projects

The linter tells only about the project that is compiled, not about the project `Shared` that it depends on. The project
gets the import of `java.time` from `Shared` and uses it. `Shared` also has an import and a datatype that no table uses.
They get no message, because another project can use them.
