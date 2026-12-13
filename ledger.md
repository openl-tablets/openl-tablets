# Dead code sweep ledger — openl-tablets

## Resume point

- Branch `dead-code/sweep-2026-12-13`, PR #2714, head 8e5f31bf27 — maintain it first (CI, review).
- Every queue row is swept on the current `main`; next run re-runs PMD and javac warnings only on code changed since.
- New veins to try: unused `public` members inside `.impl.` packages; unused `openl-default.properties` keys.

## Change-type queue

| # | Change type | Status |
|---|---|---|
| 1 | Unreferenced images | done 2026-12-13 (none found) |
| 2 | Unused message-bundle keys (ValidationMessages, openapi) | done 2026-12-13 (none found) |
| 3 | Unused studio-ui translation keys | done 2026-12-13 (none provable) |
| 4 | Dead CSS rules | n/a — legacy xhtml/CSS already removed |
| 5 | Dead JS functions | n/a — legacy xhtml/JS already removed |
| 6 | Unused TS exports (studio-ui) | done 2026-12-13 (none found) |
| 7 | Never-read assignments / unused locals (PMD) | in PR #2714 2026-12-13 |
| 8 | Unused private fields (PMD) | done 2026-12-13 (none real) |
| 9 | Unused private methods (PMD + javac UnusedMethod) | done 2026-12-13 (none real) |
| 10 | Unused private-method parameters (PMD) | done 2026-12-13 (none) |
| 11 | Unused declared Maven dependencies | done 2026-12-13 (none provable) |
| 12 | Whole dead internal types | done 2026-12-13 (none found) |
| 13 | Unused public API | deferred — human decision only |

## Open PR

- #2714 `dead-code/sweep-2026-12-13`, head 8e5f31bf27:
  - 8e5f31bf27 Remove initial values that every path overwrites before reading (Tokenizer, JAXRSOpenLServiceEnhancerHelper)

## Merged PRs

- Before this ledger: #2642, #2661, #2667, #2670, #2671, #2674, #2684 merged; #2675 closed unmerged.

## Module coverage

- All modules: every queue row swept on main of 2026-12-13; only code changed since needs a re-scan.

## Deferred findings

- `ruleservice.kafka` pom: `kafka-clients` unused by its code, but consumers of the published jar get it transitively.
- `project.openapi`/`openl-openapi-parser`: `swagger-parser` aggregator brings ServiceLoader parser extensions — keep.
- `RulesUtils.getValues`: for-each counts `item` unused; fixing it is a refactor, not a deletion.

## False-positive shapes

- javac `UnusedMethod` on a private interface method: the interface feeds Lombok `@Delegate(excludes=…)` — alive.
- Class named only by itself: Spring `@Component`/`@Configuration`/`@RestController`, Maven `@Mojo` — alive.
- TBasic `*Operation` classes are created by name (`AlgorithmBuilder` appends "Operation") — alive.
- An exported TS name used only by a test can be a test-reset helper of module state (`forgetInputs`) — alive.
- PMD `UnusedAssignment` on a field: another method or thread reads it (debug/binding state, visitor `result`) — alive.
- PMD `UnusedPrivateField` on a lock: Lombok `@Synchronized("x")`/`@Locked("x")` names it — alive.
- PMD field-initializer hit: a constructor that returns early keeps the initializer — alive.
- `dependency:analyze` "unused": JDBC drivers, jaxb-runtime, HikariCP, awssdk `sts`, log4j impl, Jetty annotations — runtime.

## Method rules

- ValidationMessages key = `openl.error.` + optional `<status>.` + the code passed to the exception/validator; search the code.
- studio-ui translation keys are composed with template literals (`audit:${dictionary}.${code}`, `edit_${x}`) — search the prefix.
- Build whole-type index once (python token→files map over `git ls-files`) instead of one grep per class.
- Parse `dependency:analyze-only` from a run without `-T`: parallel output interleaves modules and sections.
- PMD/analyze need `org.openl.rules.test` in the reactor (never installed): use `-pl <mods> -am`, never `-pl` alone.
- Skip PMD hits under `target/generated-sources` (javacc grammar).

## Keep-list

- `jakarta.validation.constraints.*.message` keys override Bean Validation defaults by library convention.
- Audit `reasons`/`origins`/`sources`/`detail_names`/`types` keys: codes come from the backend at runtime.
- Public converters under `ruleservice.storelogdata` (`RandomUUID`, `ZonedDateTimeToDateConvertor`) are user-facing API.

## CI flakes

- Quick Build "Could not collect dependencies … HTTP 429" from Maven Central: rate limit, rerun up to twice.

## Container facts

- Tests need a UTF-8 locale: run Maven with `LANG=C.UTF-8 LC_ALL=C.UTF-8` (else `InvalidPathException` in ClasspathArchivesTest).
- Global gitconfig signs commits via ssh, so JGit tests fail: run Maven with `HOME` and `-Duser.home` (via `JAVA_TOOL_OPTIONS`) set to a dir holding a plain `.gitconfig` and `.m2 -> /root/.m2`.
- `~/.m2` starts empty: the first build is online, later ones may use `-o`.
- A failed `-T1C` build leaves sibling modules uninstalled; rerun the full reactor, not `-rf`.
- studio-backend tests OOM at the 128 MB heap here: pass `-Dsurefire.argLine="-Xms8m -Xmx1g -Xss256k -XX:MaxMetaspaceSize=512m"`.
- `GitRepositoryUriMessageTest` fails here (proxy answers unknown hosts): use `-Dmaven.test.failure.ignore` and read failures.
- `-o` fails studio-backend `add-third-party` (doxia not cached); harmless after tests, or run online once.

## Exhausted veins

- Images (all of the repo incl. Docs) by file name — 2026-12-13.
- ValidationMessages.properties keys by code — 2026-12-13.
- studio-ui exports used nowhere / only by tests — 2026-12-13.
- studio-ui translation keys by leaf name — 2026-12-13.
- Whole Java types named only by themselves/tests — 2026-12-13.
- PMD UnusedAssignment/LocalVariable/PrivateField/PrivateMethod/FormalParameter, all modules — 2026-12-13.
- javac UnusedMethod/UnusedVariable warnings of `-Dquick` build — 2026-12-13.
- `dependency:analyze-only` unused-declared, all modules — 2026-12-13.

## Human follow-ups

- None.

## Run log

- 2026-12-13 — ledger created; all 12 rows swept; PR #2714 opened with 1 commit (2 never-read initial values).
