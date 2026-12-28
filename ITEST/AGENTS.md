# ITEST Module — Integration Tests

End-to-end tests for OpenL Rule Services and OpenL Studio using Docker, TestContainers, and a declarative HTTP req/resp framework.

## Test Modules

- **server-core/** — Shared framework: `HttpClient`, `JettyServer`, `HttpData`, `Comparators`
- **itest.smoke** — Base minimal Rule Services tests
- **itest.WebService** — Main Rule Services test suite (largest)
- **itest.security** — Authentication/authorization tests
- **itest.studio/** — OpenL Studio E2E tests split into independent per-suite modules (parallelizable with `-T 1C`)
- **itest.kafka.smoke** — Kafka integration, with services deployed from a folder and from a zip archive
- **itest.s3** — S3 storage
- **itest.tracing** — OpenTelemetry of Rule Services, through the Java agent
- **itest.studio/telemetry** — OpenTelemetry of the OpenL Studio pages and MCP server: the build passes the `OTEL_*`
  variables to the test JVM, with the address of a collector the test runs on a port the build reserves
- **itest.storelogdata** — Audit logging
- **itest.healthchecks** — Health check endpoints
- **itest.spring-boot** — Spring Boot integration
- **itest.deployment-filter** — Deployment filtering
- **itest.BigServiceDeploy** — Large service deployment
- **itest.ruleServices-memory** — Rule Services compilation under a fixed heap limit
- **itest.ruleServices-large-response** — Large response handling
- **itest.local-zip-repository** — ZIP repository tests
- **itest.unpackClasspathJar** / **itest.unpackClasspathZip** — Classpath unpacking
- **itest.ws-rest-rules-deploy** — REST rules deployment

## Rebuilding the App Under Test

Each suite declares the application it boots as a test-scoped `<type>war</type>` dependency
(`org.openl.rules.ruleservice.ws`, `org.openl.rules.ruleservice.ws.all`, or `studio-backend`).
The `unpack-webapp` execution in `ITEST/pom.xml` unpacks it into the suite's own `target/webapp` before
tests — so no suite reads another module's `target/`, and a parallel or interrupted application build
cannot corrupt a running suite.

- **One-command run:** `./mvnw verify -pl ITEST/<suite> -am` — rebuilds the war from source in the same
  reactor; always fresh, but heavy because it pulls the whole application chain.
- **Iterating on application code:** `./mvnw install -pl <app-module> -DskipTests -DnoPerf` once, then re-run
  the suite alone with `./mvnw test -pl ITEST/<suite>` — it resolves the freshly installed SNAPSHOT war.
  **`clean` the application module whenever you delete or rename a class**: the war plugin only overlays
  `target/webapp`, so a leftover `.class` file (e.g. an old non-permitted subclass of a `sealed`
  interface) gets zipped into the war and breaks class loading.
- **Freshness:** a rebuilt war is re-unpacked automatically (the unpack markers compare timestamps); a
  missing war fails the suite loudly at dependency resolution. `./mvnw clean` on the suite forces a fresh
  webapp copy.
- **`-Dunpack-webapp.skip=true`** skips the webapp unpacking — for builds that compile the suites without
  running them.
- **`-DskipTests`** removes the whole ITEST subtree (and the archetypes) from the reactor via the root
  `itest` profile; `-Pitest` forces it back in.

## Quick Build

The Quick Build workflow (`.github/workflows/build-quick.yml`) runs the suites in the legs of its `itest` matrix,
each leg a list of modules. Give a new suite a leg: the `build` job fails while a module with a `test` folder is in
no leg.

## Container Images

Most TestContainers images float on rolling tags **on purpose** — a new upstream release that breaks
OpenL should surface in CI as early as possible, not months later at a manual version bump:

- `quay.io/keycloak/keycloak:latest` — Keycloak SSO identity provider (`itest.studio/sso`)
- `mcr.microsoft.com/azure-sql-edge:latest`, `mysql:lts`, `postgres:alpine`,
  `gvenzl/oracle-free:slim-faststart` — RDBMS backends (`itest.studio/acl`, the `*RdbmsTest` classes)
- `S3MockContainer("latest")` — Adobe S3Mock (`itest.s3`, `itest.studio/sso`)

> [!Note]
> A suite that starts failing right after an upstream image release is a real incompatibility signal, not flake. Investigate and adapt OpenL (or report upstream) — do not silence it by pinning the tag.

Two images are **deliberately pinned**:

- `openltablets/webstudio:6.0.0` in `AbstractRdbmsTest` — the fixed previous-release baseline the
  database-migration tests upgrade *from*, so it must not move.
- `apache/kafka-native:<kafka.version>` — the Kafka broker (`itest.kafka.smoke`, `itest.storelogdata`,
  `itest.tracing`) runs the same release as the `kafka-clients` library OpenL ships. The ITEST parent `pom.xml`
  passes the root `kafka.version` property to the suites as a system property, so a `kafka-clients` bump moves
  the broker with it.

The `*RdbmsTest` classes run **only on CI** — they are gated on the `CI` environment variable (set by
GitHub Actions, GitLab CI, and others) and therefore skip on a local build. To run one locally, set
`CI=true` (and do not pass `-DnoDocker`).

Each of them runs the `itest.studio/acl` suite against its database, so that suite holds the steps that write a
value a database may keep or read back differently and read it back: the times of a personal access token
(`EPBDS-16957_times_read_back`), and the time and the long details of an audit event (`audit_log_read_back`). A unit
test on H2 does not tell: the mapping that fails is the one of the other database.

`OracleRdbmsTest` raises the Oracle process limit from 200 to 1000 when the container initializes. Oracle runs
every connection in a process of its own: the database takes about 80 of the 200 for itself and the security
database pool keeps 50 more open, while the JDBC design repository opens a connection for every call. A burst of
requests used up the rest and failed with `ORA-12516`.

## Password Hashing in Studio Suites

`ITEST/pom.xml` passes `security.password.encoder = noop` to every suite as a system property, so OpenL Studio
stores passwords and token secrets in plain text. A bcrypt check costs each Basic-auth request tens of milliseconds,
and a suite sends hundreds of them. A system property outranks `application.properties`, so a suite cannot switch
back there; production keeps the `bcrypt` default.

## Declarative HTTP Testing (*.req / *.resp)

The **primary testing mechanism**. Instead of Java test code, define HTTP exchanges as file pairs.

### Structure

```
itest.module/                      # OpenL integration tests (main)
├── openl-repository/              # Location of test config and deployments
│   ├── application.properties     # A test config
│   ├── application-X.properties   # A test config for 'X' profile
│   └── deployments/               # Typical folder for deployed OpenL projects defined in the given test config
│       ├── deployment1/
│       │   ├── project1/          # OpenL project files
│       │   └── project2/          # OpenL project files
│       └── deployment2/
│           └── ...
├── test/                          # Java JUnit test classes
│   ├── RuleExecutionTest.java
│   └── ...
├── test-resources/                # HTTP request/response files for tests
│   ├── rule_execution.req         # Standalone test
│   ├── rule_execution.resp
│   └── EPBDS-NNNNN_no_access_for_admin/
│       ├── 00.req                 # Grouped tests (alphabetical order)
│       ├── 00.resp
│       ├── 01.req
│       └── 01.resp
├── test-resources-X/              # Additional test resources for profile 'X'
├── target/responses/              # Generated actual responses for failed tests
└── pom.xml
```

### CRITICAL: Line Endings

**Files MUST use CRLF (`\r\n`), not LF.** This is enforced in `.gitattributes`. Files with LF-only will **silently fail to parse**.

### Request File Format (*.req)

```http
METHOD /url/path HTTP/1.1
Header-Name: value

[optional body]
```

### Response File Format (*.resp)

```http
HTTP/1.1 STATUS_CODE
Header-Name: value

[optional body]
```

### Defining Request/Response Bodies in the separate file

```http
METHOD /url/path HTTP/1.1
Header-Name: value

&filename.ext
```

The path is relative to the folder of the `.req`/`.resp` file, so `&../shared.zip` reaches a fixture kept at the
suite root. A reference works as one part of a `multipart/form-data` body, and as a whole body whose length the
framework itself determines — whatever the content type, a workbook sent as `application/octet-stream` included.
A body that declares its own framing (`Content-Length` or `Transfer-Encoding: chunked`) is taken literally,
because a declared length cannot be honored by a file whose size is unknown until it is read. A `.resp` is the
exception: whatever its framing, an expected body that is nothing but a reference is resolved before the content
type decides how to compare it.

> [!Note]
> A body of a **blob** content type (`application/zip`) must end with the reference line itself: anything after it,
> including the customary trailing blank line, is reported as `Unexpected content`.

### Special Headers

Headers named `X-OpenL-Test-*` configure the framework: they are neither sent with the request nor compared with the
response. The framework reads one of them:

- `X-OpenL-Test-Retry: yes` — while the response fails a status, header or body check, send the request again after a
  100 ms pause, until it passes or twice `http.timeout.read` (set in `ITEST/pom.xml`) has passed. A `Timeout` or any
  other error fails the step at once.

Retry is what makes a step wait for the cross-branch project index (see
[`Docs/architecture/cross-branch-projects.md`](../Docs/architecture/cross-branch-projects.md)). Project creation,
deletion, saves, file writes to a closed project, file writes through the repository files API
(`/repos/{repo}/files/...`) and branch operations all wait for the index themselves and answer only once it
published, so a step that follows one of them needs no retry. A settings commit (`PATCH /admin/settings/...`) does
not wait, and the step reading its outcome must retry: it republishes the configuration, and the index starts over.
Its first published snapshot maps the base branch, so a project living only outside the base branch stays invisible
until the whole scan completes.

Without a retry such a step reads the state of the moment it happened to arrive in: too early, and a project is
missing, or its identity resolves to nothing at all.

### Environment Variables

Values come from `itest.env` files (loaded hierarchically per folder) and `HttpClient.localEnv` (set programmatically,
highest priority). Two substitution syntaxes apply:

- `${VAR}` — in **header values** and unencoded textual bodies (JSON, XML, URL-encoded forms and `text/*`) of the
  request **and of the expected response**; an undefined variable fails the request. Text bodies use the charset
  declared by `Content-Type`, or UTF-8 when it is absent. Bodies without placeholders and bodies with
  `Content-Encoding` are preserved byte-for-byte. The expected response is resolved with the same environment as its
  request, captured values included, so `"branch": "${BRANCH}"` or `"sid": "${USER}"` checks the value the suite chose.
  A body the expected response refers to with `&file` is compared as the file holds it: a script's own `${...}` is
  part of the content.
- `{VAR}` — in the **request URL path** (e.g. `PUT /rest/repos/design/projects/{PROJECT}`); an undefined variable
  is left as-is.

This lets one shared `.req`/`.resp` folder drive several projects/users by changing only `localEnv` between runs.

**A name a suite uses more than once lives in the environment.** The name of a project, a branch, a user, a group or a
file the suite chooses itself is written once, in the `itest.env` of the suite, and every request and expected
response names it as `{VAR}` in a path or `${VAR}` in a header or a body. An id the server assigns is captured, never
written down (see below). Text that names nothing, such as a comment or a display name, stays literal.

### Capturing Response Values

An optional `.env` file with the same basename as a `.req`/`.resp` pair captures scalar values from a successful
response. Each entry maps an environment variable to a JSONPath expression into the JSON body, or to `header:<name>`
for a response header:

```properties
# 040-get-history.env accompanies 040-get-history.req and 040-get-history.resp
INITIAL_REVISION=$.content[0].revisionNo
# a header is captured whatever the body is, an event stream included
MCP_SESSION_ID=header:Mcp-Session-Id
```

The captured value is available to later requests in the same first-level test folder: the folder of the suite, so a
value captured in `010-setup` reaches every scenario and `999-tierdown` of the suite. Each `HttpClient.test(path)`
call starts with an empty capture and reads `itest.env` from `path` down. A Java test that runs the phases of a suite
one call at a time, such as `StableProjectIdTest`, gives the names every phase uses through `HttpClient.localEnv`,
and captures an id again in the phase that needs it, for instance by finding the project by its name.

Captured values override hierarchical `itest.env` values, while programmatic `HttpClient.localEnv` values keep the
highest priority. A missing value, a missing header or an expression selecting an object or array fails the test
instead of leaving a stale variable in use. The body is read as JSON only when an entry selects from it. Response
content encoding is decoded before evaluating JSONPath, including layered, case-insensitive `gzip` and `x-gzip` JSON
responses whose comma-separated encoding names contain surrounding whitespace.

**Capture what the server assigns instead of writing it down.** A project id, a table id or a revision comes from
the response that creates it — `PROJECT_ID=$.id` beside the creation of the project, `TABLE_ID=$.id` beside
`POST /rest/projects/{PROJECT_ID}/tables` — and the expected response matches it with `***`. A table that arrives in
an uploaded workbook is found by name, `GET /rest/projects/{PROJECT_ID}/tables?kind=Rules&name=discount`, and captured
as `$.content[0].id`. `itest.env` keeps only what the suite chooses itself, such as the name of the project or of a
branch.

### Cookie/Session Handling

Cookies persist **within each subdirectory** and reset when entering a new subdirectory.

Requests authenticate themselves: every request that needs a user carries `Authorization: Basic <base64(user:pass)>`,
and a WebSocket handshake connects to `/ws` with the same header. The login form (`POST /login` followed by
requests riding on the session cookie) is exercised in two places only — the `003`–`008` sequence at the root of
`itest.studio/multi/test-resources`, which proves the form works, and `audit_log/070-settings`, whose session of the
form is what a restart must end so that the audit log records its end — and is not a way to sign a scenario in; the
`csrf-login/` probes exercise the form's cross-site protection with a rejected or a failed sign-in, never a
successful one. Nor is a `GET /` before a scenario: the root serves a static page and prepares nothing.

A request carrying `Authorization` opens no session and is served from the state kept for its credential, so a cookie
captured earlier in the folder — another user's session — never lends that user's workspace to the request (see
`Docs/architecture/client-sessions.md`). A scenario that switches users still sends `Cookie: NO_JSESSIONID=noAuth` on
the first request of the new user that works with projects: it keeps the suite telling the users apart even when run
against a build that shares session state with a cookie. A warm-up such as `GET /rest/users/profile` or `/rest/acls`
opens no session, so the reset belongs on the request after it.

### Response Comparison

- **Status code**: exact match
- **Headers**: case-insensitive (Content-Type, etc.)
- **JSON body**: structural comparison with wildcard support (whitespace ignored)
- **XML**: normalized comparison
- **Plain text** (`text/plain`, `text/csv`, `text/html`, …) and **event streams** (`text/event-stream`): regex-based
  matching
- **Zip archives** (`application/zip`) and **`.xlsx` workbooks**: entry by entry against an expected archive, or
  against a spec of one line per entry — `name` or `name = content`, both with wildcards, and a lone `*` line
  allowing entries the spec does not list. A spec line such as `xl/worksheets/sheet1.xml = *<c r="D14"*><v>27</v>*`
  checks a cell as the workbook stores it
- **Binary**: byte array comparison

### Wildcard Patterns in Response Files

The `Comparators` class supports wildcard patterns in expected `.resp` files:

- `***` — matches any string (`[^\uFFFF]*` regex)
- `###` — matches digits (`[#\d]+` regex)
- `@@@` — matches word characters (`[@\w]+` regex)

A run of any length is a wildcard, a single `*`, `#` or `@` included, so these three characters cannot be matched
literally. Every other character, `|` included, matches itself.

These work in both plain text and JSON responses. In JSON, wildcards are matched per-value — the structural comparison walks expected and actual JSON trees node by node, applying pattern matching only on leaf text values.

### Naming Conventions

- File pairs: same name, different extension (`rule_execution.req` + `rule_execution.resp`)
- Numeric prefixes for ordering: `00-login.req`, `01-get-data.req`
- Group related tests in subdirectories
- **A suite folder names what it verifies**, in lowercase words joined by `_`: `stable_project_id`. A suite that
  verifies a bug fix starts with the ticket key and goes on with the defect it guards against:
  `EPBDS-NNNNN_no_access_for_admin`. A bare `task_EPBDS-NNNNN` tells the reader nothing without Jira. The folders
  already named that way keep their names. The resources of a Java-driven test are named the same way:
  `test-resources-stable-project-id`.
- **Extend a scenario before adding one.** When an existing scenario already brings the system to the state a check
  needs — it creates, copies, opens or deletes the project — add the requests to it, at the step where that state
  holds. A suite of its own, with a setup and a tierdown to check a few requests, multiplies fixtures that test the
  same thing.

### Suite Folder Structure

Each test suite (one folder, named as [Naming Conventions](#naming-conventions) tells) **MUST** follow this
three-phase layout:

```
stable_project_id/
├── README.md                    # Brief test-case description (optional)
├── itest.env                    # Per-suite environment variables
├── 010-setup/                   # Bring the system to the state under test
│   ├── 010-initialize-project.req/.resp
│   └── 020-open-project.req/.resp
├── 0X0-<scenario>/              # One or more scenario folders (020-…, 030-…, …)
│   ├── 010-<step>.req/.resp
│   └── 020-<step>.req/.resp
└── 999-tierdown/                # Always last — undo what setup did
    ├── 010-close-project.req/.resp
    └── 020-delete-project.req/.resp
```

- `README.md` — optional; briefly describes the covered test case and its expected outcome. It can be placed in
  the suite folder or an individual scenario folder.
- `010-setup/` — first folder; pushes projects, opens them, seeds users/branches, etc.
- `0X0-<scenario>/` — one folder per scenario, numbered `020`, `030`, … in execution order. Steps inside a scenario start at `010` and increment by `010`.
- `999-tierdown/` — last folder (spelled `tierdown` to match the existing tree); closes/deletes projects and restores shared state so later suites start clean.
- Step prefixes are always 3-digit, increment by `010`, and reset to `010` inside each subfolder.
- Cookies reset at the suite root (first-level subfolder boundary), so do not rely on a session crossing scenario folders.

### Debugging Failed Tests

A failed request does not stop the run. Once all requests are sent, the test fails with a message listing every
failed request with the first assertion it failed, and the Surefire summary shows that list:

```text
[ERROR]   WebStudioTest.multi:11 Failed 4 of 1520 requests:
    test-resources/EPBDS-123/020-get.req: Status code ==> expected: <200> but was: <404>
    test-resources/EPBDS-123/030-list.req: Header Content-Type ==> expected: <application/json> but was: <text/html>
    test-resources/EPBDS-456/020-read.req: Body > content[0] > name ==> expected: <"Main"> but was: <"Other">
    test-resources/EPBDS-789/010-deploy.req: Timeout ==> no response in 10003 ms
```

- **`Timeout`** — no connection or no response came in time; the message tells which and how long the request
  waited. The limits are `http.timeout.connect` and `http.timeout.read`.
- **`Status code`** — the status differs from the expected one.
- **`Header <name>`** — the header does not match the expected value, or is `missing`.
- **`Body`** — the body does not match:
  - a long text or JSON value is cut down to the part around its first difference, found past any wildcard;
  - a JSON body names the path to that difference, and a field present on one side only is `missing` or
    `unexpected`;
  - a zip body names the entry that differs, or lists the `missing` and `unexpected` entries;
  - an XML body shows the XMLUnit description of the first difference;
  - any other body shows the differing lengths or the first differing byte.
- **Any other error** — a `.req`/`.resp` that cannot be parsed (the message names the file), an undefined `${VAR}`,
  a body that cannot be decoded — shows its exception, with the root cause when the message does not tell it.

When a request gets a response but fails a `Status code`, `Header` or `Body` check, the console log shows that
response, and the framework saves its body to `target/responses/` as a `.req.body` file, mirroring the
`test-resources` directory structure. A `Timeout` and any other error save nothing: read the stack trace printed
after the request's `FAIL` line instead.

Compare `target/responses/<path>/<name>.req.body` (actual body) with the corresponding
`test-resources/<path>/<name>.resp` (expected response with headers).

### Application State Left in `target`

The application under test keeps its state — repositories, workspaces, the database — in `openl.home`, configured
by the root `pom.xml` as `target/openl-test-${openl.start.milli}`. The placeholder is resolved by the application
at its own start, so a suite that starts the application several times leaves a home per start, and the homes of
earlier runs stay until `./mvnw clean`. Look into them when a suite fails on repository or workspace state.

- Git marks the objects it writes read-only, and on Windows that attribute alone forbids deletion, so
  `./mvnw clean` used to fail on the first object it met. `DeletableHomeListener` in `server-core` clears the
  attribute when a run ends — the files stay, only their attribute changes.
- The listener is registered through `META-INF/services`, so a new suite needs no wiring of its own; it only
  needs `server-core` on its test classpath, which every suite already has.
- A suite that has to put a file into the home **before** the application starts resolves the placeholder
  itself, creates the directory and re-sets the `openl.home` system property to the resolved path — see
  `itest.studio/demo`, which seeds the settings file a first start of the DEMO package meets. Keep the
  resolved name under `target`, so the listener above still meets it.

### Updating Expected OpenAPI Responses

When REST controllers or OpenAPI annotations change, the large OpenAPI `.resp` files need updating. Key files:

- `itest.studio/simple/test-resources-simple/openapi.json.resp`
- `itest.studio/multi/test-resources/000-openapi.json.resp`

**Procedure:**

1. Run the failing tests to capture actual responses in `target/responses/`
2. Compare expected vs actual JSON to identify structural differences (missing schemas, paths, tags)
3. Insert **only** the missing entries at correct positions — do not regenerate the entire file (keeps git history clean)
4. These files use wildcard `***` for `description`, `example`, `operationId`, and `summary` values
5. Keys are NOT alphabetically sorted — they follow the server's declaration order. Find insertion points by checking the actual response key order.

**Pitfalls:**

- Read and write as binary, splitting on `\r\n` (the files are CRLF — see Line Endings)
- JSON keys like `/projects/{projectId}` contain literal `{}` — when counting braces to find block boundaries, skip characters inside quoted strings
- Verify the resulting JSON is valid before running tests

## Java-Driven Tests

Some flows need logic the declarative framework can't express (WebSocket streams, async waits, computed assertions). Write a JUnit class in `test/` and drive the server through `HttpClient`: `getForObject` / `postForObject` for ad-hoc calls, or `client.test(folder)` to replay a `.req`/`.resp` folder for setup.

### Deploying under a context path

`JettyServer.get().withContextPath("/openl-studio")` deploys the webapp under a context path instead of the server
root, and every `.req` URL then carries that prefix. Use it for what only a non-root deployment reaches — a page
that builds absolute links, or the context root requested **without** the trailing slash, which reaches a `/*`
servlet with no path info at all. The container does not answer that request itself, exactly as a container that
maps the context root to a servlet does.

### Downloading from a Maven repository

`MavenRepositoryTest` of `itest.studio/simple` does not need a Nexus container. A Maven repository is a folder of
files. The `SimpleFileServer` of the JDK serves this folder, and the test sets its address as `maven.repository.url`.

- **The libraries** — Java sources in `test-resources/maven-repository/libraries`. The test compiles them and publishes
  each library with a POM. Do not put their classes on the classpath of the test. The webapp also reads that
  classpath, so the test passes without a download.
- **The local repository** — a temporary folder. Thus each run downloads the libraries again.

### One server per class (performance)

Starting the embedded Jetty + Spring context costs several seconds. Start it **once per class**, not per test/parameter:

```java
@AutoClose
private static final HttpClient client = JettyServer.get().withProfile("multi").start();
```

Share one server and isolate state instead of restarting — e.g. give each parameterized case its own project via a `{PROJECT}` URL placeholder set through `client.localEnv`.

Every request of an `HttpClient` goes through one JDK HTTP client, which keeps its connections open for the next
request instead of connecting anew. Closing the `HttpClient` closes those connections and the client's selector
thread before it stops the server, so a client that is never closed leaks that thread. An idle connection is kept
for 20 seconds (`jdk.httpclient.keepalive.timeout` in `ITEST/pom.xml`), less than the 30 seconds after which Jetty
closes it: the JDK sends a request again on a connection the server has just closed only for a `GET` or `HEAD`.

### WebSocket / STOMP

`StompTester` (in `server-core`) wraps a STOMP-over-WebSocket client:

- There is **one** endpoint, `/ws`, and it is authenticated — by the session cookie or by an
  `Authorization` header, whichever the API chain finds (`/rest/**` and `/ws` share it). An anonymous handshake
  is refused in every multi-user mode.
- `new StompTester(client, client.getWebSocketBaseURL(), Map.of("Authorization", basic))` — the way a multi-user suite connects: the handshake carries its own header, like any API client.
- `new StompTester(client)` — connects to the same endpoint with whatever session cookie the client already
  holds. Enough in single-user mode, where every request is the one user; in multi-user mode sign in first
  (`client.send("005-login-admin")`) or pass an `Authorization` header, or the handshake is rejected.
- `awaitMatching(topic, Type.class, predicate)` returns a future completing on the first matching frame (`awaitFirst` takes any frame). Subscribe **before** triggering the action that publishes, so the terminal frame isn't missed.
- A rejected handshake (e.g. `401` on `/ws` without credentials) makes the constructor throw — assert it with `assertThrows(AssertionError.class, ...)`.

Only OpenL Studio opens a WebSocket, so the Jetty container that serves the handshake is declared once in
`ITEST/itest.studio/pom.xml` rather than in `server-core` — every Rule Services suite would otherwise carry it for
nothing. A new suite that needs a WebSocket and does not sit under `itest.studio/` declares
`org.eclipse.jetty.ee10.websocket:jetty-ee10-websocket-jakarta-server` itself; without it the handshake never
upgrades and the server answers the plain page with `200 OK`.
