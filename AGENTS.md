# OpenL Tablets — Agent Instructions

OpenL Tablets is a business rules engine that compiles Excel spreadsheets into executable Java via runtime bytecode
generation.

## Strict Rules (**MUST**. No exceptions.)

- Check folder-specific `AGENTS.md` hierarchically before modifying files in a folder.
- **Every change of functionality ships in one commit together with its tests and its documentation update** — never
  as separate follow-up commits.
- **Documentation mirrors functionality.** A behavior change updates every place that describes it — `Docs/` guides,
  `AGENTS.md` files and JavaDoc — so no page is left describing the previous behavior.
- **Guides describing the UI keep current screenshots.** When a change alters what a screen shows — layout, labels,
  controls, dialogs, icons — recapture the affected images in the guide's `images/` folder, matching the crop and
  scale of the picture they replace, and delete images no longer referenced.
- Run tests after changes. New or changed Java code keeps ≥80% line coverage on the diff (see Build and Verify).
- Execute `./mvnw validate -N` after changes and before committing to ensure all files are formatted correctly.
- Follow `.editorconfig` formatting (LF endings, 4-space indent for Java/XML, 120 char line length).
- Use correct casing: **OpenL**, **OpenL Studio**, **OpenL Rule Services**, **OpenL Tablets**.
- Use modern Java 21 syntax (`var`, `record`, `sealed`, `switch` expressions, record patterns, text blocks) and
  features (Virtual Threads, Sequenced Collections, new String, Collections and IO/NIO methods).
- Use Lombok wherever it removes hand-written code: `@RequiredArgsConstructor` for constructor injection,
  `@Getter`/`@Setter` for accessors, `@Slf4j` for loggers, `@Synchronized("lock")` for a method whose whole body is
  `synchronized (lock) { … }`, `@Locked("lock")` for one whose whole body holds a `Lock` field, and
  `@Locked.Read("lock")`/`@Locked.Write("lock")` for one whose whole body holds the read or the write lock of a
  `ReadWriteLock` field such as a `ReentrantReadWriteLock`, etc. Lombok must not change the behaviour: name the field
  the code already locks (a bare `@Synchronized` or `@Locked` locks a hidden field of its own instead), and keep a
  block that covers only part of a method.
    - `@Cleanup` replaces a hand-written `try { … } finally { resource.close(); }` that closes a local to the end of
      its scope, which behaves alike. It never replaces try-with-resources, which stays the default for a new
      resource: when the body and then `close()` both fail, try-with-resources keeps the exception of the body and
      `@Cleanup` loses it.
    - `@SneakyThrows` only lets a checked exception pass unchanged where wrapping it would turn it into a runtime
      error, such as a lambda of a `java.util.function` interface whose caller handles that exception. It never hides
      a checked exception from the callers of an API that should declare it; abuse is forbidden.
- When constructor injection needs `@Qualifier` or `@Value`, put the annotation on the **field** — the root
  `lombok.config` lists both as `copyableAnnotations`, so Lombok copies them onto the generated constructor parameter.
- Use JSpecify annotations (`@NullMarked` on packages; `@Nullable`/`@NonNull` on all reference types).
- Never use deprecated APIs — migrate to alternatives.
- Follow **KISS**, **YAGNI**, and **DRY** — choose the simplest solution that works, build only what a current
  requirement needs, and factor out duplication rather than copy it.
- Keep methods compact and single-purpose; use **at most one** `break`/`continue` per loop (Sonar `java:S135`) —
  extract per-iteration filtering into a helper that returns a value or flag instead of stacking guard `continue`s.
- Use the narrowest visibility — prefer `private`, widen only when something outside genuinely needs it. OpenL rule
  interfaces and data beans referenced by generated proxies stay `public`.
- Follow JUnit 5 best practices: test classes and their `@Test`/lifecycle methods are package-private, never `public`
  (Sonar `java:S5786`); a cross-package abstract base or fixture stays `public` with `protected` lifecycle methods.
- New file names: ASCII alphanumeric plus `-_.` only, no spaces. Existing file names with spaces and `,+%$#` symbols
  exist for test purposes — never rename them during refactoring.
- No HTML in Markdown when an equivalent exists (see Markdown Rules).

## Repository Layout

Multi-module Maven project. The version inherits from the root `pom.xml`.

- **DEV/** — Core rules engine (type system, parser, binding, bytecode gen, project model)
- **STUDIO/** — Web IDE (Spring backend + React/TypeScript frontend + the built-in MCP server on Node.js)
- **WSFrontend/** — Rule Services (REST endpoints, Kafka, logging, metrics)
- **ITEST/** — Integration tests (TestContainers, declarative HTTP req/resp suites)
- **Util/** — Maven plugin, project archetypes and shared libraries (OpenAPI, Excel builder, YAML, OpenTelemetry)
- **DEMO/** — Demo package: `start`, `start.ps1` and `start.cmd` scripts that download a JRE, Jetty, JDBC drivers and
  Node.js and run OpenL Studio, its MCP server and OpenL Rule Services, plus their properties and the welcome page in
  `webapps/ROOT`
- **jacoco-report/** — Aggregated JaCoCo coverage report; joins the reactor only with `-Dsonar`
- **Docs/** — Jekyll-based documentation site (GitHub Pages); user guides under `Docs/user-guides/` and the
  specifications of the project files under `Docs/ref/`, which OpenL Studio also ships and `STUDIO/studio-docs`
  validates; cross-cutting architecture notes under `Docs/architecture/`

Dependency versions are managed in the root `pom.xml` (Java/Maven), `STUDIO/studio-ui/package.json` (frontend) and
`STUDIO/studio-mcp/package.json` (MCP server).
Read those files for current versions, prefer the latest ones, and do not hardcode versions in documentation or
`AGENTS.md` files.

## Build and Verify

```bash
./mvnw clean install -Dquick -DnoPerf -T1C   # Fast dev build
./mvnw clean install -DskipTests              # Skip all tests; also drops ITEST and the archetypes from the reactor
./mvnw test -pl <module-path>                 # Test specific module
./mvnw validate -N                            # Format and mirrored-version check — run before committing
./mvnw test -pl STUDIO/studio-docs            # Validate the user guides: links, images, Markdown
./mvnw verify -Dsonar                         # Coverage: JaCoCo runs ONLY with -Dsonar
docker compose up --build                  # Studio :8080, Rule Services :8081 (compose.yaml, NOT docker-compose.yaml)
```

- **`./mvnw`** — the Maven wrapper; it runs the Maven version that `.mvn/wrapper/maven-wrapper.properties` pins, so
  the build never depends on the installed Maven. Bump that version with
  `./mvnw wrapper:wrapper -Dtype=only-script -Dmaven=<version>`
- **`-Dquick`** — skip heavy tests: Docker-based tests and all tests of the modules setting `skipTestsForQuick`
  (the slow ITEST suites, the archetypes, openl-maven-plugin); the studio-ui vitest suite still runs
- **`-DnoPerf`** — relax memory limits
- **`-DnoDocker`** — skip Docker-based tests
- **`-Dinvoker.mavenHome=<dir>`** — run the openl-maven-plugin invoker tests on another Maven installation; the
  Quick Build runs them on the Maven of the wrapper, on 3.9.9 and on 3.8.8, the oldest one the plugin supports
  (`maven.api.version`)
- **`-DskipTests`** — skip all tests and drop the integration-test modules (ITEST, the archetypes) from
  the reactor; openl-maven-plugin still builds with its tests skipped. `-Pitest` re-adds the dropped
  modules
- **Quick Build legs** — `.github/workflows/build-quick.yml` runs the unit tests in the legs of its `tests`
  matrix, against the artifacts of its `build` job. Give a new module with a `src` or `test` folder exactly one
  leg there; the `build` job fails while such a module is in none or in two. A new ITEST suite takes an `itest` leg
  instead (see `ITEST/AGENTS.md`), and openl-maven-plugin, studio-ui and studio-mcp are tested by jobs of their own
- **Quick Build of a pull request** — a new push cancels the build of the previous push. No push cancels a
  build of `main` or a manual build. A re-run does not cancel the build in progress, but waits for its end
- **Maven in the workflows** — a job that runs `./mvnw` starts with the `.github/actions/setup-maven` action, never
  with `actions/setup-java` and its `cache: 'maven'`. The action reads Maven Central through the copy that Google
  hosts and restores the cache of third-party artifacts. No job saves that cache: a Quick Build job that runs Maven
  ends with `.github/actions/collect-maven-downloads`, and the `maven-cache` job saves what the jobs downloaded
- **`-Dnpm.test.skip`, `-Dnpm.typecheck.skip`, `-Dnpm.lint.skip`, `-Dnpm.build.skip`** — leave out one studio-ui
  step at a time: the vitest suite, the `tsc --noEmit` pass, the ESLint pass, the production bundle. studio-mcp
  honours the first and the last. `-DskipTests` already implies the first
- **Single test** — Java: `./mvnw test -pl <module-path> -Dtest=ClassName#method`; frontend:
  `cd STUDIO/studio-ui && npx vitest run src/<file>.test.tsx` (watch: `npm run test:watch`); MCP server:
  `cd STUDIO/studio-mcp && npm test -- src/<file>.test.ts`; one integration suite:
  `./mvnw verify -pl ITEST/<suite> -am` (e.g. `ITEST/itest.smoke`).
- **Mirrored versions** — `Dockerfile`, the `DEMO/start` and `DEMO/start.ps1` launch scripts and the compose and
  Kubernetes files cannot read Maven properties, so they spell out a second time `log4j.version` and
  `opentelemetry.version` (`Dockerfile`), `jetty.version`, `postgresql.version`, `mssql.version`,
  `ojdbc11.version` and `node.version` (both scripts), and `postgresql.version` (`compose.yaml`,
  `Docs/examples/production/studio-config/compose.yaml`, `Docs/examples/k8s/02-openl-studio.yaml`).
  `./mvnw validate -N` fails when a copy drifts from its property; bump both sides together.
- Coverage report: `jacoco-report/target/site/jacoco-aggregate/jacoco.xml`; a line is uncovered when `ci="0"`.
  Coverage is measured on the diff, not the whole project — add tests until new lines reach ≥80%.

## Commit Convention

```
EPBDS-NNNNN <subject>

<optional body>
```

- **One logical change per commit** — one small piece of functionality or one refactoring step, with its tests and
  documentation, buildable and green on its own.
- **Fix issues in the commit that introduced them.** On the working branch — the branch checked out for the current
  task, even when it is already pushed or has an open pull request — fold fixes (bugs, failing tests, documentation,
  review findings) into the originating commit instead of stacking follow-up commits:
    - for the latest commit, use `git commit --amend`;
    - for an earlier commit, use `git commit --fixup=<sha>` and squash with
      `GIT_SEQUENCE_EDITOR=: git rebase -i --autosquash --autostash <base>`;
    - when a fix interacts with code changed by later commits (for example, an import they removed), adjust those
      commits in the same rebase so that every commit in the history stays buildable;
    - publish a folded branch that was already pushed with `git push --force-with-lease`, never with a plain
      `--force`.
- **Never rewrite shared history.** `main`, release branches and branches other developers work on only take new
  commits.
- **Prefix with the Jira ticket** (`EPBDS-NNNNN`), usually equal to the branch name.
- **The subject explains _why_ or _what_, not the mechanical move** already visible in the diff. Start it with an
  imperative verb.
    - Good — `EPBDS-15494 Stream file downloads instead of buffering`
    - Avoid — `EPBDS-15494 Move FileService into the rest package`
- **For bug fixes, name the cause and its observable effect**, not the symptom:
    - `EPBDS-15981 Fix NPE when ProjectDescriptor.name is null` — not `Fix 'something went wrong' message`
    - `Fix date parsing which breaks UI rendering` — not `Fix missed input`
- **Subject line only.** Add a body only when a single line cannot explain the change with not more than 80 symbols.
- **No `Co-Authored-By:` or other co-author trailers.**
- **Skip the Jira prefix** when the change is unrelated to the ticket or conversation theme — an independent bug, a
  misconfiguration, code cleanup or a dependency bump.

## Sources of Truth

- **Repository documentation is the centralized primary source.** `Docs/` (notably `Docs/architecture/`) and
  `AGENTS.md` files hold the approved architecture and decisions and must always contain the most current
  knowledge.
- **Jira is supplementary, non-centralized working information.** Tickets may contradict each other and the
  repository documentation.
- **Surface every conflict.** When tickets disagree with the repository documentation or with each other, show
  the divergence to the user instead of silently preferring one side. The repository document remains the
  approved position until the user decides otherwise.

## Jira Workflow

- **Verify the sprint before starting work.** The ticket must belong to the active sprint. If it does not, ask the
  user whether to add it to the active sprint before proceeding.
- **Claim unresolved tickets before starting work.** When the ticket resolution is Unresolved, transition it to
  In Progress and assign it to the current Jira user.
- **Send completed work to Code Review.** Never resolve or close a ticket without explicit user permission.
- **Search Jira before creating a ticket.** When a bug or an improvement is implemented, look for existing issues
  first, trying different wordings — do not duplicate tickets.
- **Keep the ticket description up to date.** When the scope or behavior changes during development, update the
  description so it matches the real implementation.
- **Create the ticket when it is absent** and fill it in completely:
    - the actual sprint;
    - the component;
    - the fix version;
    - additionally the affected version for a bug;
    - Story Points and the original estimate (1 Story Point ≈ 8 hours).
- **Link the tickets** when the relation is known: related to, depends on, and caused by.
- **Show ticket IDs as links** (`https://jira.eisgroup.com/browse/EPBDS-NNNNN`) in replies and reports for easy
  navigation.
- **Ticket creation can be skipped** when the change does not affect the code functionality (build configuration,
  process documentation, developer tooling, dead code) and no relevant ticket exists in Jira.
- **Never attach a client project or data taken from it.** Projects of the Amber base project, and the requests,
  workbooks or values taken from them, are not uploaded to Jira and not used in tests as they are. Name the project
  and where it comes from instead, and reproduce the defect with a case of your own — a small project built for
  the ticket, like the ITEST fixtures. Screenshots of the symptom and server log excerpts are fine.
- **Write a bug in the template below.** Steps first, then what is seen, then what should be seen. The steps tell
  how to reproduce the defect, one action each, naming the buttons and fields as the screen shows them. Back a
  step, the actual or the expected result with a screenshot where words alone leave it unclear. Attach the stack
  trace of the failure, as a log file, whenever there is one. Keep it short and readable by the business; the
  technical analysis (cause, failing code, proposed fix) goes into a separate comment, not into the description.

```markdown
**Steps to reproduce**

1. <step>
2. <step>

<Screenshot of a step, when needed: !step.png|thumbnail!>

**Actual Result**

<What the user sees, with the exact error text.>

<Screenshot, when needed: !actual.png|thumbnail!>

<Stack trace, when there is one: the attached log file, e.g. stacktrace.log>

**Expected Result**

<What should happen instead.>

<Screenshot, when needed: !expected.png|thumbnail!>

<Since which version it happens, and the ticket that introduced it, when known.>
```

## Markdown Rules

- GFM style only
- Single located images MUST have descriptive title text
- Prefer bullet lists over dense prose
- Tables only when both columns are short or 3+ columns; otherwise use `- **label** — description`
- No version stamp in headings
- Mermaid for structural diagrams
- Admonitions: `> [!Note]` (single blockquote level only without title and nesting)

## JavaDoc Rules

- Describe **what** the code does, not **how** it is implemented
- Keep sentences short — prefer several short sentences over one long multi-clause sentence
- Use domain language (`path`, `field`, `parent object`, `collection element`) instead of internal jargon (`chain`,
  `deepest-first traversal`, `segments produced by iteration`)
- Skip implementation details (specific collections, algorithms, iteration order, internal APIs) unless they affect
  observable behavior
- Preserve behavioral details — edge cases, special behavior, invariants, constraints, assumptions
- Structure for scanning: short intro sentence, then separate paragraphs for behavior and special cases
- Aim for 3 short paragraphs rather than 1 dense paragraph
- Refactor only for readability — do not change behavior, contracts, or assumptions
