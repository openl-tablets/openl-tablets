# STUDIO Module — Web IDE

A Spring backend serving a REST API, and a React/TypeScript frontend that draws every screen.

The backend is a Spring web application, not a Spring Boot one: `SpringInitializer`, a listener declared in
`studio-backend/webapp/WEB-INF/web.xml`, builds an `XmlWebApplicationContext` from `/WEB-INF/spring/webstudio.xml`.
From Spring Boot it takes only the condition annotations of `spring-boot-autoconfigure`, such as
`@ConditionalOnExpression` — see
[`mcp-server.md`](../Docs/architecture/mcp-server.md).

## Key Conventions

- **The server renders no page.** Every address answers with the one page the frontend build wrote
  (`AppPageServlet`), and the screen is drawn in the browser; everything else the server answers is REST or
  a WebSocket message. A feature therefore lands as an endpoint plus a React screen — never as a server-rendered
  page or a fragment of HTML. Only a few addresses answer differently, each through a servlet mapping of its own:
  `ApiDocsServlet` answers `/api-docs` with the page the API documentation is drawn on, `StaticResourcesServlet`
  hands a built file (`/assets`, `/icons`, `/licenses`, the favicons) to the container, `UserGuidesServlet` answers
  `/docs` — a file of the user guides goes to the container, `/docs/toc.json` is their table of contents, and any
  other address is the page a guide is drawn on — and the Spring `StudioDispatcherServlet`
  serves the REST API under `/rest` and the WebSocket handshake at `/ws`. The two are different protocols, so the
  handshake is not under `/rest`: a proxy and a timeout treat a long-lived connection differently from a request.
  Both addresses share one security chain. The dispatcher lets a handler answer at its own address only.
- **ACL checks are the last thing a condition evaluates.** A permission probe reaches the ACL database
  through a transaction of its own, while the project state it is weighed against is already at hand, so a
  condition tests the state first and asks for the permission only when the answer still depends on it.
  Compute a permission lazily — never up front "in case it is needed" — and reuse one answer across every
  condition that weighs it (`ProjectAccessService.computeCapabilities` is the worked example). The same
  applies in the large: never ask per branch, per file or per artefact what one question about the project
  answers, and never repeat a question a pass over the same set has already answered.
- **Roles add up, and Delete is asked one level up.** A role on a project adds to the role on its repository and never
  takes away what that one grants: no deny entry is written. Delete on a project deletes what is inside it, not the
  project; deleting the project takes Delete on the level holding it, except for its creator, who owns its access
  list (`AclProjectsHelper`). Both are intended — keep them. The `itest.studio/acl` suites
  `EPBDS-15630_roles_add_up_and_delete_one_level_up` and `EPBDS-14733` (the creator) hold the behaviour, and the user
  guide describes it in
  [Role Inheritance and Conflict Resolution](../Docs/user-guides/openl-studio/administration/04-user-information/01-groups.md#role-inheritance-and-conflict-resolution).
- **Third-party licenses**: the About dialog of the user menu lists the libraries OpenL Studio ships from three files
  under `/licenses`. Vite writes `frontend-licenses.json` (`build.license`: the libraries bundled into the pages, with
  their license texts); the war build writes `backend-licenses.json` (`license-maven-plugin` `add-third-party` through
  `studio-backend/license/backend-licenses.json.ftl`: the third-party jars of `WEB-INF/lib`, with the license text a
  jar ships and the address its POM gives); `studio-mcp` writes `mcp-licenses.json` (a plugin of its bundler,
  `src/build-licenses.ts`: the npm packages the bundle takes code of, with the license file and the NOTICE each
  ships), which its jar carries in `licenses/` and the war unpacks beside the backend list.
  All share one shape — `name`, `version`, `identifier` (an SPDX expression), `text`, `url`, then `notice`.
    - **Every license is an SPDX identifier.** npm packages declare one already, and `npm run build` of `studio-ui` and
      of `studio-mcp` accept only the licenses the `--onlyAllow` of `studio-ui` lists. A POM names its license as it
      likes, so the `licenseMerges` of `studio-backend/pom.xml` turn each name into its identifier, and
      `includedLicenses` fails the war build on a name no merge turns: a new name is merged there, never shown as it
      is. A license either build accepts needs its public text in `PUBLIC_LICENSES` of
      `studio-ui/src/services/licenses.ts`, which a test holds both lists to.
    - **`notice` is the NOTICE a library ships**, the attribution a license such as Apache-2.0 (§4(d)) asks a
      redistribution to carry. Bundling leaves the NOTICE of an npm package behind, so `libraryNotices` in
      `vite.config.ts` adds it to the frontend list.
    - **The war build reads `text` and `notice` from each jar.** It unpacks the `META-INF/LICENSE*`,
      `META-INF/license*`, `META-INF/NOTICE*` and `META-INF/notice*` of every jar into `target/license/files` by the
      path of the jar in a repository (`unpack-license-files`) and runs a copy of the template there
      (`license-template`), since a template reads files of its own folder only: it includes the first LICENSE and the
      first NOTICE of each library as raw text (`.get_optional_template`).
    - **The Docker image adds `server-licenses.json`** beside the two lists, in their shape: the `licenses` stage of
      the root `Dockerfile` lists the Temurin JRE, Jetty, Log4j, the OpenTelemetry agent and, in the OpenL Studio image
      only, Node.js, each with what of its LICENSE and NOTICE it ships, and Alpine Linux, linked to its package index. `jq` stays in that stage. Outside
      the image the file is not found, and the About dialog shows no side for it.
- **Static resources are public.** Every file the build leaves beside the pages — `/assets`, `/icons`, `/licenses`,
  the favicons, the files of the user guides — is listed in `SecurityConfig.staticResourcesFilterChain`, which runs
  no security filters at all. A page is never listed: the application page answers a page of a guide too, so
  `RequestMatchers.userGuideFiles()` admits an address below `/docs` only when its last part ends with an extension,
  the rule by which `UserGuidesServlet` never answers it with the page.
  Of `/rest/public` it lists only what is read before the sign-in, the OpenL and the build information
  (`SysInfoController.OPENL_INFO_PATH`, `BUILD_INFO_PATH`): the system and the HTTP information beside them tell about
  the machine and the request, so they need a signed-in user, and so does a new address there until it is listed.
- **The audit log records who did what.** An action worth accounting for records an `AuditEvent` — a new kind of
  action is a constant of `AuditAction`, with its category and its wire code — in the transaction of the change it
  records, so the two are saved together. A service publishes the event through the `ApplicationEventPublisher` it is
  constructed with, which `AuditService.recordEvent` listens to; a controller may call `recordEvent` itself. Only a
  change is announced, with the values before and after (`AuditChanges`). An event never holds a password or a token.
  The sign-ins come from the
  events of Spring Security, so a new way of signing in publishes them. A new writer of the ACL reads the role it
  replaces and announces both through `AclRoleAuditor`. A `403` of the REST API is recorded by
  `ApiExceptionControllerAdvice`, so a refusal needs no event of its own. An action on a project is announced
  through `ProjectAuditor` once it is done, since no transaction covers a repository. A save of the system settings
  is announced by `SettingsServiceImpl.commit` through `SettingsAuditor`, one event for every save; a new secret
  setting is declared `secret` in its model (`@SettingPropertyName`), so its value never reaches the log and is saved
  encrypted when `secret.key` is set; the settings file is written through `Props.save` only. A setting the
  deployment sets is compared at every start by `EnvironmentSettingsAuditor`, which keeps fingerprints of the
  values through a `SettingsSnapshotStore` and records names only. See
  [`audit-log.md`](../Docs/architecture/audit-log.md).
- **New features** → React in `studio-ui/`
- **DB migrations**: Flyway scripts in `studio-backend/resources/db/flyway/`. A time is a `${timestamp}` column that
  holds UTC, mapped as an `Instant`; Oracle reads it through `OracleInstantTypeContributor`. A text of any length is
  a `${text}` column, a large object on Oracle and SQL Server: nothing sorts or groups by it, and no ordinary index
  holds it, so a search of it reads the table unless a database has an index of its own for it. A value
  one database keeps or reads back differently is written and read back by the `itest.studio/acl` suite, which CI
  runs on every supported database (see [`ITEST/AGENTS.md`](../ITEST/AGENTS.md))
- **Authentication**: Form-based, SAML, OAuth2, LDAP/AD, Personal Access Tokens
- **REST API / OpenAPI**: Externalized descriptions, `@Parameter` vs `@Schema`, enum wire codes, and request
  validation follow strict rules — see [`studio-backend/AGENTS.md`](studio-backend/AGENTS.md)
- **Response field projection**: Clients add `?fields=id,name,modules(id,name)` to reduce JSON to selected fields, including nested objects and arrays (hierarchical, GraphQL-like). Applied globally during serialization (`org.openl.studio.common.projection`) — no controller-side parameter, no configuration. A field an object writes unwrapped into the one holding it (`@JsonUnwrapped`, as `canWrite` among the `capabilities` of a project) is selected by its own name, as the response writes it: `capabilities(canWrite)`. The selection is read before an endpoint declaring a projectable type runs, so a malformed one answers `400` without side effects. Any DTO under `org.openl.rules.*` or `org.openl.studio.*` is projectable, except framework infrastructure in `org.openl.studio.common.model` (errors, pagination wrappers). Errors, binary and non-JSON responses are never touched. OpenAPI integration lives separately in `org.openl.studio.openapi` and registers itself when the projection feature is present. A service may skip building a costly field the answer leaves out: it reads the selection with `FieldProjectionSupport.selectionOf(request)` and asks `FieldNode.selects(path...)`, as `GET /projects/{projectId}` does for `usedBy` and the messages of `compileStatus`.

## Submodules

**Core application**:
- **studio-backend** — the backend and its war (packages: see [Backend Packages](#backend-packages)).
  Its Maven artifact is `org.openl.rules.studio:studio-backend`. Its war is a GitHub release asset: the module is
  installed into the local repository but never deployed
- **studio-ui/** — React/TypeScript frontend (see `studio-ui/AGENTS.md`). Its jar carries the built pages in
  `META-INF/resources`; never deployed to a remote repository, so the war depends on it as `optional` and copies it
  into `WEB-INF/lib` itself
- **studio-docs/** — packs `Docs/user-guides`, and `Docs/ref` under `ref/`, into a jar the war serves at `/docs`;
  never deployed to a remote repository, so the war depends on it as `optional` and copies it into `WEB-INF/lib`
  itself. Its tests validate the guides — see [`Docs/AGENTS.md`](../Docs/AGENTS.md)
- **studio-mcp/** — the built-in MCP server, in TypeScript (see `studio-mcp/AGENTS.md`). Its jar carries
  the server, bundled with its dependencies into `index.mjs` and the chunks it loads on demand, in a non-public `mcp/`
  folder; never deployed to a remote
  repository, so the war depends on it as `optional` and unpacks the folder into `WEB-INF/mcp`. `McpServerProcess`
  (`org.openl.studio.mcp`) runs it with Node.js on the loopback interface, and `McpProxyServlet` serves it at `/mcp`

**Repository & storage**:
- **org.openl.rules.repository** — Repository abstraction layer
- **org.openl.rules.repository.git** — Git repository implementation
- **org.openl.rules.repository.aws** — AWS S3 storage
- **org.openl.rules.repository.azure** — Azure Blob storage

**Supporting modules**:
- **org.openl.rules.workspace** — Workspace management
- **org.openl.rules.jackson** / **org.openl.rules.jackson.configuration** — JSON serialization
- **org.openl.rules.project.openapi** / **org.openl.rules.project.validation.openapi** — OpenAPI generation and
  validation. An OpenAPI file is given to the swagger parser only with the options of
  `OpenApiReferenceGuard.parseOptions` (`../WSFrontend/org.openl.rules.ruleservice.ws.common`), which refuses a
  `$ref` to a remote host outside `openapi.ref.allowed.hosts`, to a local file outside the project and, in an
  OpenAPI 3.0 file, to a missing file of the project
- **org.openl.rules.xls.merge** — Excel merge, comparison of two versions of a workbook, and comparison of the two
  versions of a conflict with their base
- **`../WSFrontend/org.openl.rules.ruleservice.annotation`**, **`.common`**, **`.ws.common`** — modules of OpenL Rule
  Services that `STUDIO/pom.xml` builds as well

## Backend Packages

The full map of `studio-backend/src/org/openl/` is in
[`codebase-tour.md`](../Docs/onboarding/codebase-tour.md). To place new code:

- **REST API of an area** — `org.openl.studio.<area>` (`projects`, `repositories`, `deployment`, `users`, `tags`,
  `settings`, `compare`, `audit`) keeps its controllers in `rest/controller` (`compare/rest`) beside its services and
  models.
  `org.openl.studio.rest` holds only the argument resolvers of pagination; `org.openl.rules.rest` holds the mail,
  management, user and ACL controllers.
- **WebSocket** — configuration and handshake in `org.openl.studio.socket`; notifications to the clients in
  `org.openl.rules.webstudio.notification`.
- **Shared** — `org.openl.studio.common` (exception handling, error and page models, projection, validation),
  `org.openl.studio.config`, `org.openl.studio.session` (client sessions).
- **Security** — `org.openl.studio.security` (security chains, AD, OAuth2, SAML, PAT), `org.openl.rules.security`
  (users and groups; `standalone` for the users of the database), `org.openl.security.acl` (access control lists).
- **Cross-site request protection** — `org.openl.rules.webstudio.web.servlet.CrossSiteRequestFilter` guards
  `/rest/*`, the MCP server `/mcp/*` and the form sign-in `/login`, rejecting a state-changing request from another
  origin unless it is listed
  in `cors.allowed.origins` (CSRF protection via `Sec-Fetch-Site`, or `Origin` over plain HTTP). The SSO endpoints
  (`/login/saml2/**`, `/login/oauth2/**`, `/saml2/**`, `/oauth2/**`, `/logout`) are not mapped, so a SAML or OAuth2
  login redirected back from the identity provider is never mistaken for an attack.
- **OpenAPI** — `org.openl.rules.spring.openapi` (the Spring OpenAPI integration), `org.openl.studio.openapi` (the
  projection in the documentation).
