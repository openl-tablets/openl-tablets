# Import of a Groovy class that does not compile

An import of a Groovy class that does not compile gives an error with the text of the Groovy compiler. The error comes
one time for each import, although the module `Main` gets the imports of `Common` and of the project `Shared` too.

- `acme.Calc` has no closing brace. A rule uses the class.
- `acme.Rates.*` is a static import. The class uses two types that do not exist. A rule calls its method.
- `shared.Codes` is an import of the project `Shared`. No rule uses the class.
- `acme.Local` is an import of the project `Shared` too, but only this project has the class. `Shared` compiles without
  an error, so this project tells it. The error has no place, as the import is in the other project.
- `java.time` is a package. It gives no error.
- `com.example.missing` and `com.example.Missing.*` name no class and no package. They give the warnings of the linter,
  not an error.
