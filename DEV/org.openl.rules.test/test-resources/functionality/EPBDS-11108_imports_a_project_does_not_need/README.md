# Imports a project does not need

The messages of the linter about the imports of the Environment tables. `Common` has an import of each kind, and `Main`
depends on it. The `.msg.txt` file next to the project holds the expected messages. The package `java.time` and the
static import of `Math` get no message, because `Main` uses them.
