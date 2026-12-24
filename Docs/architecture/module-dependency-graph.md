# Module Dependency Graph

How OpenL Studio reports the modules and the projects that a project uses, and the place of each dependency. The graph
screen, the REST API and an MCP client all read the same payload.

A dependency between modules is a dependency between projects told in more detail, so one graph holds both. The screen
and the MCP tool only choose how much of it to show.

## The Endpoint

`GET /projects/{projectId}/modules/graph` returns the graph:

- **`projects`** — the projects, the requested one first. A project names the projects its `rules.xml` depends on,
  the projects of the graph that depend on it, and its modules.
- **`modules`** of a project — a module is told by `Project/Module`. It names the modules it uses, the modules that use
  it, and its `references`.
- **`projectCycles`** and **`moduleCycles`** — the groups of projects and of modules that depend on each other in a
  circle.

`?module=` limits the graph to the neighbourhood of one module. It takes the name of a module of the project, or
`Project/Module` for a module of another project. `direction` and `depth` have the meaning they have in the
[table dependency graph](table-dependency-graph.md):

- With `dependencies`, the graph lists no `dependents`. With `dependents`, it lists no `dependencies` of a module.
- The lists of modules name only the modules of the neighbourhood. Another module can use a neighbour too.
- The `references` of a module and the `dependencies` of a project are always complete. They can name modules and
  projects outside the neighbourhood.

## What the Graph Covers

- **The project and everything below it.** The graph holds the projects the requested project depends on, at any
  depth. It does not hold the projects that use it, because the compilation of a project does not include them. To
  see how project A uses project B, open the graph of A. The graph of B shows only B and its own dependencies.
- **A compiled project only.** The service reads the graph from the compiled modules. The mark `notCompiled` shows a
  module that is not compiled, because its dependencies are not known. Another request can open a module while the
  project compiles. The endpoint then waits for the new compilation too, so the graph is not half compiled. If a user
  closes the project during this time, the answer is `409` `project.not.opened.message`.
- **Environment tables, not formulas.** A formula can name a module or a project directly, as in
  `Rates.findRate()`. The compiler does not keep the cell of such a name, so the graph does not show this dependency.
- **Dependencies, not included files.** An `include` row of an Environment table makes a file a part of the module. It
  is not a dependency between modules.

## Where the Evidence Comes From

The compiler already resolves every `dependency` row of an Environment table. It keeps what each row found, and
nothing reads the workbooks again:

```mermaid
flowchart LR
    E[dependency row] --> C[OpenLCompileManager]
    C -->|DependencyReference| M[XlsModuleOpenClass]
    M --> S[ModuleGraphService]
    D[rules.xml] --> S
    S --> R[REST answer]
```

A reference holds the name as it is written and the modules the name finds. It also holds the file, the sheet, the
cell and the table of the name. One name with a wildcard can find several modules. A name written in two rows
gives two references. A reference that finds no module carries a `problem`:

- **`notFound`** — no module has the name.
- **`ambiguous`** — several projects have a module of the name.

The mark `notOpened` shows a project that `rules.xml` names and that is not open. It is closed, or it does not exist.
The compilation sees only open projects, so it cannot tell the two apart.

Only OpenL Studio keeps the references. The execution mode, which OpenL Rule Services uses, keeps nothing.

## How It Is Drawn

- **Two levels.** **Projects** draws a box for each project. **Modules** draws a frame for each project with its
  modules inside. The screen reads the graph once and switches the level without a new request.
- **Two steps of layout.** The dagre layout ignores an edge that ends at a frame. The screen therefore lays out the
  modules inside each frame first, and then the frames as boxes of the size they got.
- **The parts are shared with the table graph.** The page of this graph and the dialog of the table graph use the same
  engine, colours, buttons and legend frame.

## The Address of the Graph

The graph is a page of its own, `/projects/{projectId}/graph`, as the trace and the comparison are. A link can
therefore open it:

- **no parameter** — the level of modules.
- **`module`** — the level of modules with this module selected. The parameter takes the same names as `?module=` of the
  endpoint.
- **`level=projects`** — the level of projects.

OpenL Studio opens the page in one named window, so the next graph replaces the one before. A link of the page to a
module, a project or a cell sends the window of OpenL Studio that opened the graph to it. Without such a window, the
link opens a tab.

`openl_get_module_dependencies` answers this address for the graph it tells (`graph-links.ts` in studio-mcp). An agent
can give it to the user. The link names the project and the module and carries no credential. The page reads the graph
under the sign-in of the user, from the workspace of that user. When the project is closed there, the page says so.
