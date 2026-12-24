# OpenL Tablets BRMS Demo Package Guide

## Preface

This preface is an introduction to the *OpenL Tablets Demo Package Guide*.

This guide describes a complete OpenL Tablets Demo package which contains configured and ready to demonstrate infrastructure for the OpenL Tablets product. The Demo package enables a user to develop business rules and manage business rule sets in OpenL Studio, and then execute these rules as web services ready to be used by solution applications.

## Getting Started with the OpenL Tablets Demo

Welcome! The OpenL Tablets Demo is the quickest way to explore the features of OpenL Tablets. It comes with pre-loaded example projects, so you can start working immediately without any complex setup.

You can use the included examples as a template, learn from them, or create your own projects from scratch. The Demo also includes a **Rule Services Demo Client**, allowing you to see how your business rules can be executed by other applications.

---

## 1. Download and Install

First, download the **Demo (ZIP)** file from the official site:

[https://openl-tablets.org/downloads](https://openl-tablets.org/downloads)

Once downloaded, **unzip the package** into a folder on your computer.

### What's Inside the Package?

The unzipped folder contains everything you need to run the OpenL Tablets Demo:

* **Startup Files**: The scripts you will use to launch the application.
    * `start.cmd` for Windows, which runs the `start.ps1` PowerShell script
    * `start` for MacOS and Linux
* **Settings Files**: Default configurations for the Demo applications. You generally won't need to change these.
* **Application Folder (`webapps/`)**: This folder holds the welcome page of the Demo, and the first launch adds the applications to it. It is best not to modify its contents.
* **Version File (`openl.version`)**: A text file that shows the version number of the Demo.

---

## 2. The First Launch: Automatic Setup

The first time you run the startup script, it will automatically download and configure all the necessary components for the Demo to run. This is a one-time setup process.

The script will create several new folders inside your Demo directory and download the following assets:

* `jre/` → The **Java Runtime Environment (JRE)** required by the application, when no suitable Java is installed on the computer.
* `node/` → The **Node.js** runtime of the MCP server built into OpenL Studio, unless Node.js 24 or later is already
  installed. If it cannot be downloaded, the Demo runs without the MCP server.
* `jetty-home/` → The **Jetty Web Server**, a lightweight server that hosts the OpenL web applications.
* `webapps/webstudio.war` and `webapps/webservice.war` → The **OpenL Studio** and **Rule Services** applications themselves.
* `jetty-home/lib/ext/` → **JDBC drivers** to enable connectivity with MS SQL Server, Oracle, and PostgreSQL.

---

## 3. What's Pre-configured for You?

The Demo is designed to work out-of-the-box with a smart default configuration.

### OpenL Studio

* Runs in a simple, single-user mode.
* Uses its own internal **H2 database** to store user settings, so no external database is needed.
* All your work (projects, settings) is stored locally in the `openl-demo/` subfolder.
* Comes with a pre-initialized local 'design' **Git repository** containing examples and tutorials, located at `openl-demo/repositories/design/`.
* Comes with a pre-initialized local 'deployment' repository for connecting with the Rule Services, located at `openl-demo/repositories/deployment/`.

### MCP Server

* AI agents and IDEs, such as Claude Code, Claude Desktop, Cursor or VS Code, connect to OpenL Studio at
  `http://localhost:8080/webstudio/mcp` to read, change, test and deploy the projects.
* Needs no credentials, as OpenL Studio runs in the single-user mode.
* To connect an agent, see [Connecting an AI Agent](../../mcp-server/connecting.md) in the OpenL Studio MCP Server
  Guide.

### Rule Services

* Is already connected to OpenL Studio.
* Allows all **CORS requests**, which makes it easier for developers to integrate and test rules from other web applications.

### Network Access

* The Demo answers only to the computer it runs on, at `http://localhost:8080/`. Another computer, or the host of a
  virtual machine that runs the Demo, cannot open it.
* The reason is that the Demo needs no sign-in: whoever reaches it works in OpenL Studio as an administrator and
  deploys to OpenL Rule Services.
* To open it to other computers, see [Open the Demo to Other Computers](#6-optional-open-the-demo-to-other-computers).

---

## 4. Launching the Demo Application

To start the application, navigate into the unzipped Demo folder and run the startup file for your operating system.

### On Windows

Find the **`start.cmd`** file and double-click it.

### On MacOS & Linux

Find the **`start`** file and double-click it.

Or open your terminal, navigate into the unzipped Demo folder, and run the following command:

```bash
bash start
```

*(Note: On some systems, you may need to grant execute permissions to the file first with the command `chmod +x start`)*

---

## 5. Optional: Use a Shared Folder for Your Projects

By default, all your projects and settings are saved inside the `openl-demo/` folder within the main Demo package. To preserve your work when you upgrade to a new version of the Demo, you can configure it to use a permanent, external folder.

> [!Note]
> When using this external folder mode, the initial set of **Examples and Tutorials** will not be created automatically. This mode is best for users who want to manage their own projects.

---

### Simple Method: The `OpenL_Home` Folder

The easiest way to enable this feature is to create a specific folder on your Desktop. The Demo will automatically detect and use it.

1.  Navigate to your system's Desktop.
2.  Create a new folder named exactly **`OpenL_Home`**.

*For terminal users on MacOS, Linux or Windows, you can run this command:*

```bash
mkdir "$HOME/Desktop/OpenL_Home"
```

The next time you launch the Demo, it will use this new folder to store all your data.

---

### Advanced Method: Using an Environment Variable

For advanced users who want to specify a custom folder location (e.g., on a different drive), you can define an `OPENL_HOME` environment variable.

1.  Choose or create a folder at any location on your computer.
2.  Create a system environment variable named **`OPENL_HOME`**.
3.  Set the value of this variable to the full path of your chosen folder.

**Important:** The folder you specify **must exist** before you launch the Demo, and the application must have permission to write files into it.

---

### Learn More

For more advanced topics, such as deploying OpenL Tablets to your own application server, please see the official documentation:

* [OpenL Tablets Installation Guide > Deploying OpenL Studio](../../installation-guide/quick-start.md#3-deploy-openl-studio)

## 6. Optional: Open the Demo to Other Computers

By default, the Demo listens on the address `127.0.0.1`, so only the computer it runs on reaches it. The
`OPENL_DEMO_HOST` environment variable sets another address to listen on. The value `0.0.0.0` stands for every network
interface of the computer.

On macOS and Linux:

```bash
OPENL_DEMO_HOST=0.0.0.0 bash start
```

On Windows, in the Command Prompt:

```
set OPENL_DEMO_HOST=0.0.0.0
start.cmd
```

The Demo is then open at `http://<address of the computer>:8080/`, and the startup script prints a warning.

> [!Note]
> Do this only in a network you trust. Anyone who reaches the Demo works in OpenL Studio as an administrator, connects
> to its MCP server and deploys projects to OpenL Rule Services, all without a sign-in.

---

## 7. Accessing the Welcome Page

After launching, your default web browser should automatically open the welcome page. If it doesn't, you can manually navigate to this address:

`http://localhost:8080/`

From the welcome page, you can access the **OpenL Studio**, the **Rule Services** and the **Rule Services Demo Client**.

![OpenL Tablets Demo welcome page](demo_welcome.png)

*OpenL Tablets Demo welcome page*

The following sections provide more details on Demo package work:

-   [OpenL Studio in a Demo Package](#openl-studio-in-a-demo-package)
-   [OpenL Rule Services in a Demo Project](#openl-rule-services-in-a-demo-project)
-   [OpenL Rule Services Demo Client in a Demo Package](#openl-rule-services-demo-client-in-a-demo-package)

### OpenL Studio in a Demo Package

OpenL Studio is pre-configured in single-user mode. A user is automatically signed in and sees the welcome start page.

The following topics are included:

-   [Rules Editor](#rules-editor)
-   [Projects Page](#projects-page)

#### Rules Editor

Several examples and tutorials are already in the **No Changes** status, therefore available in **Rules Editor** by default. For more information on how to manage rules in Rules Editor, see [OpenL Studio Guide > Using Rules Editor](../../openl-studio/rules-editor.md#using-rules-editor).

![Projects in Rules Editor available for editing](demo_studio_editor.png)

*Projects in Rules Editor available for editing*

#### Projects Page

Users can work with projects loaded in Repository in the Demo package and create their own new projects on the **Projects** page. For more information on how to manage projects in Repository, see [OpenL Studio Guide > Using the Projects Page](../../openl-studio/repository-editor.md#using-the-projects-page).

The “Example 3 – Auto Policy Calculation” project is already deployed and can be used in two ways: directly via OpenL Tablets Rule Services, as described in [OpenL Tablets Rule Services in a Demo Project](#openl-rule-services-in-a-demo-project), or through the Rule Services Demo Client, as described in [OpenL Tablets Rule Services Demo Client in a Demo Package](#openl-rule-services-demo-client-in-a-demo-package).

OpenL Studio is pre-configured in single-user mode, so all projects in the Repository are created and modified by the single user, who is named after the account of the operating system that runs the Demo.

![The whole list of rules projects in Repository of the Demo package](demo_studio_projects.png)

*The whole list of rules projects in Repository of the Demo package*

### OpenL Rule Services in a Demo Project

By default, a project from the “Example 3 – Auto Policy Calculation” template is deployed to Deployment Repository by OpenL Studio on the first launch.

The [OpenL Tablets Rule Services Demo Client](#openl-rule-services-demo-client-in-a-demo-package) demonstrates three methods of this project — `DriverRisk`, `DriverAgeType`, and `AccidentPremium` — which are wired into the client page.

![OpenL Rule Services main page and the project deployed on it](demo_ruleservices_ui.png)

*OpenL Rule Services main page and the project deployed on it*

The demo does not restrict any deployments of other projects nor has any other limitations so the users can deploy their own projects in Demo setup. If a user deploys anything else, a full list of deployed projects appears on this page including user’s projects.

**Swagger UI** is a third-party tool used for testing services. For more information on Swagger UI and its usage in OpenL, see [OpenL Tablets Rule Services Usage and Customization Guide > Appendix D: OpenAPI Support](../../rule-services/appendices/openapi-support.md#appendix-d-openapi-support).

### OpenL Rule Services Demo Client in a Demo Package

OpenL Rule Services Demo Client application is an application specially created to demonstrate usage of OpenL Tablets rules via OpenL Tablets Rule Services. OpenL Tablets Rule Services Demo Client is a simple web page that must be used to check that rules are easily accessible from other applications via web services.

**Note:**  OpenL Rule Services Demo Client invokes only several methods of a particular predeployed “Example 3 – Auto Policy Calculation” project. It means that other projects deployed by a user cannot be used from within the OpenL Tablets Rule Services Demo Client application.

OpenL Rule Services Demo Client application allows to define a driver type by age and gender, get premium per accident, or determine how risky a driver is according to business rules specified in the “Example 3 – Auto Policy Calculation” project.

![Executing DriverAgeType rule and getting results via OpenL Rule Services Demo Client](demo_client_ui.png)

*Executing DriverAgeType rule and getting results via OpenL Rule Services Demo Client*

A user can change the values of input parameters in the fields and click the **Execute** button. The corresponding result is displayed below the list of rules to call.

In OpenL Rule Services Demo Client application, a simple HTTP client is used. It is an example of how to create a simple client with zero dependencies.

## Using the Demo as a Deployment Blueprint

The **OpenL Demo** package is more than just a trial version; it’s a practical template for a common real-world setup. You can use its configuration as a guide for deploying OpenL Tablets in your own environment.

---

### A Typical Deployment Pattern

A standard setup for using OpenL Tablets involves two main steps:

1.  **Deploy Components**: Install **OpenL Studio**, **OpenL Rule Services**, and **Database** on a server.
2.  **Configure the Connection**: Set up both **OpenL Studio** and **OpenL Rule Services** to use the same **`deployment`** repository.

The most critical step is ensuring the **`deployment` repository** is configured identically in both applications. You can inspect the configuration files inside the Demo package as a working example of how to do this correctly.

```
OpenL Tablets Documentation is licensed under a Creative Commons Attribution 4.0 International License.
```
