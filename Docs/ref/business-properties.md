# OpenL Tablets — Business Properties

The folder `business-properties` of a rules project declares the business dimensions its tables are versioned by: the
table properties, the attributes of the runtime context, their values and the order the versions are compared in.

- A project with no folder has the built-in business properties listed in the [Properties Reference](table-types.md#properties-reference).
- An OpenL property, such as `id`, `version`, `active` or `category`, is not declared here and cannot be changed.

## Folder Layout

```
my-project/
  rules.xml
  business-properties/
    channel.properties       # a dimension: its settings, its texts, its values
    channel_fr.properties    # the texts of the dimension in French
    country.properties       # the values of a built-in dimension the project redefines
    priority.conf            # the order the tables that fit a call are compared in
```

| File | Holds | In a project |
|---|---|---|
| `<name>.properties` | Settings, texts and values of one dimension | Adds the dimension, or changes the keys it gives of a built-in one |
| `<name>_<locale>.properties` | Texts of a language: `~` keys and display names | The same, for that language |
| `priority.conf` | Priority rules, one per line | Replaces the whole list |

- Every file is optional. The files are UTF-8; a `.properties` file takes the escapes of the format.
- `<name>` is the attribute of the runtime context: a Java identifier in lower camel case, such as `salesChannel`.
- A file of another extension, such as `README.md` or a picture, is not read. A file in a subfolder is an error.
- A file with `_` in its name is a file of a locale. Names that differ only by the case of their letters are an error.
- A mistake in a file is a compilation error of the project that names the file, and the line when it has one.
  The file is left out, with the files of its locales, and the project is compiled with the other files.
- A file that is not a text in UTF-8 is such a mistake. A byte order mark at the start of a file is dropped.

## Dimension File

The first character of a line tells what the line is.

| Line starts with | It is | Example |
|---|---|---|
| `@` | A setting: how the dimension behaves | `@type=Date` |
| `~` | A text a person reads | `~displayName=Sales Channel` |
| Anything else | A value: `<code>=<display name>` | `AGENT=Agent` |

| Key | Default | Meaning |
|---|---|---|
| `@type` | `Enum` with values, `String` with none | Type of one value: `Date`, `Integer`, `String`, `Enum` |
| `@from`, `@to`, `@in`, `@is` | `@in=<name>` for an `Enum` | Table property of the dimension and how it is compared |
| `@label` | `<name>`, when no table property is named | Table property that only describes a table |
| `@pattern` | — | Regular expression every value of a `String` matches as a whole |
| `@status` | `active` | `active`, `deprecated` or `disabled` |
| `~displayName` | `<name>` | Title of the dimension in OpenL Studio |
| `~description` | — | Hint of the dimension in OpenL Studio |
| `~pattern.message` | The pattern itself | What a person is told when a value does not match `@pattern` |
| `~from.displayName`, `~from.description` | Texts of the dimension | Title and hint of the `@from` property; the same for `~to`, `~in`, `~is` |

- A key given twice, an unknown `@` or `~` key and an `@` key in a file of a language are errors.
- A key with an empty value, such as `@pattern=`, takes the key back to its default.
- The order of the values is the order of the file. A range and a priority rule compare codes in it, and so do
  `<`, `<=`, `>` and `>=` of two values of the list in a rule: with `LOW`, `MEDIUM`, `HIGH`, `LOW < HIGH` is true.

### Table Properties

| Setting | The table property holds | A table fits a call when | Types |
|---|---|---|---|
| `@from=<property>` | Start of a period or of a range | It is before or equal to the value of the call | `Date`, `Integer`, `Enum` |
| `@to=<property>` | End of a period or of a range | It is after or equal to the value of the call | `Date`, `Integer`, `Enum` |
| `@in=<property>` | List of values, separated by commas | The list holds the value of the call | `Enum`, `String` |
| `@is=<property>` | One value | It equals the value of the call | Every type |
| `@label=<property>` | One value | Always: a label is not compared | Every type |

- A file gives `@from` and `@to`, one of the two, `@in`, `@is` or `@label`; any other combination is an error.
- A table with no value of the property fits every call. A call with no value of the attribute takes every table:
  it is ambiguous when no priority rule tells the versions apart.
- The bounds of a range are not compared when the more specific version is chosen. A version with `@from` and a
  version with no value both fit a call inside the range, so give a priority rule, such as `max minAge`.
- The `@to` property of a `Date` dimension stands for the end of its day: a table that ends on December 31 fits a
  call at any time of that day.
- The name of a table property is taken once. It cannot be the name of an OpenL property or of another file.
- A label has no attribute in the runtime context. Tables that differ only by a label are duplicates, unless a
  priority rule names the label, as `max origin` does.

### Types

| `@type` | In a table | In a JSON request |
|---|---|---|
| `Date` | Date cell, or a text a date is read from | ISO date |
| `Integer` | Whole number | Number |
| `String` | Text | Text |
| `Enum` | Code of the list of values | Text |

- A dimension with values is an `Enum`. Its values are the whole list: a code out of the list is an error of the table.
- A `String` with values, such as a list a project gives `lob`, keeps the type `String`, and a text out of the list is
  an error of the table too. OpenL Rule Services refuse such a text in a request.
- A list of a project gives the rules a type named after the file: `Channel` for `channel.properties`, a text limited
  to the codes. A Datatype table or an imported class of the same name wins, with a warning.
- A built-in list keeps its Java enum, also named after its dimension: `Country` is `CountriesEnum`.
- A built-in list a project redefines is read by the type of the project: `$properties.country` is `Country[]` and
  `getContext().country` is `Country`, the codes of the project.
- A Datatype field or a parameter marked `: context.<name>`, and `modifyContext`, take an attribute of a list of the
  project by the type of the list. A text is accepted, and one the list does not have fails the call:
  `Object 'DE' is outside of valid domain 'Country'. Valid values: [US, XK]`.

### Status

| `@status` | A table that sets a property of the dimension | Dispatching |
|---|---|---|
| `active` | Is accepted | Takes part |
| `deprecated` | Gets a warning | Takes part |
| `disabled` | Gets an error | Takes no part; its priority rules are skipped |

## Language Files

`channel_fr.properties`, `channel_pt_BR.properties` give the `~` texts and the display names of the codes in a language.

- A text the language does not give is taken from the language without its country, then from the file with no language.
- A code the list of the dimension does not have is an error. The codes are the same in every language.
- OpenL Rule Services answer a value refused by `@pattern` with the `~pattern.message` of the language of the request.

## Priority File

Several tables may fit one call. They are compared rule by rule, in the order of the lines, until a rule tells them apart.

```
# The effective date first, then the period of the request
max effectiveDate
max startRequestDate
min endRequestDate
specific state
max origin
```

| Rule | The table that wins |
|---|---|
| `max <property>` | The one with the greater value |
| `min <property>` | The one with the lesser value |
| `specific <property>` | The one that lists fewer values of an `@in` property |

- A table with no value of the property loses to a table with one.
- An empty line and a line that starts with `#` are skipped. A property named by two lines is an error.
- After the list the more specific table wins. Tables nothing tells apart fail the call with `Ambiguous dispatch for method`.
- Built-in list: `max startRequestDate`, `min endRequestDate`, `max effectiveDate`, `max origin`.

## Layers

| Layer | Source | Typical use |
|---|---|---|
| Built-in | OpenL Tablets | The business properties every project has |
| Dependencies | `business-properties` of each project of `<dependencies>` in [`rules.xml`](rules.xml.md), in their order | What the projects of a company share |
| Project | `business-properties` beside `rules.xml` | What only this project needs |

- An `@` or a `~` key is taken from the highest layer that gives it. A file may give a title and nothing else.
- A list of values and the priority list are taken whole from the highest layer that gives them.
- Two dependencies that give one key, or one list, differently are an error unless the project gives it itself.
  A dependency that only passes on what a layer under the other one gives does not disagree with it.
- A table of a dependency that sets a property the project renamed, took away or disabled, or holds a code the
  list of the project does not have, is an error of the project that names the table.
- A project that gives a built-in dimension a list of its own, such as `country.properties`, holds its codes as texts.

## Built-in Dimensions

| File, the context attribute | `@type` | Table properties | Type in the rules |
|---|---|---|---|
| `currentDate` | `Date` | `@from=effectiveDate`, `@to=expirationDate` | `Date` |
| `requestDate` | `Date` | `@from=startRequestDate`, `@to=endRequestDate` | `Date` |
| `caRegion` | `Enum` | `@in=caRegions` | `CaRegion`, `CaRegionsEnum` |
| `caProvince` | `Enum` | `@in=caProvinces` | `CaProvince`, `CaProvincesEnum` |
| `country` | `Enum` | `@in=country` | `Country`, `CountriesEnum` |
| `region` | `Enum` | `@in=region` | `Region`, `RegionsEnum` |
| `currency` | `Enum` | `@in=currency` | `Currency`, `CurrenciesEnum` |
| `lang` | `Enum` | `@in=lang` | `Lang`, `LanguagesEnum` |
| `lob` | `String` | `@in=lob` | `String` |
| `usRegion` | `Enum` | `@in=usregion` | `UsRegion`, `UsRegionsEnum` |
| `usState` | `Enum` | `@in=state` | `UsState`, `UsStatesEnum` |
| `nature` | `String` | `@is=nature` | `String` |
| `origin`, no attribute | `Enum` | `@label=origin` | `Origin`, `OriginsEnum` |

- `country` lists every code of ISO 3166-1 alpha-2, 249 countries and territories, under its English short name,
  such as `CZ=Czechia`. A name drops the qualifiers ISO adds, such as `(Plurinational State of)`.

## Where a Business Property Is Used

| Place | A dimension `channel` with the codes `AGENT`, `BROKER` |
|---|---|
| Table and Properties table | Property `channel` with the value `AGENT, BROKER` |
| Rule | `$properties.channel`, a parameter of the type `Channel` |
| Test table | Column `_context_.channel` |
| Datatype field, parameter | `: context.channel` |
| File name pattern of [`rules.xml`](rules.xml.md) | `%channel%`; `Any` is every code |
| Request of OpenL Rule Services | `"runtimeContext": { "channel": "AGENT" }` |
| OpenAPI schema of the service | Property `channel` of `DefaultRulesRuntimeContext`, with its codes |
| OpenL Studio | Table properties, new versions of a table, search by property, the form of a run and of a trace |

## Examples

A new dimension, `business-properties/channel.properties`:

```properties
~displayName=Sales Channel
~description=Sales channel(s) the table is used for
AGENT=Agent
BROKER=Broker
DIRECT=Direct sales
```

A text with a format, `business-properties/policy.properties`:

```properties
@type=String
@is=policy
@pattern=[A-Z]{2}-[0-9]{4}
~pattern.message=A policy number is two letters, a dash and four digits, such as PA-1001
```

The countries of a project, `business-properties/country.properties`:

```properties
GB=United Kingdom
IE=Ireland
```

A label, `business-properties/sourceDocument.properties`:

```properties
~displayName=Source Document
```
