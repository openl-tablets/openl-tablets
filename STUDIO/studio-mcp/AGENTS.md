# OpenL MCP Server — Agent Guide

This is the runtime reference for AI agents using the server — its tools and
behaviour — and the conventions for changing it, in
[Working in this module](#working-in-this-module) at the end. OpenL Studio carries
the server in its war and serves it at `/mcp`; the design is
[Built-in MCP Server](../../Docs/architecture/mcp-server.md).

## Overview

The OpenL MCP Server connects AI coding agents (Claude Code, Claude Desktop,
Cursor, VS Code / GitHub Copilot) to the OpenL Studio Business Rules Management
System (BRMS). Through its tools you can:

- **Get oriented** with the server instructions, which tell how to work, and the OpenL reference docs OpenL Studio serves
- **Follow OpenL skills** — step-by-step workflows for planning, branching, testing, versioning, tracing, change logs
  and the upkeep of a project's `AGENTS.md`
- **Discover** repositories, projects, and rules
- **Read** project structure, table definitions, and rule logic
- **Modify** rules, tables, and project files
- **Test** rules and inspect results
- **Debug** rule execution interactively (breakpoints, stepping, live inspection)
- **Deploy** projects, and manage Git-based history

## How it talks to OpenL Studio

The server calls the OpenL Studio REST API only (JSON, optional Personal Access Token);
it opens no WebSocket. Studio's background work is read within one tool call where
Studio answers `202 notReady` until it is done — test results, merges, table runs —
while `openl_project_status` reports a compilation that is still running as `compiling`.

Studio answers from what it compiled, and compiles nothing again by itself when another program changes the files
of a project: a workbook edited, added or taken away, or `rules.xml`. A tool that works with what was compiled
declares it in `registerTool` (`compiled: true`), and `executeTool` asks the short status
(`GET /projects/{projectId}` with `STATUS_SUMMARY_QUERY` of `client.ts`, the compile state and the change on disk
alone, which Studio builds cheaply) before it: when the files changed, the project is compiled again first, the
tool waits until the compilation ends, and it goes on with the files as they are. An edit of a table that changed since the agent read it is refused by the
version of the table it names, which the agent reads again. The agent never has to ask for it. A new tool reading
tables, running rules or editing them declares `compiled`.

## Tools (65 Total)

All tools are prefixed with `openl_` and share the server's version.

### Guidance Tools (3)
The reference-documentation layer. The server instructions, which a client gives its agent when it connects, tell
how to work through the tools, in the order a task takes, and name the skills: there is no onboarding tool to call,
whose answer would be read again on every later turn. Call `openl_get_project_agent_context` before changing a
project; before the save of a change the `project-guidance` skill keeps the project's own `AGENTS.md` current, or
creates it, which the save step of the instructions and the answer for a project without one name: an agent eval
skipped the file while the pointer said only "once you change it", and recorded changed values until the
instructions said a changed value changes nothing. The documentation tools serve the OpenL Tablets docs **OpenL Studio
serves for its own version** at `/docs`: the specifications of `docs/ref`, the Reference Guide of
`docs/reference-guide` and the migration notes of the releases since 5.25 of `docs/migration-notes`, and the files of
the OpenL skills the server carries — progressive disclosure: the index is metadata-only, bodies are fetched by id on
demand.
- `openl_get_project_agent_context` - Resolve the **AGENTS.md hierarchy** for a project as a **single aggregated markdown document**: walks UP from the project (or an optional `folder`) to the repository root, collects every applicable `AGENTS.md`, and returns them concatenated in one response — ordered from the root folder (lowest priority) down to the project folder (highest priority), later sections winning on conflict. Ends with the ids of the guides the guidance references, and, for a project without an `AGENTS.md` of its own at its root, which a read of the file's metadata tells even when files above it apply, the `project-guidance` skill that creates one. Guidance of up to 12,000 characters comes whole; longer guidance comes as the opening of each file and the contents of its sections with their sizes, and `sections` reads the sections a task needs, by their headings, each with its subsections: the whole guidance of a large project would be read again on every turn
- `openl_list_guides` - The canonical index of the docs: **metadata only** (id, title, size), filterable by `type` ('specification', also 'spec' as the ids start, 'guide', 'migration' or 'skill') and case-insensitive `search` over id+title and the frontmatter description of a skill, which finds a skill by its topic while the index leaves the description to the server instructions, paginated; the id starts with its type, and `openl_get_guides` names the path. The migration notes of a release are listed as `migration/<version>` (e.g. `migration/7.0.0`), oldest release first, with the size of their `## Rules Authors` section; a release whose notes have no such section is left out. To migrate a project, an agent reads every release after the version of the project up to the target. Every file of a skill is listed after them, titled by its first heading or else its name: `skill/<skill>` its `SKILL.md`, `skill/<skill>/<path>` another file, a skill before its files; `type: 'skill'` reads no OpenL Studio
- `openl_get_guides` - Full markdown bodies for 1-5 ids from the index (e.g. `spec/rules.xml`, `guide/introduction/basic-concepts`), verbatim — of a `migration/` id the `## Rules Authors` section of the notes, under their title, a heading inside a code block left alone: their links and images are relative to the path of the document, those of a skill to its id (`references/templates.md` of `skill/planning` is `skill/planning/references/templates.md`), and its path is its resource URI; ids of skills alone read no OpenL Studio; unknown ids fail with an actionable error — it never falls back to the index

### Repository Tools (4)
- `openl_list_repositories` - List the design repositories with the features each supports (branches, comments, search, mapped folders), in JSON and in either Markdown view
- `openl_list_branches` - List Git branches in a repository
- `openl_repository_project_revisions` - Get project revision history by stable project ID in the project's current branch, or in another `branch`; a commit without a comment, such as the deletion of the project, has an empty comment
- `openl_repository_project_revision_changes` - List the files a revision changed as a table of path and change (added, modified or deleted), against the revision it was made on (the first parent of a commit, so a merge lists what it brought in) or against a given `base` revision; paged, with both revisions in the columns `openl_repository_project_revisions` lists them by. Without a `revision` the working copy, its unsaved changes included, stands for it, against the revision the project was saved at (`revision` of `GET /projects/{id}`) unless `base` is named: with neither, what a save commits, as the Save dialog lists it (`GET …/history/changes` without `revision`). With a `path` it tells instead what changed in that file (`handlers/file-compare.ts`): a revision alone is compared with the one it was made on, read from the same endpoint, and every revision named is read back from it as the history names it, so a short id or a branch finds the file of its commit and a name the history does not know is refused instead of reading as a version without the file; each version is checked for the file (`view=meta`), and one without it reads as empty. A workbook is compared by Studio (`POST …/compare`, a missing side `absent`, the revisions read on `branch`) and summed up from `/compare/{id}` alone, without a cell: the counts of the tables added, removed, changed and moved and of the sheets added and removed, and a page of the tables that differ (`limit`/`offset`), each by its sheet, its name, with its range when another table of its sheet has the name, as the versions of a rule, and what became of it (`changed, moved`, `formatting only`, `formatting only, moved`); the cells outside OpenL tables, such as a note beside them, which Studio compares as tables of their own, are no table here, nor in `openl_project_status` and the local-change tools; a workbook with no table that differs says it changed outside its tables or was saved anew. A diff of a large workbook ran to the size of an answer on every page and pushed the conversation out, so the cells of a table come only with `table`, which the description and the summary tell the agent to name only when the user asks for that table: by the name the summary lists it by, its name with its range (`name [B2:C6]`), alone or after its sheet (`Rates / name [B2:C6]`, for tables of one name and range on different sheets), its header or its name in OpenL (the word before its parameters, else the last word of the header without the type a datatype extends or an alias datatype names), in any case, a name several tables that differ have refused with the names after their sheets and with their ranges, which tell them apart. A table is never named by its place in the comparison (`0-1`), which Studio numbers anew for every comparison: once the working copy changed between the summary and the call, the place named another table, whose changes came back as those asked for, while a name that no longer fits is refused. `offset` then pages the changes of the table, from 0. That table, read from `/compare/{id}/tables/{tableId}`, is told a page of its changes at a time (`offset`, and `limit`, without which the changes fill an answer, as every page compares both workbooks again), cut to the size of an answer by whole changes: where it moved, whether its formatting changed, the columns and rows added or removed with their values (a removed one as `old row 4` or `old column C`, by its place in the earlier version), and each changed cell as `B7: before → after`, by the sheet row and column its range starts at, with `(was B6)` when inserted or removed lines moved it and the place it stands in: a rule by up to three conditions left of it (`row Dog / Basic`), a value of a lookup by its row and every level of the titles of its column (`row 0-5, column Gold / Cat`), a cell of a spreadsheet as OpenL refers to it (`$High$Factor`), a field of a datatype or a constant by its name, a record or a test by its first value, an Excel formula with its result (`=C9*2 (300)`), which tells a result that changed with a cell the formula reads, an empty value as `(empty)` in changes and in the rows and columns told, a value that would read as several or as another (a `|`, `→`, quote, line break or end space) and a text that reads as a number or a boolean (`"1.10"`) quoted as JSON, a cell a merge covers as `(merged)` in the rows and columns told, but for the end of a line the last value itself is merged over, a long column told in several changes of the rows each names, a kind changed as `TRUE (text) → true (boolean)`, its merging (`merged A1:B1 → not merged`) or its note when only that changed, a cell a merge covered told with the merged cell; a table one version holds is told row by row and names its range (`added at B36:C43`), and a table whose name another table of its sheet has is named with its properties (`[state=CA]`) or its range. The comparison is dropped once read, so it takes none of the few comparisons Studio holds for a client, and a call with `table` compares the versions again. Any other text is read in both versions (`text-diff.ts`) and told as a unified diff with three lines of context, a page of its lines at a time (`offset`, and `limit`, without which the lines fill an answer: a page of 50 lines took several calls for a modest change), a page that starts inside a hunk repeating the line of the hunk, versions whose line counts, the lines both start and end with left out, multiply past four million declined, and neither version read when one is over 10 MB, with the tool that links both to download; a file that is not text is said so, and texts whose lines differ only at their ends, such as the line break at the end of the file, are said to. The first version of a file the first revision of a project added is named `no earlier revision`. The first page of an answer, of the listing too, links the Compare window of OpenL Studio showing the same comparison, and the first page of a summary says how to read a table; the next pages and the changes of a table, which follow a summary that told it, repeat neither (`compare-links.ts`: `/compare?projectId&base&revision&file`, without `revision` for the working copy, `change=added` or `change=deleted` for a file one version does not hold, which the window otherwise reads as modified when its own list leaves the file out, a file of the first revision as `after` with `change=added`, a listing of the first revision without a link): the user opens it under their own sign-in, it carries no credential, and the window starts the comparison itself, as a comparison Studio holds for this client is not the one of the user's browser. A `base` of another history, for which `GET …/history/changes` names a `common` revision, is told the way a pull request tells a branch: the listing adds a `common` row and lists the files the later side changed since that revision, and a path compares the file of the common revision with the later version. With its first page only, so the next pages do not wait for it, the listing tells which files may conflict in a merge of the saved revisions of both sides, estimated by Studio without merging (`conflicts` of `GET …/history/changes`, which Studio estimates only when `fields` names it or is absent): `Possible merge conflicts (both sides changed the same parts): …` or `No merge conflicts expected`. The files and the comparison are one tool so that a client loading every definition pays for one definition.

### Project Tools (18)
- `openl_list_projects` - List projects as a table of `projectId`, name, repository, branch and status, with filters and pagination; `sort: updated` or `include: details`, which the tool keeps to itself, adds the last change, a third of each row; the first line names the offset of the next page while more follow. Each project names its id once, as `projectId`, the name the other tools take it by, and leaves its capabilities to `openl_get_project`. An `origin` column, only on a page listing a project the default branch of its repository does not hold, says where such a project comes from in the words of the Projects page: `removed from main` when the default branch had it where a branch holding it parted from the default branch, `new in <branch>` when none of these branches parted from a default branch that had it, and nothing while Studio cannot tell yet. `include: status` adds a `compileState` column, filled from the compile status Studio answers inside each project, the summary counts of `include: summary` follow the table, and a note names a repository whose cross-branch project index is not ready, which may miss projects of other branches, and the branches that failed, which list their projects as last indexed; a `compileState` of `idle` means the project is not compiled yet, not that it compiles; `openl_project_status` compiles it
- `openl_get_project` - Get project details; the project names its id as `projectId`, as in `openl_list_projects`. Its path, tags, last comment and default-branch flags (`branchDefault`, `inDefaultBranch`) come only with `include: details`, which Studio does not take, while a project the default branch does not hold names it (`defaultBranch`) once Studio knows where the project comes from, and tells `removedFromDefaultBranch: true` when the default branch had it where a branch holding it parted from the default branch — a project the default branch deleted before that branch was created and the branch made again is new in it, and `usedBy` names the projects using it by id and name: the details and the repeated branch and status of each user were half of a project. Its `capabilities`, which `openl_list_projects` leaves out, name the operations the project takes, such as `["canOpen", "canSave"]`, a quarter shorter than `true` flags. Its `compileStatus` of `include: status`, as in `openl_list_projects`, is the one Studio answers inside the project, which leaves out the id, the branch, the revision and the last change the project names. A dependency marked `maven: true`, which compiles from the archive Studio downloaded from the Maven repository while the user has no project of its name open, is read through the usual tools by the `projectId` `maven:groupId:artifactId:version` of its `mavenArtifact`: Studio opens it read-only (`readOnly: true`) under that id, every `/projects/{projectId}` endpoint serves it, and it takes no write, open, save, close or branch operation, only a deploy and an export. Its libraries come with it (`libraries`). The Maven repository settings are left to the administration of OpenL Studio: no tool changes them
- `openl_project_status` - Compile lazily when needed and return, as text lines (a status in JSON was mostly keys: 369 tokens for two warnings, 97 as lines), project compile state and diagnostics (errors/warnings with location, which names a project only for a message raised in a dependency, the only one Studio names a project for), and the count of the compiled modules, not their names; a `Not compiled with it:` line names the dependencies the compilation cannot see, a closed one unless the Maven repository gives it and a missing one, since their tables read as unknown names in messages that say nothing of a dependency; `pendingChanges` names each file by its path in the project, which the file tools and `openl_repository_project_revision_changes` take, not by the path of the project in its repository that Studio answers, the first 50 files only, with a line counting the others, which `openl_repository_project_revision_changes` lists a page at a time; `changes: true` names in each changed workbook of `pendingChanges` named the tables it holds otherwise than the saved revision, from Studio's comparison of the file of the revision with the one of the working copy (`POST …/compare`), one workbook at a time, each comparison dropped once read; a supplied `branch` is switched to first, an idle project is compiled, one whose compilation was stopped (`cancelled`) is compiled again from its files, and a compilation already running, such as the one after an edit, is waited for, within `timeoutMs` (30 seconds by default), and a compilation outlasting it returns `compiling` without counts of messages or tests, with a note to call again; a message is a line, `ERROR RateCalc (T1) B2: summary (+2 more)`, naming its table by name, id and cell, or else its module, and a message about a localization file its file, its places as `line:column` from 1 and its key (`WARN i18n/message_fr.properties 2:13 total: …`), and the messages of one table after its first of a severity are counted in the `(+N more)` of the first unless `grouped: false`; the lines are cut, errors first, to the size of an answer, by `fitLines` of `markdown-list.ts`, which keeps the head and the tail of a text answer whole and counts the lines it leaves out — a broken formula failed 421 messages in the tables that use its result; a project whose files another program changed since Studio compiled them is compiled again from those files, with a note to read its tables again — every tool that reads or edits what Studio compiled does the same by itself
- `openl_project_localization_problems` - Check the localization files of an opened project, `i18n/message*.properties`, without compiling it, and list each problem on a line as `openl_project_status` lists a message about such a file: its file, its places as `line:column` from 1 (`3:1-3:8` for more than one character) and its key; a problem of the whole file, such as keys a language leaves untranslated, names the file alone. Studio is asked for the places of the file, not the pieces of the texts the Localization screen marks (`positions=file`); the lines are cut to the size of an answer by `fitLines`. The calls of `msg` in the rules are checked by the compilation, which `openl_project_status` answers
- `openl_project_localization_messages` - Read the keys of the localization files of an opened project a page at a time (`offset`/`limit`, 50 by default), without the files themselves, which run to megabytes: a Markdown table of a row per key, a column per language — headed by its tag, `default` for `message.properties` — and the warnings about the key by language. A cell holds the value of the language, `""` for an empty one and `(no value)` for a key written without one; a language without the key falls back, its cell empty, or shows `[Base] value`, the value the project `Base` it depends on gives. `search` finds a piece of a key or of a value in any case, `problems` the keys with warnings, `untranslated` the keys a language shows the default value for, and `key` one key alone, whatever the filters, a key no project has answered so. A project without localization files is told how to start them; a note names the files not in UTF-8, which the first change writes whole in UTF-8
- `openl_project_localization_edit` - Change the localization files of an opened project by key, every change of `actions` in one write, in order, as the Localization screen saves: `set_value` writes a value over the key where it stands or at the end of the file, `remove_value` takes a language's value out so the language falls back, `add_key` adds a key no language has with its values by language, `remove_key` takes it out of every language, and `add_language` creates the file of a language, with values by key or empty. Only the lines of the keys changed are written: comments, blank lines and the other keys stay as they are, and a key taken out leaves no line behind. One change Studio refuses — a key added twice, a language missing — refuses them all, and nothing is written. The operations of the REST API (`setValue`, …) are taken as aliases of the actions. The changes stay in the working copy until `openl_save_project`
- `openl_create_project` - Create or copy a project atomically through Studio: omit `template` for a BLANK project, or pass an existing project's exact `projectId` from `openl_list_projects` to copy its full structure and rename it. Both modes accept an optional target `branch` and answer the `projectId`, `branch` and `revision` of the new project
- `openl_open_project` - Open a project on a branch or at a revision; a project open already is left as it is when neither is asked. A closed project opens with its dependencies unless `openDependencies` is false, as Studio opens it: opened alone, its dependencies were left closed and every table of theirs read as an unknown name. With a branch or its dependencies opened, the dependencies of its repository move to the branch of the project, as a switch in Studio takes them; one with unsaved changes keeps its branch. `openl_project_status` with another branch takes them along too. Any other tool Studio refuses with its `project.not.opened` 409 opens the project itself through `executeTool` and is called again, its answer noting it: every A/B run that started on a closed project spent a turn on this call first; a project that cannot be opened answers why its open was refused, not Studio's refusal of the call
- `openl_save_project` - Save project changes; without a comment Studio writes the one the repository configures for a save (`Comments.saveProject`), or for a save of an earlier revision, and checks it against the pattern of the repository as it checks a comment given. A comment has at most 255 characters, in every tool that takes one for a commit of a design project: `openl_close_project` when it saves, and the optional comments of `openl_create_project` and `openl_delete_project`
- `openl_close_project` - Close project with save/discard options; saving requires a comment only when supported. `discardChanges` is the one confirmation of a discard: a second flag cost a refused turn, while the tool is marked destructive for the client to ask the user
- `openl_create_project_branch` - Create new branch
- `openl_list_project_local_changes` - View the workspace history of one `module`, or of every module when it is left out, eight histories read at a time, as a table of the versions by the `historyId` the restore takes, with the time each was kept and the current one marked, a page at a time (`offset`/`limit`). With a `historyId` (and its `module`) it answers instead the tables a restore to that version would change, cut to the size of an answer with a count of the others, from a comparison of the version with the current one (`POST …/local-history/compare`, read from `/compare/{id}` and dropped), a table with its range when another of its sheet has the name: a restore undoes every later edit of the module, and Studio keeps no record of what each version changed. With a `table` too, named as `openl_repository_project_revision_changes` takes it, it answers the changes of that table since the version from the same comparison, as `C4 (row Fixed ATP): 0.01 → 0.5`, a page at a time (`offset`/`limit`), a table deleted since then row by row, with how it is brought back by what became of the table: agents restored the whole module and restored it back to read one old value, and lost the later edits when the second restore was not made. The current version is the last one of the history, which takes a workbook when a table is written in Studio, and what Excel or a file tool wrote since only before the next such write or a restore: an answer that compares says on its first page that such a change is not compared, and so does the refusal of a table. It does not support repository `local`. It is no check for unsaved changes: `openl_project_status` reports the pending changes
- `openl_restore_project_local_change` - Restore one module to a listed local version using explicit `projectId` and `module`; does not support repository `local`. It is for undoing everything after a version, which the agent tells the user first; one value is read with `openl_list_project_local_changes` and set with `openl_edit_table`. The whole module takes the version, every later edit of it undone too: the answer names in `undone` the tables the restore changed, from a comparison made before it, as `undo` the version of the module right before, which restores it back, or in a `note` that the history could not be read after the restore
- `openl_run_project_tests` - Run the tests of a project, a module or one table and, after waiting while Studio runs them, answer the line of counts and only the test tables that failed with their failed tests, as `openl_get_test_results` lists them: an agent called the start and the read back to back in 7 of 8 test runs, a turn each. A run whose tests all pass answers its counts alone; `openl_get_test_results` lists the test tables that passed. The line of counts, in both tools, names the test tables a run of all tests left out as they do not compile, the first 20 and a count of the others, which no count holds: a run that skipped them read as all passed
- `openl_get_test_results` - Read the results of the run as Markdown tables, waiting internally through Studio's `202 {"status":"notReady"}` responses until it finishes: a line of the counts and the time of the run, a table of the test tables with their tests and failures, and, under a line naming each test table, a table of its tests, one row per test with its inputs once and its failures: each failed assertion with its expected and actual value, a value of over 500 characters cut, named by its field too when another assertion of the test has the same description, and each error; an input with inner structure is named by its type and key (Studio's `lazyValues`). `failuresOnly`, true by default, lists only the failed tests, at most 5 per test table, and names how many a test table leaves out; `false` lists every test, a passed one in a row of its own. `summary: true` answers the line of counts alone; `tableId` reads the tests of one test table, which the server pages by `offset` and `limit`, and `caseId` with it one test with its inputs as JSON without indentation and its assertions with their expected and actual values, each whole up to half the response limit and otherwise cut in their structure with the cuts named. A page is cut to the 25K-character limit by whole test tables, or by whole tests of one test table, and its first lines name the offset of the next page. One tool reads all three views of Studio's `/tests/summary`, and one test from `/tests/summary/{tableId}/cases/{caseId}`, so their shared options are described once
- `openl_list_project_modules` - List declared project modules, including path patterns and their matched modules, a page at a time (`offset`/`limit`)
- `openl_get_module_dependencies` - Get the dependencies among the modules of a project and of the projects it depends on, as text with a line for each module: `Quotes/Main (rules/Main.xlsx) uses: Rates/Zone by "Rates/Z*" [rules/Main.xlsx Env!C5]; used by: Quotes/Helper`. Every dependency names the file and the cell of its Environment table. Cycles come first. A name that finds no module has the mark `NOT FOUND` or `AMBIGUOUS`, and a project that is closed or does not exist `NOT OPEN`. The answer does not contain a module that only a formula names. `level: projects` leaves the modules out. `module` reads its neighborhood, one level deep unless `depth` asks for more. `used by` then names only the modules of the neighborhood, and the answer says so. A list of a line holds 50 names at most, and the graph around the module has a line for each of the rest. The graph contains the project and the projects it depends on. Studio does not know the projects that use it. The second line is a link for the user to the same graph, `Open in OpenL Studio: …/projects/{projectId}/graph` (`graph-links.ts`). The link has the `module` or `level=projects` of the request. The complete JSON is the answer of `GET /projects/{projectId}/modules/graph`, which the tool reads
- `openl_list_module_sheets` - List worksheets in a project module, a page at a time (`offset`/`limit`)

### Project Branch/Merge/Deletion Tools (9, BETA)

Studio keeps merge conflict state for the client (its credential). After a merge returns
`status: "conflicts"`, inspect it through the same MCP server instance and present
the evidence to the user: the conflicted files, their versions, for a text file the
conflicting lines, and for a workbook the conflicting tables and the link that compares your version with theirs in
OpenL Studio, reading the cells of a table only when the user asks for that table. The user
decides how each conflict is resolved, in Studio or by telling the agent; choosing
`OURS` or `THEIRS` can discard valid work, so never choose a side or type lines or
a value the user did not decide or approve. `openl_resolve_merge_conflicts` then
resolves every conflicted file as decided and completes the merge, merging a text
file line by line and a workbook table by table and cell by cell as the **Merge line
by line** and **Merge table by table** windows of Studio do. Use the cancel tool only
to clear pending MCP session state, and stop a merge still running, after the user takes over or the merge is abandoned.
`receive` merges the other branch into the project's current branch; `send` merges
the current branch into the other branch.

- `openl_list_project_branches` - List branches with base/protected flags: `scope: "project"` (default) returns branches that hold the project for switching/deletion; `scope: "repository"` returns every repository branch for merge-target discovery, including branches that do not hold the project yet. The base branch leads, then the protected ones; `name` filters by a fragment, and `limit` and `offset` page the list, which counts hundreds of branches in a shared repository
- `openl_check_project_merge` - Check merge direction, branch relationship, permissions, and blockers without changing Git; `mergeable`/`canMerge` permits an attempt; `scope` tells what the merge would bring in: every project the source branch changed, the files both branches changed, and `conflicts`, those of them that may conflict, estimated without merging
- `openl_merge_project_branches` - Recheck and attempt the merge, where conflicts are first discovered; Studio runs the merge in the background and the tool waits until it ends; the merge brings in every project the source branch changed, which `summary` of a success lists with their files; creates session-bound conflict state when needed. `summary.after` is the new revision of the project on the target branch
- `openl_get_merge_conflicts` - Get grouped conflicted paths, which versions hold each file and whether it is UTF-8 text (`fileAvailability`), BASE/OURS/THEIRS revisions, the default message, and `compareUrls`: for each conflicted workbook, by its path in the conflicts, the link of the Compare window to the OURS revision against the THEIRS one with the file opened (`base` the OURS commit, `revision` the THEIRS commit, `yours=earlier`), which shows your and their version against the revision both were made from, with `change=added` for a workbook the base does not hold and `change=deleted` for one their version does not hold (`fileAvailability`), as the window compares both from the base and otherwise reads the missing version. The window compares the commits, so the user's browser opens it, which does not see the conflicts Studio keeps for the credential of this client. A workbook is linked through the project its group names by `projectId`, which Studio answers for every group of a project, the project asked about or another one the merge brought in: before Studio named it, the server searched the projects by name and folder, a page after another. A file of no project and a file outside the folder of its project have no link, and an answer without a linked workbook has no `compareUrls`
- `openl_read_merge_conflict` - Read a conflicted file of the pending merge, one tool for the three readers it was, 1.8k definition tokens for one question: an Excel file that your, the base and their version all hold as Studio merges it table by table (a workbook both branches added has no base version and is resolved whole, with a strategy): without `table`, the sheets either branch changed and the conflicting tables, counted in `conflictingTables`, each with one `range` when every version holds it at one place (else `ranges` by version), and a table with `byCells: true` counting its conflicting cells in `conflictCells`, whose values the read of the table names: listed for every table, they made an overview of a workbook of many conflicting tables as large as the tables; the conflicting tables and the sheets of none, numbered together from 0 in the order of the sheets, are read from `fromConflict`, and an overview over the size limit holds the leading ones and continues with `fromConflict` — a save on one branch that touches 200 sheets lists them all; with `table`, only the conflicting or changed cells of that table, without formatting, its header and the rows naming its columns told once in `header`, the rows of its properties left out, each line of the titles as many rows as its cells merged down span (the titles of a lookup whose conditions take three rows), none of a rule table written the other way round, whose rules are its columns and whose cells name no row, in the shape of the rows `openl_get_table` finds — four versions of every changed row, the header repeated in each, made the read of a 22-column test table of 14 conflicting cells 8,400 characters, four times the cells: a table merged cell by cell (`byCells: true`) gives the range and `totalRows` of the merged table, `formattingChanged` naming the versions that changed the formatting, in `mergedByItself` the count of the cells of the first 200 rows, which alone Studio sends, that the merge takes by itself from the one branch that changed them, and in `changedAlone` at most how many of them each branch changed, which a side taken for the whole table loses — a branch that inserted or deleted rows or columns counts every cell of the lines it changed, unchanged ones among them, and in `conflicts`, from `fromConflict` and cut by whole cells over the size limit (a cell too large for an answer alone comes shortened, with the next `fromConflict`, and its whole value is read by `side` or seen through the `compareUrls` link), each conflicting cell (row and column in the merged table, from 0) with `key`, what names its row as `openl_repository_project_revision_changes` names it (`row Dog / Basic`; none for a cell of the header and of the rows naming the columns, `row property lob` for one of the properties, whose rows are left out when the rows naming the columns are found, the kind of the table taken from the header the version holds), and what your and their version hold, `ourCell` and `theirCell` only where a version moved it — a cell past the first 200 rows has no `key`; and `base`, what the base holds, where all three versions have one size: Studio then names the conflicting cells at the same places of each version, in one order, which tells the cell of the base a conflict stands for, while the merged cell holds the base only in the parts of the cell both branches changed and your version in the others, so it tells no base; a table a version takes whole gives the range and `totalRows` of every version, `listedCells`, the count of the cells the versions list, and in `cells`, one list from `fromConflict`, cut by whole cells over the size limit, each cell with its `version`, its `key` and what it holds: first the cells both branches changed differently, marked `conflict`, which Studio names at the same places of all three versions when they have one size, each in your, the base and their version one after another, so the base value stands beside yours and theirs on one page, then the other cells your and their version changed against the base — a list of addresses per version, sent with every page, outgrew the answer before a cell did; your and their version name in `notListed` what their cells leave out, which the user sees by the `compareUrls` link: every cell when the base has no such table, or the version changed both the rows and the columns of the table, or the columns of a table wider than 200 columns, which Studio lists no cell of; the rows or the columns the version deleted, which hold no cell; and the cells past the first 200 rows, which Studio sends and compares alone — a version that only deleted rows read as unchanged; a UTF-8 text file that your and their version hold as Studio merges it line by line: the parts of the file in order, the lines the merge took by itself (a run of more than 8 lines as its first and last 3, `head` and `tail`, with `omittedLines` between) and each conflict, numbered from 0, with every line your, the base and their version have in its place; an answer over the size limit holds the leading blocks and continues with `fromConflict`; with `side`, one BASE/OURS/THEIRS version whole, also named in small letters as the decisions of a resolution name it: a text of up to 5,000 bytes inline, any other version by a download link; a version `fileAvailability` marks `false`, such as the base of a file both branches added, does not hold the file and is refused. `side` takes neither `table` nor `fromConflict`
- `openl_resolve_merge_conflicts` - Resolve every conflicted file of the pending conflict as the user decided and complete the merge: a strategy (`OURS`, `THEIRS`, `BASE`) per file — a version `fileAvailability` marks `false` deletes the file —, text `conflicts` — one decision per conflict of `openl_read_merge_conflict`, in their order: a version (`{side}` of `ours`, `theirs`, `base`), both versions whole (`ours-theirs`, `theirs-ours`) or lines written in its place (`{lines}`), put in the line breaks of the file — or workbook `decisions` — a table or a sheet taken whole (`{id, side}`, losing the cells only the other branch changed), or a table merged cell by cell (`{id, cells}`: the version of the table and of single cells, and typed values read as Excel reads typing); the tool merges each text file and each workbook as decided, eight files at a time, and sends it as the `CUSTOM` file, and refuses a call that leaves a conflicted file out, that resolves a file twice, or that merges a file into nothing, which Studio cannot store
- `openl_cancel_merge_conflicts` - Clear the pending conflict session, and stop a merge Studio still runs, without modifying files or branches
- `openl_delete_project` - Delete a project after exact current-name confirmation, on its current branch only, which it answers as `deletedOnBranch`: another branch that holds the project keeps it
- `openl_delete_project_branch` - Delete a non-base branch after a safe-delete preflight against the repository base, run while the project is on the branch or on the base branch; unmerged commits, unsaved changes, or unverifiable divergence require explicit data-loss confirmation, while a protected branch takes `force`, its one confirmation; the refusal of unmerged commits lists the newest 10 revisions of the project on the branch that the base branch does not hold among its newest 100, from the history of both branches, for the user to decide on

### Rules/Tables Tools (10)
- `openl_list_tables` - List project tables by name, a line per kind, `Rules: AgeFactor, StateFactor (ID, state=CA)`, the tables a service of the project exposes as its API on a line of their own for each kind, `Rules, API: Premium`, and `exposed: true` listing these entry points alone, each on a line of its own under its kind with what it returns and takes and its `description` property cut to 200 characters, `- Double Premium(Policy policy) — The premium of a policy`: agents guessed the entry point by its name or read `rules.xml`, and read the candidates table by table for their signatures, under a line naming the module, which many tables share, with pagination: the table tools take a name, so a table is named by its id too only where another table has its name or Studio tells versions of it, with the dimension properties its versions on the page differ in (a Markdown row repeated the id and the kind of every table: 7.5k tokens for 200 tables, 2.6k as names); `executeTool` looks a `tableId` without the shape of an id (16 characters of Crockford's Base32) up by name before the call, and refuses a name of several tables with their ids. `ListPage` takes `render` to write a group of items otherwise than as a Markdown table; the first line names the offset of the next page while more follow. Filters: `kind`, `name`, `propertyFilter` (the property values to keep, `properties` as it was named, which agents read as the properties to show and gave a list of names), `module`, `header` (the text of the header line) and `text` (the text of any cell, the only search that reads workbook cells), with `scope` `module`/`project`/`all` and `sort` `name`/`position`. Studio names no project for a table of the project the caller named; one of a dependency, which `scope: all` finds, names its project The `API` line comes from `exposed` of a table in the list of Studio. Studio decides `exposed` as OpenL Rule Services do, by the `exposed-methods` of `rules.xml` and the deprecated `method-filter` of the modules. Without these filters, a project exposes every rule and every Data table. No project exposes a Test, Run or Datatype table. A table with the `id` property counts by its name and by its id. A project exposes no table while OpenL cannot read a filter. Studio does not read a service class or an annotation template of `rules-deploy.xml`.
- `openl_get_table` - Read a table, whatever its type, in the one shape the table tools read and write (`table-grid.ts`): `rows` of plain values, one per column — a scalar, a one-dimensional array of scalars, or null for an empty cell or one a merged cell covers, a row ending at its last value — `merges` as `[row, column, rowspan, colspan]` (a write takes it named too, as the merge action of `openl_edit_table` names it, and publishes only the first), `formulas` as `[row, column, "=B2*C2"]` beside the values they compute, `notes` (Excel notes) and, with `styles=true`, `styles`, each by the position of its cell. A position counts from 0 in the whole table, also in a slice, and is the one `openl_edit_table` takes; row 0, column 0 is the first cell of `pos`. Studio's matrix of cell objects spent most of a read on wrapping each value, and a merged header of a wide test table on 102 `{"covered":true}`: the same table now reads in about half the tokens. `offset`/`limit` read a large table in row slices of exactly those rows (a merged cell the edge of a slice cuts keeps its value in the first row of the slice, and `merges` names its whole area). Without `limit` a table of up to 100 rows is read whole and a larger one answers its first 50 rows, `window` naming where the others start: agents read a 919-row lookup whole only to copy its layout, 13.9k tokens a read. `find` reads only the rows it finds and the header rows, `rows` then an object keyed by the position of each row, which `merges`, `formulas` and the edit tools name too, and rows found past the response limit cut by whole rows: the key of one row of a 919-row lookup without three pages of reads. A text finds the rows with a cell containing it, case-insensitive (a number by its digits); an object finds the rows by whole values of the columns it names by title, `{"Gender": "Female", "Age": ["25 - 29", "30 - 34"]}`: every column must match, a list by any of its values, an array in a cell by any of its elements or by the whole list, so one call checks a list of keys. The titles are those of `titleRowsOf` (`file-compare.ts`), the last row that holds the name first; a column no row names is refused with the titles the table has, and so is a column of a table without titles, such as a rule or a data table written the other way round, and columns in a string that is no JSON, which as a text would find nothing. A merged cell is found in every row it covers, and its value, formula and note are in the first of the rows found, as in a slice, and `openl_edit_table` takes that value back for the covered cell: a key merged over 18 rows was found in the first of them only, which an agent took for the only one. Every other answer states its rows in `window` next to `data`: `offset`, `rows`, `totalRows`, `complete` (whether it holds every row) and `next_offset` while rows remain. The answer carries the table's `version`, which the edit tools take back
- `openl_update_table` - Replace a whole table with `rows`, `merges` and `formulas` as `openl_get_table` answered them, changed, and the `version` of the read, sent in `If-Match`, so Studio refuses the write when the table changed since. Before writing it reads one live row and refuses fewer rows than the table has, so a slice cannot delete the rows it left out; remove rows with the `delete_rows` action of `openl_edit_table`, and change properties with `openl_set_table_properties`. A row may end before the last column (the cells left out are written empty); notes and styles are kept, as Studio keeps them
- `openl_create_project_table` - Create a table named `name` from `rows`, `merges` and `formulas` in an existing `module`, or pass `modulePath` (an `.xlsx` project-relative path) to create a new module; cell formatting is unsupported by Studio write APIs
- `openl_delete_table` - Delete an entire table (to remove a row/column WITHIN a table, use `openl_edit_table` below); the required `version` is sent in `If-Match`
- `openl_run_table` - Execute a regular (non-Test) table with JSON input and wait for its result, treating Studio's `202 {"status":"notReady"}` result response as still running; provide parameters by name, directly or under `params`, or in order, under `params` or as a top-level array, any of them also as a JSON string; for a method whose only parameter is an array, a top-level array is that parameter's value. `withSchema: true`, with `inputJson: {}` when no input is known yet, answers the JSON Schema of each parameter: its fields and the values each vocabulary allows, to build an input from. `timeoutMs` bounds the complete start-and-result workflow (default 2 minutes), and cancellation, timeout, or any other failed workflow clears the pending Studio run. Studio keeps only one run per client, so concurrent calls through the same MCP session are rejected rather than allowed to replace each other's result
- `openl_get_table_dependencies` - Get the executable and datatype dependency graph: omit `tableId` for a whole-project/module view with optional `layer` (`executable`/`datatype`/`all`), or provide it for a table's dependency/dependent neighborhood, one level deep unless `depth` asks for more: unbounded, it reached most of a large project. The answer is the adjacency list as text, a table a line, `Rate (Rules, ID) calls: Base; called by: Premium`: each table names its id once and the tables it calls and that call it by name, which the table tools take, or by id where the graph holds several of the name; a version adds its `dimensions`, a datatype its parent and fields, a vocabulary its bounded value preview. The JSON of a 123-table graph was 15k tokens, as lines 4.8k; lines are cut by whole tables to the size of an answer. Where a table is, its module and its signature are left to `openl_get_table`: they made most of a graph of a large project
- `openl_list_table_property_definitions` - List properties allowed in a table context, the business properties the project declares in its folder `business-properties` included, with types and enum values, a page at a time (`offset`/`limit`)
- `openl_set_table_properties` - Add, change or remove properties of a table, such as `description` or `effectiveDate`, without sending its cells, as **Edit the properties** of Table Details writes them (`PATCH …/tables/{tableId}/properties`): `properties` maps a name to its value, a text as Table Details shows it, a date as `2027-01-01`, a number or a flag, which go as their text, or a list for a property of several values, which goes as its values separated by commas, a comma inside a value escaped as `\,`; `null` or `''` removes the property. Only the properties named change: every other property and every cell stays. A table narrower than three columns is widened by stretching the last cell of each row over the new column, so no empty column appears beside its values, and with **Format tables on save** on the table is formatted as after any other edit. Studio refuses a property the kind of table does not take, one it records itself, such as `modifiedBy`, and `version`, and writes nothing. The `version` is sent in `If-Match`, so a write over a table changed since it was read is refused. It answers as an edit does: the `tableId` after the write, which a write of the `id` property changes, with `previousTableId`, and the new `version`. Writing a property as cells cost an agent an empty column beside the formulas of a two-column Spreadsheet, or a read and write of every cell of the table
- `openl_copy_table` - Copy a table server-side inside the project while preserving formatting, merged cells, comments, and structure. Without `sheetName` a copy into the module of its source lands on the source table's sheet, as the Copy dialog of Studio offers, so a new version stands beside the one it was copied from; a copy into another module lands on a sheet named after it

### Raw Table-Source Edit Tool (1)
In-place edits to a table's raw source (any table type), one tool for every edit Studio takes at
`POST /projects/{projectId}/tables/{tableId}/actions`. `actions` makes several edits as one change at
`…/actions/batch`: in order, each on the table as the previous one left it, the table written and compiled once, and
nothing written when one is refused — three edits of a lookup take one call instead of three calls, three version
hand-offs and three compilations. The `action` names the edit, and each action takes only its
own arguments — one it needs and left out, or one it does not take, is refused before Studio is called. One tool
instead of one per edit keeps the rules the edits share in one description, which every agent loads in every session.

- `openl_edit_table` - `append_rows` / `append_columns` add the lines of `cells` at the end; `insert_rows` /
  `insert_columns` add them at `position` 1..; `delete_rows` / `delete_columns` remove `count` (default 1) from
  `position` 1.. (the header row and the label column 0 stay); `update_row` / `update_column` overwrite the line at
  `position` with the one line of `cells`; `update_cell` sets the cell at (`row`, `column`) to `value` (null clears
  it), or with `formula` instead to an Excel formula; `update_range` overwrites more than one cell from (`row`, `column`); `merge` merges `rowspan`×`colspan`
  cells from (`row`, `column`), `unmerge` splits the merged cell covering it

Positions are 0-based in the whole table, as `openl_get_table` gives them (row 0 is the header, column 0 the leading
labels). `cells` is always a list of lines (rows for row actions and a range, columns for column actions), each a
non-empty list of values as the `rows` of `openl_get_table` hold them: null for an empty cell or a position an
existing merged cell covers, which stays covered; the value of the merged cell in its place, as a slice or a `find`
answers it, keeps it covered too. That value is the one the edits before in the call, and the edit itself, leave
there: another one goes to Studio, which refuses it, and is never dropped. The handler marks such a cell covered from
the rows the edits overwrite as read, up to the first edit that moves or merges cells; after it a null goes as an empty cell, which Studio takes as covered under a
merged cell, so a `merge` and an update of the cells it covers go in one call. `update_row`, `update_column` and
`update_range` keep every merged cell of what they overwrite, as Studio keeps it for values sent without their spans:
a merged condition keeps the rules it groups, and a value merged across columns keeps answering for each of them; only
`unmerge` splits one (EPBDS-17062). A value starting with `=` is an OpenL formula, written as text;
`update_cell` writes an Excel `formula`, such as `=B2*C2`, instead of a value, and Studio refuses the two together.
Writable values use the same round-trip contract as full-table writes:
string/number/boolean/null scalars or one-dimensional arrays of those scalars. Arrays must be non-empty; `[null]`,
nested arrays, objects, and string elements surrounded by characters Studio trims (whitespace or ISO controls) are
rejected. An edit Studio refuses with 412, as the table changed since it was read, is answered with the version the table has now and what the cells the edit names hold now (`changedSince`), until an edit of a batch moves cells, so the agent repeats it without reading the table again; when those cells are not all the edit changes — an insert, a deletion, a column, or more than 20 cells — the answer asks the agent to read the table again first, as rows may have moved. The tool returns the table's CURRENT `tableId` (plus `previousTableId` when the edit renamed the table) and
its new `version`, and reads the table back to trigger a recompile; a table that does not compile after the edit is
answered with `compiles: false` and the `errors` of its compilation, each led by the A1 cell it points to, and a note
how to undo the edit: the old values of the local history, or the deletion of a table just created or copied. The `version` — from `openl_get_table` or the
previous edit — is required and sent in `If-Match`: Studio refuses an edit of a table that changed since, in Excel,
on disk or through another client, and writes nothing.

### Project Files Tools (7, BETA)
Operate on ANY file in a project by exact project-relative path (not just Excel rule files). Writes/uploads/deletes/copies/moves land in the **working copy** of an opened project — commit them with `openl_save_project` — while Studio commits them at once to a closed project, and a project edited in place takes them in its files at once, with nothing to commit; a file write answers `committed: true` for a closed project. Use the optional `branch` to pin the project's branch (omit for `local`/non-branch repositories). No file content travels as base64: a text file of up to 5,000 bytes is read inline, and every other file goes by a **link** the agent runs `curl` with, so its bytes never enter the conversation ([MCP File Transfer Links](../../Docs/architecture/mcp-file-transfer.md)). Where Studio authenticates, the link is a transfer link of Studio — no credential in it, 15 minutes by default, an upload one used once; in single-user mode it is the address of the REST API. A link answer carries the URL, the expiry, the size when known, where the file lives in its repository (`repositoryId`, `repositoryPath`, `branch`) and a ready `curl` command.
- `openl_read_project_file` - Read a file: a text of up to 5,000 bytes — `text/*`, JSON, XML or YAML as Studio's `Content-Type` says — inline and verbatim, its byte order mark kept; a larger text, a text with bytes its charset does not decode, a binary file, or a folder as a ZIP archive, by a download link; optional `revision` reads the file at a commit, an answer then without a `version`. A path no file takes is refused with the hint that a folder path ends with `/`. The answer tells the file's current `version` — in a text block of its own beside an inline text, in the link JSON otherwise — which a replacement or a deletion of the file names back. A path that leads with the folder of the project, as `openl_list_projects` would show it, is refused with the path of the file within it
- `openl_write_project_file` - Create a TEXT file from UTF-8 `content`, `createFolders` (default true), writing nothing over a file already at the path; or replace a file by the `version` `openl_read_project_file` answered, sent in `If-Match`, so Studio writes nothing over a file changed since. A replacement of a text file whose lines end with CRLF by `content` whose lines end with LF writes CRLF, so a read and write back leaves the file unchanged; a file on disk goes by `openl_create_upload_link` instead
- `openl_create_upload_link` - A link that writes one file from disk into the working copy: the target (`path`, `createFolders`, `branch`, and the `version` of a file it replaces) and optionally the `size` and `sha256` Studio checks before it writes anything; it creates or replaces a file as `openl_write_project_file` does
- `openl_delete_project_file` - Delete a folder, or a file by the `version` `openl_read_project_file` answered, which it requires (auto-cleans dangling config references)
- `openl_search_project_files` - Search by glob `pattern`, `extensions`, `type`, or case-insensitive `content` substring; `scope` SUBTREE (default) or ANCESTORS; a `content` search looks in every folder unless `recursive: false`; a search `from` a folder without `recursive` lists that folder, each match with its size and date. Studio matches `content` in a file read as text, so the text of a workbook cell or a compressed ZIP entry is never found, and skips a file over 1 MB; locate binary files by path/extension and read them separately. The matches are a table of the fields asked for, and an ANCESTORS search answers each file it finds with its content. A SUBTREE `content` search counts, after the table, the workbooks it covers but cannot read, and points to `openl_list_tables` `text` for the text of their cells. An ANCESTORS search takes the exact name of a text file (`.md`, `.json`, `.yaml` and alike, up to 1 MB) as `pattern`, not a glob, and ignores `content`, `extensions` and `type`; its match carries its content up to 5,000 bytes, and `contentOmitted` beyond
- `openl_copy_project_file` - Copy a file within the project (no overwrite — destination collision returns 409)
- `openl_move_project_file` - Move or rename a file within the project

### Trace Tools (9, BETA)
An **interactive debugger** for rules: the rule runs on a server-side worker that
suspends at breakpoints and step points, and the tools inspect that live, suspended
execution. Studio keeps the debug session for the client — its Personal Access Token,
or the one user in single-user mode — so every call of the flow that comes with it
finds the session. One active session per user (a new start terminates the
previous); idle sessions are reaped after ~10 minutes.

- `openl_start_trace` - Start a debug session for a table (test case via `testRanges`, or `inputJson`; omit both to replay the remembered `inputJson` — test ranges are not remembered) and run to the first stop; optional initial `breakpoints`. Like `openl_step_trace` and `openl_resume_trace` it answers the stack as text lines, read after every step: `Status: suspended.`, a frame a line from the root, `#3 AreaFactor (decisionTable, ID) @2 at R4C0 completed in 0.3 ms` — `#N` the `frameIndex` the frame tools take, `@N` the execution a `<name>@N` breakpoint stops at, left out for the first — the profile, the call-tree root with the `uri` and `instance` `openl_expand_trace_tree` takes, then the steps of the frames listing them and of the root, a step a line with its value, the only lines a cut to the size of an answer leaves out. A frame names no `uri`, 45 tokens a frame, since Studio takes a breakpoint by the name of its table: the JSON of a stack of 7 frames was 1,190 tokens, as lines 350. With `profiling: true` + `stopAtEntry: false` it returns a constant-size `profile` overview (see below)
- `openl_step_trace` - Step the current frame. `out` (run the frame to its exit so its result is inspectable) + breakpoints is the main move for declarative rules; `into`/`over` are advanced (imperative TBasic/loops). Returns the stack as text (steps for the active frame only); `withValues: true` bundles the active frame's variables on a `Values of #N:` line of JSON so you don't need a separate inspect; every step of the frame is then listed once, in the frame, with its value and its cell
- `openl_resume_trace` - Run to the next breakpoint / exception / completion (further than `step out`, which stops at the current frame's exit), waiting inside the call; after a timeout, `attach: true` keeps waiting without resuming again, which would run past a stop reached meanwhile
- `openl_inspect_trace_frame` - Freeze one stack frame: parameters, context (without the fields the run left unset, a dozen nulls otherwise, and without its schema, which lists every country and currency even with `full`), result, sub-step values; for decision tables `decision` (which rule fired, how each condition evaluated) and `ruleNames`, or `ruleCount` for a table of more than 50 rules unless `full`, and for a table naming none of its rules, which are `R1` to `R<ruleCount>`: the 919 names of a lookup were 8k tokens of a full frame; optional A1-keyed cell `highlights` + raw grid. Filter steps with `onlyExecutedSteps` / `excludeStepValues` (e.g. `[1]`) to surface an outlier among neutral factors
- `openl_set_trace_breakpoints` - Read the active breakpoint keys and available targets, their names listed under their kind, which each of hundreds of targets repeated, and `name` filtering them; `breakpoints`, named as for `openl_start_trace`, replaces the whole set and answers it alone, the targets read before a set is made. Key forms: `<name>`, `<name>#R{r}C{c}`, `<name>#rule` (any rule fires), `<name>#<ruleName>` (specific rule), each with a `uri` of the call tree or of a watch series in place of the name to stop at that one version, as Studio matches a key by the name or by the uri of the table. Append `@N` to any key to break only on the table's N-th execution (0-based) — e.g. `Premium#R48C0@3`; without it a cell breakpoint hits every pass of a table that runs many times. `N` matches the `@N` of a frame and a watch series' `instance`
- `openl_get_trace_value` - Expand a lazy value (`lazy: true` + `parameterId`) from openl_inspect_trace_frame, openl_step_trace with `withValues` or openl_watch_trace_cells; returns name/description/value only — `withSchema: true` adds the value's (large) JSON Schema
- `openl_expand_trace_tree` - Load one level of a **profiling** run's executed call tree on demand — it comes back lazy, so each step carries a `childrenTotal` count instead of nested `children`. Expand a step whose `childrenTotal` > 0 by its node (`uri` + `instance`) and step `ref`; returns `{ children, total }` where each child is itself shallow (expand again). Page a loop's many sub-calls with `offset`/`limit` (the reply flags `hasMore`/`nextOffset`). A blank `step` is refused, and a step answering no sub-calls comes with a note that it made none or the node has no such step. Start from the `tree` root (`includeTree: true`)
- `openl_watch_trace_cells` - Watch **scalar** cells (a single number/string factor, e.g. `['$VehiclePriceFactor']`) across a whole run and return one series per cell with its value at every execution of its table — "show me this factor across all coverages" without dumping frames; spot the outlier, then jump straight to that pass with a `<point.ref>@<point.instance>` breakpoint + replay. Do NOT watch a cell whose value is a big aggregate object (a whole spreadsheet result like `$RateCardPremium`) — it makes every point huge; drill into an aggregate with a breakpoint + inspect instead. Captures cells inside lazy result branches too. Each point's value is a ParameterValue (lazy when large — expand with `openl_get_trace_value`); value JSON Schemas are omitted unless `withSchema: true`. It starts a new session, ending the current one, clears the breakpoints before the run and the watches after it, also after a run that fails, and tells a cell name the run never computed and a run that stopped before its end. A series lists its first 100 points and is marked `truncated` when its `total` counts more (reach a later execution with a `<ref>@N` breakpoint); a `note` tells when the run reached its capture limit, after which the totals count only what it captured
- `openl_stop_trace` - Terminate the session (idempotent; breakpoints survive); answers that it `stopped`

A traced value leaves out `lazy: false` and a `name` its step or watch series already tells; the variables of a frame
leave out a runtime context with no field set and an empty `errors`, and a watch point names no 1-based `label` beside
its `instance`. A stack lists its frames from the root to the active one, the last, and only the active frame lists its steps,
of a decision table only the rules that fired or ran (`openl_inspect_trace_frame` names them all). A
frame names its `depth` only when it differs from `index` + 1, its `completed` and `error` flags only when true, its
`location` only when no listed current step repeats it, and its `dispatch` only when it had more than one candidate;
the stack names no session id, which no tool takes.

Lifecycle (status values are lowercase): `running ⇄ suspended → completed | error | terminated`.
Stepping and inspection are valid only while `suspended`; on a terminal status read the
final state (structured `error`, profiling `profile`/`tree`) from the stack that the last
start/step/resume call already returned.

Cheapest whole-run overview: `openl_start_trace` with `profiling: true`,
`stopAtEntry: false` and `breakpoints: []` (left out, the set of the session stays) completes in one call and returns `profile` —
a **constant-size** overview: the top-N slowest tables (`hotspots` with
`selfMillis`/`totalMillis`/`count`) plus `nodeCount`/`distinctTables`/`totalMillis`.
It stays small regardless of project size (the call `tree` is omitted by default;
`profileTop` tunes the hotspot count). The `hotspots[].count` counts every table
call, and the call tree keeps every call too, however large the run.
For a profiling overview always pass `inputJson`/`testRanges` with `profiling: true`
and `stopAtEntry: false` **explicitly** — don't rely on replay (omitting the input):
a replay only reproduces the compact profile if the remembered run was itself a
profiling run, otherwise it can return a much larger stack that overflows the limit.
Find the hot or unexpected table in `hotspots`, then restart with a breakpoint on it
(the input is remembered) and inspect live for values. To browse a branch's call
structure, set `includeTree: true` for the **one-level** `tree` root (its steps carry
a `childrenTotal` count, not nested children — a huge run is no longer returned whole)
and walk it level by level with `openl_expand_trace_tree`.

### Deployment (3)
- `openl_list_deploy_repositories` - List deployment repositories
- `openl_list_deployments` - List active deployments, each with the `id` a redeploy takes, of every production repository or of the one `repository` names by its id or name, in any case; the revisions of their projects come only with the `project` filter
- `openl_deploy_project` - Deploy to production: a new deployment by `deploymentName` and `repository` (the id or the name of the repository, in any case), or the project again to the deployment `deploymentId` names, as a newer version or a rollback. The deployment holds the libraries rules.xml names by Maven coordinates; `dependencySource: 'MAVEN'` takes a dependency project both a design repository and the Maven repository have from Maven

### Diagnostics (1)
- `openl_get_server_info` - Report the OpenL Studio the server works with, as Markdown: `Server: OpenL Studio <version>` and `URL: <address>` — the address its users open, restored from the `X-Forwarded-*` headers or the first `Forwarded` element of the request, its `Host` otherwise, with the context path of Studio. `full: true` adds the build number, the start and the current time, OS, architecture, Java, CPUs and their load, threads, and the memory of the machine and of the JVM, from `/rest/public/info/build.json` and `/rest/public/info/sys.json`. The path of a document `openl_get_guides` names is relative to that address

## Skills

The server serves the OpenL skills of `skills/` through the MCP skills extension (SEP-2640,
`io.modelcontextprotocol/skills`, declared with `directoryRead`), and through the guide tools as `skill/<skill>`,
which every client calls:

- `planning` — the entry point for building, changing, or fixing anything in a project
- `branching` — task branches, sync with the base, conflicts, merge, hotfixes, cleanup
- `testing` — test rows, running the tests on the saved revision, or on the working copy when the user asks to
  verify their unsaved changes, diagnosing failures
- `versioning` — table versions by date, LOB, state or currency, and their tests
- `trace-investigation` — the root cause of an unexpected rule result over the trace tools, even for a question
  alone; a value a recent revision changed is checked against the value before it
- `change-log-and-reapply` — a log of the changes of a feature, and reapplying the missing ones
- `project-guidance` — what a project's `AGENTS.md` holds, creating it when the project has none and keeping it
  current after every change; the guidance item of each `planning` plan

Every file of a skill is a resource `skill://<skill>/<path>`: read `skill://<skill>/SKILL.md` with `resources/read`
and resolve its relative links against the folder of that `SKILL.md`. `skills/list` answers every skill — its
frontmatter as JSON and every file with its SHA-256 digest and size — and `skills/get` one skill by the URI of its
`SKILL.md`; an unknown URI is `-32602`. `resources/directory/read` lists the files of a folder of a skill.

Not every client supports the extension or reads MCP resources, so `openl_list_guides` and `openl_get_guides` serve
the same files: `skill/<skill>` is its `SKILL.md`, `skill/<skill>/<path>` another file, which a relative link of the
skill names under the id of the skill. The server instructions list the skills by these ids with the one-line
`metadata.summary` of their frontmatter, name `openl_get_guides` as the tool that reads them, and say they are no
skills of the client: a client with skills of its own otherwise calls its skill tool by the name of an OpenL skill and
fails, as 15 of 29 runs of an eval did with a wording that left the tool unnamed. The instructions stay within 4,000
bytes, which a test checks: Claude Code cuts them after about 4 KB, and with the full descriptions of the skills
(6,188 characters) the agent never saw the last four skills.

## Local projects (repository: local)

Projects with `repository: 'local'` are stored on disk without Git; **OPENED/EDITING status is not checked or required** for them — local projects are always considered editable.

**For local, these work:**
- `openl_list_projects` (call without repository filter, follow pagination to completion, then filter by `repository: "local"` in the response; the `repository: "local"` filter may fail because the "local" repository is often not returned by `openl_list_repositories`), `openl_get_project`;
- Table tools: `openl_list_tables`, `openl_get_table`, `openl_update_table`, `openl_create_project_table`, `openl_copy_table`, `openl_delete_table`, `openl_set_table_properties`, dependency/property discovery, and the raw table-source edits of `openl_edit_table`;
- Module/sheet discovery and regular table execution: `openl_list_project_modules`, `openl_get_module_dependencies`, `openl_list_module_sheets`, `openl_run_table`;
- Project deletion: `openl_delete_project` after exact project-name confirmation;
- Test execution and results: `openl_run_project_tests`, `openl_get_test_results` (the project is not opened before running tests for local).

**For local, do not use:**
- `openl_open_project`, `openl_save_project`, `openl_close_project` (no commits or status changes);
- Git tools: `openl_list_branches`, `openl_create_project_branch`, `openl_repository_project_revisions`,
  `openl_repository_project_revision_changes`;
- Project branch/merge tools: `openl_list_project_branches`, `openl_check_project_merge`, `openl_merge_project_branches`, merge-conflict inspection and resolution, conflict-session cancellation, and `openl_delete_project_branch`;
- `openl_list_project_local_changes`, `openl_restore_project_local_change` (require an opened project; local projects cannot be opened).

Deployment (`openl_deploy_project`) for projects with `repository: 'local'` is typically not used via the studio.

## Projects edited in place

In single-user mode with a design repository on the file system (`repo-file`), as a developer runs OpenL Studio on
their machine, every project of the repository is edited where the folder keeps it: it is always open, never modified,
and every edit is written straight into its files. `openl_get_project` tells such a project by its `capabilities`:
`canOpen`, `canSave` and `canClose` are left out, and so is `canManageBranches`, as the folder has no branches.

- Edit its tables and files right away, without `openl_open_project`.
- Do not call `openl_save_project` or `openl_close_project`, nor the branch and merge tools: there is nothing to save,
  the project is never closed, and the folder has no branches.
- What another program, such as Excel or an IDE, writes into the files is part of the project; the tools that work
  with what OpenL Studio compiled compile it again by themselves, and a write based on an outdated read is refused.
- The project-file tools say the change is in the files already instead of asking for a commit.
- A table edit refused because a workbook changed outside OpenL Studio needs no refresh call: read the table again
  with `openl_get_table` and repeat the edit on what it holds now.

## Authentication

Authentication is optional — an OpenL Studio in single-user mode accepts
unauthenticated requests. Otherwise OpenL Studio checks a request to `/mcp` as it checks
a REST call: the client sends a Personal Access Token (PAT) of its user as
`Authorization: Token <PAT>`, or in the oauth2 mode an access token of the identity
provider as `Bearer`, and the server calls Studio with the same header; the server holds
no token of its own. Without one, requests are
anonymous (single-user Studio).

## MCP transports

- The server speaks the Streamable HTTP transport at `/mcp`: the modern `2026-07-28` protocol, and the sessionful protocol of legacy 2025 clients.
- `McpProxyServlet` of OpenL Studio passes each request on to the server once the security of Studio has checked it, and tells the server where to call Studio in the `OpenL-Base-Url` header and the address of Studio the client opened in the `OpenL-Public-Url` header.
- Browser origins are a matter of OpenL Studio: its `cors.allowed.*` settings answer `/mcp` as `/rest`, and `cors.exposed.headers` exposes `Mcp-Session-Id` to an allowed origin for legacy clients. The server checks no `Origin`.
- Every legacy MCP session owns a distinct `OpenLClient`. Never reuse a client across MCP sessions. Each request of a
  session names the address its client calls from now (`OpenLClient.callsFrom`), as it may go on from another one,
  and the `Authorization` header its calls carry (`OpenLClient.callsWith`), as a client renews an expiring access
  token.
- Most legacy clients never close their session, so opening a session closes the others no request has used for
  `LEGACY_SESSION_IDLE_MS`, the 30-minute HTTP session timeout of Studio. A session with a request in progress, its
  stream of server messages included, is in use.
- Modern HTTP is stateless and constructs a fresh Studio client per request. Studio keeps the state of multi-call workflows (interactive trace, test results, and merge-conflict inspection) for the Personal Access Token a request carries, and for the one user in single-user mode, so they work over modern HTTP.

## Response formatting

- A write answers what is new — ids, versions, revisions — and no `success` flag, as a failure is an error. A table
  edit, creation or copy answers the `tableId` and `version` of the table (with `previousTableId` after a rename, and
  `compiles: false` with its `errors`), and a table deletion the id it deleted. A file write answers its `action`, the
  new `version` of the file — the SHA-256 of its content, as Studio takes it — and whether it was `committed`; a file
  copy, move or deletion the path it made or removed. A project open answers that it `opened`, or that it was
  `alreadyOpen`; a save whether it `saved` — false with nothing to save — and, when `closeAfterSave` asked for it, that
  it `closed`; a close that it `closed`, with `saved` or `discarded`; a local-change restore the `historyId` it
  `restored` and the one that undoes it, `undo`; a merge-conflict cancellation that it `cancelled`; a project creation
  or copy its `projectId`, `branch` and `revision`; a branch creation and a deploy the branch `created`, the deployment
  `deployed` or `redeployed`. A merge answers its `summary`, or the conflicts with a one-line `nextAction`; a branch
  deletion the branch, its divergence, its base branch and any risk it accepted.
- A cell of a conflicted workbook is named by its A1 address in `cell`, and a conflicting cell of a table merged cell
  by cell by its row and column in the merged table too, which a decision takes; it names `ourCell` and `theirCell`
  only where a version moved it.

- Lists and test results are Markdown tables (`markdown-list.ts`): a line counting the items and naming the offset of the next page, then one row per item. A table names each field once, in its header, where a JSON list repeats every name in every item: a page of tables, projects or test results reads in a third of the tokens or less, and a page holds three times the rows before the limit cuts it.
- An answer of data is JSON without indentation; a guide, the AGENTS.md guidance, the text of a file and the server info are answered as the text they are. No tool takes a `response_format`: each answers in the one form an agent reads best.
- No tool carries file bytes as base64 or as an embedded resource: a file other than a short text is answered with a link (see Project Files Tools), never as a `resource_link` either, since a client may fetch or preview a link it renders.
- List operations name the page they answer and the offset of the next one in their first line.
- A `tableId` without the shape of a table id is looked for as the name of a table (`withTableId` of `handlers/common.ts`): the one table of that name is used; a name of several tables, such as the versions of one, is refused with their ids, and a name of none is passed on for Studio to refuse. Studio finds the tables whose names hold the name, sorted by name, so the pages are read until they are past it: `Factor` follows every `AgeFactor` of a project. Agents name tables by their names often, and a bare 404 sent them to list every table.
- Large responses are truncated at a 25K-character limit — except `openl_get_guides` bodies, which are returned verbatim (sizes are published in the index so callers can budget). A response over the limit is cut by whole items (a list by rows with the next offset moved to match, `openl_get_table` by rows with `totalRows` and the `offset` to continue from), and the note names only a way to continue that the tool has.

## OpenL-specific behaviour

- **Dual versioning** — Git commits (temporal) and dimension properties (business context).
- **Table types** — Rules, SimpleRules, SmartRules, Lookups, Spreadsheet, Datatype, Method, Test, and others.
- **Project ids** — opaque 13-character ids OpenL Studio answers; a project keeps its id while it stays in its folder. Never build or decode one. A dependency downloaded from the Maven repository is the exception: its id is `maven:groupId:artifactId:version`, built from its `mavenArtifact`.

### One table shape

- The table tools read and write one shape of a table: `openl_get_table` answers `rows`, `merges` and `formulas`,
  `openl_update_table` and `openl_create_project_table` take them, and the lines of `openl_edit_table` are rows of
  the same values at the same positions. `table-grid.ts` converts between it and Studio's raw matrix, the
  `RawSource` view, which is the only content Studio's table API round-trips.
- Never add typed table request/response variants such as `EditableTableView`,
  `AppendTableView`, `SimpleRules`, `Spreadsheet`, `Datatype`, or `Test` DTOs to
  MCP schemas, TypeScript content types, handlers, or examples. Studio's
  typed views are incomplete and lossy and cannot reliably round-trip workbook
  cells, layout, styles, merged regions, and less common table features.
- A table's semantic kind still appears in list/run/dependency metadata and is
  encoded by the OpenL grid itself. That metadata is not authorization to expose
  a typed content contract.
- Prefer `openl_edit_table` for isolated edits. When a full replacement is necessary, send back every row of the
  table with its `merges` and `formulas` as `openl_get_table` read them.
- Raw cell values use Studio's round-trip-safe domain everywhere: scalar
  string/number/boolean/null values and representable one-dimensional arrays of
  those scalars. Arrays must contain at least one item; a singleton `[null]`,
  nested arrays, objects, and string elements surrounded by characters Studio
  trims (whitespace or ISO controls) are not representable. MCP checks the shape
  of a scalar or a flat array; Studio refuses the rest and does all context-dependent
  OpenL parsing and workbook serialization.
- A read cell may carry its `formula` (its `value` is the computed result) and its Excel `comment`. The write
  schemas take both back, so a read view round-trips: Studio writes the `formula` as the Excel formula of the cell,
  ignoring its `value`, and keeps the read-only `comment`. A cell sent without its formula takes its `value`.
- Cell styles are read-only in Studio's table REST API. `styles=true` is useful
  for inspection, but every MCP table write schema rejects `style`; never
  advertise formatting edits unless Studio adds a working write contract.

## External Resources

- [OpenL Studio](https://github.com/openl-tablets/openl-tablets)
- [OpenL Documentation](https://openl-tablets.org/)
- [Model Context Protocol](https://modelcontextprotocol.io/)

## Working in this module

`STUDIO/studio-mcp` holds the sources of the server. Follow the root
[`AGENTS.md`](../../AGENTS.md) for commits, Jira and Markdown; the rules below add to it.
[MCP Server Internals](../../Docs/architecture/mcp-server-internals.md) maps the sources, the path of a request to
OpenL Studio and where the server keeps its state; the
[OpenL Studio MCP Server Guide](../../Docs/user-guides/mcp-server/index.md) is what the users read.

### Build and packaging

- `./mvnw install -pl STUDIO/studio-mcp` installs Node.js and npm of the root `pom.xml`, runs `npm install`,
  `npm run build` and `npm test`, and packs the server into the non-public `mcp/` folder of the jar: `index.mjs`, an
  ES module Node.js runs without a `package.json`, and the `*.mjs` chunks it imports. The OpenL Studio war unpacks it
  into `WEB-INF/mcp`, and `McpServerProcess` of `studio-backend` runs `WEB-INF/mcp/index.mjs`.
- `npm run build` type-checks `src`, the tests included, with `tsc`, which emits nothing, and Rolldown
  (`rolldown.config.js`) bundles `src/index.ts` with the code it takes of the production dependencies into a
  minified `dist/index.mjs`. A module imported with `await import()` becomes a chunk of its own beside it,
  `<name>-<hash>.mjs`, which Node.js loads only when the server imports it. The name, version and description of
  `package.json` go into the bundle.
- The `requires` plugin of the bundler (`src/build-requires.ts`) bundles the packages a dependency loads with a
  `require` of its own (`__require("<package>")`, made by `createRequire`), which the bundler would leave for Node.js
  to find in a `node_modules` folder the war does not carry: the OpenTelemetry SDK loads `forwarded-parse` and
  `@grpc/grpc-js` so. A call that still loads a package at run time works only in `dist/` of the module, where
  `node_modules` is found, so `ITEST/itest.studio/telemetry` checks the bundle inside OpenL Studio.
- The `skills` plugin of the bundler (`src/build-skills.ts`) embeds the text of every file of the skills of `skills/`
  in the bundle as the module `virtual:skills`, which `SkillsExtension` of the MCP SDK serves;
  `vitest.config.js` applies it too, so the tests import the skills the bundle carries. A skill the skills extension
  of the SDK refuses fails the build.
- The `licenses` plugin of the bundler (`src/build-licenses.ts`) writes `dist/mcp-licenses.json`, which the jar
  carries as `licenses/mcp-licenses.json`: every package the bundle takes code of, with its license file and its
  NOTICE, for the About dialog of OpenL Studio. A package whose license is outside the `--onlyAllow` list of the
  `build` script of `studio-ui`, which the plugin reads, fails the build; a license added to that list needs its
  public text in `PUBLIC_LICENSES` of `studio-ui`.
- `-Dnpm.build.skip` and `-Dnpm.test.skip` leave out the build and the tests, as for `studio-ui`.
- The server reports the version of the OpenL Studio that runs it, which `McpServerProcess` passes in `OPENL_VERSION`,
  in `serverInfo` and in its startup log line; the version of `package.json` is a placeholder that only a server
  outside Studio reports.
- Inside OpenL Studio the HTTP transport listens on the loopback interface (`HOST=127.0.0.1`) at a free port
  (`PORT=0`), and calls OpenL Studio at the address `McpProxyServlet` passes with every request in `OpenL-Base-Url`.
  Studio reads the port from the end of the line the server logs once it listens, `listening on <host>, port <port>`:
  keep it.
- Every call to OpenL Studio names its caller back: the `OpenL-Client-Address` of the request to the server and the
  `clientInfo` of the MCP client in `OpenL-Mcp-Client`, with the secret of the run (`OPENL_MCP_SECRET`) in
  `OpenL-Mcp-Secret` (`callerHeaders` of `auth.ts`). A session takes the `clientInfo` of its `initialize` request; a
  tool call of the stateless protocol takes the one of its `_meta` envelope (`clientInfoOf` of `mcp-core.ts`). The
  audit log of Studio records what the client does with that address and name, which it takes only with the secret.
  Never send the secret anywhere else. Studio passes each request on with the secret too, and the server refuses a
  request to `/mcp` without it with `403` (`comesThroughStudio` of `http-server.ts`), so another local process cannot
  name the address the secret goes to. A server run without a secret takes every request.
- The package is private: it ships only inside OpenL Studio and has no release line of its own.

### Running and debugging

- `npm test` runs every test and reports the coverage; `npm test -- src/<file>.test.ts` runs one file, and
  `-t "<name>"` one test. `npm run lint` covers `src`, the tests included.
- Against a running OpenL Studio, outside Studio:
  `npm run build && HOST=127.0.0.1 PORT=3001 node dist/index.mjs`, then connect a client to
  `http://127.0.0.1:3001/mcp` with the header `OpenL-Base-Url: http://localhost:8080`. Inside OpenL Studio, every
  other variable of the environment of Studio reaches the server.
- OpenTelemetry is off unless `OTEL_SDK_DISABLED=false`, which OpenL Studio sets when it sends traces or metrics itself
  (`OtelEnvironment` of `studio-backend`). A failure to start the SDK is logged, and the server runs without it.
  `src/testing/otlp-collector.ts` is a collector the tests of the telemetry send to. Outside Studio, add it and a
  collector: `OTEL_SDK_DISABLED=false OTEL_EXPORTER_OTLP_ENDPOINT=http://localhost:4318 node dist/index.mjs`, or
  `OTEL_TRACES_EXPORTER=console` to print the spans. `telemetry.ts` is imported with `await import()` only, so the SDK
  stays a chunk of its own; anything else reaches OpenTelemetry through `@opentelemetry/api` alone, as
  `tool-telemetry.ts` does.
- A browser-based inspector needs its origin in `cors.allowed.origins` of OpenL Studio.

### Code quality

- Keep the code clean at all times: no dead code (unused files, exports, functions, variables, or unreachable branches) and no unused dependencies. Remove them as soon as they become orphaned.
- Add a third-party library only when it brings significant benefit — that is, it substantially reduces the code we would otherwise write and maintain. Prefer reimplementing small or simple functionality over taking on a dependency.
- `npm run lint` must report no errors.
- The code is formatted as `studio-ui` formats its own, through `@stylistic`: an indent of 4 spaces, single quotes, no
  semicolons, the members of a type without delimiters, and `{ a }` and `[a]` on one line or, once a list wraps,
  every item on a line of its own. `npm run lint -- --fix` applies it.
- The code is ECMAScript 2025, which every Node.js 24 runs (`engines` of `package.json`): use its built-ins —
  `replaceAll`, `at`, `Object.groupBy`, iterator helpers, `Set` methods, `Promise.withResolvers` — rather than
  hand-written equivalents.
- A tool description and the descriptions of its arguments say what an agent acts on: what the tool does, its
  limits and refusals, and how to continue. They leave out why the design is so, the Studio endpoint a tool calls,
  and what the server does inside: every agent loads them in every session. Rules several tools share go into one
  tool rather than into each description.
- Every tool names the same thing by the same argument: `projectId`, `tableId`, `module`, `branch`, `repository`,
  `path` of a file, `name` of what the call creates; a list, and a slice of the rows of a table, is paged by `offset`
  and `limit` (`openl_read_merge_conflict` alone goes on with `fromConflict`, see below). An agent that learned an
  argument of one tool uses it on the next.
- Every tool schema is a `z.strictObject`: an unknown argument, also a nested one, is refused, not ignored. The
  refusal of an unknown argument of the tool itself lists the arguments the tool takes. A name agents carry over
  from another tool or an answer (`search`, `query`, the `id` of a table) is declared in the `aliases` of the tool
  that has the argument under another name, and holds in the objects of the lists the tool names in `aliasedLists`,
  such as the edits of `actions`; it stays out of the published schema. An argument a tool does not take, which agents
  give it, gets the next step from the `argumentHints` of the tool in its refusal. So does an option given in other
  letters, such as `theirs` for `THEIRS`, which `executeTool` takes for the option the tool names, and a value in the
  `valueAliases` of the tool, such as `spec` for `specification`: the schema publishes each option once.
- An agent loads the published schema of every tool in every session, so `getInputSchema` of `handlers/common.ts`
  leaves out what tells it nothing: the `$schema` dialect, the safe-integer bounds of `.int()` and the `minLength: 1`
  of a non-empty string. Zod still checks them when the tool runs. `makePortable` writes the rest in the form
  `npx @modelcontextprotocol/inspector --cli <url> --transport http --method tools/list --strict` passes, which a test
  of `common.test.ts` checks with the same rules: one `type` per schema (a union becomes `anyOf` branches), no bare
  boolean schema but `additionalProperties` (a tuple is closed by `maxItems`), and no schema of any value (`items`
  left out, `additionalProperties: true`). For the same reason the ids most tools take,
  `projectId` first, carry no description or a short one: a refusal names the tool that lists them. A test of
  `mcp-core.test.ts` caps what a client loads, the tool list and the server instructions: a description says what a
  tool does and answers, when to take it instead of its neighbour, and shows one call where the argument shape is
  nested; an argument says what its name does not; a fact several tools share is said once, in the instructions; and a
  tool publishes no annotation of the value MCP takes when it is left out.
- A mistake of the caller throws `ProtocolError` with `InvalidParams` or `InvalidRequest`; any other `Error` reaches
  the agent as an internal error.
- OpenL Studio refuses every request of a user without an email or a display name with a `409` of its own code. The
  `onError` of the `HttpClient` in `client.ts` replaces that failure with the refusal of `profile-refusal.ts`. A tool
  thus never takes this `409` for a conflict of its own. Do not handle this refusal in a tool.
- Long work waits inside one call — `waitForResult` of `handlers/wait.ts` for Studio's `202 notReady` — honours the
  `AbortSignal` of the call and sends progress notifications. The server opens no WebSocket: only
  `openl_project_status` may answer `compiling` and ask the agent to call again.
- Answer a list as a Markdown table of `markdown-list.ts`: `formatStudioPage` for a page Studio pages, `formatListOf`
  for a page of an array the server holds itself. A list that can grow takes `offset` and `limit`
  (`paginationShape` of `schemas.ts`) and is never answered whole: its first line names the next page, which the tool
  must be able to read (EPBDS-17067). `openl_read_merge_conflict` alone goes on with `fromConflict`, from the item a
  cut answer names in its note: a conflict of a text file, an item of the overview of a workbook or a cell of a
  table, each answer one JSON object rather than a list.

### Testing

- Tests must exercise real logic — the behavior a unit computes (transformations, branches, parsing, error paths, edge cases) — not static facts. Asserting the shape or literal value of a declared constant, that a literal equals itself, or a type the compiler already guarantees adds no coverage; don't write such tests.
- Do not duplicate tests: cover each behavior once. Before adding a test, check whether an existing one already exercises that path — if so, strengthen it instead of adding a near-copy.
- Tests sit beside their sources, as in `studio-ui`: the test of `src/<module>.ts` is `src/<module>.test.ts`, and the
  tests of the tools of `src/handlers/<module>.ts`, which drive them through the client's mocked HTTP layer, are
  `src/handlers/<module>.test.ts`. The helpers the tests share are in `src/testing/`. When code is moved or renamed,
  move or rename its test file in the same change.
- A tool a handler passes through to the client unchanged is tested once, through `executeTool`; a unit test of the
  client covers what the client itself computes.
- The seams: `createHttpApp({ clientFactory, baseUrl })` with the SDK `Client` for the transport
  (`src/http-server.test.ts`), and `MockHttp` of `src/testing/mock-http.ts` on the client for a tool.
  `useToolHarness()` of `src/testing/harness.ts` registers the tools and gives every test a new client and mock;
  `textOf` and `dataOf` read the answer of a tool. `src/testing/user-guides-fixture.ts` answers the user guides of
  `/docs`, and `src/testing/openl-api-mocks.ts` holds the shared answers of Studio.
- Read the requests a test sent from `mockHttp.history` (`bodyOf` parses a JSON body) instead of capturing them in a
  reply callback; check that no request was sent by the length of the history.
- `tsc` of `npm run build` checks the tests as it checks the rest of `src/`: a type error in a test fails the build.
- `ITEST/itest.studio/mcp` runs the server inside OpenL Studio, behind its security and its `/mcp` servlet;
  `ITEST/itest.studio/telemetry` checks the spans and the metrics it sends to a collector.

### Skills

The skills of `skills/` are written for this server and follow the
[best practices](https://agentskills.io/skill-creation/best-practices) of Agent Skills:

- A skill holds only what the agent lacks: the procedure, the approvals, and the gotchas of OpenL and Studio. It
  never restates a tool description, the server instructions, the guides Studio serves — it names the guide to read — or
  another skill, which it names.
- `SKILL.md` holds what every run needs; a file of `references/` holds what only some runs need, and `SKILL.md`
  says when to read it.
- Its frontmatter gives, beside the `description` clients of the skills extension match a task against, a
  `metadata.summary` of one sentence, which the server instructions list: when to use the skill, in up to 120
  characters.
- A skill names a tool by its `openl_` name and leaves its arguments to the tool description; a test fails on a
  name the server has no tool for.
- Evaluate a change of a skill before committing it: run an agent on realistic tasks of the skill against a
  throwaway OpenL Studio, once with the previous version and once with the new one, and compare the tool calls and
  the answers.

### Documentation

- Keep this `AGENTS.md`, the tool descriptions and the documents under `Docs/` that describe the server in step with
  every change of tools, skills, configuration or behaviour. The server offers no MCP prompts: guidance for agents
  lives in the server instructions, the tool descriptions, the skills and the guides OpenL Studio serves.
