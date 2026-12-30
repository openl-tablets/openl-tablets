## OpenL Rule Services Configuration

OpenL Rule Services architecture allows extending mechanisms of services loading and deployment according to the particular project requirements.

This section describes OpenL Rule Services configuration and includes the following topics:

-   [OpenL Rule Services Default Configuration](#openl-rule-services-default-configuration)
-   [OpenL Rule Services Default Configuration Files](#openl-rule-services-default-configuration-files)
-   [Service Manager](#service-manager)
-   [Configuration Points](#configuration-points)

### OpenL Rule Services Default Configuration

OpenL Rule Services is configured by Spring configuration files and by properties. The properties are read from the sources that [Externalized Configuration](https://openl-tablets.org/developer-guides/externalized-config) describes: the default values, the `application.properties` files, the environment variables, and the Java system properties. The later sources override the earlier ones.

A running instance publishes the default values of all properties, with their descriptions, at `<context path>/admin/config/application.properties`. Use it as a reference of possible settings and redefine the required ones in your configuration file, such as the `application.properties` file located in a user’s home directory or in a working directory.

By default, OpenL Rule Services is configured as follows:

1.  The data source is the `repo-jar` repository, which reads the OpenL projects from the JAR files in the classpath of the application (`production-repository.$ref = repo-jar`).
2.  All services are exposed as REST services using the CXF framework (`ruleservice.publishers = RESTFUL`).
3.  `LastVersionProjectsServiceConfigurer` is used as a default service configurer that takes the last version of each deployment and creates the service for each project using all modules contained in the project.

### OpenL Rule Services Default Configuration Files

If necessary, extend or override the OpenL Rule Services configuration by adding own Spring configurations, as described in [Adding Spring Framework configurations](https://openl-tablets.org/integration-guides/spring). The following table lists the files that configure OpenL Rule Services:

| File                                         | Description                                                                                                                                                                                              |
|----------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `openl-ruleservice-ws-beans.xml`             | Main configuration file of the web application. It imports `openl-ruleservice-beans.xml` and the CXF configuration, and defines the publishers, the admin API, and the settings of the OpenL Rule Services page. |
| `openl-ruleservice-beans.xml`                | Imports the other configuration files and loads the extensions: the Spring configurations in the `org.openl.rules.ruleservice.spring` package and the `META-INF/openl/extension-*.xml` files. This file is searched by OpenL Rule Services in the classpath root. |
| `openl-ruleservice-core-beans.xml`           | Configuration for ServiceManager, InstantiationFactory, and Service Configurer.                                                                                                                          |
| `openl-ruleservice-datasource-beans.xml`     | Configuration for the data source and the rules loader.                                                                                                                                                  |
| `openl-ruleservice-property-placeholder.xml` | Configuration for reading the properties.                                                                                                                                                                |
| `application.properties`                     | Main configuration file containing properties for OpenL Rule Services configuration.                                                                                                                     |

For more information on configuration files, see [Configuration Points](#configuration-points).

### Service Manager

**Service Manager** is the main component of OpenL Rule Services frontend joining all major parts, such as a loader, rule service publishers, and Service Configurer. For more information on OpenL Rule Services frontend components, see [OpenL Tablets Developers Guide](https://openl-tablets.org/developer-guides/).

Service Manager manages all currently running services and intelligently controls all operations for deploying, undeploying, and redeploying the services. These operations are only performed in the following cases:

-   initial deployment at application startup
-   processing after data source update

Service Manager always acts as a data source listener as described in further sections of this chapter.

### Configuration Points

Any part of OpenL Rule Services frontend can be replaced by the user’s own implementation. For more information on the system architecture, see [OpenL Tablets Developers Guide](https://openl-tablets.org/developer-guides/).

If the common approach is used, the following components must be configured:

| Component                   | Description                                                                                     |
|-----------------------------|-------------------------------------------------------------------------------------------------|
| **Data source**             | Informs the OpenL Tablets system where to retrieve user’s rules.                                |
| **Service exposing method** | Defines the way services are exposed, for example, as a REST service or a simple Java frontend. |

The following sections describe how to configure these components:

-   [Configuring a Data Source](#configuring-a-data-source)
-   [Service Configurer](#service-configurer)
-   [Service Exposing Methods](#service-exposing-methods)
-   [Configuring System Settings](#configuring-system-settings)
-   [CORS Filter Support](#cors-filter-support)
-   [References of the OpenAPI File of a Project](#references-of-the-openapi-file-of-a-project)
-   [JWT Authentication](#jwt-authentication)
-   [Logging Requests to OpenL Rule Services and Their Responds in a Storage](#logging-requests-to-openl-rule-services-and-their-responds-in-a-storage)

    **Note:** There is a specific rule of parsing parameter names in methods. The algorithm checks the case of the second letter in a word and sets the first letter case the same as for the second letter. For example, parameters for `MyMethod (String fParam, String Sparam)` in REST requests are defined as `FParam` and `sparam`.

#### Configuring a Data Source

The data source is a repository that holds the deployments. It is defined by the `production-repository.*` properties in the `application.properties` file. The `production-repository.factory` property names the type of the repository, and the other properties of the type are set with the same prefix. A property that is not set with the prefix is taken from the defaults of the type, such as `repo-file.uri`.

The system supports the following data source implementations:

-   [Classpath JAR](#classpath-jar)
-   [File System](#file-system)
-   [ZIP Archives](#zip-archives)
-   [Relational Database](#relational-database)
-   [Amazon AWS S3](#amazon-aws-s3)
-   [Azure Blob Storage](#azure-blob-storage)
-   [GIT](#git)

The Git, Amazon AWS S3, and Azure Blob Storage repositories are included in the OpenL Rule Services *all* web application only. Use the `ruleservices-all.war` asset of the [OpenL Tablets release on GitHub](https://github.com/openl-tablets/openl-tablets/releases), as described in [Deploying OpenL Rule Services](../installation-guide/rule-services.md#download), or the `openltablets/ws` Docker image with the `-all` suffix of the tag.

##### Classpath JAR

This is the default data source: `production-repository.$ref = repo-jar`. It reads the rule projects that are packed into the JAR files in the classpath of the application. A JAR file is an OpenL project if it contains `rules.xml`, `deployment.xml`, or `deployment.yaml` in its root, and a ZIP archive in the first `/openl/` folder of the classpath, such as `WEB-INF/classes/openl/`, is a project as well.

This data source also reads the projects of an executable Spring Boot JAR: the JAR files in `BOOT-INF/lib` and the ZIP archives in the `BOOT-INF/classes/openl/` folder. Such a nested archive is read in place, so the executable JAR is built by the Spring Boot plugin of Maven or Gradle, 3.2 or later, with its default loader, which stores the nested archives uncompressed. An archive that cannot be read in place is skipped with a warning in the log: an archive of the classic loader of Spring Boot, an archive compressed inside the executable JAR, or a ZIP archive inside another JAR file. A descriptor that is not inside an archive, such as one among the classes of the application itself in `BOOT-INF/classes` or in a folder of the classpath, is skipped with a warning in the log.

To deploy such projects to another configured data source at the application launch, proceed as follows:

1.  Put the JAR file with the project to the `WEB-INF/lib` folder of the application, or make it a dependency of an executable Spring Boot JAR.
2.  In the `application.properties` file, set up the `ruleservice.datasource.deploy.classpath.jars = IF_ABSENT`.

By default, this property is set to `NEVER`. The `ALWAYS` value deploys the projects even if they were already deployed.

The projects are found the same way as by the Classpath JAR data source, the projects of an executable Spring Boot JAR included, and each project is deployed once. The data source must be writable: the [ZIP Archives](#zip-archives) data source is read-only, so no project is deployed to it. A project the data source rejects as invalid, such as an empty archive, is skipped with an error in the log, and the other projects are deployed.

**Note:** With `IF_ABSENT`, project deployment is skipped if the data source already contains the project with the same name.

##### File System

Using a file system as a data source for projects means that projects are stored in a local folder. Each folder in it is a deployment, and each folder of a deployment is a project of it. Project versions are not supported. For example, the following folder holds two deployments:

```
deployments/
├── policy-rules/
│   └── policy/
│       ├── rules.xml
│       ├── rules-deploy.xml
│       └── Policy.xlsx
└── claim-rules/
    └── claim/
        ├── rules.xml
        └── Claim.xlsx
```

A project put right into the folder, with `rules.xml` directly in `deployments/claim/`, is not deployed: its files are read as projects of the `claim` deployment. To keep projects as archives instead, use [ZIP Archives](#zip-archives).

To configure a local file system as a data source, proceed as follows:

1.  In `application.properties`, set `production-repository.factory = repo-file`.
    <br/>By default, the `${openl.home}/repositories/local` folder is used as a local folder for projects. Set `production-repository.uri` to use another folder.

    **Note:** For proper parsing of Java properties file, the path to the folder must be defined with a slash (‘/’) as the folders delimiter. Back slash “\\” is not allowed.

##### ZIP Archives

This data source reads deployments packed into ZIP archives of the file system, as they are, without unpacking them. An archive is a deployment named after its file, without the extension: `policy-rules.zip` is the `policy-rules` deployment.

To configure ZIP archives as a data source, proceed as follows:

1.  In `application.properties`, set `production-repository.factory = repo-zip`.
2.  Set `production-repository.uri` to the folder with the archives. By default, the `${openl.home}/repositories/zipped` folder is used.
3.  Optionally, set `production-repository.archives` to a comma-separated list of the archives to deploy. A relative path names an archive in the working folder of the application first, and in the `production-repository.uri` folder only when the working folder has no such archive. Use an absolute path to name exactly one archive. When the list is empty, every archive and every folder directly in the folder is deployed.

An example is as follows:

```properties
production-repository.factory = repo-zip
production-repository.uri = /opt/openl/deployments
production-repository.archives = policy-rules.zip, claim-rules.zip
```

##### Relational Database

To use a relational database repository as a data source, proceed as follows:

1.  Add the appropriate JDBC driver library for a database to the classpath of the application.
    For example, put the JAR file of the driver to the `lib` folder of the application server, or to `/opt/openl/lib` in the Docker image.
2.  In the `application.properties` file, set repository settings as follows:
3.  Set `production-repository.factory = repo-jdbc`.
4.  Set the value for `production-repository.uri` according to the database as follows:

    | Database       | URL value                                                                                   |
    |----------------|---------------------------------------------------------------------------------------------|
    | MySQL, MariaDB | jdbc:mysql://[host][:port]/[schema]                                                         |
    | Oracle         | jdbc:oracle:thin:@//[HOST][:PORT]/SERVICE                                                   |
    | MS SQL         | jdbc:sqlserver://[serverName[\instanceName][:portNumber]][;property=value[;property=value]] |
    | PostgreSQL     | jdbc:postgresql://[host][:port]/[database]                                                  |

    For example, for MySQL:
    ```properties
    production-repository.uri = jdbc:mysql://localhost:3306/deployment-repository
    ```

5.  Set login and password for a connection to the database in production-repository.login and production-repository.password settings.

    **Note:** A password can be stored encrypted. For more information, see [Encrypting Passwords](../installation-guide/configuration.md#encrypting-passwords).

    ```properties
    production-repository.factory = repo-jdbc
    production-repository.uri = jdbc:h2:mem:repo;DB_CLOSE_DELAY=-1
    production-repository.login = root
    production-repository.password = admin
    ```

To use a database through a JNDI data source of the application server, set `production-repository.factory = repo-jndi` and `production-repository.uri` to the JNDI name of the data source, such as `java:comp/env/jdbc/DB`.

##### Amazon AWS S3

To use an AWS S3 repository as a data source, proceed as follows:

1.  Use the OpenL Rule Services *all* web application, as described in [Configuring a Data Source](#configuring-a-data-source).
2.  Set the following properties in the `application.properties` file:

    ```properties
    production-repository.factory = repo-aws-s3
    production-repository.bucket-name = yourBucketName
    production-repository.region-name = yourS3Region
    production-repository.access-key = yourAccessKey
    production-repository.secret-key = yourSecretKey
    ```

3.  Optionally, set `production-repository.service-endpoint` to use a non-standard S3 compatible endpoint, and `production-repository.listener-timer-period` to change the interval in seconds in which the repository is checked for changes.
4.  Optionally, set `production-repository.sse-algorithm` to encrypt the objects on the server side, and `production-repository.sse-kms-key-id` to choose the AWS KMS key:

    ```properties
    production-repository.sse-algorithm = aws:kms
    production-repository.sse-kms-key-id = arn:aws:kms:eu-central-1:111122223333:key/1234abcd-12ab-34cd-56ef-1234567890ab
    ```

    For the values and the permissions of the key, see [Server-Side Encryption](../installation-guide/configuration.md#server-side-encryption).

##### Azure Blob Storage

To use an Azure Blob Storage repository as a data source, proceed as follows:

1.  Use the OpenL Rule Services *all* web application, as described in [Configuring a Data Source](#configuring-a-data-source).
2.  Set the following properties in the `application.properties` file:

    ```properties
    production-repository.factory = repo-azure-blob
    production-repository.uri = https://youraccount.blob.core.windows.net/yourcontainer?<SAS token>
    ```

3.  To use the storage account key instead of a Shared Access Signature (SAS), define `production-repository.account-name` and `production-repository.account-key`. SAS is recommended for production because it limits the access to the resources, the permissions, and the time.
4.  Optionally, set `production-repository.listener-timer-period` to change the interval in seconds in which the repository is checked for changes.

##### GIT

To use a Git repository as a data source, proceed as follows:

1.  Use the OpenL Rule Services *all* web application, as described in [Configuring a Data Source](#configuring-a-data-source).
2.  Set the following properties to the `application.properties` file (change necessary fields):

    ```properties
    production-repository.factory = repo-git
    production-repository.uri = https://github.com/<your-name>/your-repo.git
    production-repository.login = your-login
    production-repository.password = your-password
    ```

3.  Additionally, to override default values, add these optional properties:

    ```properties
    # The branch where deployed projects can be found. If it is not defined, the default branch of the remote repository is used.
    production-repository.branch = master
    # Local path where remote repositories are cloned.
    production-repository.local-repositories-folder = ${openl.home}/repositories
    # Repository connection timeout in seconds. Must be greater than zero.
    production-repository.connection-timeout = 60
    # Repository changes check interval in seconds. Must be greater than 0.
    production-repository.listener-timer-period = 10
    ```

#### Service Configurer

This section introduces Service Configurer and includes the following topics:

-   [Understanding Service Configurer](#understanding-service-configurer)
-   [Deployment Configuration File](#deployment-configuration-file)
-   [Service Description](#service-description)
-   [Configuring the Deployment Filter](#configuring-the-deployment-filter)

##### Understanding Service Configurer

Service Configurer resolves a list of services to be exposed, such as modules contained in each service, service interface, and runtime context provision.

Modules for a service can be retrieved for different projects. Each deployment containing in a data source has a set of properties and can be represented in several versions. Deployment consists of projects that also have properties and contain some modules. There can be only one version of a specific project in the deployment.

Each module for a service can be identified by the deployment name, deployment version, project name inside the deployment, and module name inside the project.

Different module gathering strategies according to their needs can be implemented by extending `org.openl.rules.ruleservice.conf.ServiceConfigurer` interface. Users can choose deployments and projects with concrete values of a specific property, such as service for some LOB property or service containing modules with an expiration date before a specific date, or versions of deployments, or both these approaches.

OpenL Tablets users typically need web services containing several rule projects or modules. In this case, multiple modules can be united in one service using the `org.openl.rules.ruleservice.core.ServiceDescription` service description. Service description contains information about the required service, such as the service name, URL, and service class, and can be expanded to contain new configurations. To instantiate several modules, users can rely on the OpenL Tablets multi-module mechanism that combines a group of modules into a single rules engine instance.

The `org.openl.rules.ruleservice.conf.LastVersionProjectsServiceConfigurer` default implementation of Service Configurer retrieves all deployments from a data source and publishes the latest versions of projects with unique version from the corresponding deployment configuration file `rules-deploy.xml. `In other words, if the `version` tag is not used in service description files for the same project versions, only one latest deployment version is published; otherwise, all deployment versions with unique `version` tag are published.

##### Deployment Configuration File

Default implementation of Service Configurer uses the `rules-deploy.xml` deployment configuration file from the project root folder. This file is created manually or via OpenL Studio. An example of the `rules-deploy.xml` file is as follows:

```xml
<rules-deploy>
    <serviceName>myService</serviceName>
    <serviceClass>com.example.MyService </serviceClass>
    <url>com.example.MyService</url>
    <publishers>
        <publisher>RESTFUL</publisher>
    </publishers>
    <configuration>
        <entry>
            <string>someString</string>
            <string>someString</string>
        </entry>
    </configuration>
</rules-deploy>
```

When deploying a project to OpenL Rule Services, if the rules-deploy.xml file is missing or publishers are not defined, only the RESTful service is deployed according to the following property:

`ruleservice.publishers=RESTFUL`

| Tag                               |  Description                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                     | Required            |
|-----------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------------|
| isProvideRuntimeContext           | **Deprecated.** Kept for projects upgraded from earlier versions, which pass the runtime context as the first argument of every method. A new project declares the runtime context properties in the fields of its input datatypes as described in [Reference Guide > Runtime Context Properties in Datatype Tables](../reference-guide/02-working-with-openl-tables/04-table-properties/05-rule-versioning.md#runtime-context-properties-in-datatype-tables). <br/>Identifies, if set to `true`, that a project provides a runtime context.  <br/>Without this tag, the value of the `ruleservice.isProvideRuntimeContext` property from the `application.properties` file applies. OpenL Studio writes the tag only when **Provide Runtime Context** is on, and the migration of the descriptor removes a `false` value.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                | No                  |
| serviceName                       | Defines a service name. <br/>The service name defined in the file is displayed for a deployed project in the embedded mode only. <br/>Otherwise, the service name is derived from its path. <br/>A default pattern is "{deployment_configuration_name}/{project_name}".                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                         | No                  |
| serviceClass                      | Defines a service class. If it is not defined, a generated class is used.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                        | No                  |
| version                           | Defines a service version.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                       | No                  |
| url                               | Defines URL for a service: the path of the service under the context root of the application. `.` and `..` segments are resolved. <br/>A URL that leads under `admin/`, such as `admin/rates` or `x/../admin/rates`, or out of the application, such as `../rates`, is refused: `admin/` belongs to the administration of OpenL Rule Services. Such a service is not deployed and is listed as failed, with the message that names the URL. | No                  |
| annotationTemplateClassName       | Defines an interface being used as a template to annotate dynamic generated interface class.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                     | No                  |
| groups                            | Defines a list of comma-separated groups used for this project.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                  | No                  |
| publishers                        | Defines a list of publishers for a project. <br/>Available values are as follows: <br/>- [RESTFUL](#cxf-rest-publisher) <br/>- [KAFKA](#kafka-publisher) <br/>If the publisher list is empty, the service is deployed as a Java object without network API defined. <br/>This can be useful if deploying multiple projects in one deployment <br/>where some of these projects must not define the network API.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                             | No                  |
| configuration                     | Is used as extension point for custom service configuration.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                     | No                  |
| jackson.serializationInclusion    | Serialization option for JSON based services.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                    | No                  |
| jackson.defaultDateFormat         | Used to define date format is used in JSON.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                      | No                  |
| jackson.caseInsensitiveProperties | Deserialization option for JSON based services.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                  | No                  |
| jackson.failOnUnknownProperties   | Deserialization option for JSON based services. <br/>For more information on this property, see [Configuring JSON Payload Serialization and Deserialization](#configuring-json-payload-serialization-and-deserialization).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                            | No                  |
| jackson.propertyNamingStrategy    | Used to configure names of output spreadsheet attributes. <br/>Supported attribute name strategies are as follows: <br/><br/>**org.openl.rules.serialization.spr.LowerCamelCaseStrategy** <br/>All name elements, excluding the first one, start with a capitalized letter, followed by lowercase ones. <br/>The first letter is lowercased, and there are no separators.  <br/>**Example:** columnName. <br/><br/>**org.openl.rules.serialization.spr.SnakeCaseStrategy** <br/>All letters are lowercase with underscores used as separators between name elements. <br/>**Example:** columnname_rowname. <br/><br/>**org.openl.rules.serialization.spr.LowerCaseStrategy** <br/>All letters are lowercase with no separators. <br/>**Example:** columnname. <br/><br/>**org.openl.rules.serialization.spr.UpperCamelCaseStrategy** <br/>All name elements start with a capitalized letter, followed by lowercase ones, and there are no separators. <br/>**Example:** ColumnNameRowName. <br/><br/>When OpenL adds numeric suffixes to maintain unique field names in united spreadsheet results, it preserves the suffixes after applying the strategy. | No                  |
| databinding.rootClassNames        | Defines a list of classes for automatically define inheritance between defined classes and properly registering them.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                            | No                  |

##### Service Description

Commonly each service is represented by rules and service interface and consists of the following elements:

| Service                                | Description                                                                                                                                                                                                                                                    |
|----------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Service name                           | Unique service identifier. <br/>If a service name is defined in the `rules-deploy.xml `file, it is displayed for the service in the embedded mode only. <br/>Otherwise, the service name is generated from the path as "{deployment_configuration_name}/{project_name}". |
| Service URL                            | URL path for the service. It is absolute for the console start and relative to the context root of the web application.                                                                                                                                    |
| Service class                          | Interface of the service to be used at the server and the client side.                                                                                                                                                                                         |
| Version                                | Number of the service version.                                                                                                                                                                                                                                 |
| Rules                                  | Module or a set of modules to be combined as a single rules module.                                                                                                                                                                                            |
| **Provide runtime context** flag       | **Deprecated.** Identifier of whether the runtime context must be added to all rule methods. <br/>If it is set to `true`, the `IRulesRuntimeContext` argument must be added to each method in the service class.                                                                  |

##### Configuring the Deployment Filter

The system provides the ability to set up the Deployment Filter to filter deployments from configured data source when several applications use the same data source. Filtering selects deployments by name.

The property `ruleservice.datasource.deployments` is defined in the `application.properties` file and it is disabled by default.

To enable the Deployment Filter, set the exact deployment names using a comma separator, or use the wildcard character to enable the filter to match patterns in the deployment name:

`ruleservice.datasource.deployments = foo-deployment, bar-*`

Each pattern matches the entire deployment name. A star (`*`) matches zero or more characters. All other characters
in a pattern are literal. For example, `foo-*`, `*deployment` and `*deploy*` all match `foo-deployment`.
OpenL Rule Services checks the parts between stars without retrying combinations of wildcard lengths.

A standalone `*` anywhere in the list selects all deployments. OpenL Rule Services skips empty entries and warns
about patterns with consecutive stars (`**`). If no valid patterns remain, it loads all deployments.

#### Service Exposing Methods

Common flow of service exposing is as follows:

1.  Retrieve service descriptions from a data source.
2.  Undeploy the currently running services that are not in services defined by Service Configurer.

Some services can become unnecessary in the new version of the product.

1.  Redeploy currently running services that are still in services defined by Service Configurer, such as service update.
2.  Deploy new services not represented earlier.

A service is exposed by the publishers listed in the `publishers` element of its `rules-deploy.xml` deployment configuration file. If the element is absent, the publishers of the `ruleservice.publishers` property are used. The default value of the property is `RESTFUL`.

To add a publisher, use any framework by implementing the `org.openl.rules.ruleservice.publish.RuleServicePublisher` interface and register the implementation as a Spring bean, as described in [Adding Spring Framework configurations](https://openl-tablets.org/integration-guides/spring).

OpenL Rule Services supports following publisher implementations out of the box:

-   [CXF REST Publisher](#cxf-rest-publisher)
-   [Kafka Publisher](#kafka-publisher)

##### CXF REST Publisher

CXF REST Service Publisher implementation class is `org.openl.rules.ruleservice.jaxrs.JAXRSRuleServicePublisher`.

The OpenAPI document of a REST service, which lists its methods, is available at `<service URL>/openapi.json` and `<service URL>/openapi.yaml`. The services and their URLs are listed at `<context path>/admin/services`. For more information, see the [Rule Services Admin API](https://openl-tablets.org/api/rule-services-admin-api).

###### Defining a Date Format for JSON Serialization and Deserialization

REST services support the ISO-8601 standard for date type representation and accept the `yyyy-MM-dd'T'HH:mm:ss.SSS` format. Time and time zones are optional in requests. Time zones in ISO-8601 are represented as local time, with the location unspecified, as UTC, or as an offset from UTC. For more information on the ISO-8601 standard, see <https://en.wikipedia.org/wiki/ISO_8601>.

Date format can be defined in the `ruleservice.jackson.defaultDateFormat `property, in the `application.properties` file. The default date format value is as follows:

`ruleservice.jackson.defaultDateFormat=yyyy-MM-dd'T'HH:mm:ss.SSS`

This value is used by the system for all published projects that do not have the date format defined in the deployment configuration `rules-deploy.xml` file.

The `jackson.defaultDateFormat` value must be in the same syntax of the date time pattern as `SimpleDateFormat` described in <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/text/SimpleDateFormat.html>.

Note that changing this setting affects all projects in the system. To change the date format for a particular project, modify the date format in the `rules-deploy.xml` deployment configuration file as follows:

```xml
<rules-deploy>
   ….
    <configuration>
        <entry>
            <string>jackson.defaultDateFormat</string>
            <string>yyyyMMddHHmmss</string>
        </entry>
    </configuration>
</rules-deploy>
```

###### Configuring JSON Payload Serialization and Deserialization

Default JSON properties serialization and deserialization behavior can be changed via `ruleservice.jackson.serializationInclusion`, `ruleservice.jackson.caseInsensitiveProperties`, and `ruleservice.jackson.failOnUnknownProperties` in the `application.properties` file. The default value for this property is set as follows:

```properties
ruleservice.jackson.serializationInclusion = USE_DEFAULTS
ruleservice.jackson.caseInsensitiveProperties = false
ruleservice.jackson.failOnUnknownProperties = false
```

These values are used by the system for all published projects that do not have these properties defined in the `rules-deploy.xml` file.

`ruleservice.jackson.serializationInclusion` is used for JSON serialization. Supported values are as follows:

| Value        | Description                                                                                                                                                                                                              |
|--------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| ALWAYS       | A property is always included, regardless of the property value.                                                                                                                                                         |
| NON_ABSENT   | Properties with no null values including no content null values are used.                                                                                                                                                |
| NON_DEFAULT  | All values except for the following are included: <br/>values considered empty <br/>primitive or wrapper default values <br/>date and time values that have a timestamp of \`0L\`, that is, \`long\` value of milliseconds since epoch  |
| NON_EMPTY    | Properties with empty values are excluded.                                                                                                                                                                               |
| NON_NULL     | Properties with non-null values are included.                                                                                                                                                                            |
| USE_DEFAULTS | Defaults settings or annotations either from the class level or ObjectMapper level are used.                                                                                                                             |

For more information on serialization values, see <https://fasterxml.github.io/jackson-annotations/javadoc/2.6/com/fasterxml/jackson/annotation/JsonInclude.Include.html>.

For example, a rule returns the following datatype with `num` left unset, `str` set to an empty string, `intArr` set
to an empty array, and `name` set to `John`:

```openl
Datatype MyType
Long,num
String,str
Integer[],intArr
int,count
boolean,flag
String,name
```

JSON payloads of this value with different `serializationInclusion` property values are as follows:

- **ALWAYS** — `{"num":null,"str":"","intArr":[],"count":0,"flag":false,"name":"John"}`
- **NON_NULL** — `{"str":"","intArr":[],"count":0,"flag":false,"name":"John"}`
- **NON_ABSENT** — `{"str":"","intArr":[],"count":0,"flag":false,"name":"John"}`
- **NON_EMPTY** — `{"count":0,"flag":false,"name":"John"}`
- **NON_DEFAULT** — `{"name":"John"}`
- **USE_DEFAULTS** — `{"count":0,"flag":false,"name":"John"}`

`ruleservice.jackson.caseInsensitiveProperties `is a JSON deserialization. The system matches JSON property names to a Java class ignoring case sensitivity if this property is enabled.

`ruleservice.jackson.failOnUnknownProperties `is a JSON deserialization. The system fails if a missing field in a datatype is present in the JSON request. By default, the system ignores JSON properties in a request that cannot be matched to existing Java classes.

`ruleservice.jackson.failOnEmptyBeans` is used in JSON serialization. The system fails when a fieldless datatype is present in the response. If this property is enabled, which is a default value, an exception is thrown to indicate non-serializable datatypes. If the property is disabled, non-serializable objects are serialized as empty objects, that is, without any properties.

**Note:** Changing these settings affects all projects in the system. To modify `serializationInclusion` for a particular project, modify the `rules-deploy.xml` deployment configuration file as follows:

```xml
<rules-deploy>
    …
    <configuration>
        <entry>
            <string>jackson.serializationInclusion</string>
            <string>NON_ABSENT</string>
        </entry>
        <entry>
            <string>jackson.failOnUnknownProperties</string>
            <string>true</string>
        </entry>
        <entry>
            <string>jackson.caseInsensitiveProperties</string>
            <string>true</string>
        </entry>
        <entry>
            <string>jackson.failOnEmptyBeans</string>
            <string>false</string>
        </entry>
    </configuration>
</rules-deploy>
```

OpenL Rule Services uses a Jackson library to serialize an object to JSON and deserialize JSON to an object. This library supports configuration via MixIn annotation. For more information on MixIn annotations, see Jackson documentation <https://github.com/FasterXML/jackson-docs/wiki/JacksonMixInAnnotations>.

To register MixIn classes for a project, annotate the MixIn class with the `org.openl.rules.ruleservice.databinding.annotation.MixInClass` annotation and add this class to the rules-deploy.xml deployment configuration file as described further in this section. The annotation expects the class names that are used for registering MixIn class in the object mapper.

JAXB annotations is supported in the MixIn classes out of the box because the system is configured to use `com.fasterxml.jackson.module.jakarta.xmlbind.JakartaXmlBindAnnotationIntrospector` as a secondary annotation interceptor in the object mapper for the deployed service.

Example of the Jackson MixIn class implementation is as follows:

```groovy
@MixInClass("org.openl.generated.beans.Customer")
public abstract class CustomerMixIn {

    @JsonProperty(required = true)
    protected Integer customerID;

    @JsonIgnore
    protected Integer privateField;

    @JsonFormat(pattern = "yyyy-MM-dd")
    protected Date dob;

    @JsonProperty("genderCd")
    @Schema(example = "male")
    protected String gender;
}
```

Example of the deployment configuration file is as follows:

```xml
<rules-deploy>
    …
    <configuration>
        <entry>
            <string>databinding.rootClassNames</string>
            <string>org.example.custom.mixin.CustomerMixIn</string>
        </entry>
    </configuration>
</rules-deploy>
```

Every class named in `rules-deploy.xml` must be available on the project classpath. If a class is missing, OpenL
Studio does not start Tests, Run, or Trace execution. The error identifies the missing class so the project
configuration or classpath can be corrected. This includes `databinding.rootClassNames` and class-valued Jackson settings
such as `jackson.propertyNamingStrategy`.

##### Kafka Publisher

The system handles messages from the Kafka input topic and publishes rules calculation results to an output topic or dead letter topic if any error occurs during message processing.

The following topics are included in this section:

-   [Modes for Exposing Services](#modes-for-exposing-services)
-   [Supported Message Headers](#supported-message-headers)
-   [Custom Message Serialization](#custom-message-serialization)
-   [Date Format Definition and JSON Serialization and Deserialization Configuration](#date-format-definition-and-json-serialization-and-deserialization-configuration)
-   [Spring Kafka Integration Support](#spring-kafka-integration-support)

###### Modes for Exposing Services

Kafka Publisher allows exposing the services in the following modes:

| Mode                                                                             | Description                                                                                                                                                                                                                                                                                                                                                                                                                                                                                          |
|----------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| A user configures Kafka settings <br/>for each rules method to expose <br/>as a service. | - All messages in all input topics belong to one rule method and have the same format. <br/>- One Kafka Consumer and two Kafka producers, that is, output topic and dead letter topic, are created for each exposed method. <br/>- Input topic, output topic, and DLT must be created for each method.                                                                                                                                                                                                               |
| A user configures Kafka settings <br/>for a service.                                | - All methods from this service are exposed as services. <br/>- Messages in the input topic belong to different rule methods and are of different format, depending on the method input parameters. <br/>- The method name is set via Kafka Headers. <br/>- One Kafka consumer and two producers, that is, output topic and dead letter topic, are created for a service. <br/>- One input topic, one output topic, and one DLT is enough for the OpenL Tablets service. <br/>- A service can be exposed in both modes at the same time.  |

The following topics are included in this section:

-   [Enabling Kafka Publisher for a Service](#enabling-kafka-publisher-for-a-service)
-   [Configuring Application Level Kafka Settings](#configuring-application-level-kafka-settings)
-   [Configuring Service Level Kafka Settings](#configuring-service-level-kafka-settings)

###### Enabling Kafka Publisher for a Service

By default, Kafka Publisher is not used for deployed projects. To enable it, add the Kafka Publisher type to `rules-deploy.xml` as follows:

```xml
<rules-deploy>
    …
    <publishers>
        <publisher>KAFKA</publisher>
    </publishers>
    …
</rules-deploy>
```

###### Configuring Application Level Kafka Settings

OpenL Rule Services can be configured via the `application.properties` file or environment variables. Kafka-related settings are as follows:

| Property name                       | Default value    | Description                                                    |
|-------------------------------------|------------------|----------------------------------------------------------------|
| ruleservice.kafka.bootstrap.servers | localhost:9092   | Comma separated Kafka broker hosts.                            |
| `ruleservice.kafka.group.id`        | openl-webservice | Group name for all Kafka consumers created by the application. |

###### Configuring Service Level Kafka Settings

If an OpenL Tablets service is configured to use Kafka Publisher, the OpenL Tablets service must contain the `kafka-deploy.yaml` file in the same place where rules-deploy.xml deployment configuration is located.
Kafka settings for a service:

```yaml
service:
    in.topic.name: in-topic-for-service
    out.topic.name: out-topic-for-service
    dlt.topic.name: dlt-topic-for-service
    consumer.configs:
        auto.offset.reset: earliest
    producer.configs:
        acks: all
    dlt.producer.configs:
        acks: all
```

Kafka setting for each rules method that want to expose as a service:

```yaml
methods:
  - method.name: method1
    in.topic.name: in-topic-for-method1
    out.topic.name: out-topic-for-method1
    dlt.topic.name: dlt-topic-for-method1
    dlt.producer.configs:
        acks: 1
  - method.name: method2
    in.topic.name: in-topic-for-method2
    out.topic.name: out-topic-for-method2
    dlt.topic.name: dlt-topic-for-method2
    consumer.configs:
        auto.offset.reset: latest
```

Configuring Kafka consumers or Kafka producer is supported via `producer.configs`, `consumer.configs`, and `dlt.producer.configs`. These settings can be used for a service or each method.

Configurations in `methods` section extend and override the configuration from the `service` section.

The default configuration for all methods or service is supported if `producer.configs`, `consumer.configs` and `dlt.producer.configs` are defined at the top level of `kafka-deploy.yaml`.

It is possible to reference on the environment or system properties from the YAML configuration. For example the following is used by default in OpenL RuleServices:

```yaml
consumer.configs:
    bootstrap.servers: ${ruleservice.kafka.bootstrap.servers}
    group.id: ${ruleservice.kafka.group.id}
    client.id: ${random.uuid}
```

For a complete list of configuration properties, see [https://kafka.apache.org/documentation/\#consumerconfigs](https://kafka.apache.org/documentation/#consumerconfigs) and [https://kafka.apache.org/documentation/\#producerconfigs](https://kafka.apache.org/documentation/#producerconfigs).

###### Supported Message Headers

Configurations `out.topic.name` and `dlt.topic.name` are optional, and the system can handle an output topic name and DLT topic name from record headers. A list of supported headers is as follows:

| Header name                      | Description                                                                                                                                                                                                                                                                                             |
|----------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `methodName`                     | Method name. <br/>If an OpenL Tablets service is configured to use one input topic for all rule methods, this header defines a rule method name to invoke. <br/>If a rule method name is not unique in rules, for example, when overloading is used for a method, <br/>`methodParameters` header must be used as well. |
| `methodParameters`               | Comma separated list of rule method types, empty for a method without parameters. Wildcards are supported.                                                                                                                                                                                              |
| `kafka_correlationId`            | Information to correlate requests and replies.                                                                                                                                                                                                                                                          |
| `kafka_replyPartition`           | Partition number on which to send the reply.                                                                                                                                                                                                                                                            |
| `kafka_replyTopic`               | Default reply topic. If this header is defined, the output topic from a header is used by Kafka Publisher for this message.                                                                                                                                                                             |
| `kafka_replyDltPartition`        | Partition number on which to send the reply DLT topic.                                                                                                                                                                                                                                                  |
| `kafka_replyDltTopic`            | Default reply DLT topic. If this header is defined, the DLT topic from a header is used by Kafka Publisher for this message.                                                                                                                                                                            |
| `kafka_dlt-exception-fqcn`       | Exception class name for a record published sent to a dead-letter topic.                                                                                                                                                                                                                                |
| `kafka_dlt-exception-message`    | Exception message for a record published to a dead-letter topic.                                                                                                                                                                                                                                        |
| `kafka_dlt-exception-stacktrace` | Exception stack trace for a record published to a dead-letter topic.                                                                                                                                                                                                                                    |
| `kafka_dlt-original-offset`      | Original offset for a record published to a dead-letter topic.                                                                                                                                                                                                                                          |
| `kafka_dlt-original-topic`       | Original topic for a record published to a dead-letter topic.                                                                                                                                                                                                                                           |
| `kafka_dlt-original-partition`   | Original partition for a record published to a dead-letter topic.                                                                                                                                                                                                                                       |
| `kafka_dlt-original-message-key` | Original message key for a record published to a dead-letter topic.                                                                                                                                                                                                                                     |

###### Custom Message Serialization

By default, Kafka Publisher uses the JSON format.

To use custom serializers and deserializers, do the following:

-   Implement a custom deserializer of the input messages as the `org.apache.kafka.common.serialization.Deserializer` interface. The default one is `org.openl.rules.ruleservice.kafka.ser.RequestMessageDeserializer`.
-   Register the custom deserializer in the `value.deserializer` property of `consumer.configs` for particular consumers.
-   To serialize the results in another way, register a custom `org.apache.kafka.common.serialization.Serializer` in the `value.serializer` property of `producer.configs`. The default one is `org.openl.rules.ruleservice.kafka.ser.ResultSerializer`.

###### Date Format Definition and JSON Serialization and Deserialization Configuration

JSON configuration is the same as described for the REST services:

-   [Defining a Date Format for JSON Serialization and Deserialization](#defining-a-date-format-for-json-serialization-and-deserialization)
-   [Configuring JSON Payload Serialization and Deserialization](#configuring-json-payload-serialization-and-deserialization)

    **Note:** The same JSON serialization and deserialization configuration is used for REST publisher and Kafka publisher.

###### Spring Kafka Integration Support

Kafka Publisher supports Spring Kafka headers to work with Spring Kafka Request Reply design pattern implementation out of the box.

#### Configuring System Settings

Rules behavior in OpenL Tablets can be extended using one of the following options:

-   [Table Dispatching Validation Mode](#table-dispatching-validation-mode)
-   [Configuring a Number of Threads to Rules Compilation](#configuring-a-number-of-threads-to-rules-compilation)
-   [Deploying Services in the Background](#deploying-services-in-the-background)
-   [Enabling Logging to Console](#enabling-logging-to-console)

These settings are defined in the `application.properties` configuration file.

##### Table Dispatching Validation Mode

An explanation of table dispatching validation is as follows.

Consider a rule table for which some business dimension properties are set up. There is only one version of this rule table. The following table describes options of versioning functionality behavior for this case depending on the `dispatching.validation` property value:

| **Value** | **Versioning behavior description**                                                                                                                                                                                                                                                              |
|-----------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| True      | Versioning functionality works as for a rule that has only one version. <br/>OpenL Tablets reviews properties values of this rule table and executes the rule if the specified properties values match runtime context. <br/>Otherwise, the **No matching methods for context** error message is returned. |
| False     | OpenL Tablets ignores properties of this rule table, and this rule is always executed and returns the result value despite of runtime context.                                                                                                                                                   |

For table testing, dispatching validation is enabled by setting the `dispatching.validation` property value to true in the `application.properties` file. In this case, versioning functionality works as for a rule that has only one version, and OpenL Tablets reviews properties values of this rule table and executes the rule if the specified properties values match runtime context. In production, this property value must be set to false.

By default, the dispatching.validation value is set to false in OpenL Rule Services and to true in OpenL Studio.

A rule called by its ID property, as described in [Dev Properties](../reference-guide/02-working-with-openl-tables/04-table-properties/07-dev-properties.md#dev-properties), is always executed regardless of runtime context, whatever the `dispatching.validation` value is.

##### Configuring a Number of Threads to Rules Compilation

The system supports parallel rules compilation. Rules compilation consumes a large amount of memory. If the system tries to compile too many rules at once, it fails with an out of memory exception.

Use the `ruleservice.instantiation.strategy.maxthreadsforcompile `property in the `application.properties` file to limit the number of threads to compile rules.

By default, only three threads are used to compile rules in parallel:

```properties
ruleservice.instantiation.strategy.maxthreadsforcompile = 3
```

For example, to permit only one thread to compile rules, set value to one as follows:

```properties
ruleservice.instantiation.strategy.maxthreadsforcompile = 1
```

##### Deploying Services in the Background

By default, the application deploys the services while it starts: the server accepts no request, the startup probe
included, until the rules of all services are compiled or are ready to be compiled on the first call.

To make the server answer before that, set the `ruleservice.deploy.background` property in the
`application.properties` file:

```properties
ruleservice.deploy.background = true
```

The application then starts without the services and deploys them in a background thread:

- **`/admin/healthcheck/startup`** answers `200` at once, so a long compilation no longer needs a long startup
  timeout.
- **`/admin/healthcheck/readiness`** answers `503` until all services found at the start are deployed, so the server
  takes no traffic before that.
- **A service** answers `404` until it is deployed.

Use this setting only where requests are routed by the readiness probe.

##### Enabling Logging to Console

To log the runtime context, the arguments, and the result or the exception of every rules method call, set the `ruleservice.logging.enabled` property in the `application.properties` file to `true`. The records are written to the application log at the `INFO` level. This feature is very valuable in development. By default, it is disabled, and the records are written only when the `DEBUG` level is enabled for the `org.openl.rules.runtime.LoggingHandler` logger.

#### CORS Filter Support

**Cross-Origin Resource Sharing (CORS)** is a specification which is a standard mechanism that enables cross-origin requests. The specification defines a set of Access-Control-\* headers that allow the browser and server to communicate about which requests are allowed. A response to an allowed origin names that origin in the `Access-Control-Allow-Origin` header, and once any origin is allowed, every response carries `Vary: Origin`. A pre-flight request is answered with `204` before authentication, because a browser sends no credentials with it, so a page of an allowed origin can also call services that require a token. A request from an origin that is not allowed gets no CORS headers, and the browser hides the response from the page. For more information on CORS, see <https://fetch.spec.whatwg.org/>.

The CORS filter supports the following initialization parameters:

| Attribute               | Description                                                                                                                                                                                                                                                                                                                                                                    |
|-------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| cors.allowed.origins  | A list of [origins](https://tools.ietf.org/html/rfc6454) that are allowed to access the resource. <br/>A \* can be specified to enable access to resource from any origin. <br/>Otherwise, an allowed list of comma-separated origins can be provided.  <br/>**Examples:** `https://www.w3.org`, `https://www.example.com`.  <br/>The empty string means that no origin is allowed to access the resource. |
| cors.allowed.methods  | A comma separated list of HTTP methods that can be used to access the resource using cross-origin requests. <br/>These methods are also included as a part of the `Access-Control-Allow-Methods` header in pre-flight response.  <br/>**Example:** GET,POST.                                                                                                                                 |
| cors.allowed.headers  | A comma separated list of request headers for making an actual request. <br/>These headers are also returned as a part of the `Access-Control-Allow-Headers` header in pre-flight response.  <br/>**Example:** Origin,Accept.                                                                                                                                                                |
| cors.exposed.headers  | A comma separated list of response headers a page of an allowed origin may read. These headers are returned as a part of the `Access-Control-Expose-Headers` header. **Example:** X-Request-Id. |
| cors.preflight.maxage | The number of seconds a browser is allowed to cache the result of the pre-flight request. <br/>This attribute is included as a part of the `Access-Control-Max-Age` header in the pre-flight response. <br/>A negative value prevents a CORS filter from adding this response header to the pre-flight response.                                                                         |

The default CORS configuration is as follows:

```properties
cors.allowed.origins =
cors.allowed.methods = GET,OPTIONS,HEAD,PUT,POST
cors.allowed.headers = Content-Type,Accept,api_key,Authorization
cors.exposed.headers =
cors.preflight.maxage = 7200
```

#### References of the OpenAPI File of a Project

A project may hold an OpenAPI file, `openapi.json`, `openapi.yaml`, `openapi.yml` or the file `rules.xml` names. OpenL
Rule Services read it when the project is deployed, and follow the references the file makes with `$ref`:

- **A reference to a remote address** — `http://` or `https://` — is followed only when its host is listed in the
  `openapi.ref.allowed.hosts` property. No host is listed by default, so no request leaves the server.
- **A reference to a file of the project** is followed. The files it leads to are checked the same way.
- **A reference to a file that is not in the project** is refused. In an OpenAPI 3.0 file the path is read as it is
  written and must lead to an existing file, so a reference to a missing file is refused too. In an OpenAPI 3.1
  file a path with a percent-encoded character, such as `%2e`, is refused.
- **A reference to a local file outside the project** — an absolute path, a `file:` address, a path that leaves the
  project folder with `..` — is never followed, whatever the property holds.
- **A reference to another file from a file in an archive** is refused: a file in an archive refers to no other
  file. This applies to a project deployed as an archive, from the class path for example. Put the schemas into the
  OpenAPI file itself, or deploy the project unpacked.
- **A reference inside the document**, such as `#/components/schemas/Policy`, is not limited.

Every `$ref` key with a text value is read as a reference. A `$ref` key inside an example or a default value is
checked as well. So are the values of the `mapping` of a `discriminator`.

A project whose OpenAPI file holds a reference that is not followed is not deployed. Its service is listed as failed
with a message that names the reference:

```
The reference 'https://schemas.example.com/common.yaml#/Policy' in 'openapi.json' is refused: the host 'schemas.example.com' is not allowed. To allow it, add the host to the 'openapi.ref.allowed.hosts' setting.
The reference '../common/types.yaml' in 'openapi.json' is refused: it leads outside the project.
The reference 'types.yaml#/Policy' in 'openapi.json' is refused: it leads to no file of the project.
The reference 'types.yaml#/Policy' in 'openapi.json' is refused: a file in an archive refers to no other file.
```

- **`openapi.ref.allowed.hosts`** — comma-separated hosts a `$ref` may lead to: names or IPv4 addresses, no scheme,
  no port.

```properties
openapi.ref.allowed.hosts = schemas.example.com, 10.0.0.15
```

The host is compared as written, without regard to case: a subdomain is another host and is listed by itself, and no
wildcard is read. List only the hosts you trust: a file of a listed host is read with everything it refers to, and a
request to the host follows where the host redirects it. OpenL Studio reads the same property for the OpenAPI files it
imports, generates tables from and reconciles projects with.

#### JWT Authentication

OpenL Rule Services can require a JSON Web Token (JWT) for every request. It is off by default. To turn it on, set the
following properties in the `application.properties` file:

```properties
ruleservice.authentication.enabled = true
ruleservice.authentication.iss = https://accounts.example.com
ruleservice.authentication.jwks = https://accounts.example.com/oauth2/v3/certs
ruleservice.authentication.aud = https://openl-tablets.org
```

- **`ruleservice.authentication.enabled`** — Turns the authentication on. The default value is `false`.
- **`ruleservice.authentication.iss`** — A comma-separated list of the issuers a token may come from, as its `iss`
  claim names them. Spaces around an issuer are ignored. Required: the application does not start without it.
- **`ruleservice.authentication.jwks`** — The URL of the JSON Web Key Set that holds the public keys of the issuer.
  Required. An `https:` URL is read again as the issuer changes its keys; any other URL is read once, at start.
- **`ruleservice.authentication.aud`** — A comma-separated list of audiences. The `aud` claim of a token must name
  one of them. The default value is `https://openl-tablets.org`.

Several issuers are listed as follows. All of them must sign with keys of the one key set:

```properties
ruleservice.authentication.iss = https://accounts.example.com, https://login.example.org
```

A client sends the token in the `Authorization: Bearer <token>` header. A token is accepted when all of the following
is true:

- its signature is verified by a key of the key set;
- it has the `exp` claim and is not expired, with 30 seconds allowed for a difference of the clocks;
- its `iss` claim is one of the configured issuers;
- its `aud` claim names a configured audience.

A request without an accepted token is answered with `401 Unauthorized`.

Only the following is served without a token:

- **Health checks** — every path under `/admin/healthcheck/`, such as `/admin/healthcheck/startup` and
  `/admin/healthcheck/readiness`, for the probes of an orchestrator or a load balancer.
- **Information on the application** — every path under `/admin/info/`: `sys.json`, `openl.json` and `build.json`.
- **Default configuration** — every path under `/admin/config/`, such as `/admin/config/application.properties`.
- **OpenAPI document of a service** — `<service URL>/openapi.json` and `<service URL>/openapi.yaml`.
- **Static pages** — the files of the welcome page and of the API viewer, without any data of the services.
- **CORS pre-flight requests** — see [CORS Filter Support](#cors-filter-support).

An address with a `.` or `..` segment, a `;` parameter, a backslash, or an encoded dot, slash or backslash (`%2E`,
`%2F`, `%5C`) always needs a token, whatever path it leads to.

Every other path under `/admin/` needs a token like a call of a rule: the list of services at `/admin/services`, the
errors and the manifest of a service, `/admin/ui/info`, `/admin/swagger-ui.json` and the embedded deployer at
`/admin/deploy`.

> [!Note]
> The welcome page and the API viewer at `/swagger-ui.html` read the list of services from `/admin/ui/info` and
> `/admin/swagger-ui.json` without a token, so they list no services while the authentication is on. Read the list
> from `/admin/services` with a token instead.

A refused token writes one line to the application log at the `WARN` level, by the
`org.openl.rules.ruleservice.spring.JWTValidator` logger:

```
JWT is refused: error codes=[1], JWT ID=6f1c2a9e
```

- **Error codes** — the reasons, as the `org.jose4j.jwt.consumer.ErrorCodes` class of the jose4j library numbers them:
  `1` is an expired token, `8` a wrong audience, `9` a signature that is not valid, `12` a wrong issuer, `17` a text
  that is no token.
- **JWT ID** — the `jti` claim of the token, or `null` when the token has none or cannot be read.

The line has no other claim of the token and no stack trace, so no personal data of a caller gets to the log. The
full message of the library, which includes all claims of the token, and the stack trace are written at the `DEBUG`
level of the same logger. A request without the `Authorization` header or without a `Bearer` token writes a `WARN`
line as well.

#### Logging Requests to OpenL Rule Services and Their Responds in a Storage

The system provides an ability to store all requests to OpenL Rule Services and their responds in a storage. The setting is defined in the `application.properties` file. The following topics describe logging setup:

-   [Understanding Logging to an External Storage](#understanding-logging-to-an-external-storage)
-   [Enabling Logging to an External Storage](#enabling-logging-to-an-external-storage)
-   [Storing Log Records in the Relational Database](#storing-log-records-in-the-relational-database)

##### Understanding Logging to an External Storage

OpenL Rule Services supports storing requests and responses for the REST and Kafka publishers in an external storage. The relational database is supported out of the box, and any other storage can be added by an own implementation.

For each request to OpenL Rule Services, the system creates an object of the `org.openl.rules.ruleservice.storelogdata.StoreLogData` class, which is populated with data during request processing and then can be stored in the configured storage. It contains the following data:

| Field name           | Description                                                                                                                        |
|----------------------|------------------------------------------------------------------------------------------------------------------------------------|
| requestMessage       | Request data of the REST publisher for logging, such as request body, URL, request header, and request content type.               |
| responseMessage      | Response data of the REST publisher for logging, such as response body, response status, and response header.                       |
| consumerRecord       | Received Kafka record of the Kafka publisher.                                                                                      |
| producerRecord       | Sent Kafka record with the result of the Kafka publisher.                                                                          |
| dltRecord            | Record sent to the dead letter topic if an error occurs.                                                                           |
| incomingMessageTime  | Time when request is received by the server.                                                                                       |
| outcomingMessageTime | Time when response message preparation is completed and the message is ready to be sent to the client.                             |
| serviceName          | Name of the service used for the call.                                                                                             |
| serviceClass         | Class of the service used for the call.                                                                                            |
| serviceMethod        | Method used for the call.                                                                                                          |
| publisherType        | Publisher that received the request, such as `RESTFUL` or `KAFKA`.                                                                 |
| parameters           | Parameters of the call, which is an array of objects after binding request message to models.                                      |
| customValues         | Values that are added by the annotations of the service, as described in [Service Customization through Annotations](advanced-configuration.md#service-customization-through-annotations). |

When the logging data is collected, the system invokes the storing services responsible for saving logging data. A storing service is a Spring bean that implements the `org.openl.rules.ruleservice.storelogdata.StoreLogDataService` interface. Logging is enabled when at least one such bean exists.

##### Enabling Logging to an External Storage

By default, there is no storing service, and logging requests to OpenL Rule Services and their responds is disabled. The storing service of the relational database is enabled by its own property, which is described in the next section. To add another storage, register an own `StoreLogDataService` implementation as a Spring bean, as described in [Adding Spring Framework configurations](https://openl-tablets.org/integration-guides/spring).

##### Storing Log Records in the Relational Database

To start using a relational database, proceed as follows:

1.  Use the OpenL Rule Services *all* web application, as described in [Configuring a Data Source](#configuring-a-data-source).

1.  Enable the relational database Storing Log feature using the `ruleservice.store.logs.db.enabled=true` setting` `in the `application.properties` file.
2.  Set up the Hibernate connection settings defined in the `application.properties` file as described in the following lines:

    ```properties
    hibernate.connection.driver_class=oracle.jdbc.driver.OracleDriver
    hibernate.connection.url=
    hibernate.connection.username=
    hibernate.connection.password=
    hibernate.show_sql=false
    hibernate.hbm2ddl.auto=update
    hibernate.connection.provider_class=org.hibernate.hikaricp.internal.HikariCPConnectionProvider
    hibernate.hikari.connectionTimeout=20000
    hibernate.hikari.minimumIdle=10
    hibernate.hikari.maximumPoolSize=20
    hibernate.hikari.idleTimeout=300000
    ```

Relational database is supported via the Hibernate framework. Hibernate connection properties, such as `hibernate.connection.driver_class` and `hibernate.connection.url`, must be used to configure a connection to a relational database. For a full list of properties, see Hibernate documentation at [https://docs.jboss.org/hibernate/orm/6.6/userguide/html_single/Hibernate_User_Guide.html\#database](https://docs.jboss.org/hibernate/orm/6.6/userguide/html_single/Hibernate_User_Guide.html#database).

If table creating is enabled in Hibernate, the system creates the following table with the `openl_log_data` name:

| Column name    | Type      | Description                                                    |
|----------------|-----------|----------------------------------------------------------------|
| ID             | Number    | Unique ID for the request. It is a primary key for the record. |
| INCOMINGTIME   | TIMESTAMP | Incoming request time.                                         |
| METHODNAME     | Text      | Method of a service that was called.                           |
| OUTCOMINGTIME  | TIMESTAMP | Outgoing response time.                                        |
| PUBLISHERTYPE  | Text      | Request source, such as REST service or Kafka.                 |
| REQUEST        | Large text | Request body.                                                 |
| RESPONSE       | Large text | Response body.                                                |
| SERVICENAME    | Text      | Deployment service that was called.                            |
| URL            | Text      | URL of the request.                                            |

**Note:** Only methods annotated with `org.openl.rules.ruleservice.storelogdata.db.annotation.StoreLogDataToDB `are used for storing their requests and responses in a relational database. The system supports customization to use different tables for each OpenL Tablets project, use product specific table names, and configure a set of columns for tables. For more information on customization using annotations, see [Service Customization through Annotations](advanced-configuration.md#service-customization-through-annotations).
