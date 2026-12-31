# studio-ui — React/TypeScript Frontend

Draws every screen of OpenL Studio: the editor, the projects, administration, user and group management, repository settings and notifications.

## Tech Stack

Always get list of current version of libraries from `package.json` — do not hardcode them here.
Use almost the latest versions when possible.

- **React** + functional components and hooks (TypeScript strict mode)
- **TypeScript** side by side, a workaround to remove once TypeScript 7.1 ships its API and typescript-eslint supports
  it ([typescript-eslint#10940](https://github.com/typescript-eslint/typescript-eslint/issues/10940)):
    - `@typescript/native` is TypeScript 7, whose native `tsc` runs `npm run typecheck`.
    - `typescript` is TypeScript 6 (`@typescript/typescript6`), whose API typescript-eslint parses with. It carries
      no `lib/tsserver.js`, so an editor set to the workspace version falls back to its own TypeScript.
    - The removal: depend on `typescript` 7.1 alone, and drop the `//` note of `package.json` and the comment of
      `eslint.config.js`.
- **Ant Design** for UI components, **`@ant-design/icons`** for icons
- **Zustand** for state management (`appStore`, `userStore`, `notificationStore`, `traceStore`, `settingsStore`,
  `searchStore`)
- **React Router** with `createBrowserRouter`, scoped to backend context path
- **i18next + react-i18next** for internationalization
- **@stomp/stompjs** for WebSocket notifications (reconnecting singleton)
- **Vite** + `@vitejs/plugin-react` (`vite.config.ts`)
- **ESLint** (flat config: `eslint.config.js`) — formatting through `@stylistic`, JSX props sorted by `perfectionist`:
    - `@stylistic/list-style` lays out the items of `{}` and `[]`: `{ a, b }` and `[a, b]` on one line, or, once a
      list wraps, every item on a line of its own between brackets on lines of their own. Parentheses and angle
      brackets are left as written.
    - `eslint-plugin-react-hooks`: the Rules of Hooks and a pure render (`static-components`, `immutability`,
      `purity`) as errors, missing hook dependencies as warnings.
    - `typescript-eslint`: no unused name, no needless type assertion, and no explicit `any` outside the tests.
    - The rules that read types see them through TypeScript 6, so `npm run typecheck` (TypeScript 7) has the last
      word: an assertion the linter calls needless may still be one `tsc` needs.
- **antd-style** for CSS-in-JS (`createStyles`, `createGlobalStyle`) — no SCSS/CSS files
- **@tanstack/react-virtual** draws the rows of a long table as they scroll into sight (`RawTableGrid`)
- **@tanstack/react-query** keeps the reads one screen hands to the next — the reads of `services/keptReads.ts` and
  the list of the projects of `services/projectIndex.ts` — in the one client of `services/queryClient.ts`. Its keys
  are arrays naming every part a read depends on, such as the branch of the project. A change to the workspace
  (`forgetWorkspaceReads`) drops the reads no screen shows and marks the others stale, and a read it overtook on its way
  reads once more. A screen shows a read through `useQuery(query, queryClient)` — the client handed in, so a test draws
  the screen without a provider — from a query of `keptReads` (`projectMigrationQuery` and the like), and reads it again
  after an action or a ping with `useRefetchOn` of `hooks/`. Reads chained one after another, or made on a click, call
  the `read…` functions of `keptReads`, which go through the same client. The tests tell a screen of an answer in a
  microtask (`notifyManager.setScheduler` in `vitest.setup.ts`), so `await act(async () => {})` draws it
- **Vitest** + React Testing Library (`jsdom` environment)
- **CodeMirror** through **`@uiw/react-codemirror`** for the code editor (`CodeEditor`), with the colour schemes of
  the **`@uiw/codemirror-theme-*`** packages
- **react-markdown** with remark/rehype plugins, the CodeMirror grammars through **`@lezer/highlight`** and **Mermaid**
  draw the user guides (`containers/userGuides`)

## Project Structure

```text
src/
├── App.tsx              # Root: error boundary, auth gate, router mount
├── index.tsx            # Entry: inits i18n, mounts App
├── components/          # Reusable widgets (accessManagement/, form/, modal/, schemaForm/, values/, shared)
├── containers/          # Feature screens (System, Security, Users, Groups, Tags, Repositories, Trace, execution, Merge…)
├── contexts/            # PermissionContext, SystemContext, GroupsContext
├── providers/           # AppThemeProvider (appearance, theme, density), SecurityProvider (System/PermissionContext)
├── hooks/               # Shared hooks (forms, global events, websocket, scripts)
├── layouts/             # DefaultLayout, AdministrationLayout
├── pages/               # Standalone routes (403/404/500, Login)
├── routes/              # Router config (createBrowserRouter)
├── services/            # apiCall.ts (REST wrapper), websocket.ts, traceService.ts, config.ts
├── store/               # Zustand stores (re-exported from index.ts)
├── locales/             # i18n bundles (*.en.ts), registered via addResourceBundle
├── types/               # Domain typings aligned with backend DTOs
├── constants/           # Domain constants (roles, repositories, system flags)
└── utils/               # Error handling and helpers
```

## Boot Sequence

The build writes two pages (`build.rollupOptions.input`):

1. `index.html` → an inline script paints `color-scheme` from the remembered appearance (`openl.theme.mode`,
   mirrored by a test against `THEME_MODE_KEY`) so a dark reader sees no white flash, then `index.tsx`
   initializes i18n and mounts `App` into `#appRoot`.
2. `App` fetches the user profile, blocks rendering until auth completes, then mounts the router inside
   `AppThemeProvider` and Ant Design's `App` provider (with `PopupsBridge`, see Quality Rules), and initializes
   WebSocket notifications and the telemetry (see **OpenTelemetry**). A user without an email or a display name gets
   the profile completion dialog alone, with no router behind it. The server refuses what a screen would read.
3. `api-docs.html` → `api-docs.tsx` mounts `ApiDocs` alone. The REST API documentation is read without logging in,
   so it carries no shell, no router and no auth bootstrap; the server answers `/api-docs` with this page and
   redirects the former `/rest/api-docs` to it.

## Key Patterns

- **REST**: always use `services/apiCall.ts` — it prepends `CONFIG.API_ROOT` (the deployment context path plus
  `/rest`, the one prefix the REST API is served on), handles JSON/text, surfaces validation errors, and updates
  `useAppStore` flags for 401/403/404/500. A call that needs a raw URL instead — a browser download, a viewer
  source — builds it from `CONFIG.API_ROOT` too, never from a literal. `apiCall` sends a request once more when the
  server refused it for another project of the session (`409` `project.replaced.message`).
- **Numbers**: a JSON answer is read with `parseJson` of `utils/exactJson.ts`, in `apiCall` and in the reads of
  `services/execution.ts`. A number a `double` does not hold — a `BigDecimal` of many digits, a whole number beyond
  2^53, a negative zero — arrives as an `ExactNumber` holding its text; every other number stays a `number`, a
  `BigDecimal` a `double` holds included, and is shown the way a `double` is.
  `JSON.stringify` writes an `ExactNumber` back as the same number, so the input sent, a saved response and a copied
  value keep the digits. `components/values` shows it as written, with no smart format. Code that walks a value
  treats it as a simple value (`isExactNumber`), not as an object. The input schema marks a `BigDecimal` with
  `format: decimal`; a number field without it is a `double`, and the form says what it will be rounded to.
- **Sign-in**: a 401 sets `showLogin`, and `App` reloads the page, the context root included. Only the server knows
  the sign-in it is configured for — the login form or an identity provider (SAML, OAuth2) — and it brings the user
  back to the page afterwards. Opening `/login` directly would not: under SSO the server guards `/login` too, and
  the identity provider would return the user to the login form. A page that comes back from the reload still
  signed out opens the login page instead: whatever served it guards no page, as the Vite dev server does not. The
  tab remembers the reloaded page in `sessionStorage` until the login page is opened for it or the user signs in,
  so a session lost after a sign-in is reloaded through the server again.
- **Raw table reads**: the Tables API sends each style of a read once (`styles`), and a cell and a piece of its text
  name theirs by index, a piece by where it ends in the text. The services that read a table — `getRawTable` of
  `services/modules.ts`, `traceService.getRawTable`, `getComparisonTable` — expand it on arrival
  (`services/rawTables.ts`), so a screen reads `cell.style` and `run.text` as objects, every cell of one style sharing
  one. Each cell names the lines it draws itself; `RawTableGrid` draws each line two cells share once, on the upper or
  the left cell, the wider one winning (`collapsedBorders` in `components/rawTableStyle.ts`). A read with the styles
  also says what the cells of the whole table mean (`regions`, `groups`, `signature`), which a screen turns into the
  `roles` of the grid once per read (`rolesOf`).
- **WebSocket**: `services/websocket.ts` connects to `${CONTEXT}/ws`, built from `document.baseURI`. The handshake has
  an address of its own, so it is not under `CONFIG.API_ROOT`. A screen listens to a topic through `subscribeTopic`
  (`services/stompTopic.ts`), which keeps one server subscription per destination, and `useWebSocket` tells it
  whether the connection is there.
- **User guides**: `/docs/*` opens `containers/userGuides`, loaded as a lazy chunk with everything it draws the guides
  with; Mermaid is a chunk of its own, loaded with the first diagram, and so are the code grammars and the colour
  schemes of the code editor, shared with it and loaded with the first code block (`HighlightedCode`) or the first
  table holding code (`useCodeHighlighter` of `hooks/`). The guides are files rather than REST, so
  `services/userGuides.ts` reads them with `fetch` from `${CONFIG.CONTEXT}/docs` instead of `apiCall`. The syntax a
  page may use is set by the validator of `STUDIO/studio-docs`, see `Docs/architecture/embedded-user-guides.md`. The
  search indexes the pages in a module worker
  (`guideSearch.worker.ts`), and on the page itself where no worker starts — under `_REACT_UI_ROOT_` the scripts come
  from another origin than the page, so the fallback is what a developer sees. A worker has no DOM: code it imports must
  not touch `document`, which `vite.config.ts` enforces for the one package that does (`domlessEntityDecoder`), and
  the pages take that build too (see **About**). A bare `#heading` link resolves against `<base href>`, the root of
  the application, not against the page: a link to a heading — in a page or in its outline — goes through the router
  with the address of the page.
- **OpenTelemetry**: once the user is signed in, `startTelemetry` of `services/telemetry.ts` reads `GET /rest/telemetry`
  — the service name, the resource attributes, and whether traces and metrics are sent, which the server derives from
  its `OTEL_*` environment. When either is, it loads `services/openTelemetry.ts`, a lazy chunk with the OpenTelemetry
  SDK, which traces every `fetch` of the page, carries the trace on in `traceparent`, and records
  `http.client.request.duration` from the request spans. The SDK posts OTLP/HTTP to `/rest/telemetry/v1/*`, which the
  server relays to the collector; those posts are not traced. The metrics are deltas, so an idle tab posts nothing and
  does not keep its session alive, and the tabs of many users add up in one series. The fetch instrumentation is the one
  of `@opentelemetry/browser-instrumentation`: the one of `@opentelemetry/instrumentation-fetch` is deprecated. A span
  records the address of a request through `redactedUrl`: no credentials, no values of the query, no token of an e-mail
  verification, no fragment; a new address that carries a secret in its path is added to it.
- **About**: the **About** item of the user menu opens `containers/header/AboutModal`, a lazy chunk loaded the first
  time About is chosen. It shows the version, the build date (`openl.build.date`, in the UI language) and the license
  of OpenL Studio — LGPL v3, a link to its text on gnu.org — then reads the lists of third-party libraries once
  (`services/licenses.ts`). `build.license` in `vite.config.ts` writes the frontend list,
  `dist/licenses/frontend-licenses.json` — the libraries the pages bundle, each with its license text — and
  `libraryNotices` adds the NOTICE each package ships. It skips a library only a worker bundles, so a worker must not
  bundle one the pages do not. The war build writes the backend list beside it, and the Docker image a third list of
  the software it runs the webapp on, which the dialog shows only where it is found; see `STUDIO/AGENTS.md`. A side
  of the dialog draws its libraries only while it is expanded; the sides scroll in the one body of the dialog, which
  keeps to the window, under the title of the side. A license is an SPDX expression. The license text a library ships
  opens in a new window as plain text (`openText`); a library shipping none links each standard license of the
  expression to its public text (`PUBLIC_LICENSES`), or, naming no standard license, to the `url` of the list. A
  library with a NOTICE opens it as plain text too.
- **Execution results**: a screen that follows a run, a test run or a benchmark over the socket reads the result
  once while it goes on (`get*` in `services/execution.ts`, answered `202` until the end). It retries a `202`
  (`read*`) only after the status says the execution ended. Each result screen also reads
  again after every quiet spell of `useQuietSpells` while it waits, even when the socket is disconnected: an end
  the socket drops, just as the screen subscribes or while it reconnects, reaches nobody. An execution that has
  said it ended counts no spell. A confirmed missing result also ends the wait, so the screen stops polling and
  shows that no result is available. For completed benchmarks, a missing saved list shows an empty measurement
  list; a missing project while a benchmark is pending remains an error. The server reports a benchmark failure only
  once, so the screen shows the failure of a read that was replaced.
  While an execution goes on, its screen offers Stop (`useStopExecution`, `stopExecution` of `services/execution.ts`)
  and, once it is stopped, says so. A stopped benchmark shows the measurements before it. A test run that stopped by
  itself shows the tables that ran under a note that it stopped. Polling of tests and of a run ends once Stop answers.
  Polling of a stopped benchmark goes on until its measurements are read, as Stop does not wait for them. A `410` from a
  read says a project was changed or reloaded, or another project was opened, since the execution started
  (`isOutdatedExecution`). The server dropped what it produced. The screen says why instead of showing no results, or
  the results it showed.
  The results are shown only at `/execution-results`, the one named browser window Test, Run and Benchmark share; the
  editor shows no results dialog. A launch opens the window in the click handler, before the execution starts
  (`launchInWindow` of `services/executionWindow.ts`): starting waits for the project to compile, and a browser refuses
  a window asked for once the click is old, so no launch starts on its own after a read (a table that takes no input
  still shows its panel and button), and the panel reads the ids of every case of a table of several pages as soon as a
  case is left out, not at the click (`TableInputLauncher`). A window that shows the results already is focused, not
  loaded again, and follows the launch through the browser storage event; any other is sent to the results page. The
  request is published once the window is open: the window says the execution is starting until the start answers, then
  follows it, or says why it could not start. A refused window, or a launch the browser will not store, starts nothing
  and publishes nothing, so an open window keeps what it showed, and the launch panel says what to allow
  (`WindowRefusals`). The window reads the latest launch after a refresh. Every launch, including a run saved straight
  to a file, writes a new id even when its options match the previous launch, so an open window follows it. A table link
  in the window asks the original editor's router to navigate and leaves the results window open; a refused focus does
  not undo navigation.
- **State**: Zustand stores in `src/store/`. Use selectors that subscribe to specific slices to avoid re-renders.
- **A choice kept in the browser** — a setting, a theme, the size of a panel, a folded panel, a view or a grouping —
  is a `storedSetting(key, default, codec)` of `utils/localStore.ts`, under a key of its own in `localStorage`. It
  stores a choice only while it differs from the default: writing the default removes the key, so a browser keeps
  nothing for a reader who changed nothing. A missing key, a refused storage and a text the codec does not read
  give the default. The codecs keep a value as plain text — `booleanText` (`true`/`false`), `plainText`,
  `oneOf`, `numberBetween` — and `jsonText` only for a value of several parts (the grouping levels, the
  arrangement of the filter rail). A module exports the setting itself (`themeNameSetting`, `groupingSetting`,
  `filterLayoutSetting`), not a pair of functions around it, and a component holds it with
  `useStoredSetting(setting)` of `hooks/`, which keeps every change at once. Only a component that also changes
  the value without keeping it pairs `useState(setting.read)` with `setting.write` itself: the drag of a panel's
  edge, kept once the drag ends, and the free-form tables a screen lists for one visit. What is handed between
  windows rather than chosen — the launch of an execution, the trace launch counter — is no setting and keeps
  `readStored`/`writeStored`.
- **Routing**: `createBrowserRouter` with `CONFIG.CONTEXT` as basename. Admin features under `administration/`
  with `AdministrationLayout`. A project (`projects/:projectId`) is a child route of the Projects list: `ProjectsHome`
  stays mounted and shows the project in place of the list, so its rail — the Filters and Tree views, the tree and
  what it read — stays while the reader moves between the list and the projects. While a project is shown the list
  reads its parameters from the filters it saved, and a change of them leads back to the list; a link back to the list
  that names no parameters finds it as it was left, as a first visit does. Each project gets a
  page of its own (the outlet is keyed by the project), so nothing read for one project shows under another. The page
  tells the tree what it shows, and that it read its project again, through the outlet context
  (`useReportProjectRail`).
- **i18n**: bundles in `src/locales/*.en.ts`, registered as namespaces. Reference keys like `t('common:menu.users')` or
  `t('system:tabs.repositories')`. A key that no bundle defines renders as the key itself, and component tests mock `t`
  so they cannot notice — `src/locales/lookups.test.ts` resolves every literal `t('…')` and `i18nKey` in the sources
  against the bundles and fails on the first miss.
- **Formatting numbers and dates**: a number on a screen is written in the **UI language**, never in the locale of
  the machine the browser runs on; a date follows the **Date & Time** settings, below. Take the language from `useTranslation()` — `const locale =
  i18n.resolvedLanguage ?? i18n.language` — and pass it to `new Intl.NumberFormat(locale, …)` or
  `new Intl.DateTimeFormat(locale, …)`; see `formatFileSize` in `utils/fileSize.ts` and the formatters
  in `containers/execution/benchmarkMetrics.ts`. Never call `toLocaleString()`, `toLocaleDateString()` or
  `new Intl.*(undefined, …)`: those follow the reader's operating system, so an English screen shows `6,84` and
  `2 284` on a Russian or German machine, and every test that reads such a number passes on CI and fails on that
  machine. A formatter kept out of a component takes the locale as an argument rather than reading it itself.
  A test mocks `react-i18next` with the language alongside `t`:
  `useTranslation: () => ({ i18n: { language: 'en', resolvedLanguage: 'en' }, t })`.
  A date is written through `utils/dateFormat.ts`, never formatted by a screen itself: `formatDate`, `formatDateTime`
  and, to the minute, `formatDateTimeToMinute` for a moment the backend answers in ISO 8601, shown in the time zone of
  the browser, and `formatLocalDateTime` for a date with no time zone — a date property, or a cell the compiler types as
  a date (`RawTableGrid` reads the type from the roles of the read) — which is never shifted and shows its time only
  when it holds a time of day. They write it in the **Date Format** and the **Time Format** of **My Settings**,
  `dateFormat` and `timeFormat`, each a day.js pattern the menu offers (`DATE_FORMATS`, `TIME_FORMATS`); a date with its
  time is the date, then the time. Either one empty, as it is by default, stands for the regional settings of the
  browser (`systemPatterns()`), which each list offers first, marked **System**. The regional settings of the browser are read once for the page, so a function
  that writes a date costs no `Intl` call: a table of
  thousands of date cells hung the page for seconds when each cell read the regional settings anew. A date picker
  shows its date in `datePickerFormat()` and sends it in ISO 8601. The table API omits trailing zeros in
  fractional seconds, so the cell editor accepts one, two or three digits after the decimal point.
  Keep the date object passed to the cell's date picker stable while the cell value stays the same. Calendar
  clicks also redraw the table, and a new date object resets the calendar to the selected month.
  Every component that writes a date — through these functions, `versionLabel` or a picker — calls
  `useDateFormats()`, which subscribes it to the date and time settings so a change redraws it at once. A `useMemo`
  that formats a date hands the patterns `useDateFormats()` answers to the functions that write it and names them
  among its dependencies, so it is worked out again in the new formats.
  The backend sends no date formatted for display. A version of a table is labelled by `versionLabel` of
  `utils/tableVersion.ts`, from its `name` and the `dimensions` the backend answers. A value of a run, a test or a
  trace comes as JSON, which tells a date only by its text: `describeSimpleValue` of `components/values/valueTree.ts`
  writes text holding a date and a time with no time zone, as the backend writes a date, `2020-07-01T10:30:00.000`,
  through `formatLocalDateTime`. A date field of the input form is told by its schema, shown the same way and sent
  in ISO 8601.
  What the machine is asked for on purpose is what the *reader* supplies rather than reads:
  `Intl.DateTimeFormat().resolvedOptions().timeZone` in `services/repositories.ts`, because the backend wants the
  reader's own zone, and `datePickerFormatForLocale()` and `timeFormatForLocale()` called without a locale by
  `utils/dateFormat.ts`, which a date or a time is written in while its format is the **System** one, because the
  reader asked for the regional settings of their browser. Both are deliberate; anything else that follows the machine
  is a defect.
- **Permissions**: `SecurityProvider` derives system flags from the backend. Use `PermissionContext` and `SystemContext`
  to gate features (e.g., `isUserManagementEnabled`, `isExternalAuthSystem`).
- **Forms**: `components/form` wraps Ant Design inputs. `hooks/useIsFormChanged.ts` drives dirty-state detection.
- **Styling**: CSS-in-JS via `antd-style`. Component styles live in co-located `*.styles.ts` files using
  `createStyles(({ css }) => ({ ... }))`; consume with `const { styles, cx } = useStyles()` and apply via
  `className={styles.foo}`. Global styles use `createGlobalStyle` (see `src/App.styles.ts`, mounted as
  `<AppStyles />` inside `<AntApp>`). Prefer component-level scoped styles over global overrides.
- **Appearance**: `AppThemeProvider` (antd-style `ThemeProvider`) gives the application the light or dark appearance
  the user picked in the header's `ThemeSwitch`, or the one the operating system asks for. The choice lives in
  `localStorage` under `openl.theme.mode` (`utils/themeMode.ts`), defaulting to `auto`. Read the appearance with
  `useThemeMode()` from antd-style, or `isDarkMode` inside `createStyles`. The provider passes
  `defaultAppearance={appearanceOf(themeMode)}`, because antd-style starts every appearance as light and
  switches in an effect — without it a dark reader sees a white frame on every load. `App` mounts the provider
  and `AppStyles` before the auth gate, so the surface is painted while the profile is still loading. A
  third-party widget with a theme of its own (CodeMirror in `CodeEditor`) is handed the theme and the appearance
  too (`editorTheme`). The provider also keeps the `theme-color`
  meta on the surface colour in force and the `color-scheme` of the root element on the appearance in force, so the
  scrollbars and the native controls follow a switch. It sets `color-scheme` in the element's own style, where
  `index.html` paints it first: a rule of a stylesheet does not override that. `AppStyles` sits directly under the
  provider, so the loading fallback is themed as well. It also colours the scrollbar a long drop-down list (`Select`,
  `AutoComplete`) draws itself (`--rc-virtual-list-scrollbar-bg`): Ant Design leaves it dark grey in every appearance.
- **Theme**: the same switcher picks the theme — `THEMES` in `styles/themes.ts`, remembered under
  `openl.theme.name` and defaulting to `standard`, which is Ant Design's own. Every other theme is the colour scheme
  of a well-known code editor, in a light and a dark variant that the appearance picks between; a pair of schemes
  such as Dracula and Alucard counts as one theme. A variant names the editor's background, text and accent
  (`EditorColors`) and the hues it writes a value, the name of a method called, of a type and of a member in
  (`SyntaxHues`: `call`, `type`, `field`). `appTheme(name, isDarkMode)` turns them into
  the application-wide Ant Design tokens: the editor's background becomes the background of every container, and
  the page, the borders and the raised surfaces are mixed from it, because Ant Design's own derivation turns a
  tinted background grey. The provider hands the token it works out to its `customToken`, where
  `paletteOf(token, name, isDarkMode)` reads the `Palette` off it, and `AppStyles` republishes it as the `--openl-*`
  custom properties. The CodeMirror schemes themselves live in `styles/codeMirrorThemes.ts` (`SCHEMES`: the theme
  each package builds, with Alucard and the Gruvbox Light styles drawn there, since no package ships them): they
  bring CodeMirror along, so they load only with the first editor or code sample, and
  `THEMES` keeps copies of the colours the screens need before that — `codeMirrorThemes.test.ts` and
  `codeHighlight.test.ts` keep the copies in step. Adding a theme means an entry in `THEMES` and in `SCHEMES`
  (both appearances) plus its name in `common.en.ts`; `listPageTheme.test.ts` holds every palette to 4.5:1 for text
  and 3:1 for links and primary buttons. A test draws in a theme through `renderInTheme` and reads a palette
  through `paletteFor` (`src/testing/theme.tsx`). The code samples of the guides and the code of a table in the Studio
  look take the theme's highlight style as inline colours (`utils/codeHighlight.ts`, which adds the `openl` and
  `tbasic` grammars of OpenL expressions to the languages of the guides), so they look as the same code does in the
  editor, and every block wears
  the editor's background and text (`codeBlockColors`) from the start, before the grammars load.
  The palette in force also travels as the **`openl` custom token** (`styles/customToken.ts`), so a style that
  needs a real colour reads `token.openl.…` inside `createStyles` instead of importing a palette. A module that
  only refers to the colours calls on no Ant Design while it loads — `PALETTE_KEYS` names them up front, and the
  palette is read off the token the provider works out — because many tests mock `antd` whole. A test whose screen
  asks Ant Design for a colour itself keeps the real `theme` export under such a mock (`vi.importActual`): the theme
  switch, which shows Ant Design's own accent beside the standard theme.
  A table of a workbook does too, since its colours come from `paperToken()`.
  A theme scoped to one area (`ProjectsThemeProvider`) nests another antd-style `ThemeProvider` and passes the
  appearance through. Ant Design lays a nested theme's token over the parent's, so the scoped theme inherits the
  colours of the application and adds only its own shape, drawn in the token and the palette the application's
  provider carries (`useTheme()`). A bare Ant Design `ConfigProvider` is not enough: `createStyles` takes its token from the
  nearest **antd-style** provider, so a `ConfigProvider` would restyle the Ant Design components and leave the
  co-located styles on the application-wide token.
- **Density**: the same `ThemeSwitch` offers the compact density, remembered in `localStorage` under
  `openl.theme.compact`. It is an Ant Design *algorithm*, not a set of tokens, so it is added through
  `densityTheme(compact)` from `AppThemeProvider` and read with `useAppTheme()`. antd-style builds the algorithm
  chain as `[appearance, ...theme.algorithm]`, and a nested provider starts that chain again — so **every scoped
  theme merges `densityTheme(compact)` in**, or its area stays comfortable inside a compact application.
- **Settings live in the browser.** **My Settings** are picked in the header's `SettingsMenu`, beside `ThemeSwitch`, and
  kept in `localStorage` alone, each setting as text under a key of its own, `openl.settings.<name>`
  (`userSettingKey` and `useSettingsStore` of `store/settingsStore.ts`); a setting at its default is not stored, so
  picking the default removes its key. The user profile carries none of them, so they follow the browser, not the
  user. A stored value this version does not know falls back to the default of that one setting. A change made in one tab reaches every
  other tab at once (the `storage` event), and a pick there keeps it. A screen reads a setting with
  `useSettingsStore(state => state.settings.…)`; a new setting is a field of `UserSettings` with its default in
  `DEFAULT_USER_SETTINGS`, and a row of `SettingsMenu`. A screen that starts a test run, or shows its results, starts
  from `savedTestsOptions()` of the same store.
- **The user menu** (`containers/header/UserMenu`) lists **My Profile**, then **Personal Access Tokens** where
  `isPersonalAccessTokenEnabled`, then **Administration** for an administrator, **Help**, **About** and **Sign Out**.
  The side menu of the administration pages lists **My Profile** and **Personal Access Tokens**, never the settings.
- **The actions of a screen sit in the header**, between the tabs and the settings, not in a band of the screen: the
  **Projects** tab puts **New Project** there. The screen wraps its actions in `HeaderActions`
  (`components/HeaderActions.tsx`), which draws them into the `HeaderActionsSlot` of the header through a portal, so
  they keep the state of the screen and leave the header with it. A test of the screen renders `HeaderActionsSlot`
  beside it, or the actions are not drawn.
- **The trail switches what it names.** The project, the branch and the module in the trail of a project screen are
  each a `CrumbSwitcher` (`components/CrumbSwitcher.tsx`): plain text with a caret, its list read when it first opens
  and narrowed by a search box of its own. `ProjectSwitcher` and `BranchSwitcher` wrap it on the project page and on
  the screens of a module alike. Handed `recent` keys, the list leads with those items, the latest first, and goes on
  with the others by name after a line (`recentFirst`). The recent projects and the recent branches of each
  repository live in `localStorage` (`recentProjects`, `recentBranches` of `utils/recentChoices.ts`, ten each): a
  screen showing a project remembers it and its branch (`useRecentVisit`), and a branch switched to is remembered. A
  project is forgotten once it is deleted (`deleteProject`) or the list of projects no longer holds it; a branch once it
  is deleted (`DeleteBranchModal`) or the branches of its repository (`getDesignRepositoryBranches`) no longer hold
  it. The branches of a project hold only the ones the project is on, so they never prune the repository's list. A
  switcher reads its list through `useRecentChoices`, which draws it again whenever that list changes — by another
  switcher on screen or in another tab — so a list read once never shows an order gone stale. A list stays the same
  array until it changes, so a change in one repository draws no switcher of another.
- **One search, in the header.** OpenL Studio has a single search field, `containers/header/HeaderSearch`, in the
  header between the name of the application and the tabs, where a reader of a mail client looks for it. Every screen
  `DefaultLayout` draws is searched from it, with the same keys and the same look; no screen has a search box of its
  own. The decision and its rules:
    - **It searches what the screen shows.** A part of the screen hands the field a *scope* through
      `useSearchScope` (`hooks/useSearchScope.ts`): an id, the name of what is searched, the placeholder, the text
      and where a change of it goes. The part keeps the text and filters by it, exactly as it did for a field of its
      own — in its state, or in the `q` of the address where a link must carry the search (the projects, the
      deployments). The scope leaves the field when the part leaves the screen, or while it passes `null`: a tab
      that is not shown, a history that cannot be searched.
    - **The field is drawn as the formula bar of a workbook.** A *name box* says what is searched (**Projects**,
      **Revisions**, **Tables**), then comes the text, then the control of the screen; focused, the whole field wears the
      ring of a picked cell. It takes its shape and colours from the Ant Design token alone, so it follows every
      theme, appearance and density. On a narrow window the field shrinks before the tabs fold into their overflow,
      and the name of the application gives way to it.
    - **The scopes.** Each name is a key of `common:search.scopes`, so the field speaks one vocabulary.

      | Screen | Scope | Searches |
      |---|---|---|
      | Projects | `projects` | The list, and the tree beside it, by the same text and the same fields |
      | Deployments | `deployments` | The deployments of the repository |
      | A project, **Revisions** | `revisions` | The history, on the server |
      | A project, its tree of projects | `projects-tree` | The tree, and the files of the projects unfolded in it; a panel, see below |
      | A module | `tables` | The tables of the module, by name; Enter searches every cell of the project, see below |
      | Localization | `messages` | The keys of the rail |
      | User guides | `guides` | The text of the guides; the results take the place of the contents |
      | Users, Groups | `users`, `groups` | The table |
    - **A screen with several things to search** offers them all: the name box turns into a list. The main part of
      the screen has the field first; a panel beside it registers as `secondary` and takes the field only once the
      reader picks it, or while the main part has nothing to search (the tree of projects on the **Overview** of a
      project). Each scope keeps its own text. A panel that shows what the main part shows is no scope of its own:
      the tree of the projects page is narrowed by the text of the list (`search` of `ProjectsTree`). Both find a
      project by its name, author, branch and tags (`projectMatches`), and the tree keeps a group whole when its
      own name holds the text.
    - **The control of the screen** is one icon at the end of the field (`action` of the scope): a list of places
      to look in — the guide to search, how far a module searches the cells. The first place of the list is the usual
      one; any other colours the icon, so a changed search is told at a glance, and the guides name it in the name
      box.
      What a screen filters by besides the text — the grouping of a tree, the technical revisions — stays on the
      screen, beside what it filters.
    - **Enter sends the text off** where a scope asks for it (`onEnter`), trimmed; the field shows the Enter key
      once there is a text to send, and keeps the text. A module filters its tree by name as the reader types, and
      Enter searches every cell of the tables of the project on the server (the `text` of the Tables API, whatever
      the case of the letters), never one module alone. The control of the field chooses how far, as the `scope` of
      the API: **This Project** (`project`, the usual) or **This project and the projects it depends on** (`all`); a
      choice made while results are shown searches their text again. Enter pressed again on the same text reaches
      the projects it depends on too, and another text goes as far as the control says. The text and the scope go
      into the address (`find`, `scope` — `all` only), so Back returns to what it found, and
      `ModuleSearchResults` lists the tables found in place of the table and its properties, by module or by project
      and module, a table opened under its line with the cells holding the text marked. Opening a table found, or one of the tree,
      takes `find` out of the address; a search asks before it puts edits on screen away. The tree keeps the text it
      is filtered by, so a key typed redraws the tree alone; the screen clears it (`filterResets` of
      `ModuleTablesTree`) once the results go away by anything but a table picked in the tree — a table opened from
      them, **Close Results**, Back — so the reader lands on the whole tree, and the reach of the search goes back to
      the project with it; a table picked in the filtered tree keeps the filter that led to it, and the reach. Following a link in a table clears it too. A table found in another module or project opens on the screen of its own module.
    - **A screen with nothing to search** searches the projects: the field is never missing and never disabled.
      Nothing happens until Enter, which opens the projects list with the text (`/projects?q=…`) and lets the text
      go. The field knows the fallback by what it does, not by its id.
    - **Keys.** `/` brings the caret to the field from anywhere outside a text field and a dialog; the field shows
      no hint of that key. A `/` the screen took already (`defaultPrevented`) stays with it: typing on a
      picked cell of a table opens the cell with that character. Escape puts the field back to its default — clears
      the text and hands the control of the screen its first choice — then leaves the field. Every
      scope filters as the reader types, the part debouncing what costs a request; Enter acts only where a scope asks
      for it (above).
    - **What is typed wins while the caret is in the field.** The text of a scope comes back from its screen a
      render later, and from an address later still, so the field shows its own draft while it has the caret and
      the text of the screen otherwise — on a blur, on another scope, and when the screen changes the text itself
      (**Clear search**). A caret that comes back goes on from the text of the screen, not from what was typed
      before it left. Opening the control of the screen leaves the caret in the field, and the text just typed. A key an input method takes to compose a text — Enter that confirms a word, Escape that
      cancels it — is left to the input method.
    - **A search that stays where it is.** The header is out of reach behind a dialog, a dropdown and a popover, and
      a window without the header has none: the filter of a switcher (`CrumbSwitcher`), of a column, of the table
      graph, and the windows of the trace, the comparison and the execution
      results keep a field of their own, drawn with `components/SearchInput`. A part shown both ways says which it
      is: `RevisionsPanel` is searched from the header on the tab of a project (`headerSearch`) and by its own box
      in the dialog of the module editor.
    - **Adding a search to a screen** is a call of `useSearchScope` and a name in `common:search.scopes` — never an
      input. The part that keeps the text registers the scope, not a control drawn beside it: the history of a
      project is searched through `RevisionsPanel`, which holds the text and reads the history by it. The store (`store/searchStore.ts`) is imported from its own module, not through `store`, which many
      tests mock whole. The field takes the texts it draws from the store and calls the handlers of the latest
      render, so a screen may hand it new functions on every render at no cost.
    - **Tests** render a screen without the header and drive the search through `src/testing/search.ts`:
      `searchFor(text)` types, `searchScope(id)` reads what the screen offered, `pressSearchEnter()` sends the text
      off, `chooseInSearch(value)` works the control, and `searchScopeOf(id)` builds a scope for a test of the field. `HeaderSearch.test.tsx` covers the field itself.

## Development

```bash
npm install                    # Install dependencies
npm run start                  # Dev server (proxied to backend)
npm run build                  # Production build with license check
npm run serve                  # Serve built bundle locally
npm run lint                   # ESLint
npm run typecheck              # tsc --noEmit
```

Docker dev: set `_REACT_UI_ROOT_: http://localhost:3100` in root `compose.override.yaml` under the `studio` service.

Maven, from the repository root: `./mvnw clean install -pl STUDIO/studio-ui` runs `npm install` +
`npm run typecheck` + `npm run lint` + `npm run build` + `npm run test` via `frontend-maven-plugin`. Bundled UI is
published relative to `CONFIG.CONTEXT`. Each step after the install has a switch of its own — `-Dnpm.test.skip`,
`-Dnpm.typecheck.skip`, `-Dnpm.lint.skip`, `-Dnpm.build.skip` — for a build that needs only some of them.

An ESLint error fails the build; a warning does not, yet it needs attention all the same. Run `npm run lint` after
every change, leave no error behind, and deal with each warning the change brings — the build alone lets a warning
pass unseen.

## Testing

Tests are co-located with sources (e.g. `src/containers/DeployModal.test.tsx` next to `DeployModal.tsx`). Run all with
`npm test` (`vitest run --coverage`); watch mode with `npm run test:watch`.

- Mock the `services` module for API calls and `react-i18next` for translations.
- Vitest clears every mock's call history before each test. Put calls that a test asserts in the test body or its
  `beforeEach`; calls made at module scope, in a setup file, or in `beforeAll` are cleared before the assertion runs.
- `vitest.setup.ts` polyfills `MessageChannel`, `ResizeObserver`, `matchMedia`, and `getComputedStyle` for jsdom. The
  `MessageChannel` polyfill delivers messages via `setTimeout(0)` — required for React's scheduler to commit
  async-scheduled state updates.
- **jsdom computes styles as a browser does at 1024×768**, a size no test can change:
    - a `var(--openl-…)` resolves only where its custom property is published, so a test that asserts a colour of
      `LIST_PAGE_COLORS` renders `AppStyles` and compares against `paletteFor(...)`;
    - `@media` rules apply, so a part hidden below a breakpoint wider than 1024px, such as the outline of a guide, is
      inaccessible and is queried with `{ hidden: true }`;
    - a colour reads back as `rgb()`, so compare colours through `hex` of `testing/theme`, and a shorthand such as
      `outline` reads back whole, so assert its longhand (`outlineStyle`).
- **"Current testing environment is not configured to support act(...)"**: this fires when an async callback chain
  schedules a `setState` after an outer `act(async () => { await userEvent.click(...) })` wrapper has already closed.
  Fix by **removing** the outer `act`. `userEvent` already wraps clicks in act, and the following `waitFor(...)` retries
  each run inside their own act scope, catching detached promise-tail updates:

    ```tsx
    // ❌ outer act closes before the async onFinish chain reaches setState
    await act(async () => { await userEvent.click(screen.getByText('Save')) })
    await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith(...))

    // ✅ userEvent's internal act covers the sync part; waitFor covers the async tail
    await userEvent.click(screen.getByText('Save'))
    await waitFor(() => expect(mockApiCall).toHaveBeenCalledWith(...))
    ```

  Do not wrap `render()` or `fireEvent` in `act` either — RTL already runs them inside `act` (Sonar
  `typescript:S8980`). When the first assertion needs what a mount-time effect loads, wait for it with
  `await screen.findBy…(...)` or `await waitFor(...)`. Wait on something the load changes — the loaded content, or a
  loading placeholder going away: a `waitFor` that passes at once (on a mock called at mount) returns before React
  draws the answer, so a negative assertion after it proves nothing. `act` stays for what the test itself does outside
  React — resolving a deferred answer it handed a mock, or calling a callback it captured.
- **Ant Design Modal in jsdom**: Modal uses CSS animations (`ant-zoom-appear`) that block synchronous rendering of body
  content. Wait for the content with `await screen.findBy…(...)` or `await waitFor(...)`, which also covers async
  effects such as API loads in `useEffect`.
- **Ant Design `Table` causes infinite `act()` loops in jsdom**: components that render `Table`, `Descriptions`, or
  other heavy AntD components with async `useEffect` data loading hang during `act()`. Mock `antd` entirely with simple
  HTML equivalents (`<table>`, `<dl>`, `<button>`, …) and wait for the loading placeholder to go —
  `await waitFor(() => expect(screen.queryByTestId('spin')).not.toBeInTheDocument())`. See
  `ConflictResolutionStep.test.tsx`.
- **Per-test store overrides**: use `vi.spyOn(storeModule, 'useUserStore').mockReturnValue(...)` with `mockRestore()` in
  a `finally` block. Never mutate module exports directly — if the test throws before restoration, leaked state breaks
  subsequent tests.
- **No hardcoded Ant Design default labels** (e.g. "OK", "Cancel") in assertions — they depend on AntD locale config.
  Select buttons by excluding known buttons (save, close) or by setting explicit `okText`/`cancelText`.
- **Mock child components** to capture props via `vi.fn()` when testing a parent orchestrator (e.g. `MergeModal`). Use a
  `getLatestProps` helper that reads the last mock call — earlier calls may have stale closures after re-renders.
- **Stable `react-i18next` mock**: define the `t` function once inside the `vi.mock` factory, not inline in the return.
  A new `t` reference per render causes infinite `useCallback`/`useEffect` loops when `t` is in a dependency array.
- **Do not spy on or mock `console.*`.** `vitest-fail-on-console` is wired into `vitest.setup.ts` and fails a test on
  any `console.error` or `console.warn`. Fix the source instead — remove redundant logging, or send a diagnostic worth
  keeping to `errorHandler.logError()` (`utils/errorHandling.ts`), which prints nothing in tests. Per-test
  `vi.spyOn(console, 'error').mockImplementation(...)` is forbidden — it hides regressions and conflicts with
  `vitest-fail-on-console`'s per-test re-wrap.
- **Keep `failOnConsole()` in `vitest.setup.ts` without options.** Don't add `silenceMessage` patterns, `skipTest`
  entries or `shouldFailOn*` switches to make a failing test pass — fix the noise at the source, as was done for
  rc-form's orphan `useForm` warning and the AntD deprecation warnings. Errors that jsdom raises itself (e.g.
  `Not implemented: navigation to another Document`, CSS it cannot parse) bypass `vitest-fail-on-console` — they print
  but never fail a test, so keep them out of the output: a test that reaches `location.reload()` stubs it with
  `vi.stubGlobal('location', { ...window.location, reload })`.

## Code Coverage

```bash
npm test   # runs vitest run --coverage; prints a text-summary
```

Report: `coverage/lcov.info`. A line is uncovered when `DA:<line>,0`.

## Quality Rules

- Use the `apiCall` wrapper, never raw `fetch` — files rather than REST are the exceptions: the user guides served at
  `/docs` and the lists of third-party libraries served at `/licenses`.
- Build the parameters of a request that sends JSON with `jsonRequest(method, value)`, and of a JSON Merge Patch
  with `mergePatch(value)` (`services/requests.ts`), instead of spelling out the method, the header and the body.
- Guard screens with `PermissionContext` and `SystemContext` flags.
- Add translations from day one — no hardcoded user-facing strings.
- **No search box on a screen.** A screen under the header is searched from the header: hand the field a scope
  with `useSearchScope` instead of drawing an input. Only a dialog, a dropdown, a popover and a window without the
  header keep a field of their own (`SearchInput`). See **One search, in the header** under Key Patterns.
- **Colours follow the appearance.** Never hardcode a colour in a style — take an Ant Design token
  (`createStyles(({ token }) => ...)`, or `useTheme()` for an inline style). A surface, a text, a border, an accent
  or a state is always a token (`colorBgContainer`, `colorBgLayout`, `colorText…`, `colorBorderSecondary`,
  `colorPrimaryBg`, `colorSuccess`…); the compilation states take the state hues of the token
  (`compileColorsOf(token)`). Only an OpenL hue with no token comes from `LIST_PAGE_COLORS` in
  `styles/listPageTheme.ts`: the brand, the track of a segmented control, the fills of the solid status badges and
  the syntax hues of a parameter value. Its values are `var(--openl-*)` custom properties that `AppStyles`
  republishes when the theme or the appearance changes, so a style that uses them repaints with the theme. A new
  such colour is named in `PALETTE_KEYS` and read off the Ant Design token in `paletteOf`, so every theme and
  appearance has it. Ant Design derives whole palettes from a colour and cannot read a custom property, so a
  `ThemeConfig` token takes the token and the palette themselves — see `projectsTheme(token, palette)`.
  A memoised piece of JSX that uses `styles` or the token is rebuilt when the theme or the appearance changes:
  its dependencies name `themeName` from `useAppTheme()` and `isDarkMode` from `useThemeMode()`, or it keeps the
  colours of the theme it was first drawn in (`look`, which `treeData` in `ProjectsTree` depends on). They do not
  name `styles` or the token themselves — antd-style hands out new ones on every render, which would rebuild it
  every time.
  Ant Design's **static** `notification`/`message`/`Modal.confirm` calls render outside React and stay light on a
  dark page, so ESLint forbids them. A component or a hook takes `notification` and `modal` from
  `App.useApp()` — the instances of the application's `<AntApp>`, which sits inside the theme provider. Only a
  module that cannot call a hook — a service or a store — imports them from `services/popups`, a bridge that
  `<PopupsBridge />` points at the same instances and that falls back to the static ones before the
  application mounts. Outside `<AntApp>`, `App.useApp()` answers with empty objects, so a test of a component
  that pops something up either renders it inside `<AntApp>` or mocks `antd` with
  `App: { useApp: () => ({ notification, modal }) }` (see `staticAntdApp` in `src/testing/`).
    - **A table is drawn in one of two looks.** `RawTableGrid` draws a table read with roles (`roles`, built once per
      read by `rolesOf` of `components/tableRoles.ts`) in the **Studio look**: by what its cells mean, in the colours
      of the theme (`roleColoursOf` in `RawTableGrid.styles.ts`, the lines of `RoleLines`), keeping of the formatting
      of the workbook only the indent. A cell finds its region by its address (`cellRoleOf`), so a window of rows, a
      hidden header and a line the reader laid down all draw right. Code (`holdsCode`) is highlighted as the code
      editor of the theme highlights it, as the `runs` of the cell, so a link in it still leads to its table; a value
      takes the `syntax` hue of its type, a date the hue of a number. A piece of a cell naming a rule, a datatype or a
      field (`kind` of a usage) is drawn in a colour of its kind, a link or not, so a formula reads as rules called on
      fields of datatypes: in the Studio look the `call`, `type` and `field` hues of the theme made readable on every
      fill (`usageInksOf` of `styles/usageInks.ts`), a kind whose hue stands too close to the text or to a kind
      before it falling back on another colour of the theme; in the formatting of a workbook the Blue, the dark green
      and the dark grey of Excel (`WORKBOOK_USAGE_INKS`). The paper carries them (`usages` of `TablePaper`). Every text of a role reads on its fill in every
      theme, light and dark, as the text of the application does on its surfaces (4.5:1), and a faint text as its
      secondary text (3:1): `RawTableGrid.test.tsx` holds every theme to it. A table read with no roles — a table of
      the kind Other, a side of a comparison, a table of a user guide — and every table while the reader has **Excel
      Formatting** on (`useExcelFormatting()`, the `excelFormatting` setting of **My Settings**, which counts and is
      offered only while **Format tables on save** is off) is drawn in the formatting of its workbook (`onPaper`). Both looks are
      drawn from one read: no fetch depends on the switch.
    - **A workbook's table keeps the colours of Excel.** In the formatting of its workbook, `RawTableGrid` writes its
      cells in black on white whatever the theme, because an author fills a cell for that paper: the default text of
      a cell filled in cyan reads only in black. Everything drawn on the cells — the paper and the ink, the rules, the
      links, and every mark a screen lays on a cell (the picked and changed cells, the trace highlights and their
      legend) — takes `paperToken()` (`styles/paper.ts`, Ant Design's own light token) rather than the theme's token;
      in the Studio look they take the theme's token (`useStyles(onPaper(...))` of `TableEditor.styles.ts` and
      `TraceTableView.styles.ts`). On paper, the table editor draws its grid inside `PaperTheme`, a `ConfigProvider`
      that drops the theme in force (`inherit: false`) and keeps the density, so the Ant Design controls written into a
      cell, and the notes over one, lie on the paper as well. The line numbers beside the table, and the letters and
      numbers of the sheet a screen heads it with (`headings`), belong to the screen and follow the theme. In either
      look the table is written in the font of the application, whatever font the
      workbook names: a read carries no font name or size.
    - **The logo is part of the palette.** `components/Logo.tsx` draws the cube from `colorPrimary`, `brand` and
      `colorTextLightSolid`, so it turns with the theme and the appearance; it carries no colour of its own.
    - **A canvas needs a real colour.** Cytoscape paints the table and the module dependency graph on a `<canvas>`,
      which cannot read a custom property. Each graph therefore takes its colours from the Ant Design token through
      `containers/tableGraphTheme.ts` (`kindColor`, `kindRules`, `graphPalette`). It lists `token` among the
      dependencies of the effect that builds the instance, so a change of the appearance builds the instance again.
    - **A shell-less screen wears the shared card.** The login page, the `403`/`404`/`500` pages and the e-mail
      verification screen stand in `components/SplashCard.tsx`, styled by `styles/splashCard.styles.ts`, rather than
      repeating a card of their own; the three error pages are one `pages/ErrorPage.tsx`.
    - **A class component reads the theme through a child.** `createStyles` and `theme.useToken()` are hooks, so a
      class such as `ErrorBoundary` keeps its styled part in a small function component beside it.
- **Form field labels** use the shared `FieldRow` component (right-aligned `Label :` with the required
  asterisk to the left), matching the create-project modal and the administration screens.
- **Label casing.** A label of **at most three words** (not counting the articles `a`/`an`/`the`) is written in
  Title Case — capitalise every word except `a`/`an`/`the` when it is not first (e.g. `Project Name`, `Service
  Class`, `Provide Runtime Context`). Longer labels stay in sentence case (e.g. `Path for Module with Data
  Types`). Never append `(optional)` to a label — mark required fields instead.
- **Animate only `transform` and `opacity`.** Those two the compositor moves on its own; everything else —
  `box-shadow`, `background`, `color`, `width`, `top` — is painted by the page, so an animation of them makes
  the page recalculate style and repaint on **every frame**, for as long as it runs. While a reader is
  scrolling, that is what takes the content away and leaves the screen blank behind the scroll: the compositor
  can no longer scroll by itself. A measured example: the compiling indicator beating with a `box-shadow` cost
  346 style recalculations and 610 paints over a four-second scroll (the GPU process pegged); the same beat as
  a ring moved by `transform`/`opacity` cost 6 paints. Animate a pseudo-element rather than the element itself,
  add `will-change: transform, opacity`, and silence it under `@media (prefers-reduced-motion: reduce)`.
  The same rule applies to motion a component brings with it: Ant Design's `Tree` slides a folder open on a
  `height` animation, which the page paints frame by frame, so a tree of any size is given `motion={false}`
  and opens at once — measured at 64 repaints over 350 ms against 9.
- **A long list is virtualised.** A tree or table that can hold hundreds of rows is given a height and drawn a
  screenful at a time (Ant Design's `Tree` takes `height`, `itemHeight` and `scrollWidth`); and a table is laid
  out at the width its values need rather than squeezed into the screen, which otherwise wraps every value into
  a tower of lines and multiplies the pixels the browser has to paint. A tree in a rail is given the room of the
  rail inside its padding (`useElementSize` of `hooks/`) and ends a long name in an ellipsis where the rail ends
  (`railTreeFit` of `containers/projects/sharedStyles.ts`) rather than scrolling sideways: pointing at the name shows
  it in full, and the rail is widened to read more of it. `ProjectsTree` lists every file of an unfolded project:
  a project of 3000 files searched open drew 3332 rows and blocked the page for 2.8 seconds, against 19 rows and
  0.26 seconds a screenful at a time. It builds the rows of the files of a project once for each read of them and
  keeps them while the files the search finds, the changes, the theme, the density and the language stay, so
  reading or opening another project, or typing on a search that finds the same files, leaves them as they are.
  A file the Files API marks `hidden`, such as `rules.xml` or `pom.xml`, is left out of the rows and of the search
  unless **Show All Files** of **My Settings** (`showHiddenFiles`) is on, whose tooltip lists those files; turning it on reads nothing again.
  The size of a file keeps to the right end of its row, and the name gives way to it. A table of a workbook that
  scrolls on a screen of its own — the table of the module editor — is handed the element it scrolls in (`scroller` of
  `RawTableGrid`) and draws the rows in sight through `@tanstack/react-virtual`: a test table of 221 columns hung the
  page for 9 to 15 seconds drawn 2000 rows at once. The rows are drawn in blocks of about 2000 cells, each a
  `<tbody>` of its own that a merged cell or a numbered case never crosses; a block is drawn again only when what
  its rows are drawn from changes, so scrolling draws the blocks coming into sight alone. A column of the grid, the
  margin included, keeps the widest width it has been drawn at (`<colgroup>`), read once a frame for the blocks
  drawn with other values, so the columns stand still as the rows go by. A width is read unrounded
  (`getBoundingClientRect`) and taken up to the next whole pixel, never `offsetWidth`: rounded down, a column wraps
  its text, and a cell that wraps opens as a text area instead of its list of values. The widths start anew when the
  cells are written otherwise — their formulas, the other look, another density, other date formats. The cell the
  reader is on (`keepInSight`) is scrolled into sight, down and across, as the keys move it out of sight; a cell
  partly in sight stays where it is, or the second click of a double click would land on its neighbour. Its block is
  drawn wherever
  the table is scrolled: an open cell keeps its draft while the reader scrolls away. The grid turns the scroll
  anchoring of the element off while it draws as it scrolls, since the virtualizer keeps the place itself. A cell
  a message names below the rows read has the rows down to it read, once the table it names is read, so it can be
  opened and marked; a read of them
  that fails or brings no rows is not asked for again until the table or the cell changes. The table tells
  assistive technology how many rows it has and where each drawn one stands (`aria-rowcount`, `aria-rowindex`), and a
  table read in part numbers its cases by the cases it was read with, cut at the last row read. The editor
  reads a table
  250 rows at a time (`TABLE_PAGE_ROWS`). An element with no height — jsdom lays nothing out — draws every row until
  it is laid out (`useLaidOut` of `hooks/`); a test of the rows drawn as they scroll lays the elements out itself
  (`RawTableGrid.test.tsx`). A list can be as wide as it is long: the results of a test table comparing 2559 values
  drew 51 000 cells for 20 cases and took the browser down, the editor beside it included. `ListTable` given
  `columnsInSight` draws the columns in sight through a horizontal virtualizer, each as wide as its header measures,
  with the room of the others before and after them; the results of a test run list their cases so
  (`TestsResults`), and a test table is drawn again only once the results read with a new choice are there.
  `ListTable` given `transposed` lays every column out as a line under its name, the rows across under the first
  column, and `columnsInSight` then draws the lines in sight through a vertical virtualizer inside the box of its
  `maxHeight`, which takes the focus so the keyboard scrolls it. The shared list look (`listTable`) clips its rounded
  corners with `overflow: clip`: clipped as `hidden` does, a table was the box its sticky head and names stuck to, and
  they scrolled away with the rows or the lines.
  A name of a line asks its column for no more than a width of
  its own (`lineNameText`), so a long name never takes the room of the values. Past that width it wraps: a field path
  before a dot, a word wider than the width within it. It still stretches over all the room its column is given
  (`min-width: stretch`), so a list of a few cases leaves the names on one line. A percentage `min-width` would leave
  the name out of the width of its column, which shrank to a letter. Each
  column is held at the width it has been drawn at, read off the head into a `<colgroup>` (`HeldWidths`,
  `useKeptWidths`, whose JSDoc gives the reasons): a column following the lines drawn widened under a long name, made
  every line taller, let that line out of sight again, and the list was drawn anew on every frame. A column widens only
  for a wider value or name, the other columns of the rows sharing what is left of the box; it does not narrow when
  what it holds shrinks, and the widths start anew when the box changes its width and for other lines or rows. The
  results of
  a test table written transposed (`transposed` of the results) are laid out so, a case
  to a column, and **Transpose** turns a table the other way round; the tables turned are kept by the screen, not by
  `ScreenMemory`, so they stay turned while the results are read again. The test
  tables of a page are drawn as the window scrolls to them (`useWindowVirtualizer`, each measured as it is drawn),
  since a page can hold every test table of a project. An element laid out once stays so for `useLaidOut`: hidden
  for a while, it does not have the list drawn whole while nobody sees it. A part drawn only while in sight loses its
  state as it goes, so what the reader would miss is kept by the screen (`useRemembered` and `ScreenMemory` of
  `hooks/`, by a key unique on the screen): the page of cases a test table was turned to, the values opened in it and
  the levels read of them come back as the reader left them. Only a change is remembered, the moment it is made, so a
  read that comes back after its part went out of sight is kept too. Where a list begins in what scrolls it — under the
  headings of the grid, under the options of the results window — is measured by `useScrollMargin` of `hooks/`.
  The compilation messages of the problems panel of a project and of the **Problems** block of a table are one list,
  the errors first and the information messages last, drawn as the panel scrolls to them (`CompileMessages`, handed
  the element it scrolls in), each measured as it is drawn: a project can raise thousands of them. A message opened in
  full and a stack trace read are kept by the list (`ScreenMemory`) while they are out of sight.
  Both trees of the Trace window, the Basic tree (`SimpleTraceTree`) and the Advanced tree (`TraceTree`), draw the
  rows in sight of the tree through `useRowsInSight` of `containers/TraceView/components/RowsInSight.tsx`, each
  measured as it is drawn: a run that failed on the 5000th iteration of a loop opens with more than 5000 rows. The row
  holding the focus is drawn wherever the tree is scrolled, so the keyboard goes on from it, and the rows are as wide
  as the widest row drawn since they last changed, so they do not move sideways as the reader scrolls. A row the tree
  has to show — the original step a reference row of the Advanced tree points at, the failed call a failed run opens
  the Basic tree at — is brought into sight by its key (`scrollToRow`) and drawn as it comes there; a failed call in a
  branch that loads after the first view comes into sight once it arrives, and a key no row has is let go of, so the
  tree never scrolls away later. Like the grid, a tree turns the scroll anchoring of its element off while it draws
  as it scrolls (`useNoScrollAnchoring` of `hooks/`), and keeps the row being worked on drawn (`keepDrawn`). The table of a frame in the **Details** panel is handed the panel as its `scroller`.
- **A component drawn many times over reads no styles of its own.** antd-style's `useStyles()` copies the whole
  theme for every component that calls it, about 40 KB each: a table of test results with a hook in every cell
  ran the browser out of memory. Whatever draws the many — a list, a table, a tree — reads the styles once and
  hands them down as a prop, typed off the hook (`ReturnType<typeof useStyles>['styles']`, or the whole hook
  result when the part also needs `cx`). `useValueStyles()` with `ValueCell` shows it for the values of a test
  run, `RawTableGrid` with `RawTableCellText` for the cells of a workbook table, `TraceTree` with `Twisty` and
  `DispatchBadge` for the rows of a trace. A part that needs no class of its own takes no hook at all.
  Nor does it call `cx` for each of the many: antd-style's `cx` serializes and hashes the styles it merges at every
  call, which cost 4.4 seconds over a table of 442 000 cells. The part puts the names together once for every set of
  them it meets (`classOf` of `RawTableGrid`, through `cached` of `utils/`), and a screen marking the cells of a grid
  hands it the names as they are, joined by spaces (`joinClasses` of `utils/`, as the `decorate` of `TableEditor`,
  `TraceTableView` and `ComparisonPanes` do).
- **What is being written lives in the cell it is written in.** A table draws every cell it holds on every
  render, so a draft kept in the table's own state redraws all of them at every keystroke — on a 22 000-cell
  test table a key cost an extra frame, 67 ms against 34. `OpenCell` in `containers/modules` owns the draft
  and the way the value is being written, and hands the table back only the value it keeps — with the marks on its
  text where it can be marked.
- **A field path wraps before a dot.** A text that wraps and may hold a field path or a dotted key — a cell of a
  workbook table, its two values in the comparison, the name of a line of `ListTable`, a value of a run, a test or a
  trace, a key and a text of the messages — is drawn through `withPathBreaks` of `components/pathBreaks.tsx`. It puts
  a `<wbr>` before each dot that joins two parts of a path (`_res_.quote[0]|.coverage`), none before an index, in a
  number, in an abbreviation (`e.g.`, a name of one letter after the dot) or after a sentence. It reads only the dots
  of the piece it draws, each judged by the whole text, so a piece drawn apart — a usage, a run, a highlighted token,
  a marked spot — breaks where the whole text would, and a cell of a thousand tokens is read once, not once a token.
  A link in a cell (`RawTableCellText`) is a `span` with the role of a button, not a `<button>`: a browser lays a
  button out as a box of its own, which dropped a linked path whole to the next line and kept the text after it off
  its last line. The grid of `TableEditor` takes the keys pressed on itself alone, so a key a link takes does not
  also open the picked cell. CSS alone cannot
  break only before a dot, and a zero-width space would be copied with the text, searched and sent back on an edit;
  a `<wbr>` adds no character. The `overflow-wrap: anywhere` of a cell and of a name of a line stays for a name wider
  than its column; a value of a run and a text of the messages have none, so such a name runs past them as before.
  A camel-case break would compete with the dots on equal terms, since a browser fills a line greedily, and would
  split `coverageDetail` where the dot after it still fits. See EPBDS-17283.
- **Marks are told by their font.** A mark on a piece of a cell text (`components/textMarks.ts`) travels as a run
  bold in one of four standard colours of Excel: the read sends it as any other run, the edit buffer replays it the
  same way, and `marksOf` reads it back. The marks are written in `MarkedTextField`, a `contentEditable` field that
  reads the text and its marks back from the pieces it shows; a cell holding no marks keeps the plain antd field.
  The marks sit on the table toolbar (`TableEditToolbar`), not over the cell, where they would hide its neighbours.
  `OpenCell` leaves one stable `Marker` in a `MarkerSlot` while a piece of its text that can be marked is selected —
  it follows `select` and `selectionchange` on the document — and the toolbar reads the slot with
  `useSyncExternalStore`: neither a keystroke nor opening a cell redraws the table for it. The mark
  buttons press with `preventDefault` on `mousedown`, so the field keeps the focus and the selection, and the swap
  between the two fields is not taken for the reader leaving the cell.
- **A tree is built as far as it is opened.** Ant Design's `Tree` walks every node of its `treeData` each time
  it is drawn, open or closed: a whole test value of 1.77 million nodes ran the browser out of memory before its
  first line was read. A node is given its children only once the reader opens it, and lists them a step at a
  time with a line that lists more — `buildValueTreeData` takes how far the reader has gone (`ValueTreeReach`),
  and `ValueTree` in `components/values/ParameterValues.tsx` keeps it. A value of a test run is not even read
  whole: `ValueCell` given `readLines` reads it from the server a level at a time as the reader opens it
  (`LevelTree`, `buildLevelTreeData`), so neither the server nor the browser holds more of it than is shown.
- **Names in titles.** When a form or dialog title includes the name of a concrete thing (a project, file,
  user, repository…), wrap that name in double quotes — e.g. `Copy project "{{name}}"`, `Revoke access for
  "{{subject}}"?`.
- Prefer Zustand selectors over full-store subscriptions.
- Unsubscribe WebSocket listeners or use `cleanupWebSocket` to prevent duplicates.
- Use `data-testid` for elements that tests need to target. Generated CSS-in-JS class names are unstable, and
  selecting by structure (descendant chains, `nth-child`) couples tests to layout — both break on refactors. Playwright
  resolves it via `page.getByTestId('foo')`; React Testing Library uses `getByTestId('foo')`. Choose stable,
  semantic ids (`repositories-tabs`, not `tabs1`); never reuse CSS class names as test ids.
- **Do not call `console.*` directly from components, hooks, or services — route errors, never swallow them.**
  ESLint enforces this (`no-console`); `utils/errorHandling.ts` is the only allowed `console` call site. Pick the sink
  by audience:
    - **User-actionable errors** — surface in the UI: `notification.error`, form field errors, error boundaries.
    - **Background or diagnostic errors** (and details too technical for the UI) — `errorHandler.logError()` from
      `utils/errorHandling.ts`. It attaches context (url, user agent, timestamp), keeps the last 100 errors in memory
      for support, and prints to the browser console outside tests, so production failures stay diagnosable.

  There is no `console.warn` exception — `vitest-fail-on-console` fails a test on any warn. Transient recoverable
  signals (reconnect attempts, queued work, disconnected sends) are not errors and are not logged; expose them through
  a callback or state when a caller must react.
- Use the current Ant Design API — avoid deprecated props:
    - `Spin`: `description` instead of `tip`.
    - `Modal`: `destroyOnHidden` instead of `destroyOnClose`; `mask={{ closable }}` instead of `maskClosable`.
    - `Space`: `orientation` instead of `direction`.
    - `Typography.Text`: `ellipsis={{ tooltip: text }}` for conditional truncation tooltips (only shows on overflow).
- **Never reach into a library's internals.** Import only from a package's public surface — its main entry (e.g. `antd`,
  `react`) or its documented subpath exports declared in the package's `exports`/`typesVersions` map (e.g.
  `antd/es/select` for `DefaultOptionType`). Forbidden:
    - **Transitive dependencies** not listed in `package.json` (e.g. `@rc-component/form/lib/interface`,
      `rc-util/...`) — implementation details of a direct dep, may disappear on a minor upgrade.
    - **Undocumented deep paths** of any package — `<pkg>/src/...`, `<pkg>/internal/...`, `<pkg>/lib/<file>` not
      surfaced via the package's exports map, files inside `node_modules` reached by hand-written paths, etc.

  If a needed type/value is not re-exported, prefer the public alias (e.g. AntD re-exports `Rule` as `FormRule`); if no
  public export exists, derive a local type — never reach into internals.
