#### Business Properties of a Project

A project can version its rules by business dimensions of its own, such as a sales channel or a risk tier, and can
change the values of the built-in ones. The dimensions are declared as text files in the folder
`business-properties` of the project, beside `rules.xml`. No Java code and no build of OpenL Tablets is needed.

This section includes the following topics:

-   [Declaring a Business Dimension](#declaring-a-business-dimension)
-   [Using the Dimension in Rules](#using-the-dimension-in-rules)
-   [Changing the Values of a Built-in Dimension](#changing-the-values-of-a-built-in-dimension)
-   [Changing the Priority of the Versions](#changing-the-priority-of-the-versions)
-   [Sharing Business Properties between Projects](#sharing-business-properties-between-projects)

The complete format of the files is described in the
[Business Properties specification](https://openl-tablets.github.io/openl-tablets/ref/business-properties).

##### Declaring a Business Dimension

A dimension is one file named after it. The file `business-properties/channel.properties` declares the dimension
`channel` with three values:

```properties
~displayName=Sales Channel
~description=Sales channel(s) the table is used for
AGENT=Agent
BROKER=Broker
DIRECT=Direct sales
```

-   A line that starts with `~` is a text OpenL Studio shows: the title and the hint of the property.
-   Any other line is a value: the code a table and a request hold, and the name OpenL Studio shows for it.
-   A line that starts with `@` is a setting. The file above needs none: a dimension with values is a list a table
    chooses several values from, and its table property is named after the file.

The settings declare other kinds of dimensions:

| Setting                                  | Use                                                                    |
|------------------------------------------|------------------------------------------------------------------------|
| `@type`                                  | `Date`, `Integer`, `String`, or `Enum` for a dimension with values     |
| `@from=<property>` and `@to=<property>`  | The two ends of a period or of a range a table is used in              |
| `@in=<property>`                         | A list of values a table is used for                                   |
| `@is=<property>`                         | One value a table is used for                                          |
| `@label=<property>`                      | A property that only describes a table and is never compared           |
| `@pattern`                               | A regular expression every value of a `String` dimension matches       |
| `@status`                                | `deprecated` warns of a table that sets the property, `disabled` refuses it |

A period of dates runs through its last day: a table whose `@to` date is December 31 is used for a request at any
time of that day, as a table with the **Expiration Date** of that day is.

A mistake in a file is reported as an error of the project, with the file and, when it has one, the line. The
other files of the folder stay in effect.

##### Using the Dimension in Rules

A dimension of the project is used as the built-in ones are:

| Place                         | Example                                                                 |
|-------------------------------|-------------------------------------------------------------------------|
| Table and Properties table    | The property `channel` with the value `AGENT, BROKER`                   |
| Rule                          | `$properties.channel`; a parameter of the type `Channel`                |
| Test table                    | The column `_context_.channel`                                          |
| Datatype field                | A field declared with `: context.channel`                               |
| File name pattern             | `%channel%`; the keyword `Any` stands for every value                   |
| Request of OpenL Rule Services | `"runtimeContext": { "channel": "AGENT" }`                             |

Two tables of one name that differ by `channel` are two versions of one rule, and the value of `channel` in the
runtime context chooses the version. A value that is not in the list is an error of the table, and OpenL Rule
Services refuse a request that gives one. A rule compares two values of the list by their place in the file: the
first value is the least one.

OpenL Studio offers the properties of the project where it offers the built-in ones: in the properties of a table,
when a new version of a table is created, in the search by properties, and in the form a rule is run and traced with.

##### Changing the Values of a Built-in Dimension

A file named after a built-in dimension changes that dimension. The file `business-properties/country.properties`
gives the project its own list of countries:

```properties
GB=United Kingdom
IE=Ireland
```

-   The list of the file is the whole list of the project. The built-in countries that are not in it are not accepted.
-   The title and the settings of the built-in dimension stay unless the file gives them.
-   The file of a built-in dimension is named after its context attribute: `usState.properties` for the property
    `state`, `currentDate.properties` for `effectiveDate` and `expirationDate`.

##### Changing the Priority of the Versions

When several versions fit a request, they are compared by the rules of the file `business-properties/priority.conf`,
line by line, until a rule tells them apart:

```
max effectiveDate
max startRequestDate
min endRequestDate
specific state
max origin
```

| Rule                    | The version that wins                                         |
|-------------------------|---------------------------------------------------------------|
| `max <property>`        | The one with the greater value of the property                |
| `min <property>`        | The one with the lesser value of the property                 |
| `specific <property>`   | The one that lists fewer values of the property               |

The file of a project replaces the built-in list, which is `max startRequestDate`, `min endRequestDate`,
`max effectiveDate`, `max origin`. After the rules of the file the more specific version wins, as described in
[Overlapping of Properties Values for Versioned Rule Tables](05-rule-versioning.md#overlapping-of-properties-values-for-versioned-rule-tables).

##### Sharing Business Properties between Projects

A project takes the business properties of the projects it depends on. The dimensions several projects share are
declared once, in a project the others name in the dependencies of their `rules.xml`.

-   A file of the project changes only what it gives: a title, a setting, or the whole list of values.
-   Two dependencies that declare one dimension differently are an error until the project declares it itself.
-   A table of a dependency that uses a property or a value the project took away is an error of the project.
