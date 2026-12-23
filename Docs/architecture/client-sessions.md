# Client Sessions

OpenL Studio keeps state for each client between its requests: the compiled project, running compilations, test,
run and benchmark results, the debug session, running merges, merge conflicts and comparisons. This page describes
where that state lives and when it ends.

## Two Kinds of Clients

- **A browser** signs in once and sends its `JSESSIONID` cookie with every request. Its state lives in its HTTP
  session, as it always has.
- **A client with its own credentials** sends them in the `Authorization` header of every request: a bearer token
  of the identity provider, a personal access token, or Basic authentication. It opens no HTTP session, and its
  state is kept on the server under the credential it came with.

Without the second kind, every request of a client that does not keep cookies opened a new HTTP session. That
session started without a compiled project, so the project was compiled again on every request, and each session
kept its own copy of the project in memory for 30 minutes.

## The Client Scope

State that belongs to one client is declared with `@ClientSessionScope` (`org.openl.studio.session`), never with
`@SessionScope`. The scope, `ClientSessions`, decides per request:

```mermaid
flowchart LR
    R[Request] --> H{Authorization header<br/>and authenticated?}
    H -->|no| S[HTTP session<br/>of the browser]
    H -->|yes| B{Browser session<br/>of the same user?}
    B -->|yes| S
    B -->|no| C[State kept for<br/>the credential]
```

A request that sends credentials together with the session cookie of a browser the same user signed in to is that
browser calling — the API documentation page, for one — and keeps to its session. Credentials of another user never
reach the state of a session they came with.

A credential is told apart by what it stands for, never by the token value:

- **Personal access token** — the user and the token's public id.
- **Identity provider token with `sid`** — the user and the sign-in (`sid`), which stays the same while access
  tokens are refreshed.
- **Anything else** (Basic authentication, client credentials) — the user.

Controllers and services get the beans as before; the scope finds the right instance.

## A Request That Names Its Client

A request to a transfer link carries no credential: the link is the credential
([MCP File Transfer Links](mcp-file-transfer.md)). The link names the client that asked for it by the key its state is
kept under (`ClientSessions.currentKey`), and the request enters that client (`ClientSessions.enter`): it finds the
client's beans — its pending merge conflict, its compiled project — and keeps the client from being idle while it runs.
A key nothing is kept under any more, after the idle timeout or a reload, enters nothing, and the link is refused. A
browser session has no key, so a browser is issued no link.

## Single-User Mode

In single-user mode every request acts as the one user, so the scope keeps the state of every request for that user,
whatever the request carries: every browser and every other client share it. A client that keeps no cookie, as the
MCP server built into OpenL Studio does for each stateless request, finds the project it compiled and the tests it
ran in its previous request. No HTTP session is opened for that state.

## Lifecycle

- **Idle timeout** — a credential's state ends after the idle time of an HTTP session (`session-timeout` in
  `web.xml`, 30 minutes), counted from the end of its last request. A sweep runs every minute.
- **Running requests** — a credential with a request still running is never idle, however long the request takes.
- **No timeout** — a `session-timeout` of zero or less keeps the state for good, as it keeps HTTP sessions.
- **Application stop or reload** — ends the state of every credential, as a reload invalidates every HTTP session.
- **Destruction** — the same `@PreDestroy` callbacks run as when an HTTP session ends, the latest created bean
  first.
- **Listeners** — a `ClientSessionListener` bean hears of every client of credentials that starts, on the request
  that starts it, and of every one the sweep releases after it was idle. A client the application ends with it is not
  heard of; `ClientSessions.clientsToEnd()` lists the clients before a reload ends them, once a sweep under way is
  over, and stops the sweep, so a listed client ends once. A request that asks for no bean of the scope starts no client by itself, so a listener that
  must hear every client opens it (`ClientSessions.open`), as `SignInAuditor` does for the audit log. A listener that
  fails, or cannot be had, is logged and fails nothing. In single-user mode the listeners hear of nothing and no client
  is listed: the state kept for the one user is no client of credentials.

## No Session for a Stateless Request

- **OAuth2 and SAML** — the `/rest/**` and `/ws` chain reads the signed-in user from an existing session
  (`restSecurityContextFilter`, a `SecurityContextHolderFilter` over `HttpSessionSecurityContextRepository`) and
  never saves one. The bearer and PAT filters authenticate the request alone.
- **Database and Active Directory** — the `/rest/**` and `/ws` chain is built by `HttpSecurity`, whose Basic and PAT
  authentication already hold for the request alone.

## The User Workspace

The user workspace is one per user and is shared by every client of the user: browsers and credentials.
`MultiUserWorkspaceManager.acquireUserWorkspace` counts its holders and `releaseUserWorkspace` releases it only when
the last one ends, so one browser signing out leaves it working for the others. The count is cleared even when the
release fails, so a failure never keeps the workspace from being released later.

## Concurrent Use of One Client

Clients never share a `WebStudio`, but the requests of one client do. `WebStudio` holds one project open, so the
requests of a client work with one project at a time (`ProjectTurns`). Two browser tabs of one session, or two agents
with one token, are one client. In single-user mode, all clients of the user are.

- **A request keeps the project it opened until it is answered.** Requests for the same project work together. A
  request for another project waits until they end, so each request is answered for the project it names.
- **A compilation gives way after 10 seconds.** A request that only waits for its project to be compiled does not keep
  another project waiting longer. It is refused with `409` `project.replaced.message`, never answered with a part of the
  project. OpenL Studio in the browser repeats it once by itself. Any other client repeats it on its own. A request that
  has stored something, such as a workbook written or a file uploaded, is never refused this way.
- **An execution gives way after 10 seconds too.** Tests, a run or a benchmark that still run in the background stop
  then. A read of their results gets `410` `execution.outdated.message`. The measurements of earlier benchmarks are
  kept: a read of the benchmarks gets them with `200`, not `410`, when the project has any.
- **A request that reads or writes its project never gives way.** Another project waits until such a request ends, also
  after the 10 seconds.
- **A trace lets the next project in at once.** A trace in progress does not keep the project. It goes on with the rules
  it started with, and its export runs the same rules. A client has one trace: the start of another one ends it.
  The libraries of the traced project stay open until the trace ends, so both projects are in memory until then. To
  close or delete a project, or to switch its branch, closes them at once. An export that is not finished then gets
  `404`, never a part of the trace. A save leaves them open. Only the save of a renamed project in a repository without
  mapped folders closes them.
- **A status waits for nobody.** The status of a project is read without a turn, so the list of projects never waits for
  a compilation. When another project is opened meanwhile, the status is read again, and the project is `idle`.
- **Reads of one project go first for the same 10 seconds.** After that, a request for the open project waits behind the
  other project. A client that reads one project all the time cannot keep another one closed.

An operation asks for the project with an annotation, as it asks for a transaction:

- `@InProjectTurn` on a method of a Spring bean takes the turn of its `RulesProject` argument. An operation called by
  another one goes on in the same turn.
- `@LockForEditing` takes the turn too, once it is known that the caller may edit the project
  (`ProjectEditAccess`). An edit that is refused stops nothing in another project.
- A write of tables that is compiled in the same step runs in `OpenedProjectService.edit`. It asks for the right to
  edit before it takes the turn, as `@LockForEditing` does.
- The turn ends with the request, not with the method, because the answer is written from the open project.
- The annotation works only on a call from another bean. A turn to open or to write a project is therefore asked for
  through `OpenedProjectService`.
- A request that has waited reads the project again: it may be on another branch now. The annotated method gets the
  project read again as its argument. `@LockForEditing` asks again whether that branch is read-only or held by another
  user.
- An operation that only lets go of what is compiled takes a turn for that step alone, with `WebStudio.inTurn`. A
  switch of the branch, a deletion and the save of a renamed project do so. Any other save lets go of nothing and takes
  no turn. Another project can be read while the repository works. To close a project or to switch its branch asks for
  unsaved changes again after the wait, so a file uploaded meanwhile is kept.
- After a change of a project, `WebStudio.reset(ProjectId)` reads the projects again. It does not wait for the
  executions of that project.
- Work in the background has no request. It takes a turn with `WebStudio.inTurn`. On a pool that all users share, it
  takes one with `WebStudio.launchInTurn`, so no thread of the pool waits for a turn.
- Launched work keeps other projects waiting only once it has begun. While it waits for a thread of the pool, its turn
  gives way after the same 10 seconds. The work stays in the queue of the pool then, and the thread that takes it
  launches it again. When the pool has no room, the work is offered again after a second. `WebStudio.cancelLaunched`
  drops the work that has not begun, and so does the end of the session.

Each change of the project compiles again what the session let go of. Clients that work on different projects at the
same time are faster with a credential each, which gives each one a session of its own. Single-user mode has one
session.
