# ===================================================================================
# OpenL Tablets & Jetty Runner Script for Windows
#
# This script automates the download, setup, and execution of OpenL Tablets
# OpenL Studio and RuleServices on an embedded Jetty server.
#
# Usage:
#   Double-click the 'start.cmd' file.
#
# The DEMO needs no sign-in, so it answers to this computer only. To open it to the
# network, set the address to listen on, 0.0.0.0 for every network interface:
#   set OPENL_DEMO_HOST=0.0.0.0
#   start.cmd
#
# Compatibility:
# - Windows 10/11
# - Architectures (x86_64/amd64, arm64)
# ===================================================================================

# Stop script on any error, similar to 'set -e'
$ErrorActionPreference = 'Stop'

[System.Net.WebRequest]::DefaultWebProxy.Credentials = [System.Net.CredentialCache]::DefaultNetworkCredentials

# --- 1. SETTINGS ---
# Define the required versions for your environment.
# -----------------------------------------------------------------------------------
$SKIP_OS_JAVA = $false # To ignore system Java and use a local JRE
$MAVEN_URL = "https://repo1.maven.org/maven2"
$RELEASES_URL = "https://github.com/openl-tablets/openl-tablets/releases/download"

# JETTY_VERSION, NODE_VERSION, POSTGRES_VERSION, ORACLE_VERSION and MSSQL_VERSION must match the matching root pom.xml
# properties. Enforced by `./mvnw validate -N`.
$JAVA_MAJOR_VERSION = "25"
$JETTY_VERSION = "12.1.16"
# Node.js runs the MCP server built into OpenL Studio
$NODE_VERSION = "v24.21.0"

# JDBC Driver Versions
$POSTGRES_VERSION = "42.7.15"
$ORACLE_VERSION = "23.26.4.0.0"
$MSSQL_VERSION = "13.6.3.jre11"


# --- SCRIPT INTERNAL VARIABLES ---
# -----------------------------------------------------------------------------------
$SCRIPT_DIR = $PSScriptRoot
Set-Location $SCRIPT_DIR
$JETTY_HOME = Join-Path $SCRIPT_DIR "jetty-home"
$JETTY_DOWNLOAD_URL = "$MAVEN_URL/org/eclipse/jetty/jetty-home/$JETTY_VERSION/jetty-home-$JETTY_VERSION.tar.gz"
$WEBAPPS_DIR = Join-Path $SCRIPT_DIR "webapps"
$JAVA_CMD = $null # This will be set by the find_or_download_java function
$NODE_CMD = $null # This will be set by the Find-OrDownloadNode function

# --- READ OPENL VERSION FROM FILE ---
# -----------------------------------------------------------------------------------
$VersionFile = Join-Path $SCRIPT_DIR "openl.version"
if (Test-Path $VersionFile) {
    $OPENL_VERSION = (Get-Content -Path $VersionFile -Raw).Trim()
    Write-Host "INFO: Using OpenL version '$OPENL_VERSION' from file." -ForegroundColor Green
} else {
    $OPENL_VERSION = "SNAPSHOT"
}

# --- 2. DETERMINE AVAILABLE RAM and SET _JAVA_MEMORY ---
# Calculates 80% of total system RAM for the JVM heap space.
# -----------------------------------------------------------------------------------
Write-Host "INFO: Determining available RAM..." -ForegroundColor Green
try {
    $osInfo = Get-CimInstance -ClassName Win32_OperatingSystem
    $TotalRamMB = [math]::Round(($osInfo.TotalVisibleMemorySize / 1024))
    $XmxMB = [math]::Round($TotalRamMB * 0.8)
} catch {
    Write-Host "ERROR: Could not determine total RAM. Defaulting to 2GB." -ForegroundColor Yellow
    $TotalRamMB = "Unknown"
    $XmxMB = 2048
}

Write-Host "INFO: Setting JVM Max Heap Size (-Xmx) to $($XmxMB)M." -ForegroundColor Green
$_JAVA_MEMORY = "-Xmx${XmxMB}m"


# --- 3. FIND OR DOWNLOAD JAVA ---
# Checks for a suitable Java version and downloads a JRE if necessary.
# -----------------------------------------------------------------------------------
function Find-OrDownloadJava {
    param($requiredVersion)

    Write-Host "INFO: Checking for a valid Java installation..." -ForegroundColor Green
    $localJavaDir = Join-Path $SCRIPT_DIR "jre"

    # Function to check the version of a given java executable
    function Test-JavaVersion {
        param($javaPath)
        try {
            $versionOutput = & $javaPath --version
            $versionString = $versionOutput | Select-String -Pattern ' (\d+)'
            $majorVersion = $versionString.Matches.Groups[1].Value

            if ($majorVersion -ge $requiredVersion) {
                Write-Host "INFO: Found suitable Java version $majorVersion at $javaPath." -ForegroundColor Green
                $script:JAVA_CMD = $javaPath
                return $true
            } else {
                Write-Host "INFO: Java at $javaPath is version $majorVersion, which is less than required $requiredVersion." -ForegroundColor Yellow
                return $false
            }
        } catch {
            return $false
        }
    }

    # 1. Check for a previously downloaded JRE
    if (Test-Path $localJavaDir) {
        $downloadedJavaPath = Get-ChildItem -Path $localJavaDir -Filter "java.exe" -Recurse | Select-Object -First 1
        if ($downloadedJavaPath -and (Test-JavaVersion $downloadedJavaPath.FullName)) {
            return
        } else {
            Write-Host "INFO: Previously downloaded JRE is not suitable. Removing it." -ForegroundColor Yellow
            Remove-Item -Path $localJavaDir -Recurse -Force
        }
    }

    # 2. Check system's default Java, unless skipped
    if (-not $SKIP_OS_JAVA) {
        $systemJava = Get-Command java -ErrorAction SilentlyContinue
        if ($systemJava -and (Test-JavaVersion $systemJava.Source)) {
            return
        } else {
            Write-Host "INFO: No suitable Java found in system PATH." -ForegroundColor Cyan
        }
    }

    # 3. Download a new JRE
    Write-Host "INFO: No suitable Java found. Downloading OpenJRE $requiredVersion..." -ForegroundColor Green
    $osName = "windows"
    $arch = ($env:PROCESSOR_ARCHITECTURE).ToLower()
    $osArch = ""
    switch ($arch) {
        "amd64" { $osArch = "x64" }
        "arm64" { $osArch = "aarch64" }
        default { throw "ERROR: Unsupported Windows architecture: $arch" }
    }

    $jreUrl = "https://api.adoptium.net/v3/binary/latest/$requiredVersion/ga/$osName/$osArch/jre/hotspot/normal/eclipse"
    $jreZipPath = Join-Path $SCRIPT_DIR "openjre.zip"

    Write-Host "INFO: Downloading from $jreUrl" -ForegroundColor Cyan
    Invoke-WebRequest -Uri $jreUrl -OutFile $jreZipPath -UseBasicParsing

    Write-Host "INFO: Unpacking Java..." -ForegroundColor Green
    $tempExtractDir = Join-Path $SCRIPT_DIR "jre_temp_extract"
    Expand-Archive -Path $jreZipPath -DestinationPath $tempExtractDir -Force
    # Move contents from the single sub-directory to the target jre directory
    $jreSubDir = Get-ChildItem -Path $tempExtractDir | Select-Object -First 1
    Move-Item -Path ($jreSubDir.FullName) -Destination $localJavaDir -Force
    Remove-Item $tempExtractDir -Recurse -Force
    Remove-Item $jreZipPath

    $script:JAVA_CMD = Get-ChildItem -Path $localJavaDir -Filter "java.exe" -Recurse | Select-Object -First 1 | ForEach-Object { $_.FullName }
    if (-not $script:JAVA_CMD) {
        throw "ERROR: Failed to find Java executable after download."
    }
    Write-Host "INFO: Java successfully downloaded and configured." -ForegroundColor Green
}

Find-OrDownloadJava $JAVA_MAJOR_VERSION

# --- 3a. FIND OR DOWNLOAD NODE.JS ---
# OpenL Studio runs its MCP server with Node.js. Without it OpenL Studio runs without the MCP server.
# -----------------------------------------------------------------------------------
function Find-OrDownloadNode {
    $requiredMajor = [int]($NODE_VERSION.TrimStart('v').Split('.')[0])
    $localNodeDir = Join-Path $SCRIPT_DIR "node"

    # Accepts a node executable of the required major version or a later one
    function Test-NodeVersion {
        param($nodePath)
        if (-not $nodePath -or -not (Test-Path $nodePath)) { return $false }
        try {
            $majorVersion = [int]((& $nodePath --version).TrimStart('v').Split('.')[0])
        } catch {
            return $false
        }
        if ($majorVersion -ge $requiredMajor) {
            Write-Host "INFO: Found suitable Node.js version $majorVersion at $nodePath." -ForegroundColor Green
            $script:NODE_CMD = $nodePath
            return $true
        }
        return $false
    }

    if (Test-NodeVersion (Join-Path $localNodeDir "node.exe")) { return }
    $systemNode = Get-Command node -ErrorAction SilentlyContinue
    if ($systemNode -and (Test-NodeVersion $systemNode.Source)) { return }

    $arch = ($env:PROCESSOR_ARCHITECTURE).ToLower()
    switch ($arch) {
        "amd64" { $nodeArch = "x64" }
        "arm64" { $nodeArch = "arm64" }
        default {
            Write-Host "WARN: No Node.js for $arch. OpenL Studio runs without its MCP server." -ForegroundColor Yellow
            return
        }
    }
    $nodePackage = "node-$NODE_VERSION-win-$nodeArch"
    $nodeZipPath = Join-Path $SCRIPT_DIR "node.zip"
    Write-Host "INFO: No suitable Node.js found. Downloading Node.js $NODE_VERSION..." -ForegroundColor Green
    # A failed download stops only the MCP server, not the DEMO
    try {
        Invoke-WebRequest -Uri "https://nodejs.org/dist/$NODE_VERSION/$nodePackage.zip" -OutFile $nodeZipPath -UseBasicParsing
        if (Test-Path $localNodeDir) { Remove-Item -Path $localNodeDir -Recurse -Force }
        $tempExtractDir = Join-Path $SCRIPT_DIR "node_temp_extract"
        Expand-Archive -Path $nodeZipPath -DestinationPath $tempExtractDir -Force
        Move-Item -Path (Join-Path $tempExtractDir $nodePackage) -Destination $localNodeDir -Force
        Remove-Item $tempExtractDir -Recurse -Force
        Test-NodeVersion (Join-Path $localNodeDir "node.exe") | Out-Null
    } catch {
        Write-Host "WARN: Failed to download Node.js: $_" -ForegroundColor Yellow
    } finally {
        if (Test-Path $nodeZipPath) { Remove-Item $nodeZipPath }
    }
    if (-not $script:NODE_CMD) {
        Write-Host "WARN: Node.js is not available. OpenL Studio runs without its MCP server." -ForegroundColor Yellow
    }
}

Find-OrDownloadNode


# --- 4. DOWNLOAD AND UNPACK JETTY ---
# Note: This requires tar.exe, which is included in modern Windows 10/11.
# -----------------------------------------------------------------------------------
if (-not (Test-Path $JETTY_HOME)) {
    Write-Host "INFO: Jetty not found. Downloading Jetty $JETTY_VERSION..." -ForegroundColor Green
    if (Test-Path "$SCRIPT_DIR/jetty-home*") { Remove-Item "$SCRIPT_DIR/jetty-home*" -Recurse -Force }
    $jettyTarPath = Join-Path $SCRIPT_DIR "jetty.tar.gz"
    Invoke-WebRequest -Uri $JETTY_DOWNLOAD_URL -OutFile $jettyTarPath -UseBasicParsing

    Write-Host "INFO: Unpacking Jetty..." -ForegroundColor Green
    tar -xzf $jettyTarPath -C $SCRIPT_DIR
    Remove-Item $jettyTarPath
    $extractedDir = Get-ChildItem -Path $SCRIPT_DIR -Directory -Filter "jetty-home-*" | Select-Object -First 1
    Rename-Item -Path $extractedDir.FullName -NewName "jetty-home"
    Write-Host "INFO: Jetty successfully installed at $JETTY_HOME" -ForegroundColor Green
} else {
    Write-Host "INFO: Jetty installation found at $JETTY_HOME." -ForegroundColor Cyan
}


# --- 5. DOWNLOAD JDBC DRIVERS ---
# -----------------------------------------------------------------------------------
function Download-Driver {
    param($downloadUrl)
    $driverJarName = [System.IO.Path]::GetFileName($downloadUrl)
    $targetDir = Join-Path $JETTY_HOME "lib/ext"
    $targetFile = Join-Path $targetDir $driverJarName

    New-Item -ItemType Directory -Path $targetDir -Force | Out-Null

    if (-not (Test-Path $targetFile)) {
        Write-Host "INFO: Downloading $driverJarName..." -ForegroundColor Green
        try {
            Invoke-WebRequest -Uri $downloadUrl -OutFile $targetFile -UseBasicParsing
            Write-Host "INFO: $driverJarName downloaded." -ForegroundColor Green
        } catch {
            Write-Host "ERROR: Failed to download $driverJarName." -ForegroundColor Red
            if (Test-Path $targetFile) { Remove-Item $targetFile }
            exit 1
        }
    } else {
        Write-Host "INFO: $driverJarName already present." -ForegroundColor Cyan
    }
}

Write-Host "INFO: Checking for JDBC drivers..." -ForegroundColor Green
Download-Driver "$MAVEN_URL/org/postgresql/postgresql/$POSTGRES_VERSION/postgresql-$POSTGRES_VERSION.jar"
Download-Driver "$MAVEN_URL/com/oracle/database/jdbc/ojdbc11/$ORACLE_VERSION/ojdbc11-$ORACLE_VERSION.jar"
Download-Driver "$MAVEN_URL/com/microsoft/sqlserver/mssql-jdbc/$MSSQL_VERSION/mssql-jdbc-$MSSQL_VERSION.jar"


# --- 6. DOWNLOAD OPENL .WAR FILES ---
# -----------------------------------------------------------------------------------
function Download-War {
    param($componentName, $downloadUrl)
    $targetWar = Join-Path $WEBAPPS_DIR "$componentName.war"

    # Check if the .war file already exists
    if (-not (Test-Path -Path $targetWar -PathType Leaf)) {
        Write-Host "INFO: Downloading '$componentName'..." -ForegroundColor Green
        try {
            Invoke-WebRequest -Uri $downloadUrl -OutFile $targetWar -UseBasicParsing
            Write-Host "INFO: '$componentName' has been successfully downloaded." -ForegroundColor Green
        } catch {
            Write-Host "ERROR: Failed to download '$componentName'." -ForegroundColor Red
            # Clean up any partial file if an error occurs
            if (Test-Path $targetWar) { Remove-Item -Path $targetWar -Force }
            throw
        }
    } else {
        Write-Host "INFO: '$componentName' already exists, skipping download." -ForegroundColor Cyan
    }
}

New-Item -ItemType Directory -Path $WEBAPPS_DIR -Force | Out-Null

if ($OPENL_VERSION -eq "SNAPSHOT") {
    Write-Host "INFO: SNAPSHOT version detected. Creating Jetty context XML files pointing to local build outputs." -ForegroundColor Green

@'
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE Configure PUBLIC "-//Jetty//Configure//EN" "http://www.eclipse.org/jetty/configure_10_0.dtd">
<Configure class="org.eclipse.jetty.ee10.webapp.WebAppContext">
    <Set name="war">../STUDIO/studio-backend/target/webapp</Set>
</Configure>
'@ | Set-Content (Join-Path $WEBAPPS_DIR "webstudio.xml")

@'
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE Configure PUBLIC "-//Jetty//Configure//EN" "http://www.eclipse.org/jetty/configure_10_0.dtd">
<Configure class="org.eclipse.jetty.ee10.webapp.WebAppContext">
    <Set name="war">../WSFrontend/org.openl.rules.ruleservice.ws/target/webapp</Set>
</Configure>
'@ | Set-Content (Join-Path $WEBAPPS_DIR "webservice.xml")

} else {
    Download-War "webstudio" "$RELEASES_URL/$OPENL_VERSION/openl-studio.war"
    Download-War "webservice" "$RELEASES_URL/$OPENL_VERSION/ruleservices.war"
}

# Init Default repository
$OPENL_HOME = $env:OPENL_HOME
if (-not $OPENL_HOME) {
    Write-Host "INFO: OPENL_HOME environment variable has not been defined." -ForegroundColor Cyan
    $desktopOpenLHome = Join-Path $HOME "Desktop\OpenL_Home"
    if (Test-Path $desktopOpenLHome) {
        Write-Host "INFO: OpenL_Home folder has been found on the Desktop. Going to use it." -ForegroundColor Green
        $OPENL_HOME = $desktopOpenLHome
    } else {
        Write-Host "INFO: OpenL_Home folder has not been found on the Desktop. Going to use internal openl-demo folder." -ForegroundColor Green
        $OPENL_HOME = Join-Path $SCRIPT_DIR "openl-demo"
        if ((Test-Path $OPENL_HOME) -and (Get-ChildItem -Path $OPENL_HOME)) {
            Write-Host "INFO: Skip initialization. The openl-demo folder is not empty" -ForegroundColor Cyan
        } else {
            Write-Host "INFO: Initializing the openl-demo folder for demo purposes." -ForegroundColor Green
            New-Item -ItemType Directory -Path $OPENL_HOME -Force | Out-Null
            Set-Content -Path (Join-Path $OPENL_HOME "webstudio.properties") -Value ".version=LATEST`ndemo.init=true"
        }
    }
}

# The address Jetty listens on: this computer only, unless OPENL_DEMO_HOST names another one
$OPENL_DEMO_HOST = if ($env:OPENL_DEMO_HOST) { $env:OPENL_DEMO_HOST } else { "127.0.0.1" }

# --- 7. RUN JETTY SERVER ---
# -----------------------------------------------------------------------------------
Write-Host "============================================================" -ForegroundColor Magenta
Write-Host "Starting Jetty Server for OpenL Tablets..."
Write-Host "  Java Command: $JAVA_CMD"
Write-Host "    Jetty Home: $JETTY_HOME"
Write-Host "    OpenL Home: $OPENL_HOME"
Write-Host "   Webapps Dir: $WEBAPPS_DIR"
Write-Host "   Listen Host: $OPENL_DEMO_HOST"
Write-Host "  Total Memory: $TotalRamMB MB"
Write-Host "   Memory Opts: $_JAVA_MEMORY"
if ($env:JAVA_OPTS) {
    Write-Host "    Java  Opts: $env:JAVA_OPTS"
}
Write-Host "============================================================" -ForegroundColor Magenta
if ($OPENL_DEMO_HOST -notmatch '^(127(\.\d{1,3}){3}|localhost|\[?::1\]?)$') {
    Write-Host ("WARN: OPENL_DEMO_HOST opens the DEMO to the network: anyone who reaches ${OPENL_DEMO_HOST}:8080 " +
        "works in OpenL Studio as an administrator and deploys to OpenL Rule Services without a sign-in.") `
        -ForegroundColor Yellow
}
Write-Host " Access OpenL Studio at: `e[94m http://localhost:8080/webstudio `e[0m"
Write-Host "Access Rule Services at: `e[94m http://localhost:8080/webservice `e[0m"
if ($NODE_CMD) {
    Write-Host " Connect MCP clients to: `e[94m http://localhost:8080/webstudio/mcp `e[0m"
}
& $JAVA_CMD -version
Write-Host "Press Ctrl+C in this window to stop the server."

$Host.UI.RawUI.WindowTitle = "OpenL DEMO"
# Open the default browser
Start-Process "http://localhost:8080/"

# Execute the Java process
$javaArgs = @(
    "-Dopenl.home=$OPENL_HOME",
    "-Dorg.eclipse.jetty.server.Request.maxFormContentSize=-1",
    "-Dorg.eclipse.jetty.server.Request.maxFormKeys=10000",
    "-Djetty.httpConfig.requestHeaderSize=32768",
    "-Djetty.httpConfig.responseHeaderSize=32768",
    $(if ($NODE_CMD) { "-Dmcp.node=$NODE_CMD" } else { @() }),
    $_JAVA_MEMORY.Split(' '),
    $(if ($env:JAVA_OPTS) { $env:JAVA_OPTS.Split(' ') } else { @() }),
    "-Djetty.home=$JETTY_HOME",
    "-Djetty.base=$JETTY_HOME",
    "-Djetty.deploy.webappsDir=$WEBAPPS_DIR",
    "-Djetty.http.host=$OPENL_DEMO_HOST",
    "-Djava.io.tmpdir=$env:TEMP",
    "-jar",
    (Join-Path $JETTY_HOME "start.jar"),
    "--module=http,ext,ee10-deploy,ee10-websocket-jakarta"
)

& $JAVA_CMD $javaArgs
