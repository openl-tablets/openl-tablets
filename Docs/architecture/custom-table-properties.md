# Custom Table Properties

How a project declares its own table properties, their values, their rules of usage and the order they are applied
in, as text and with no code.

> [!Note]
> This is a design, implemented by [stages](#stages). All the stages are done: a project
> declares its business properties in the folder `business-properties`, and the built-in ones are read from the
> same files. The workbook, the CSV files and the generator are deleted. It answers
> [EPBDS-9930](https://jira.eisgroup.com/browse/EPBDS-9930) and
> [EPBDS-7115](https://jira.eisgroup.com/browse/EPBDS-7115).

## Today

The table properties are fixed when OpenL Tablets is built. Before this work they were generated:

```mermaid
flowchart LR
    X["TablePropertyDefinition.xlsx<br>41 properties, 13 context attributes, 4 priority rules"]
    C["8 CSV files<br>countries, states, currencies, ..."]
    G["org.openl.rules.gen<br>Velocity templates"]
    J["12 Java classes of org.openl.rules<br>code between INSERT marks"]
    E["8 Java enums"]
    X --> G
    C --> G
    G --> J
    G --> E
```

- **Definitions** — `DefaultPropertyDefinitions` holds every definition in a static array; the static methods of
  `TablePropertyDefinitionUtils` read it from everywhere.
- **Accessors** — `ITableProperties`, `TableProperties`, `binding.TableProperties` and `TablePropertiesImpl` carry a
  typed getter and setter per property; `IRulesRuntimeContext` and `DefaultRulesRuntimeContext` carry one per context
  attribute.
- **Dispatching** — `DefaultPropertiesContextMatcher`, `DefaultPropertiesIntersectionFinder`,
  `DefaultTablePropertiesSorter` and `MatchingOpenMethodDispatcher` are generated per property and held in static
  fields, one set for the JVM.
- **Validation** — `RulesCompileContext` registers a generated validator per constraint.
- **Values** — `CountriesEnum`, `UsStatesEnum`, `CurrenciesEnum`, `LanguagesEnum`, `RegionsEnum`, `UsRegionsEnum`,
  `CaProvincesEnum` and `CaRegionsEnum` are generated from the CSV files.

What is wrong with it:

- **A binary source** — the workbook cannot be reviewed, compared or merged as text.
- **A release per change** — a new country needs a new version of OpenL Tablets.
- **No property of one's own** — a project cannot add a business dimension, such as a sales channel, nor limit `lob`
  to its lines of business.
- **One behavior for the JVM** — the statics make it impossible for two projects to differ.
- **Dropped values** — `DefaultRulesRuntimeContext.setValue` ignores a name it does not know.

## Goals

- **Text** — the definitions are plain text files in a folder of the project, readable in a review and in a merge.
- **Declarative** — a property, its values, where it is allowed, how it matches the runtime context and its place in
  the priority are declared. No Java, no build of OpenL Tablets.
- **Per project** — a project extends or overrides what OpenL Tablets ships; two projects in one JVM may differ.
- **Compatible** — a project without the folder compiles and runs exactly as today, with the same Java API, the same
  REST requests and the same messages.
- **One source** — OpenL Tablets ships its own business properties in the same format. The workbook, the CSV files
  and the generator go away.
- **No more than needed** — only the business properties become text. The properties the engine and OpenL Studio
  read for themselves stay defined in Java.

Not goals:

- **New behavior written in Java** — a property that changes how a table is compiled or calculated, such as
  `autoType`, stays a part of the engine.
- **Values that depend on each other** — a state that belongs to a country, a region that holds states.
- **Dispatching of Datatype and Data tables** — [EPBDS-3493](https://jira.eisgroup.com/browse/EPBDS-3493).

## Decisions at a glance

| Area | Decision |
|---|---|
| Format | `.properties` files for the dimensions and their values, a plain list of lines for the priority. UTF-8, read in the order of the lines. No YAML, no XML, no workbook. |
| Place | The folder `business-properties` in the project root, beside `rules.xml`. Optional. |
| One file, one dimension | `<name>.properties` is one business dimension: the attribute of the call, the table properties compared with it, its texts and its values. `currentDate.properties` declares `effectiveDate` and `expirationDate`. |
| Three kinds of lines | A line that starts with `@` is a setting, one that starts with `~` is a text to translate, any other line is a value. |
| Names | The name of the file is the name of the attribute of the runtime context. The table properties are named by the settings `@from`, `@to`, `@in` and `@is`, and take the name of the file when it gives none. |
| No operation to write | The setting that names a table property tells how it is compared: a period, a list, or one value. |
| Types | `Date`, `Integer`, `String` and `Enum`. No `Boolean`, no `Double`, no `[]`. |
| Defaults | A file with values is an `Enum` whose table property lists the values it is for: a new dimension is a list of values and nothing else. A file with no value is a `String` label. |
| Labels | A file may declare a property that only describes a table, with `@label`. It takes no part in choosing one. |
| Texts | `~displayName` and `~description` are the title and the hint. The `~` tells what a translation may give. |
| Localization | `<name>_<locale>.properties` gives the texts of a locale, optional. It is the file of the dimension without its `@` lines, and adds no value of its own. The codes are never translated. |
| Built-in definitions | The same folder inside the `org.openl.rules` jar: 13 files for the 15 business properties of today. |
| Layers | Built-in, then the projects the project depends on, then the project. No folder of an installation. |
| Overriding a dimension | Key by key: an `@` or a `~` key of the project replaces the key of the lower layers, the other keys stay. |
| Overriding values | A list replaces the list of the lower layers as a whole. No value is added to it or taken from it. |
| Business properties only | The text files define the business properties. The properties the engine and OpenL Studio read for themselves stay defined in Java. |
| Values | Codes with display names. The built-in lists stay the Java enums until a project redefines them. |
| Value types | An `Enum` defines a type of the rules, named after its file in upper case: `channel` gives `Channel`, `usState` gives `UsState`. |
| Built-in value types | `country` gives `Country`, and `CountriesEnum` stays as an alias. OpenAPI schemas keep the codes inline in the schema of the context. |
| Custom values at run time | Codes. Matching compares codes, so an enum constant and a code of the same name are equal. |
| Runtime context | A custom attribute is read and written by name. The typed accessors stay for the built-in ones. |
| Priority | `priority.conf`, a rule per line: `max`, `min` and the new `specific`, in the order of the lines. The built-in list is today's order. |
| State of a dimension | One key, `@status`: `active`, `deprecated` or `disabled`. |
| No format of a date | A dimension tells its type only. How a date is written belongs to the place that shows it. |
| Code generation | Removed. The typed accessors and the enums become plain sources that no longer grow. |
| Scope of a model | A compiled project. The built-in model is one shared instance. |

## The folder

```
business-properties/
  channel.properties       - a dimension of the project: its settings, its texts, its values
  channel_fr.properties    - the texts of the dimension in French
  country.properties       - the values of a built-in dimension the project redefines
  priority.conf            - the order the tables that match the context are compared in
```

| File | Holds | A file of the project |
|---|---|---|
| `<name>.properties` | The settings, the texts and the values of one dimension | Adds the dimension, or changes the `@` and the `~` keys it gives; a list of values replaces the list of the lower layers |
| `<name>_<locale>.properties` | The texts of a locale, and nothing else | The same, for that locale |
| `priority.conf` | The priority list, a rule per line | Replaces the list of the lower layers |

- Every file is optional, and so is the folder.
- The files of the dimensions are `.properties` files in UTF-8, with the escapes and the line continuation of the
  format. `priority.conf` is a configuration file in UTF-8: a rule per line, and a line that starts with `#` is a
  comment. See [Priority](#priority).
- The lines are read in their order: the order of the values is the order of their file.
- An unknown `@` or `~` key, a key given twice, a line of `priority.conf` that is no rule and a file in a subfolder are
  errors, with the file and the line.
- A file of another extension, such as a `README.md`, is documentation and is not read.
- A name is a Java identifier in lower camel case, as the built-in ones are: `channel`, `salesChannel`, never
  `Channel`. A name that starts with a capital letter is an error.
- A name differing from another only by the case of its letters, `channel` and `Channel`, is an error: the files of
  the two could not live in one folder on every file system.

### Example: a new business dimension

A project versions its rules by sales channel.

`business-properties/channel.properties`:

```properties
~displayName=Sales Channel
~description=Sales channel(s) the table is used for
AGENT=Agent
BROKER=Broker
DIRECT=Direct sales
```

`business-properties/channel_fr.properties`:

```properties
~displayName=Canal de vente
AGENT=Agent
BROKER=Courtier
DIRECT=Vente directe
```

- The file gives values and no setting, so `channel` is an `Enum`: a table lists the channels it is for in its
  property `channel`, and a call names one in the attribute `channel`.
- A rule table takes the property as any other: `channel` with the value `AGENT, BROKER`.
- A request carries `"runtimeContext": { "channel": "AGENT" }`.
- A Test table fills `_context_.channel`, and a rule reads `$properties.channel`.
- `%channel%` works in `properties-file-name-pattern`.
- OpenL Studio shows **Canal de vente** and **Courtier** to a user who works in French.

### Example: a period

The built-in `business-properties/currentDate.properties` is one dimension with two table properties, the two ends of
a period:

```properties
@type=Date
@from=effectiveDate
@to=expirationDate
~displayName=Current Date
~from.displayName=Effective Date
~from.description=The date from which the table is in effect
~to.displayName=Expiration Date
~to.description=The date until which the table is in effect
```

A table fits a call when the `currentDate` of the call is inside the period of the table.

### Example: the countries of a project

`business-properties/country.properties` is the whole list of the project:

```properties
GB=United Kingdom
IE=Ireland
SC=Scotland
SN=Senegal
```

The built-in list is not used any more; the built-in settings, title and hint of `country` stay. A project that only
needs one more country copies the codes of the built-in file and adds its line.

### Example: lines of business and a new order

`business-properties/lob.properties` gives the built-in `lob`, a free text today, a list of values:

```properties
AUTO=Personal Auto
HOME=Homeowners
```

`business-properties/priority.conf`:

```text
# The effective date first, then the period of the request
max effectiveDate
max startRequestDate
min endRequestDate

specific state
specific lob
max origin
```

`lob` takes only the two codes now. The effective date wins over the request date. A table that names a state wins
over one that names a line of business.

### Dimensions

A business dimension is one question a call answers with one value: which date, which state, which channel. A
table tells the values of the dimension it is for. `<name>.properties` declares the two sides together.

| Side | Named by | Holds | Set by |
|---|---|---|---|
| The call | The name of the file: `usState` | One value: the state of this call | The caller, in the runtime context |
| The table | A setting of the file: `@in=state` | The values the table is for: a list or a period | The author of the rules |

The first character of a line tells what the line is.

| A line starts with | It is | Translated | In a file of a locale |
|---|---|---|---|
| `@` | A setting: how the dimension behaves | No | An error |
| `~` | A text: a title, a hint | Yes | Allowed |
| Anything else | A value: a code and its display name | The display name | Allowed, for a code of the list |

| Key | Default | Meaning |
|---|---|---|
| `@type` | `Enum` with a list of values, `String` with none | The type of one value. See [Types](#types) |
| `@from`, `@to`, `@in`, `@is` | `@in` with the name of the file, for an `Enum` | The table properties of the dimension. See [Table properties](#table-properties) |
| `@label` | The name of the file, when no table property is named | A property that is not compared. See [Labels](#labels) |
| `@pattern` | — | A regular expression every value of a `String` matches. See [Types](#types) |
| `@status` | `active` | The state of the dimension. See below |
| `~displayName` | The name of the file | The title of the dimension in OpenL Studio |
| `~description` | — | The hint of the dimension in OpenL Studio |
| `~pattern.message` | A text that shows the pattern | What a person is told when a value does not match the `@pattern` |
| `~from.displayName`, `~from.description`, and the same for `~to`, `~in`, `~is` | The texts of the dimension | The title and the hint of the table property the setting of that name declares |
| `<code>` | — | A value of the dimension, with its display name. See [Values](#values) |

| `@status` | A table that sets a property of the dimension | OpenL Studio |
|---|---|---|
| `active` | Is accepted | Offers the properties |
| `deprecated` | Gets a warning; the dimension works as before | Shows them where they are set, and does not offer them for a new table |
| `disabled` | Is an error; the dimension takes no part in the dispatching | Does not show them |

- **The two prefixes** tell a setting and a text from a value. A code cannot start with `@` or with `~`, so a
  value may be spelled `type` or `status` and clash with nothing.
- **`~` marks what is translated.** A key is under `~` when its value is a text a person reads, and under `@`
  otherwise. No key is under both.
- **The attribute needs no declaration.** The attribute of the runtime context is the file: its name, its type and
  its values.
- **A dimension exists** when a layer has its file. A file with values alone is a whole dimension.
- **The defaults follow the model, not one file.** A key no layer gives takes its default from what the layers
  give together. A built-in dimension keeps its type when a project gives it values, because the built-in file
  names the type.
- **A misspelled file name adds a dimension.** `contry.properties` with a list of countries is a new dimension
  `contry`, and `country` keeps the built-in list. OpenL Studio shows it as a new one; no check tells it from one
  that was meant.
- An `@` or a `~` key the file gives replaces the key of the lower layers. A key it does not give keeps their
  value, and takes its default when no layer gives it. A file may give a title and nothing else.
- A key with an empty value, such as `@pattern=` or `~description=`, takes the key back to its default.
- A file with `@status=disabled` alone takes a built-in dimension away. `@status=active` in the project brings back
  a dimension a dependency deprecated or disabled. The priority rules that name a property of a `disabled`
  dimension are skipped.
- The `@` lines, then the `~` lines, are written before the values by convention. Their place in the file changes
  nothing.
- No key tells how a date is written. A table holds a date as a date cell of Excel, a request holds an ISO
  date, and OpenL Studio shows a date in its own format. The definition of a `Date` property keeps the one format OpenL Studio always showed a
  date of a table property in, `MM/dd/yyyy hh:mm a`.
- What is the same for every business property is no key: it is set on the tables that are dispatched and on
  Properties tables, at the levels of the module, the category and the table, it has no default value, and OpenL
  Studio lists it in the group **Business Dimension**, a [label](#labels) too, as the built-in `origin` is.
- **The attributes of the engine** — `locale` is an attribute no file declares. The engine declares it, and a
  project cannot: a file named `locale.properties` is an error.

### Table properties

A setting names a table property and tells, by the key it is given under, what the property holds and when a table
fits the call. No operation is written.

| Setting | The table property holds | The table fits when | Types | Built-in use |
|---|---|---|---|---|
| `@from=<property>` | The start of a period or of a range | it is before or equal to the value of the call | `Date`, `Integer`, `Enum` | `effectiveDate`, `startRequestDate` |
| `@to=<property>` | The end of a period or of a range | it is after or equal to the value of the call | `Date`, `Integer`, `Enum` | `expirationDate`, `endRequestDate` |
| `@in=<property>` | A list of values | the list holds the value of the call | `Enum`, `String` | `state`, `country`, `lob` |
| `@is=<property>` | One value | it equals the value of the call | Every type | `nature` |

- **One dimension, one way.** A file gives `@from` and `@to`, one of the two, `@in`, or `@is`. Any other
  combination is an error.
- **Without a setting** an `Enum` takes `@in` with the name of the file: `channel.properties` gives the table
  property `channel`. A file of another type with no setting is a [label](#labels).
- **A table with no value** of the property fits any call. A call with no value of the attribute fits any table.
- **A range of an `Enum`** goes by the order of the codes in the file: an earlier code is before a later one. A
  dimension `riskTier` with the codes `LOW`, `MEDIUM`, `HIGH` and `@from=minRiskTier` fits a call of `HIGH` to a
  table that says `MEDIUM`. A project that puts the codes of a lower layer in another order changes which tables
  fit.
- **A period is checked.** The `@from` property of a table must be before its `@to` property, or the table has an
  error. The workbook writes it as two constraints, `< expirationDate` and `> effectiveDate`.
- **A cell of an `@in` property** holds the values separated by commas, as today.
- **The name of a table property is taken once**: by one setting of one file. It cannot be the name of an
  [OpenL property](#business-properties-and-openl-properties), nor the name of another file.
- **A file named as a table property** of another dimension is an error that tells where to look:
  `state.properties` gets "`state` is a property of the dimension `usState`: change `usState.properties`".
- **The texts of a table property** are under the name of its setting, never under its own name:
  `~from.displayName` and `~from.description` for the property of `@from`, and so for `~to`, `~in` and `~is`. A
  renamed property keeps its texts, and a file of a locale needs no name of a property. A property with no text
  of its own shows the texts of the dimension, so a dimension of one property needs `~displayName` only.
- A text for a setting the dimension does not have, such as `~to.displayName` with no `@to`, is an error.
- These are the comparisons of today. The workbook writes `le(currentDate)`, `ge(currentDate)`,
  `contains(usState)` and `eq(nature)`, one per property. `lt` and `gt` were never used and are not carried over.

### Labels

A label is a business property that only describes a table: the document a rule was taken from, who reviewed it.

```properties
# business-properties/sourceDocument.properties
~displayName=Source Document
```

| The file has | It is | Tables that differ only by it |
|---|---|---|
| `@from`, `@to`, `@in` or `@is`, or values and none of them | A dimension | Are versions; the call chooses one |
| `@label`, or no value and none of them | A label | Are the same table twice: a duplicate, as today for `description` |

- **A label** takes a type, values, a value type and translations as a dimension does. It holds one value, is
  never compared with a call, and the runtime context has no attribute for it.
- **`@label=<property>`** makes a label of a file with values, which would be a dimension otherwise. The built-in
  `origin.properties` says `@label=origin`.
- **A label a priority rule names** tells the versions of a table apart: the tables are compared with each other
  by it, never with the call. `max origin` makes a `Deviation` table win over a `Base` one. Without a rule the
  tables that differ only by a label are duplicates.

### Types

`@type` is the type of one value of the dimension: the value a call gives.

| Type | A value in a table | A value in JSON | Table properties |
|---|---|---|---|
| `Date` | A date cell, or a text any date of a table is read from | An ISO date | `@from`, `@to`, `@is` |
| `Integer` | A whole number | A number | `@from`, `@to`, `@is` |
| `String` | A text | A text | `@in`, `@is` |
| `Enum` | A code of the list of values | A text | `@in`, `@is`, `@from`, `@to` |

- **`Enum` is the type of a dimension with a list of values.** The rules see its [value type](#value-types):
  `Channel` for `channel`, `UsState` for `usState`. An `Enum` with no value in any layer is an error.
- **`@pattern`** is a regular expression of Java for a `String`, such as `[A-Z]{2}-[0-9]{4}`. The whole value
  matches it: each text of an `@in` property on its own, the one text of an `@is` property, and the value a call
  gives. A value of a table that does not match is an error of the table. On another type, or beside a list of
  values, the key is an error.
- **`~pattern.message`** tells the rule of the pattern in the words of the business: `A product code is two
  letters, a dash and four digits, such as PA-1001`. The error names the property and the value, then gives the
  text. Without the key the error shows the regular expression. The key with no `@pattern` is an error.
- **No `[]`.** The type tells one value. The setting tells whether a table holds a list of them: `$properties.state`
  is `UsState[]` because of `@in`, `$properties.nature` is `String` because of `@is`.
- **No `Boolean`.** A dimension with two answers is an `Enum` of two codes, `YES` and `NO`, which a project can
  name in its own words and extend with a third.
- **No `Double`.** A dimension is a case to choose by. A fraction is a value to calculate with, and belongs to the
  arguments of a rule.
- No file names a Java enum as a type. The built-in files say `Enum` too; the engine ties a built-in list to its
  enum. See [The built-in types](#the-built-in-types).

### Values

A line that starts with neither `@` nor `~` is a value: `<code>=<display name>`.

- **A code** is what a table and a request hold. It is a text with no comma and no blank at its ends.
- **The display name** is what OpenL Studio shows for the code. A code with no name shows itself.
- **The order** of the codes is the order of a `max` or a `min` priority rule: a later code is greater.
- **No code in any layer** — the dimension takes any value of its type: a date, a number, a free text.
- **Codes in a file** are the whole list. There is no way to add a value to, or to take one from, the list of a
  lower layer. A file with no code keeps the list of the lower layers.
- **Both sides** take the same values: the attribute of the call one of them, the table property one or several.

### Localization

`<name>_<locale>.properties` gives the texts of a locale: `channel_fr.properties`, `channel_pt_BR.properties`. The
locale is spelled as in the names of the `i18n/message` files. The file is optional.

- A file of a locale is the file of the dimension without its `@` lines: the `~` texts and the display names of the
  codes.
- Every setting lives in the file with no locale. An `@` line in a file of a locale is an error, so a
  translation cannot change how a dimension behaves.
- It defines no value. A code the list of the dimension does not have is an error.
- A text the locale does not give is taken from the less specific locale, then from the file with no locale:
  `pt_BR`, then `pt`, then none.
- The codes are never translated. The tables, the requests and the file names hold the same codes in every locale.
- A project that replaces the list of a dimension drops the files of the locales of the lower layers for it: their
  display names belong to another list. The `~` texts of the lower layers stay.
- Who reads them: nobody yet. OpenL Studio shows the texts of the file with no locale, whatever the language of
  the user or `Accept-Language`; showing them by language is a later step. The engine and OpenL Rule Services read
  no title, hint or display name.
- `~pattern.message` is the one text they read too. An error of a table gives the text of the file with no
  locale, as every message of the compilation is in one language. OpenL Rule Services answer a request in the
  language it asks for.
- A file with `_` in its name is always a locale file: a name of a dimension is a Java identifier in lower camel
  case and holds no `_`. `rate_fr.properties` with no `rate.properties` in any layer is an error that tells to add
  it.

### Priority

Several tables may fit one context. They are compared rule by rule, in the order of the lines of
`priority.conf`, until one rule tells them apart.

| Rule | The table that wins |
|---|---|
| `max p` | The one with the greater value of `p` |
| `min p` | The one with the lesser value of `p` |
| `specific p` | The one that lists fewer values of `p`, an `@in` property. A table with no value of `p` loses. |

- A table with no value of `p` loses to a table with one, as today.
- After the list, the most specific table wins as today: a table whose every dimension is equal to or narrower than
  the same dimension of the other. This last step is always there and cannot be moved.
- Tables no step tells apart fail the call with `Ambiguous dispatch for method`, as today.
- A line is a rule: the word `max`, `min` or `specific`, a space, the name of a table property. The line of a rule is
  its place in the order.
- An empty line and a line that starts with `#` are skipped. A property named by two lines is an error.
- The built-in list is `max startRequestDate`, `min endRequestDate`, `max effectiveDate`, `max origin`. The
  workbook writes them as `max(startRequestDate)`; the file needs no brackets, commas or line continuations.
- The `priority.conf` of a project replaces the whole list. A list is an order, so merging two lists has no clear
  meaning.
- `specific` is new. It lets a project say which dimension matters more, where today such tables are ambiguous. It
  compares a count, so the order it gives never depends on the order of the tables.

## Layers

```mermaid
flowchart TB
    B["Built-in<br>business-properties in org.openl.rules.jar"]
    D["Dependencies<br>business-properties of each project the project depends on"]
    P["Project<br>business-properties beside rules.xml"]
    M["Model of the project"]
    B --> D --> P --> M
```

| Layer | Who owns it | Typical use |
|---|---|---|
| Built-in | OpenL Tablets | Today's properties, values and priority |
| Dependencies | A shared project of a company | The dimensions and the values every project of the company uses |
| Project | The project | What only this project needs |

- **A dimension merges by key.** The model takes each `@` and each `~` key of a dimension from the highest layer
  that gives it.
- **A list wins as a whole.** The values of a dimension and the priority list are taken from the highest layer that
  gives them. No value comes from the file of a lower layer, so a list is read and reviewed on its own.
- **No folder of an installation.** A folder in OpenL Studio or in OpenL Rule Services would make one project compile
  differently on two servers, and the Maven plugin would not see it. What several projects share lives in a project
  they depend on, which `rules.xml` already declares.
- **Dependencies in the order of `rules.xml`.** Each gives its own model, already built over the layers under it.
- **Two dependencies that disagree** — another value of one key of a dimension, or another content of a list — are
  an error, unless the project gives that key, or that list, itself and so decides. A dependency that leaves a
  key or a list as the built-in model has it does not disagree with one that changes it. Neither does a
  dependency that passes on what a layer under the other one gives: in a diamond, where `A` depends on `B` and `C`
  and both depend on `D`, what `B` changes over `D` wins over what `C` passes on from `D`.
- **An empty setting takes a lower one away.** `@pattern=` with no value drops the pattern a lower layer gives.
- **Only business properties** are layered. An
  [OpenL property](#business-properties-and-openl-properties) is the same in every project.

### Business properties and OpenL properties

OpenL keeps two different things under the one word *property*. They share a place in a table and nothing else.

| | A business property | An OpenL property |
|---|---|---|
| Tells | What a table is for: which state, which period, which channel | How OpenL treats the table |
| Belongs to | The business | The engine, or OpenL Studio |
| Used for | Choosing the table that answers a call, or describing it in the words of the business | Compiling, running, naming and recording the table |
| Examples | `effectiveDate`, `state`, `lob`, `origin`, `channel`, `sourceDocument` | `id`, `version`, `active`, `autoType`, `failOnMiss`, `category`, `description`, `tags`, `createdBy` |
| Defined in | The text files of `business-properties`, by the dimension it belongs to | Java |
| A project may | Add, change, give other values, disable | Nothing |

- **Only business properties are text.** The folder, the layers, the values, the value types, the comparing with a
  call, the priority and the localization of this design are about them alone.
- **OpenL properties stay Java.** Each is read by code written for it, so a text file would add a second place for
  what the code already fixes. A new one comes with a release, as the code that reads it does.
- **The built-in business properties** are the group **Business Dimension** of today: `effectiveDate`,
  `expirationDate`, `startRequestDate`, `endRequestDate`, `caRegions`, `caProvinces`, `country`, `region`,
  `currency`, `lang`, `lob`, `origin`, `usregion`, `state` and `nature`. They are the properties of 12 dimensions
  and one label. See [The built-in types](#the-built-in-types).
- **A name is taken once.** No file and no setting of a file can take the name of an OpenL property. The error
  names the property.
- **OpenL Studio tells the two apart**: the definitions it answers say which kind a property is, so a screen lists
  the business properties apart from the settings of OpenL.

### What a project cannot break

The model of a project is checked when it is built, before any table is read. The tables of the dependencies
are checked against it when a module of the project takes them.

- A table of a dependency holds a code the list of the project does not have: an error that names the table and
  the code.
- A table of a dependency sets a property the project renamed, took away or disabled: an error that names the
  table and the property.
- A priority rule names a property that does not exist.
- A setting does not fit the type: `@from` on a `String`, `@in` on a `Date`.
- Two settings, of one file or of two, name one table property.
- A file is named as an attribute of the engine, such as `locale`.
- A dimension changes its shape against a lower layer in a way its tables cannot be read with: `@in` to `@is`, a
  `Date` to a `String`.

Each error names the file, and the line when the mistake is of one line, and is a compilation error of the
project. An error of a table of a dependency names the table.

A mistake does not take the other files away: the file that has it is left out, with the files of its locales, and
the project is compiled with the rest of the folder. Each mistake is told once per module. A file that is not a
text in UTF-8 is such a mistake; a byte order mark at its start is dropped.

## Value types

An `Enum` defines a type of the rules, a vocabulary. The type is one value of the list, so it is named after the
file, the attribute of the call, with its first letter in upper case.

| File | Table property | Type | In the rules |
|---|---|---|---|
| `channel.properties` | `channel`, by default | `Channel` | `$properties.channel` is `Channel[]`, `_context_.channel` is `Channel` |
| `usState.properties` | `@in=state` | `UsState` | `$properties.state` is `UsState[]`, `_context_.usState` is `UsState` |
| `origin.properties` | `@label=origin` | `Origin` | `$properties.origin` is `Origin` |

```
Rules String commission(Channel channel)
```

- **What the type is** — an alias of `String` limited to the codes, the kind of type a Datatype table declares as
  `Datatype Channel <String>`. A rule declares parameters, fields and variables of it.
- **Its name** is the name of the type in the rules: `usState` is a `UsState`. An OpenAPI document does not name
  it: see [OpenAPI](#openapi).
- **Its order** is the order of the codes, so `<` and `max` work on it as they work on an enum.
- **A clash of names** — a value type named as a Datatype table, or as a class the project imports, is no error.
  The type of the project wins: the name stands for the Datatype or the class, and the vocabulary has no name in
  the rules. The dimension still takes only its codes, and its fields are of the type `String`.
- **The clash is told** by a warning of the module that declares or imports the type: it names the list and the
  class the name stands for. It is given once per name, and a module that depends on that one does not repeat it.

### The built-in types

The 13 built-in files of the jar, for the 15 business properties of today.

| File, the context attribute | `@type` | Table properties | Type in the rules | Alias, the Java enum |
|---|---|---|---|---|
| `currentDate` | `Date` | `@from=effectiveDate`, `@to=expirationDate` | `Date` | — |
| `requestDate` | `Date` | `@from=startRequestDate`, `@to=endRequestDate` | `Date` | — |
| `caRegion` | `Enum` | `@in=caRegions` | `CaRegion` | `CaRegionsEnum` |
| `caProvince` | `Enum` | `@in=caProvinces` | `CaProvince` | `CaProvincesEnum` |
| `country` | `Enum` | `country`, by default | `Country` | `CountriesEnum` |
| `region` | `Enum` | `region`, by default | `Region` | `RegionsEnum` |
| `currency` | `Enum` | `currency`, by default | `Currency` | `CurrenciesEnum` |
| `lang` | `Enum` | `lang`, by default | `Lang` | `LanguagesEnum` |
| `lob` | `String` | `@in=lob` | `String` | — |
| `usRegion` | `Enum` | `@in=usregion` | `UsRegion` | `UsRegionsEnum` |
| `usState` | `Enum` | `@in=state` | `UsState` | `UsStatesEnum` |
| `nature` | `String` | `@is=nature` | `String` | — |
| `origin`, no attribute | `Enum` | `@label=origin` | `Origin` | `OriginsEnum` |

- **The type in the rules** is the type of one value: of the context attribute, and of an element of an `@in`
  property. `$properties.state` is `UsState[]`, `_context_.usState` is `UsState`, `$properties.effectiveDate` and
  `_context_.currentDate` are `Date`.
- **The dates** are two dimensions of two properties each. They have no list of values, so they define no type.
- **`lob` and `nature`** are free texts. A project that gives one of them a list of values keeps its type
  `String`, which the built-in file names: its tables are checked against the codes, and no type `Lob` appears.
  A project that wants the type says `@type=Enum`.
- **`origin`** is a [label](#labels): no call names an origin. The priority rule `max origin` compares the tables
  by it.
- **The built-in lists** are the Java enums of today. Each gets the name its file gives, and keeps the name of
  its enum as an alias, so the rules, the tables and the Java code of today keep compiling.

| The list of values of `country` is | `Country` is | `CountriesEnum` is | `$properties.country` is |
|---|---|---|---|
| The built-in one | The Java enum | The Java enum | `CountriesEnum[]`, as today |
| Redefined by a project | The list of codes of the project | Still the Java enum of the jar, for the rules and the Java code written against it | `Country[]`, codes |

- **A type of the project wins.** `Country`, `UsState`, `Region` and `Currency` are names a project may have given
  to a Datatype table or an imported class already. Such a project keeps its type under the name; the built-in
  list is then reached by the name of its enum only. This is no error, or existing projects would stop compiling.
- **No warning** is given for a built-in list a type of the project hides: only a list a project declares
  warns.
- **Why not a generated enum** — an enum made at run time would be a different class in every project. A service
  interface, a client and a datatype bean compiled against `CountriesEnum` could not take it.
- **Matching compares codes.** `CountriesEnum.US` and the code `US` are the same value, so a table of a dependency
  compiled with the enum and a context filled with a code still match.
- **Typed accessors keep working.** `context.setCountry(CountriesEnum.US)` matches in every project.
  `context.getCountry()` gives the constant of the code, and `null` for a code the enum does not have; such a code is
  read with `getValue("country")`.
- **The enums stop growing.** A value OpenL Tablets itself adds later goes to the built-in file and to the enum
  together; a unit test keeps the two alike.
- **A redefined list is not bound**, even when its content is the built-in one: what a rule gets depends on where
  the file is, never on what it holds.

### OpenAPI

No schema is named after a value type, and no schema is renamed.

- The enumerations of the runtime context are written in the schema `DefaultRulesRuntimeContext` itself, as
  before. An attribute a project declares is one more property of that schema, with its codes as an enumeration.
- The documents of a project with no folder do not change, so `OpenApiProjectValidator` and
  `openl-openapi-parser` need no second name to read.

## Engine

### The model

`PropertyModel` is what the files of the layers give: the dimensions with their table properties and their values,
the labels and the priority list. It is immutable.

```mermaid
flowchart LR
    F["business-properties<br>built-in, dependencies, project"]
    L["PropertyModelLoader<br>read, layer, check"]
    M["PropertyModel"]
    T["Types<br>properties and context"]
    DP["DispatchPlan<br>matchers and priority"]
    V["Validators"]
    F --> L --> M
    M --> T
    M --> DP
    M --> V
```

- **The classes** — `PropertyModel`, `PropertyModelLoader` and the records of a dimension live in
  `org.openl.rules.table.properties.model`. `PropertyModel.builtIn()` gives the built-in model.
- **The built-in folder** is `org/openl/rules/business-properties` of the `org.openl.rules` jar. A jar cannot be
  listed, so `PropertyModel` names the files it holds, and a test keeps the names and the folder alike.
- **Where it is read** — `org.openl.rules.project` finds the folder with `rules.xml` and the folders of the
  dependencies. The loader and the model live in `org.openl.rules`, which must read the built-in folder with no
  project around. The files are read with `PropertiesUtils`, which keeps the order of the lines.
- **How it reaches the compilation** — as an external parameter of the compilation, the way the properties a file
  name gives arrive today. `RulesModuleBindingContext` hands it to the binders and `XlsModuleOpenClass` keeps it.
- **One instance for the default** — a project with no folder anywhere in its layers shares `PropertyModel.builtIn()`.
  Its memory and its speed do not change.
- **A workbook compiled alone** — through `RulesEngineFactory`, with no project — takes the default model.
- **A module made of other modules** — the one a project or a service of several modules is compiled into — takes
  the model of the project of its modules, so it has what every dependency of that project declares. Compiled with
  no project, it takes the model of the modules it is made of: the first one that is not the built-in model.
- **The execution mode** keeps the model: the dispatching needs it. Of the texts it reads the `~pattern.message` only,
  in every locale: the titles, the hints and the display names are for OpenL Studio.

### What replaces the generated code

| Generated today | Becomes |
|---|---|
| `DefaultPropertyDefinitions` | `OpenLPropertyDefinitions` is the plain source of the OpenL properties. Its list also gives the business properties of `PropertyModel.builtIn()`, for the callers outside the engine |
| `TablePropertyDefinitionUtils` statics | Methods of `PropertyModel`; the statics stay as views of the default model and are deprecated |
| `ITableProperties`, `TableProperties` accessors | Plain source, frozen: the built-in properties only. A custom property is read with `getPropertyValue(name)`, which the typed getters already call |
| `binding.TableProperties`, `TablePropertiesImpl` | Plain source, frozen. `$properties` of a project with custom properties is a type of the model that adds them as fields |
| `IRulesRuntimeContext`, `DefaultRulesRuntimeContext` accessors | Plain source, frozen. `getValue` and `setValue` take every attribute of the model |
| `DefaultPropertiesContextMatcher`, `DefaultPropertiesIntersectionFinder` | `DispatchPlan`: one matcher per dimension, built from the model |
| `DefaultTablePropertiesSorter` | `DispatchPlan`: the comparators of the priority list |
| `MatchingOpenMethodDispatcher` statics | The plan of the module that holds the dispatcher |
| `RulesCompileContext` validators | Plain source for the OpenL properties; registered from the constraints of the model for the business ones |
| The enums | Plain source, frozen |
| `org.openl.rules.gen`, the workbook, the CSV files | Deleted |

An OpenL property is a definition in Java, written by hand where the generated array is today, and a typed getter.
The model of a project is these definitions and the business properties its layers give.

### Where the engine reads the model

| Place | Today | With the model |
|---|---|---|
| The properties of a table | A Data table of the Java class `TableProperties` (`PropertiesLoader`) | A type of the model: the fields of the class and the custom properties |
| Checks of a property | `PropertiesChecker` with the static definitions | The definitions of the model |
| `$properties`, `$dispatchingProperties` | The Java interface | The type of the model |
| `_context_` of a Test table, `getContext()` | The Java interface `IRulesRuntimeContext` | A type of the model: the interface and the custom attributes as fields |
| `modifyContext(name, value)` | `DefaultRulesRuntimeContext.CONTEXT_PROPERTIES` | The dimensions of the model |
| The dispatcher table | The getters of `IRulesRuntimeContext` by reflection (`TableSyntaxNodeDispatcherBuilder`) | The context attributes of the model |
| The same version of a table | `DimensionPropertiesMethodKey` with the static dimension names | The dimensions of the model, the labels left out |
| Overlap of versions | `DimensionalPropertyValidator`, `IntersectedPropertiesPriorityRule` | The dimensions of the model |
| File name patterns | `DefaultPropertiesFileNameProcessor` with the static definitions and `Enum.valueOf` | The definitions of the model. `Any` is every code of the list of values; `CW` stays the keyword of `state` |
| A Datatype field marked `: context.<name>` | The built-in attributes | The context attributes of the model |

### The runtime context

- `DefaultRulesRuntimeContext.setValue` keeps a value of any name. Today it drops a name it does not know.
- A value is not checked when it is set: a context is made by a client that knows no project. It is checked where a
  project is known, as [OpenL Rule Services](#openl-rule-services) tell.
- A context attribute with no value fits every table, as a built-in attribute does. A client that does not send a
  custom attribute therefore fits every version of a rule: the call is ambiguous when no priority rule tells the
  versions apart, and a `specific` rule gives it the version with the fewest listed values. A project that adds
  the first version by a new dimension to a rule must expect callers that do not send the attribute yet.
- A value of another Java type than the type of the dimension, such as a `Long` for an `Integer` dimension, is an
  error of the call that names the attribute.

### Dispatching

The steps do not change. Only their source does.

1. Take the tables that fit the context in every dimension.
2. Compare them by the priority list and keep the best ones.
3. Among those, keep the most specific.
4. One table left is called. None or several fail the call.

- **Which model decides** — the model of the module that holds the dispatcher. A table of a dependency called
  through a project is dispatched by the model of the project.
- **Speed** — a dispatcher is asked once per context: the context caches the table it chose. On its first call a
  dispatcher prepares its tables: it orders them by the priority list and keeps the values they give to the
  properties at least one of them sets. A call then reads each such attribute of the context once and stops at the
  first group of tables of one priority that has a fitting table, so its time does not grow with the number of
  the tables of a lower priority. A dispatcher of 16 tables or more also lists its tables by the codes of each
  `@in` and `@is` property, and looks only through the tables of the code of the context. A value of the context
  that is not of the type of its property is still compared with every table, to be reported as before.
  `DispatchBenchmark` of `org.openl.rules.test` measures a call.
- **Messages** — the texts of the errors and the list of the candidates stay as they are.

## OpenL Studio

OpenL Studio already draws its property screens from `GET /projects/{projectId}/properties`. That endpoint ignores
the project today and answers from static caches of the built-in definitions.

| Place | Today | With the model |
|---|---|---|
| `ProjectMetadataService` | Static lists of `DefaultPropertyDefinitions`, values of the Java enums | The model of the project, read from its compiled module |
| `TablePropertyRules`, `TablePropertiesServiceImpl` | A name outside the static list is refused on write | The definitions of the model |
| `TableDetailsServiceImpl` | Shows only the static list | The definitions of the model |
| `TablePropertyText` | Reads and writes a value by the Java class of its definition | By the type of the model: a code is checked against the list of values |
| `TableVersionService`, `OpenLTableUtils.dimensionsOf` | The static dimension names tell the versions of a table apart | The dimensions of the model. Without it two tables that differ by `channel` would count as one version |
| Search by `properties.<name>` | Parses the value by the static definition | By the type of the model |
| Property editors | The choices of an enum property come from the Java enum | From the list of values of the project, with its display names |
| Run, trace and benchmark input | The form is the bean `DefaultRulesRuntimeContext` | The bean with the context attributes of the model |
| `ProjectDescriptorValidator` | Checks a file name pattern against the static list | Against the properties of the folder of the project |

The screens need no new code but for what they spell out themselves:

- `runtimeContextLabels.ts` copies the display names of the built-in values. The names of the values of a project
  come with the schema of the run form.
- `PropertiesPatternHelpModal.tsx` lists the built-in property names a pattern takes.

Further:

- **Editing the files** — the files of `business-properties` are files of the project, edited as text. Their errors
  are shown with the compilation errors of the project. A form for them is a later step.
- **A changed file** recompiles the project, as a changed `rules.xml` does, and drops the cached model.
- **MCP** — `openl_list_table_property_definitions`, `openl_set_table_properties` and `openl_copy_table` pass through
  to the endpoints above and follow them. The skills `versioning` and `trace-investigation` name the built-in
  dimensions as examples and tell to list the definitions of the project.

## OpenL Rule Services

The runtime context of a request is read by Jackson into the bean `DefaultRulesRuntimeContext`, which
`@XmlJavaTypeAdapter` of `IRulesRuntimeContext` names. REST and Kafka share the object mapper of the service.

- **Requests** — the bean takes any other key of the JSON object as an attribute by its name and writes it back the
  same way. The mapper of a service knows its model: a value is read by the type of its attribute, and a code
  outside the list of values, or a text that does not match the `@pattern`, is refused with `400` and the name of
  the attribute. The answer gives the `~pattern.message` in the language of `Accept-Language`.
- **Unknown attributes** — an attribute the model does not declare follows `failOnUnknownProperties` of the
  service, as an unknown field of any other bean does: dropped by default.
- **OpenAPI** — the schema `DefaultRulesRuntimeContext` of a service lists the attributes of its model, each with
  the codes of its list as an enumeration, as [OpenAPI](#openapi) tells.
- **Reconciliation** — `OpenApiProjectValidator` compares the `openapi.json` of a project with the schema of its
  model, not of the bean.
- **Java clients** — the typed setters work as today. A custom attribute is set with `setValue(name, value)`.
- **Generated projects** — `openl-openapi-parser` tells the context by the name of its schema and ignores its fields.
  It does not write a `business-properties` folder from them.

## Maven plugin

- The plugin compiles and tests a project with its model: the folder is a part of the project and of its archive.
- A generated interface keeps `IRulesRuntimeContext` as the type of the context.

## Compatibility

| What | Guarantee |
|---|---|
| A project without a `business-properties` folder | The same model as today: the same properties, values, defaults, messages and dispatching |
| Java API | No method is removed. The typed accessors and the enums keep their signatures |
| REST requests and responses | Unchanged for a service of a project with no folder |
| OpenAPI documents | Unchanged for a project with no folder. No schema is renamed |
| A project with a type named `Country`, `UsState`, `Region` or `Currency` | Its type wins; the built-in list keeps the name of its enum |
| Tables | A table that compiles today compiles the same |
| `properties-file-name-pattern` | Unchanged. A `properties-file-name-processor` class keeps working with the typed setters; it sets a custom property with `setFieldValue(name, value)` |
| A project that redefines a built-in list of values | Values of that property are codes of its value type in its rules, no enum constants. The release notes tell it |
| The operations `lt` and `gt` of a matching expression | The workbook never used them. They are not carried over |
| The priority rule written as a Java class | The template for it never compiled, and the workbook never used it. It is not carried over |
| `primaryKey`, `securityFilter` of a definition | Nothing reads them. They are not carried over to the files |

## Stages

Each stage is one change that builds and passes on its own.

1. **The built-in folder.** Done. Write the files of the business properties from the workbook and the CSV files. Add
   `PropertyModel` and its loader. A test compares the model with the business definitions of
   `DefaultPropertyDefinitions`, the enums and the priority rules of today, entry by entry.
2. **The model behind the statics.** `DefaultPropertyDefinitions` keeps the OpenL properties as plain source and
   takes the business ones from the model; `TablePropertyDefinitionUtils` reads the model. Delete
   `org.openl.rules.gen`, the workbook and the CSV files; the `INSERT` marks go. Done: `OpenLPropertyDefinitions`
   holds the OpenL properties. The definitions keep their order and attributes, but for the `list:` constraint of
   `lob` and `nature`, the primary key and the security filter of the business ones, which nothing read.
3. **Dispatching from the model.** Done. `DispatchPlan` replaces the generated matcher, intersection finder and
   sorter: a check per compared table property and the rules of `priority.conf`. Still the default model only, held
   in a static field of `MatchingOpenMethodDispatcher`. The validators of the business properties come with
   `@pattern` in stage 4: the built-in files declare none.
4. **A model per project.** Read the folder of a project and of its dependencies, layer, check, pass it to the
   compilation. Custom properties in tables, in `$properties`, in `_context_`, in the dispatcher table and in file
   name patterns. The context keeps custom attributes. Done:
    - `PropertyModelLoader.load(lower, files)` reads a folder over the models under it, with the checks of the
      layers and of the files of a language.
    - `AbstractDependencyManager.getPropertyModel(project)` reads the folder of a project over the models of its
      dependencies, once per project, and `SimpleDependencyLoader` gives it to every compilation of the project as
      the external parameter `PropertyModel.EXTERNAL_PARAMETER`. A mistake of a file is an error of the compilation.
    - `XlsModuleOpenClass` keeps the model and the `DispatchPlan` built from it, and a dispatcher takes the plan of
      its module. So `priority.conf` of a project already decides its dispatching.
    - `DefaultRulesRuntimeContext.setValue` keeps the value of any name, so a context carries the attributes a
      project declares.
    - `PropertyDefinitions` holds the definitions of the table properties of one project, and
      `XlsModuleOpenClass` keeps them. The properties of a table are read as `TablePropertiesOpenClass`, which adds
      the properties of the project to the ones of the Java class. So a property a project declares is set in a
      table and in a Properties table, is checked as a built-in business one, tells the versions of a table apart
      and takes part in the dispatching.
    - A value of a list of the project is kept as its code, a `String`.
    - `@status` is the `deprecation` of the definitions of the dimension. A table that sets a property of a
      `deprecated` dimension gets a warning, and one of a `disabled` dimension an error. `DispatchPlan` has no
      check and no priority rule for a `disabled` dimension, and the dispatcher table no condition.
    - `ContextAttributes` gives the attributes of the context of a project. A Test table fills an attribute the
      project declares in a `_context_` column, a Datatype field and a parameter take one with `: context.<name>`,
      and `modifyContext` reads a text as its type. A test case copies its context with the attributes of the
      project.
    - A file name pattern of `rules.xml` names the business properties of the project as it names the built-in
      ones; a whole number is read as well. A project is resolved before its properties are known, so
      `BusinessFileNameProperties` reads the file name of a module again when the module is compiled. A project
      with a file name processor of its own is left as it is.
    - The dispatcher table generated for the versions of a rule takes the attributes of the context of the
      project as its parameters, and gets a condition for each property of the project the versions differ by. A
      label gets no condition.
    - A rule reads the properties of the project it is written for through `$properties` and
      `$dispatchingProperties`, as it reads the built-in ones: `$properties.channel`. Rules only read them.
5. **Value types.** The type of a property with values, the aliases of the built-in enums, a list of the
   project for a built-in property; matching by codes. Done.
    - `ValueTypes` gives a type per list of values a project declares: `Channel` for `channel.properties`, a text
      limited to the codes. The table property and the attribute of the context take it, so a code out of the list
      is an error of the table, of the Properties table and of the `_context_` column of a Test table.
    - `RulesModuleBindingContext` finds the type by its name after the types of the project and the imported
      classes, so a Datatype table or a class of the same name wins. A rule declares parameters of it.
    - A built-in list is named after its dimension too, in every project: `Country` is the type `CountriesEnum`,
      `UsState` is `UsStatesEnum`. The name of the enum stays.
    - A rule that names one of these nine types and declares none of the name got the error `Type 'Country' is
      not found`. It now compiles against the built-in list.
    - A project that gives a built-in dimension a list of its own, such as `country.properties` with its
      countries, gets the codes of that list: `Dimension.ownList` tells it, whatever the list holds. The table
      property and the attribute of the context take the type `Country` of the codes, and `CountriesEnum` stays the
      enum of the jar.
    - `DispatchPlan` compares a constant of an enum and a code by the name of the constant, so a table of a
      dependency compiled with the enum and a context filled with a code match.
    - `DefaultRulesRuntimeContext.setValue` takes a code for an attribute of a built-in enum. `getValue` gives the
      code, and the typed getter the constant of the code, or `null` for a code the enum does not have. The typed
      getters of `TableProperties` give the constants of the codes the same way and leave the other codes out.
    - `DispatchPlan` orders two codes of a dimension by their place in its list: a `@from` or a `@to` property
      fits a call by it, and so does a `max` or a `min` priority rule. A value out of the list, and a dimension with
      no list, keep the natural order of the type.
    - A file name gives the codes of the list of the project: `Any` is every code of it, and so is `CW` of
      `state` for a project with its own list of states. A code the list does not have is the warning `File
      '<name>' does not match file name pattern '<pattern>'`, as a constant an enum does not have is.
    - `BusinessFileNameProperties` reads the file name again for every project that declares business properties,
      not only when the built-in properties refused the pattern, so a redefined built-in list is used too.
    - A list of a project whose name a Datatype table or an imported class took gives the warning `The list of
      values 'Channel' has no name in the rules: the name stands for the type '<class>'.` `XlsBinder` gives it once
      a module, after its Datatype tables, and not for a name a dependency of the module already took. It is a
      warning of the module, not of the file of the dimension, and a built-in list gives none.
    - `<`, `<=`, `>` and `>=` of two values of one list of a project compare the codes by their place in the
      list, in a rule and in the dispatcher table alike: `CodeOrderCaller` wraps the comparison of texts that
      `RulesModuleBindingContext` finds for the type of the list. A value out of the list, a built-in enum and a
      Datatype table that took the name of the list keep their own comparison.
    - `PropertiesChecker.checkTexts` checks each text a table or a Properties table sets for a `String` dimension
      against its list of values, such as a list a project gives `lob`, and its `@pattern`. The error is
      `Value '<text>' of the property '<name>' is not valid.` followed by `Its list of values has no such code.`,
      or by the `~pattern.message`, or by the pattern when the project wrote no message. `Dimension.mismatch` tells
      the reason, and a value a call gives is checked by it in stage 7.
6. **Priority.** Done. `priority.conf` and `specific`.
    - `PropertyModelLoader` reads the rules of `priority.conf` in the order of its lines and tells the line of a
      mistake. The list of a project replaces the list under it, and two dependencies with different lists make
      the project give its own.
    - `DispatchPlan` compares the tables that fit a call rule by rule: `max` and `min` by the value, `specific` by
      the number of the listed values, where a table with no value loses. The more specific table still wins after
      the list.
    - Two tables each narrower than the other in one dimension fail the call with `Ambiguous dispatch for method`
      as before. A `specific` rule of the project tells them apart, and the first of two such rules decides.
    - The dispatcher table OpenL Studio shows lists the versions in the order of the same plan.
7. **OpenL Rule Services.** Done. Requests, the OpenAPI schema of the context, logging.
    - `RuntimeContextModule` of the JSON mapper of a service reads a key of the context that a dimension of the
      project is named by, and writes it back. `DefaultRulesRuntimeContext.customValues()` gives these attributes.
    - A value is read by the type of its dimension: a date as the mapper reads dates, a whole number, a text. A
      code out of the list, a text that does not match the `@pattern` and a value of another type are refused with
      `Value '<value>' of the attribute '<name>' of the runtime context is not valid.` and the reason, which is the
      `~pattern.message` for a pattern.
    - A key no dimension is named by, a label and a `disabled` dimension are dropped, or refused when the service
      sets `failOnUnknownProperties`.
    - A built-in attribute of an enum whose list the project redefined, such as `country`, is read and written
      as a code of that list: the module takes the property of the enum off the bean for such a service. A code the
      list does not have is refused the same way. The typed getter gives the constant of the code, or `null`.
    - The OpenAPI schema `DefaultRulesRuntimeContext` of a service lists the attributes of its model:
      `RuntimeContextSchemaConverter` adds a property per attribute the project declares, of the type of its
      dimension, with the codes of its list as an enumeration and its `@pattern`. A redefined built-in list
      enumerates the codes of the project. The mapper of the service carries the model, so the schema of a project
      with no folder is the schema of the bean, unchanged.
    - The enumerations of the context are written in the schema of the context itself, as before, so no schema is
      renamed after a value type.
    - `PropertyModel.dimension(name, locale)` gives a dimension with the texts of a language. The model keeps the
      files of the languages of its layers: a text falls back to the language without its country, then to the
      file with no language, and a project that replaces a list drops the display names the lower layers gave it.
    - The message of a pattern is given in the language of the request, which `RulesRuntimeContextFactory` keeps for
      the thread that serves it.
    - Logging needs no change: a stored request and response hold the JSON of the context, which the same mapper
      writes with the attributes of the project.
    - A refused value is an `InvalidContextAttributeException`, whose message `JsonErrorMessages` passes to the
      caller as it is: the answer is `400` with the type `BAD_REQUEST`. Every other message of Jackson stays hidden.
    - `ITEST/itest.smoke` deploys the project `business-properties` and calls it: an attribute of the project, a
      code of a redefined built-in list, a text of a pattern, the refusals, the message in French, a key no
      dimension is named by, and the OpenAPI document.
8. **OpenL Studio.** Done. The REST definitions from the model, the table services, the form of a run.
    - `GET /projects/{projectId}/properties` answers for the project: `ProjectMetadataService` describes the
      definitions of its model, a list of the project as its codes with their display names in the order of the
      file. The model is read from the compiled module of the opened project (`ProjectModel.getPropertyModel`). A
      project with no folder `business-properties` and no dependency is not opened for the answer.
    - `ITableProperties.getDefinitions` gives the definitions of the project of a table. `TablePropertyRules`,
      `TablePropertiesServiceImpl`, `TableDetailsServiceImpl`, `TableCopyServiceImpl`, `TableVersionService`,
      `OpenLTableUtils.dimensionsOf` and `TableRegionLayout` read them, so a property of the project is shown,
      written, copied and tells the versions of a table apart.
    - `TablePropertyText` reads and writes a value by the definitions of the project. A text with a code the list
      of the project does not have is not read, so a copy and a write refuse it. The search by
      `properties.<name>` reads its value the same way.
    - The form of a run, a trace and a benchmark takes the schema of the runtime context from the mapper of the
      project. `RuntimeContextAttributeOverride` adds the attributes of the model to it: the type, the codes, the
      pattern, and the display names of the codes under `x-labels`. `runtimeContextLabels.ts` keeps the names of
      the built-in codes and takes the names of the project from the schema. The request is read by the same
      `RuntimeContextModule` as in OpenL Rule Services.
    - `ProjectDescriptorValidator` checks a file name pattern against the built-in properties and those of the
      folder of the working copy (`BusinessProperties.own`). A property no definition names is an
      `UnknownFileNamePropertyException`; in a project with dependencies, which may declare it, it is left to the
      compilation.
    - MCP: `openl_list_table_property_definitions`, `openl_set_table_properties` and `openl_copy_table` pass
      through to these endpoints. The skills `versioning` and `trace-investigation` tell that a project may declare
      dimensions of its own.
    - Not done: OpenL Studio shows the texts of the file with no language, as it has one language itself. The
      help of the file name pattern lists the built-in property names only. The files are edited as text; a form
      for them is a later step.
9. **Documentation.** Done. [`ref/business-properties.md`](../ref/business-properties.md) is the specification;
   `ref/table-types.md`, `ref/project-structure.md` and `ref/rules.xml.md` point at it. The Reference Guide has the
   page **Business Properties of a Project**, linked from the pages of rule versioning, of the file name pattern
   and of the context variables of a Test table. `developer-guides/rules-projects.md` describes the built-in files.

Stages 1 to 3 change nothing a user sees, and already solve the binary source and the generator.

## Alternatives

| Alternative | Why not |
|---|---|
| A file per table property, tied to its attribute by a `@context` key | A period would be two files, `effectiveDate` and `expirationDate`, tied by one attribute and by a constraint each, and the two would have to agree on a type. One dimension would have two or three names to find it by |
| An operation written out: `@match=le`, `contains`, `eq` | A period is two operations that only make sense together. The setting that names the property tells the same, in the words of the business |
| The types `Boolean` and `Double`, and lists as `String[]` | Two answers are an `Enum` of two codes a project can name and extend. A fraction is a value to calculate with, no case to choose by. A list is how a table holds a dimension, which the setting tells, no type of its value |
| Two files per property, the behavior apart from the texts and the values | Two folders to read for one name, two rules of merging, and a file of values with no property behind it to report. The `@` and the `~` prefixes already tell a setting and a text from a value |
| Text files for the engine and the system properties too | Each is read by code written for it. A file would be a second place for what the code fixes, and nothing in it could be changed by a project |
| The definitions inside `rules.xml` | A hundred countries in XML are hard to read, and `rules.xml` is rewritten by OpenL Studio |
| One YAML file | Nested, sensitive to indentation, and one file for everything: two changes of two lists conflict in a merge |
| The values as Markdown tables | A table adds pipes and a header to what is a list of pairs; `.properties` is the format of `tags.properties` and of the `i18n` messages already |
| Patching a list: adding and removing values | The list of a project would depend on the version of OpenL Tablets under it. A whole file tells every value there is |
| An Excel or a Markdown table of the project | It must be compiled before it can be read, yet the compilation itself needs the definitions |
| A folder of the installation | One project would compile differently on two servers |
| Enums generated at run time | A class per project: no client, interface or bean compiled against an enum could take it |
| A Java extension point for properties | It needs code and a build, which is what the change removes |
| Every value as a text, the enums dropped | It changes the types in the rules of every existing project |

## Open questions

- **A file is found by the attribute, not by the table property** — an author who looks for `state` must open
  `usState.properties`. The error on a file named `state.properties` tells so, and OpenL Studio could list the
  dimensions by their table properties.
- **A context attribute filled from the arguments** — a service could take the channel from a field of the request
  instead of the context. It belongs to the service configuration, not to this folder.
- **A copied built-in list** — a project that copies a built-in list to add a value misses the values OpenL Tablets
  adds later. OpenL Studio could tell which built-in codes a redefined list lacks.
