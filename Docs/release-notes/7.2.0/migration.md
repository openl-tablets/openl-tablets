---
title: "OpenL Tablets 7.2.0 Migration Notes"
---

Upgrading to OpenL Tablets 7.2.0 requires no Java version change, and no database change made by hand: on MySQL, OpenL
Studio changes the table `acl_object_identity` at its first start, so that the access rights of a project with a path
longer than 766 characters can be kept, as described for the administrators. Fixes of the rules engine
change how an existing project names its modules and how it runs, and the business properties a project now declares
as text files give the built-in lists of values type names and read the folder `business-properties`, and a pattern
written as text in a rule and a Datatype Package with a word Java reserves are checked when the module
compiles, as listed for the rules authors.
The table properties that rules read through `$properties` and `$dispatchingProperties` have an
interface type now, the Java API of table properties and dispatching follows the text files, and the projects API of
OpenL Studio filters by the exact name of a branch, and the rules functions take a pattern as a type of
their own, as listed for the developers.

## Rules Authors

* **A decision table calculates no return column after the one that gave the result.** In a table of several
  return columns, the first column with a non-empty value gives the result, as before, and the columns after it are
  no longer calculated for that call. Before, they were calculated and their values thrown away. The result of a
  table does not change. A formula in a later return column that changes its arguments, fills a collection or writes
  a log no longer runs when an earlier column returns: move such a step to an action column, which still runs for
  every rule that matches, or to the rule that calls the table.
* **Workbooks of one name in different folders are modules of their own.** When `rules/FL/calc.xlsx` and
  `rules/NY/calc.xlsx` are read as modules by a pattern, by default or without a declared name, they are `calc (FL)`
  and `calc (NY)`: the last folders of the path, as few as tell them apart, follow the name in brackets. Before, both
  were `calc`, and only one of them was compiled, tested and depended on, without a message. An `Environment` table
  that depends on `calc` finds no module now and stops with `Dependency 'calc' is not found.`: write `calc*` to
  depend on every version. Two modules declared under one name in `rules.xml` stop the project with
  `Several modules are named 'calc': 'FL/calc.xlsx', 'NY/calc.xlsx'.`: give each module a name of its own.
* **An array operator over `SpreadsheetResult[]` reads a step the element does not have from its spreadsheet.** In a
  spreadsheet, the condition or the expression of an operator applied to an array of the general `SpreadsheetResult`
  type, such as `results[select first having $Code == $Wanted]`, reads `$Wanted` of an element without a `Wanted`
  step from the `Wanted` step of the spreadsheet with the operator. That happens when no other spreadsheet has a
  `Wanted` step, and the step and the steps it reads come before the operator. Before, such an element gave an
  empty value, so the operator found no element. A step an element has is read from it as before, the results of the
  same spreadsheet passed to it as `SpreadsheetResult[]` included. Write `this.$Wanted` to read the step of the
  spreadsheet for every element, or name the element, as in
  `results[(result) select first having result.$Code == result.$Wanted]`, to keep the empty value of an element
  without the step.
* **The built-in lists of values are types named after their dimensions.** `Country`, `UsState`, `UsRegion`,
  `CaRegion`, `CaProvince`, `Region`, `Currency`, `Lang` and `Origin` name `CountriesEnum`, `UsStatesEnum` and the
  other built-in lists in every project, and the old names keep working. A Datatype or an imported class of the same
  name still wins. When such a Datatype does not compile, as `Datatype Country <String[]>` does not, a table that uses
  `Country` binds the built-in list without a message. Before, it stopped with `Type 'Country' is not found.` Fix the
  Datatype, or give it another name.
* **The folder `business-properties` beside `rules.xml` is read.** It declares the business properties of the project,
  and every `.properties` file and `priority.conf` in it is compiled with the project. A file in a subfolder stops the
  project with `A file in a subfolder is not allowed: move it up to the folder.`, and a file that is not in UTF-8 with
  `The file is not a text in UTF-8: save it in UTF-8.` Before, the folder was not read. Rename a folder of that name
  that holds files of another purpose.
* **An invalid pattern written as text does not compile.** A pattern of a date, of a number or of a message written
  as text in the call, such as `toString(amount, "#.#.#")`, `toDate(text, "yyyy-bb")` or `format("Hello, {name}!")`, is
  checked when the module compiles, as a pattern of `like` is. An invalid one stops the module with a message such as
  `Pattern '#.#.#' of the function 'toString' is not valid: Multiple decimal separators in pattern "#.#.#".` Before,
  such a module compiled: an invalid pattern of a date or of a message failed when the rule ran, and an invalid
  pattern of a number gave an empty value. Correct the pattern. A pattern passed through a parameter, a variable or a
  table cell is read when the rule runs, as before. An invalid one of a date now fails also when the date or the
  text given with it is empty, where the function gave an empty value before.
* **A pattern joined from texts or kept in a Constants table is checked too.** A pattern written as
  `"[A-D]" + "####"` or read from a constant of a Constants table is known when the module compiles, so an invalid
  one does not compile either.
* **An operation on constants that always fails gets a warning.** An operation whose values are all written in the
  formula is computed when the module compiles, and so is a call of a built-in function that depends on its
  arguments alone, such as `round`. One that fails, such as `10 % 0`, is reported with the warning
  `The expression always fails: / by zero` and fails when the rule runs, as before. Correct the formula. A function
  that does more, such as `error`, is neither computed nor reported.
* **An import of a Groovy class that does not compile is an error.** An `import` of such a class in an Environment
  table stops the module. The message is the error of the Groovy compiler, such as
  `Calc.groovy: 6: Missing '}' @ line 6, column 2.` Before, the import gave no message, and a project with no rule that
  uses the class compiled. Correct the class, or remove the import.
* **A Datatype Package with a word Java reserves does not compile.** A `datatypePackage` such as `org.enum.beans`,
  where a part is a word Java reserves, such as `enum`, `class` or `true`, stops the module with
  `Incorrect value 'org.enum.beans' for property 'Datatype Package'`. Before, the classes were generated in that
  package, and Java code could not refer to them. Rename the part, such as `org.enums.beans`.
* **The strict operators find equal texts of the rules equal.** `====` is `true`, and `!===` is `false`, for two equal
  texts written in cells or formulas, such as `"abc" ==== "abc"`. Before, two equal texts written in formulas were
  never strictly equal, however short. Two equal texts of cells were when they had up to 4 characters, and could be
  when they came from one workbook. A text that a rule builds, such as `"ab" + "c"`, a text passed to the rule in a
  request, and a text longer than 500 characters in a cell are still not always strictly equal to an equal text.
  Compare texts with `==` and `!=`, which work as before.
* **A `_PK_` value given to two rows of a Data table is an error.** The cell that repeats the value gets
  `Duplicated key in an unique index: <value>`, and the other rows are loaded. Before, a repeated value of up to
  4 characters failed the whole table with `Duplicated key: <value> in rows 0 and 1.`, and a longer one compiled,
  the reference to it finding one of the rows. Give each row a value of its own.
* **A range of whole numbers compares a number as it is.** A number checked against an `IntRange` is no longer cut
  to a whole number first. `range.contains(3.5)` is `false` for `1-3` and `range.contains(-0.5)` is `false` for `0-5`,
  where both were `true`; `NaN` is in no range, where it was in a range that holds 0; an infinity is only in a range
  with no border on its side, such as `5+`. A `BigInteger` or `BigDecimal` beyond the `Long` range is compared as it
  is, where it was cut to another number or found in no range: it is in `5+` and not in `1-3`. An `IntRange` used
  for a decimal number keeps its open borders: in a decision table with a `Double`, `Float` or `BigDecimal` input and
  in `contains(range, 5.0)`, `<5` and `[1; 5)` no longer hold `5.0`, and `(1; 5]` no longer holds `1.0`, and `5+`
  holds a number above the `Long` range. A `BigInteger` or `BigDecimal` beyond the `Long` range cast to an `IntRange`
  gives the range of the nearest `Long` number, as a `Double` does, where it gave the range of another number. To
  check the whole part of a number, as before, cut it first: `range.contains((long) amount)`.
* **`==` of two decimal numbers does not depend on their order.** Two `Double` or `Float` numbers are equal when they
  differ by at most one unit in the last place of the larger of them. Before, the unit was taken from the left number,
  so next to a power of two, where the unit doubles, `1.0 == 0.9999999999999998` was `true` and
  `0.9999999999999998 == 1.0` was `false`. Such a pair is equal now in any order, for `!=`, `<`, `>`, `<=` and `>=`
  too: `-0.9999999999999998 > -1.0` is `false`, where it was `true`. Only two numbers one or two units in the last
  place apart, on the two sides of a power of two, compare in another way than before. A decision table with the
  condition `input >= limit` or `input < limit` on a `Double` or `Float` takes an input one such unit below the limit as
  equal to it, as the operators do, also when it finds the rule through an index. Compare with the strict operators,
  such as `====` and `<==`, to tell such numbers apart.
* **`substr` counts a negative position from the end for any length.** `substr("abcdef", -2, 2)` is `ef`, and
  `substr("abcdef", -2, 5)` is `ef` too: the substring starts 2 characters before the end and stops at the end of the
  text. Before, a substring from a negative position that reached the end of the text or went beyond it was read
  another way and gave an empty text, or the beginning of the text as `substr("abcdef", -6, 7)` gave `a`; only one
  that stopped before the end, such as `substr("abcdef", -3, 2)`, gave `de`, as it does now. A rule that relied on
  the empty text must check the position itself. A position of 0 or more works as before.

## Administrators

- **Access rights of long project paths on MySQL** — the column `object_id_identity` of `acl_object_identity` holds the
  whole path of a project now, compared as written, and its unique key is built on a hash of the path, kept in the new
  column `object_id_hash`. OpenL Studio changes the table at its first start; a database user that cannot alter the
  table must have it changed by a database administrator before the upgrade, with the statements of
  `db/flyway/mysql/V18.1__ACL_long_object_identity.sql`.
- **Reading an AWS S3 repository** — OpenL reads a file at the version it listed, so the identity that accesses the
  bucket needs the `s3:GetObjectVersion` permission in addition to `s3:GetObject`. Without it, OpenL Studio and OpenL
  Rule Services get `AccessDenied` on every file they read from the bucket.
- **Users without an email or a display name** — OpenL Studio refuses all work of a user whose email or display name
  is empty. This includes the read operations. The rule is the same for the screens, the REST API and the MCP server.
  The REST API answers `409 Conflict` with a message such as
  `The user profile has no email and no display name. Complete the profile, then try again.` The code is
  `openl.error.409.profile.incomplete.message`. When an external system controls an empty field, the code is
  `openl.error.409.profile.incomplete.external.message`.

  The user can still sign in and out, read and change the own profile, and verify the email. The general information,
  such as the version, also stays available. Before, only the screens asked for these values. The REST API and the MCP
  server refused only a deploy to a Git repository. A script, a CI account or an agent of such a user stops working
  after the upgrade. The rule can stop these users:
    - An administrator named in `security.administrators` who never completed the profile.
    - A user upgraded from OpenL Tablets 5.x.
    - A user of Active Directory, SAML or OAuth2 for whom the external system sends no email or no display name.
    - The single user of the single-user mode without `security.single.email` and `security.single.display-name`.

  Before the upgrade, open **Administration > Users**. Fill **Email** and **Display Name** of every user and service
  account that lacks them. After the upgrade, a user completes the own profile in **My Profile**. A script sends
  `PUT /rest/users/profile` with its own credentials and `{"email": "ci@example.com", "displayName": "CI"}`. This
  request keeps the first and the last name. For an external system, make it send the values. Then examine the names of
  the attributes in **Administration > Security**.
- **Merging branches through the REST API** — a merge needs the **Contributor** or **Manager** role on the project or on
  its repository. Before, the permission to write, create or delete one file of the project was enough. A user who
  has only such a permission gets `403 Forbidden` now. Before the upgrade, give the role on the project to these users
  and CI accounts.
- **Administration paths of OpenL Rule Services with JWT authentication on** — when
  `ruleservice.authentication.enabled` is `true`, a request to a path under `/admin/` needs a token, like a call of a
  rule. Before, every path under `/admin/` was served without one, the list of services and the embedded deployer
  included. The paths under `/admin/healthcheck/`, `/admin/info/` and `/admin/config/` stay open, so probes need no
  change, unless the address has a `.` or `..` segment, a `;` parameter, a backslash, or an encoded dot, slash or
  backslash: such an address always needs a token. A script that reads `/admin/services` or deploys through
  `/admin/deploy` gets `401 Unauthorized` until it sends the `Authorization: Bearer <token>` header, and the welcome
  page and the page `/swagger-ui.html` list no services.
- **Service URL in `rules-deploy.xml`** — OpenL Rule Services refuse a `url` that leads under `admin/` once its `.`
  and `..` segments are resolved, such as `admin/rates` or `x/../admin/rates`, and a `url` that leads out of the
  application, such as `../rates` or `x/..`. Such a service is not deployed and is listed as failed with
  `Service URL 'admin/rates' leads to 'admin/rates', which is reserved for the administration. Set another URL in rules-deploy.xml.`
  or `Service URL '../rates' leads out of the application. Set a URL such as 'my-service' in rules-deploy.xml.`
  The other services are deployed as before. Before, the service was published at that address, and one under
  `admin/healthcheck/`, `admin/info/` or `admin/config/` was called without a token while JWT authentication was on.
  Set another `url` in the project.
- **Access rights with a personal access token of an administrator** — a request with a personal access token of an
  administrator no longer reads or changes the access rights of a project or of a repository
  (`/rest/acls/projects/{project-id}` and `/rest/acls/repositories/{repo-id}`): it gets `403 Forbidden`, like the other
  requests that need the administrator privilege. Before, such a token gave and took away roles. A script that grants
  access with a token of an administrator stops working. Use a token of a user who is no administrator and has the
  **Manager** role on the project or on its repository, or sign in with the credentials of the administrator.
- **Archives with a file longer than the archive records** — when a project is created or updated from a ZIP archive,
  OpenL Studio unpacks each file no further than the size the archive records for it. An archive with a file that
  unpacks to more is refused with `400 Bad Request` or `409 Conflict` and a message such as
  `The archive entry 'rules/Main.xlsx' unpacks to more than the 2 bytes the archive records for it.`, and no project
  is created or changed. Before, such a file of an archive that declares more than 2 GB in total was written in
  full, so a small upload could fill the disk. An archive made by an archiver records the true sizes and is
  accepted as before, whatever its size. Pack again an archive that is refused.
- **References of an OpenAPI file** — OpenL Studio and OpenL Rule Services no longer follow every `$ref` of the
  OpenAPI file of a project. A `$ref` to a remote address, `http://` or `https://`, is followed only when its host is
  listed in the new `openapi.ref.allowed.hosts` property, which is empty by default. A `$ref` to a local file outside
  the project, such as an absolute path, a `file:` address or a path that leaves the project folder with `..`, is
  never followed. A `$ref` to a file that is not in the project is refused too, a dangling one in an OpenAPI 3.0
  file included: correct or remove a reference to a missing file. A file in an archive refers to no other file, so
  a project deployed as an archive, from the class path for example, keeps its schemas in the OpenAPI file itself
  or is deployed unpacked. A `$ref` key inside an example or a default value is checked as well. A `$ref` inside
  the document or to an existing file of the project works as before. Before, the server requested any address and
  read any local file the author of the OpenAPI file named. A file with a reference that is not followed is refused
  with a message such as
  `The reference 'https://schemas.example.com/common.yaml#/Policy' in 'openapi.json' is refused: the host 'schemas.example.com' is not allowed. To allow it, add the host to the 'openapi.ref.allowed.hosts' setting.`,
  `The reference '../common/types.yaml' in 'openapi.json' is refused: it leads outside the project.`,
  `The reference 'types.yaml#/Policy' in 'openapi.json' is refused: it leads to no file of the project.`
  or `The reference 'types.yaml#/Policy' in 'openapi.json' is refused: a file in an archive refers to no other file.`
  In OpenL Studio the import of such a file and the generation of tables from it are refused, and the reconciliation
  of the project reports the message as an error. In OpenL Rule Services the project is not deployed and its service is
  listed as failed. For the projects that refer to a remote address, list the hosts you trust in both products
  before the upgrade, `openapi.ref.allowed.hosts = schemas.example.com`, and for a build with `openl-maven-plugin`
  pass the same as a system property, `-Dopenapi.ref.allowed.hosts=schemas.example.com`. Copy a file from outside
  the project into the project and refer to it there.
- **Demo package** — the Demo answers only to the computer it runs on. `start`, `start.cmd` and `start.ps1` make
  Jetty listen on `127.0.0.1`, where it listened on every network interface. The Demo needs no sign-in, so whoever
  reached port 8080 worked in OpenL Studio as an administrator and deployed to OpenL Rule Services. Another
  computer, or the host of a virtual machine or a container that runs the Demo, no longer opens it. To open it,
  set the `OPENL_DEMO_HOST` environment variable to the address to listen on, such as `0.0.0.0` for every network
  interface, before the start: `OPENL_DEMO_HOST=0.0.0.0 ./start`, or `set OPENL_DEMO_HOST=0.0.0.0` and then
  `start.cmd`.

## Developers

* **`org.openl.rules.binding.TableProperties` is an interface.** `$properties` and `$dispatchingProperties` return
  objects of `TablePropertiesImpl`, which implements it, so that a Test table can build the properties it expects. The
  getters are the same, and so is the JSON of a service that returns the properties, unless the
  `jackson.defaultTypingMode` of the service writes the type of such a value: the type is
  `org.openl.rules.binding.TablePropertiesImpl` then. Recompile the Java code that uses the type, such as a client of
  the service. Code that created it with `new TableProperties(properties)` no longer compiles: the properties come
  from rules only.
* **A table read as `RawSource` is written as `RawSource`.** `PUT /rest/projects/{projectId}/tables/{tableId}` and
  `POST .../tables/{tableId}/lines` of OpenL Studio answer `400` with
  `openl.error.400.table.view.not-supported.message` when the model is of a type such as `SmartLookup` or `Data` and
  the table is read as `RawSource`, as a lookup with a column of values over several sheet columns or a table with a
  merged cell under its header is. Before, the write was accepted and put the values into the wrong cells. Read the
  table and write it in the `tableType` the read answers.
* **`org.openl.meta.StringValue` is removed.** It was the last of the value types with meta information, and the
  engine no longer used it for the values of rules. A table that names the `StringValue` type works as before: the
  name has meant `String` since those types were replaced. Java code that uses the class, such as a field of a bean,
  no longer compiles: use `String`. `org.openl.meta.ValueMetaInfo` is removed with it.
  `TableSyntaxNode.getHeaderLineValue()` returns the text of the header as a `String`.
* **The Java API of table properties and dispatching follows the business properties.** The definitions of the
  properties come from `org.openl.rules.table.properties.def.PropertyDefinitions`, built from text files, and a
  dispatcher chooses a version through `org.openl.rules.types.impl.DispatchPlan`. Java code that uses the removed or
  changed members no longer compiles:
    * `DefaultPropertiesContextMatcher`, `DefaultPropertiesIntersectionFinder`, `DefaultTablePropertiesSorter`,
      `IntersectionConstraint`, `MatchingConstraint` and `MatchingResult` of `org.openl.rules.types.impl` are removed:
      use `DispatchPlan`.
    * `TablePropertyDefinitionUtils` loses `getTypeByPropertyName`, `isPropertyExist`, `getSuitableTableTypes` and
      `getDefaultDefinitionsForTable`: use `PropertyDefinitions.builtIn().byName(name)`.
    * `TableProperties.END_OF_DAY_PROPERTIES` and `TableProperties.preprocess(String, Object)` give way to
      `PropertyDefinitions.isPeriodEnd(name)` and `preprocess(PropertyDefinitions, String, Object)`.
    * `ITableProperties` declares `getDefinitions()`, which an implementation of its own must add.
    * `TablePropertyDefinition` loses the primary key and the security filter, `org.openl.rules.table.constraints`
      loses `LessThanConstraint`, `MoreThanConstraint` and `DataEnumConstraint`, and
      `org.openl.rules.context.properties.ContextPropertyDefinition` is removed.
    * The `javaclass:` priority rule, a `Comparator<ITableProperties>`, is removed: `priority.conf` orders the versions
      by `max`, `min` and `specific` rules of the properties.
* **`DefaultRulesRuntimeContext.setValue` keeps a value of any name.** `setValue("segment", "RETAIL")` keeps the value,
  `getValue("segment")` returns it, and the JSON of the context written by a project carries it:
  `{"lob": "auto", "segment": "RETAIL"}`. Before, a name that was no attribute of the context was ignored. A text for
  an attribute of a list, such as `setValue("usState", "CA")`, sets `UsStatesEnum.CA`, where it failed with
  `ClassCastException`. A dispatcher reads the attributes by `getValue`, so an implementation of
  `IRulesRuntimeContext` of its own returns from `getValue` what its getters return. Set only the attributes the
  project declares, and remove a value with `setValue(name, null)`.
* **`IDependencyManager` loses `isExecutionMode()`, `getExternalParameters()` and `reset(ResolvedDependency)`.** Keep
  the execution mode passed to the constructor of the manager, and call `resetOthers(...)` or `resetAll()` instead of
  `reset`.
* **`org.openl.domain.IDomain` declares `toArray(Class<?> componentType)`.** A domain of its own must add this method,
  which gives the values of the domain as a new array of the given type. The type can be primitive. If the domain has
  its values in a collection, return `CollectionUtils.toArray(values, componentType)` of `org.openl.util`. Rules do not
  change.
* **`org.openl.runtime.IRuntimeEnvBuilder` is removed.** The constructor of
  `org.openl.rules.runtime.OpenLRulesMethodHandler` takes a `Supplier<IRuntimeEnv>` in its place, such as
  `() -> new SimpleRulesVM().getRuntimeEnv()`. `RulesEngineFactory` builds its proxies as before.
* **Helpers of `org.openl.commons` are removed.** Use the alternatives:
    * `org.openl.util.StringUtils.split(String)`: `org.apache.commons.lang3.StringUtils.split(String)`;
    * `CollectionUtils.isNotEmpty(T array)` for a primitive array, such as `int[]`: `!CollectionUtils.isEmpty(array)`;
    * `CollectionUtils.map(Iterable, Mapper)` and the `CollectionUtils.Mapper` interface: `stream().map(...).toList()`;
    * `StringTool.NEW_LINE`: `"\n"`;
    * `StringPool.intern(String)`: `String.intern()`, which does not take `null`.
* **Exceptions and formatters lose their constructors without arguments.** `ExcelParseException`,
  `CreateTableException`, `OpenLAlgorithmExecutionException`, `RuleServiceRuntimeException`,
  `RuleServiceUndeployException`, `MethodInvocationException`, `KafkaServiceConfigurationException`,
  `MethodNotFoundException` and `SerializationException` of OpenL Rule Services, `NumberFormatter` and
  `FormulaFormatter` are created with their arguments, such as a message for an exception.
* **Only a ZIP archive overwrites a project.** `PUT /rest/repos/{repo-name}/projects/{project-name}` with an Excel file
  or a template and `overwrite=true` returns `409` when the project exists. Before, it added the files to a project in
  the root of the repository. Send the whole project as a ZIP archive, or add a file with the project files API.
* **The projects API filters by the exact name of a branch.** `GET /rest/projects?branch=release` lists the projects
  that the branch `release` holds. Before, the filter took a part of the name in any case, so `branch=rel` also listed
  the projects of `release-1.0`. Pass the whole name of the branch.
* **The projects API answers the compile status inside each project.** `GET /rest/projects?include=status` no longer
  returns the `statuses` list beside `content`: each project of `content` carries its own `compileStatus`, as
  `GET /rest/projects/{projectId}?include=status` does. A `compileStatus` in a project leaves out `projectId`,
  `branch`, `revision` and `lastModifiedBy`: read the `id`, `branch`, `revision`, `modifiedBy` and `modifiedAt` of the
  project. The status that the WebSocket channels push keeps them.
* **The projects API describes each repository once.** `repositoryInfo` leaves out `id`, which the `repository` of the
  project tells. The projects of `GET /rest/projects` carry no `repositoryInfo`: the page describes each of their
  repositories once in `repositories`, keyed by the `repository` the projects name, such as
  `"repositories": {"design": {"name": "Design", "type": "repo-git", "features": {...}}}`. A local project is stored in
  none of them. `GET /rest/projects/{projectId}` keeps `repositoryInfo` in the project.
* **The projects API names the project of a table or a message only for a dependency.** A compilation message,
  `messages[].location` of a table read and `compileStatus.compilation.messages.items[].location`, and a table that
  `GET /rest/projects/{projectId}/tables` finds in a search of the project or of `scope=all` leave out `projectId` and
  `project` when they belong to the project asked about. A table or a message of a project it depends on names that
  project as before, and one OpenL Studio cannot open, which named none, now names its `project` without a
  `projectId`. Read the project of the request where both are absent.
* **The files and history APIs leave out the values other fields tell.** A file or a folder of the project and
  repository files APIs, such as `GET /rest/projects/{projectId}/files` and `GET /rest/repos/{repo-name}/files`, leaves
  out `name`, the last segment of its `path`, and `basePath`, the folder of its `path`, and a file leaves out
  `extension`, the end of its name after the last dot. A revision of `GET /rest/projects/{projectId}/history`, of the
  history of a file and of `history/changes` leaves out `shortRevisionNo`, the first six characters of `revisionNo`.
  Read them from `path` and `revisionNo`.
* **The functions of `org.openl.rules.util` take a pattern as a type of its own.** `Strings.like`, `Strings.format`,
  `Dates.toString`, `Dates.format`, `Dates.toDate`, `Numbers.toString` and `Numbers.format` take a `LikePattern`,
  `MessagePattern`, `DatePattern` or `NumberPattern` in place of the `String` pattern, and `LikePattern.compile` is
  removed. Rules are written as before. Java code that calls the functions no longer compiles: pass the parsed
  pattern, as in `Strings.like(code, LikePattern.of("[A-D]####"))`. `NumberPattern.of` fails on an invalid pattern,
  where `Numbers.toString` gave an empty value: for a pattern that is not `null` and is known only at run time, pass
  `NumberPattern.orNull(pattern)`, which gives `null` for an invalid one.
* **`IOpenSourceCodeModule` no longer reads the content of a source.** `getByteStream()`, `getCharacterStream()`,
  `getCode()`, `getStartPosition()`, `getParams()` and `setParams()` are removed from
  `org.openl.source.IOpenSourceCodeModule`, which keeps the URI of a source. A text is read through the new
  `ITextSourceCodeModule` (`getCode()`), which `StringSourceCodeModule`, `GridCellSourceCodeModule` and
  `CompositeSourceCodeModule` implement. A file is read through the new `IBinarySourceCodeModule` (`getByteStream()`),
  which `URLSourceCodeModule` and `PathSourceCodeModule` implement. Rules and projects are compiled as before. Java
  code that reads a source through `IOpenSourceCodeModule` no longer compiles:
    * declare the source as `ITextSourceCodeModule` or `IBinarySourceCodeModule`. The methods that parse or compile a
      text, such as `OpenLManager.makeMethod`, `IOpenParser.parseAsMethodBody` and `Tokenizer.tokenize`, take an
      `ITextSourceCodeModule`. `IOpenParser.parseAsModule`, `OpenLManager.compileModuleWithErrors` and
      `RulesEngineFactory` take any `IOpenSourceCodeModule` as before;
    * a class of your own that gives a workbook implements `IBinarySourceCodeModule`. A source that implements
      `IOpenSourceCodeModule` alone still compiles in Java, and the load of its workbook fails with
      `Cannot open source '<name>': it is not a file.`;
    * read the text a syntax node was parsed from with `ISyntaxNode.getTextModule()`, which fails for the node of a
      workbook, a sheet or a table. `getModule()` returns an `IOpenSourceCodeModule`;
    * `URLSourceCodeModule` and `PathSourceCodeModule` no longer read their file as a text: decode the bytes of
      `getByteStream()`. `StringSourceCodeModule` no longer gives the bytes of its text;
    * `getCharacterStream()` has no replacement: read `getCode()`;
    * `SubTextSourceCodeModule` is removed. Cut a part of a text with `new StringSourceCodeModule(text, start)` or
      `new StringSourceCodeModule(text, start, end)`, which keeps `getBaseModule()` and `getStartPosition()`;
    * `XlsWorkbookSourceCodeModule` and `XlsSheetSourceCodeModule` hold neither a text nor a stream. Open the file of a
      workbook with `XlsWorkbookSourceCodeModule.openFile()`;
    * a source no longer carries the parameters of a compilation. Give them to the compilation itself with
      `RulesEngineFactory.setExternalParams(...)`, next to `setExecutionMode` and `setDependencyManager`, in place of
      `setParams()` on the source. `OpenLManager.compileModuleWithErrors` takes them as its last argument;
    * `VirtualSourceCodeModule` no longer extends `ASourceCodeModule`, and a class that extends `ASourceCodeModule`
      implements `getByteStream()` only.
