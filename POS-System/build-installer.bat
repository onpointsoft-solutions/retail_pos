@echo off
setlocal EnableExtensions EnableDelayedExpansion
cd /d "%~dp0"

:: ============================================================
::  BizFlow POS  —  Windows Installer Build Script
::  Produces: target\installer\BizFlowPOS-Setup-2.1.0.exe
::
::  RECOMMENDED: Do not run this directly with wine.
::  Instead use:  ./build-installer.sh --exe
::  That script handles Maven + jpackage natively on Linux,
::  then calls only ISCC.exe through Wine.
::
::  Direct Wine usage (if you insist):
::    set JAVA_HOME=Z:\usr\lib\jvm\java-21-openjdk-amd64
::    wine build-installer.bat
:: ============================================================

set "APP_NAME=BizFlowPOS"
set "APP_VERSION=2.1.0"
set "APP_MAIN_CLASS=com.retailpos.RetailPOS"
set "APP_VENDOR=BizFlow"
set "APP_DESCRIPTION=Professional retail point of sale, inventory and analytics"
set "APP_ICON=%CD%\src\main\resources\BizFlowPOS.ico"
set "JAVA_MODULES=java.base,java.desktop,java.logging,java.management,java.naming,java.net.http,java.sql,java.xml,jdk.crypto.ec,jdk.unsupported"
set "JAVA_OPTIONS=-Dfile.encoding=UTF-8 -Xms128m -Xmx512m"

set "INSTALLER_INPUT=%CD%\target\installer-input"
set "APP_IMAGE_ROOT=%CD%\target\package-image"
set "APP_IMAGE=%APP_IMAGE_ROOT%\%APP_NAME%"
set "INSTALLER_OUT=%CD%\target\installer"
set "EXPECTED_EXE=%INSTALLER_OUT%\BizFlowPOS-Setup-%APP_VERSION%.exe"

echo.
echo ============================================================
echo   BizFlow POS  ^|  Windows Installer Build  ^|  v%APP_VERSION%
echo ============================================================
echo.

:: ════════════════════════════════════════════════════════════
::  STEP 0 — Auto-locate JDK  (handles Wine + native Windows)
:: ════════════════════════════════════════════════════════════
echo [INFO]  Checking prerequisites...
echo [INFO]  Locating JDK...

set "JDK_BIN="

:: 1. Use JAVA_HOME if already set and valid
if defined JAVA_HOME (
    if exist "%JAVA_HOME%\bin\java.exe" (
        set "JDK_BIN=%JAVA_HOME%\bin"
        echo [ OK ]  Using JAVA_HOME: %JAVA_HOME%
        goto :jdk_found
    )
)

:: 2. java.exe already on PATH
where java >nul 2>&1
if not errorlevel 1 (
    for /f "delims=" %%P in ('where java 2^>nul') do (
        if not defined JDK_BIN (
            set "JDK_BIN=%%~dpP"
            set "JDK_BIN=!JDK_BIN:~0,-1!"
        )
    )
    if defined JDK_BIN goto :jdk_found
)

:: 2b. Well-known Linux JDK locations accessed via Wine Z: drive
for %%D in (
    "Z:\usr\lib\jvm\java-21-openjdk-amd64"
    "Z:\usr\lib\jvm\java-21-openjdk"
    "Z:\usr\lib\jvm\java-21"
    "Z:\usr\lib\jvm\java-17-openjdk-amd64"
    "Z:\usr\lib\jvm\java-17-openjdk"
    "Z:\usr\local\lib\jvm\java-21"
) do (
    if exist "%%~D\bin\java.exe" (
        if not defined JDK_BIN (
            set "JDK_BIN=%%~D\bin"
            set "JAVA_HOME=%%~D"
            echo [ OK ]  Found Linux JDK via Z: drive: %%~D
            goto :jdk_found
        )
    )
)

:: 3. Search common JDK install locations
::    Covers: Adoptium, Oracle, Microsoft, BellSoft, Amazon on native Windows
::    AND the Linux JDK visible via Wine Z: drive
for %%R in (
    "%ProgramFiles%"
    "%ProgramFiles(x86)%"
    "C:\Program Files"
    "C:\Program Files (x86)"
    "C:\Java"
    "C:\jdk"
    "Z:\usr\lib\jvm"
    "Z:\usr\local\lib\jvm"
    "Z:\opt\java"
    "Z:\opt\jdk"
) do (
    if exist %%R (
        for /d %%D in (%%R\Eclipse Adoptium\*  %%R\Java\*  %%R\Microsoft\*  %%R\BellSoft\*  %%R\Amazon Corretto\*  %%R\jdk*) do (
            if exist "%%D\bin\jpackage.exe" (
                if not defined JDK_BIN (
                    set "JDK_BIN=%%D\bin"
                    set "JAVA_HOME=%%D"
                    echo [ OK ]  Found JDK at: %%D
                    goto :jdk_found
                )
            )
        )
    )
)

:: 4. Still not found — print helpful message and exit
echo.
echo [FAIL]  JDK 17+ was not found.
echo.
echo         Tried PATH, JAVA_HOME, and common install directories.
echo.
echo         To fix, do ONE of the following:
echo.
echo         Option A — Set JAVA_HOME before running this script:
echo           set JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-21.0.3.9-hotspot
echo           build-installer.bat
echo.
echo         Option B — Add the JDK bin\ to your PATH:
echo           set PATH=C:\Program Files\Eclipse Adoptium\jdk-21.0.3.9-hotspot\bin;%%PATH%%
echo           build-installer.bat
echo.
echo         Option C — Download and install JDK 21 (Windows x64 MSI):
echo           https://adoptium.net/temurin/releases/
echo           Then re-run build-installer.bat.
echo.
echo         If running under Wine, install the Windows JDK MSI with:
echo           wine msiexec /i jdk-21_windows-x64_bin.msi
echo.
exit /b 1

:jdk_found
:: Add JDK bin to front of PATH so java.exe and jpackage.exe are found
set "PATH=%JDK_BIN%;%PATH%"

:: ── Verify java.exe ───────────────────────────────────────────────────────────
if not exist "%JDK_BIN%\java.exe" (
    echo [FAIL]  java.exe not found in: %JDK_BIN%
    exit /b 1
)

:: Read and validate Java version
set "JAVA_VER_RAW="
for /f "tokens=3 delims= " %%V in ('"%JDK_BIN%\java.exe" -version 2^>^&1 ^| findstr /i "version"') do (
    if not defined JAVA_VER_RAW set "JAVA_VER_RAW=%%V"
)
if not defined JAVA_VER_RAW (
    echo [FAIL]  Could not read Java version from: %JDK_BIN%\java.exe
    exit /b 1
)
set "JAVA_VER_RAW=%JAVA_VER_RAW:"=%"
for /f "tokens=1 delims=." %%M in ("%JAVA_VER_RAW%") do set "JAVA_MAJOR=%%M"
if !JAVA_MAJOR! LSS 17 (
    echo [FAIL]  JDK 17 or later is required. Detected Java %JAVA_VER_RAW%.
    echo         Please install JDK 21 from https://adoptium.net
    exit /b 1
)
echo [ OK ]  Java %JAVA_VER_RAW%

:: ── Verify jpackage.exe ───────────────────────────────────────────────────────
if not exist "%JDK_BIN%\jpackage.exe" (
    echo [FAIL]  jpackage.exe not found in: %JDK_BIN%
    echo         Make sure you installed the full JDK, not just the JRE.
    exit /b 1
)
for /f "tokens=*" %%V in ('"%JDK_BIN%\jpackage.exe" --version 2^>nul') do set "JPACKAGE_VER=%%V"
echo [ OK ]  jpackage %JPACKAGE_VER%

:: ── Verify Maven ──────────────────────────────────────────────────────────────
where mvn >nul 2>&1
if errorlevel 1 (
    if exist "mvnw.cmd" (
        echo [ OK ]  Maven wrapper ^(mvnw.cmd^) found
    ) else (
        echo [FAIL]  Maven ^(mvn^) was not found on PATH and no mvnw.cmd wrapper exists.
        echo         Install Maven 3.6+ or add it to PATH.
        exit /b 1
    )
) else (
    for /f "tokens=*" %%V in ('mvn --version 2^>nul ^| findstr /i "Apache Maven"') do (
        echo [ OK ]  %%V
        goto :maven_ok
    )
    :maven_ok
)

:: ════════════════════════════════════════════════════════════
::  STEP 1 — Maven build
:: ════════════════════════════════════════════════════════════
echo.
echo [1/3] Building fat-jar with Maven...

call "%~dp0build-java.bat"
if errorlevel 1 (
    echo [FAIL]  Maven build failed.
    exit /b 1
)

if not exist "target\BizFlowPOS.jar" (
    echo [FAIL]  target\BizFlowPOS.jar was not created by Maven.
    exit /b 1
)
echo [ OK ]  target\BizFlowPOS.jar

:: ════════════════════════════════════════════════════════════
::  STEP 2 — jpackage application image
:: ════════════════════════════════════════════════════════════
echo.
echo [2/3] Creating jpackage application image...

:: Clean previous build artifacts
if exist "%INSTALLER_INPUT%"  rmdir /s /q "%INSTALLER_INPUT%"
if exist "%APP_IMAGE_ROOT%"   rmdir /s /q "%APP_IMAGE_ROOT%"
if not exist "%INSTALLER_OUT%" mkdir "%INSTALLER_OUT%"
mkdir "%INSTALLER_INPUT%" || (
    echo [FAIL]  Cannot create directory: %INSTALLER_INPUT%
    exit /b 1
)

copy /y "target\BizFlowPOS.jar" "%INSTALLER_INPUT%\BizFlowPOS.jar" >nul || (
    echo [FAIL]  Cannot copy BizFlowPOS.jar to installer-input.
    exit /b 1
)

:: Icon argument
if not exist "%APP_ICON%" (
    echo [WARN]  Icon not found at: %APP_ICON%
    echo         Building without icon.
    set "ICON_ARG="
) else (
    set "ICON_ARG=--icon "%APP_ICON%""
)

"%JDK_BIN%\jpackage.exe" ^
  --type app-image ^
  --input        "%INSTALLER_INPUT%" ^
  --dest         "%APP_IMAGE_ROOT%" ^
  --name         "%APP_NAME%" ^
  --main-jar     "BizFlowPOS.jar" ^
  --main-class   "%APP_MAIN_CLASS%" ^
  --app-version  "%APP_VERSION%" ^
  --vendor       "%APP_VENDOR%" ^
  --description  "%APP_DESCRIPTION%" ^
  %ICON_ARG% ^
  --java-options "%JAVA_OPTIONS%" ^
  --add-modules  "%JAVA_MODULES%"

if errorlevel 1 (
    echo [FAIL]  jpackage failed. See output above.
    exit /b 1
)

:: Validate application image
if not exist "%APP_IMAGE%\BizFlowPOS.exe" (
    echo [FAIL]  BizFlowPOS.exe not found.
    echo         Expected: %APP_IMAGE%\BizFlowPOS.exe
    exit /b 1
)
echo [ OK ]  BizFlowPOS.exe

if not exist "%APP_IMAGE%\runtime\bin\java.exe" (
    echo.
    echo [FAIL]  Bundled Java runtime not found.
    echo         Expected: %APP_IMAGE%\runtime\bin\java.exe
    echo.
    echo         Make sure you used a full JDK, not a JRE-only install.
    exit /b 1
)
echo [ OK ]  Bundled Java runtime

:: Write build stamp (BizFlowPOS.iss checks for this at compile time)
> "%APP_IMAGE%\.bizflow-icon-build" echo Built by build-installer.bat %APP_VERSION%
echo [ OK ]  Build stamp written

:: ════════════════════════════════════════════════════════════
::  STEP 3 — Locate Inno Setup ISCC.exe
:: ════════════════════════════════════════════════════════════
echo.
echo [3/3] Locating Inno Setup 6 compiler...

set "ISCC="

:: 1. Explicit environment variable
if defined INNO_SETUP_COMPILER (
    if exist "%INNO_SETUP_COMPILER%" (
        set "ISCC=%INNO_SETUP_COMPILER%"
        goto :iscc_found
    )
)

:: 2. Default 32-bit Program Files
if exist "%ProgramFiles(x86)%\Inno Setup 6\ISCC.exe" (
    set "ISCC=%ProgramFiles(x86)%\Inno Setup 6\ISCC.exe"
    goto :iscc_found
)

:: 3. 64-bit Program Files
if exist "%ProgramFiles%\Inno Setup 6\ISCC.exe" (
    set "ISCC=%ProgramFiles%\Inno Setup 6\ISCC.exe"
    goto :iscc_found
)

:: 4. Fallback paths for Wine installs
for %%D in ("C:\Program Files (x86)\Inno Setup 6\ISCC.exe"  "C:\Program Files\Inno Setup 6\ISCC.exe") do (
    if exist %%D (
        set "ISCC=%%~D"
        goto :iscc_found
    )
)

:: 5. PATH
for /f "delims=" %%I in ('where ISCC.exe 2^>nul') do (
    if not defined ISCC set "ISCC=%%I"
)
if defined ISCC goto :iscc_found

echo.
echo [FAIL]  Inno Setup 6 ^(ISCC.exe^) was not found.
echo.
echo         Install from: https://jrsoftware.org/isinfo.php
echo.
echo         Or set INNO_SETUP_COMPILER before running:
echo           set INNO_SETUP_COMPILER=C:\Program Files (x86)\Inno Setup 6\ISCC.exe
echo.
echo         The app image is ready at: %APP_IMAGE%
echo         You may distribute it directly without the installer.
exit /b 1

:iscc_found
echo [ OK ]  Inno Setup: %ISCC%

:: ════════════════════════════════════════════════════════════
::  STEP 4 — Compile installer
:: ════════════════════════════════════════════════════════════
echo.
echo        Compiling BizFlowPOS.iss...
echo.

"%ISCC%" "%CD%\BizFlowPOS.iss"
if errorlevel 1 (
    echo.
    echo [FAIL]  Inno Setup compilation failed.
    echo         See ISCC output above for details.
    exit /b 1
)

if not exist "%EXPECTED_EXE%" (
    echo [FAIL]  Installer EXE not found: %EXPECTED_EXE%
    exit /b 1
)
echo [ OK ]  Inno Setup compilation successful

:: ════════════════════════════════════════════════════════════
::  DONE
:: ════════════════════════════════════════════════════════════
echo.
echo ============================================================
echo   Installer build complete!
echo ============================================================
echo.
echo   Output:
echo   %EXPECTED_EXE%
echo.
for %%F in ("%EXPECTED_EXE%") do (
    set /a "SIZE_MB=%%~zF / 1048576"
    echo   Size: !SIZE_MB! MB  ^(%%~zF bytes^)
)
echo.
exit /b 0
