; =============================================================================
; RestaurantPOS  —  Inno Setup 6 installer script
; =============================================================================
;
; HOW TO BUILD THE INSTALLER
; ──────────────────────────
; On Windows (recommended):
;   build-installer.bat                    ← builds JAR + jpackage + Setup.exe
;
; On Linux (cross-build the app-image, then copy to Windows for ISCC):
;   ./build-exe.sh                         ← builds JAR + jpackage app-image
;   (copy project to Windows)
;   ISCC.exe RestaurantPOS.iss             ← on Windows
;
; Direct compile on Windows once app-image exists:
;   ISCC.exe RestaurantPOS.iss
;
; PREREQUISITES
; ─────────────
;   • Inno Setup 6.3+  https://jrsoftware.org/isinfo.php
;   • The jpackage app-image must exist at MyAppSourceDir BEFORE running ISCC.
;     build-installer.bat / build-exe.sh creates it automatically.
; =============================================================================

; ── Preprocessor defines ─────────────────────────────────────────────────────
#define MyAppName        "Restaurant POS"
#define MyAppVersion     "2.0.0"
#define MyAppPublisher   "OnpointSoft Solutions"
#define MyAppURL         "https://pos.mobilemealscenter.co.ke"
#define MyAppExeName     "RestaurantPOS.exe"
#define MyAppSourceDir   "target\package-image\RestaurantPOS"
#define MyDataDirName    "Restaurant POS"
#define MyRegKey         "Software\OnpointSoft\Restaurant POS"
#define MyAppId          "{A3F82C91-5E4D-4B7F-9D6E-2C1047B83AF5}"

; ── Build-time guards ─────────────────────────────────────────────────────────
; These three checks abort ISCC immediately if the jpackage image is missing
; or incomplete, giving a clear error instead of a broken installer.

#if !FileExists(MyAppSourceDir + "\.restaurant-pos-build")
  #error "Restaurant POS app-image is missing or stale. Run build-installer.bat (Windows) or ./build-exe.sh (Linux) before running ISCC."
#endif

#if !FileExists(MyAppSourceDir + "\" + MyAppExeName)
  #error "RestaurantPOS.exe not found in the app-image. Run build-installer.bat first."
#endif

#if !FileExists(MyAppSourceDir + "\runtime\bin\java.exe")
  #error "Bundled Java runtime is missing from the app-image. Run build-installer.bat and ensure jpackage completes successfully."
#endif

; =============================================================================
; [Setup]
; =============================================================================
[Setup]
; AppId is the upgrade identity — never change this value.
AppId={#MyAppId}

AppName={#MyAppName}
AppVersion={#MyAppVersion}
AppVerName={#MyAppName} {#MyAppVersion}
AppPublisher={#MyAppPublisher}
AppPublisherURL={#MyAppURL}
AppSupportURL={#MyAppURL}
AppUpdatesURL={#MyAppURL}
AppCopyright=Copyright (C) 2024-2026 {#MyAppPublisher}

; Installation path
DefaultDirName={autopf}\{#MyAppName}
DefaultGroupName={#MyAppName}
DisableProgramGroupPage=yes

; Output
OutputDir=target\installer
OutputBaseFilename=RestaurantPOS-Setup-{#MyAppVersion}

; Compression
Compression=lzma2/max
SolidCompression=yes

; Wizard appearance
WizardStyle=modern
WizardResizable=yes
WizardImageFile=compiler:WizClassicImage-IS.bmp
WizardSmallImageFile=compiler:WizClassicSmallImage-IS.bmp

; Platform — 64-bit Windows 10+ (matches jpackage x64 image)
PrivilegesRequired=admin
ArchitecturesAllowed=x64
ArchitecturesInstallIn64BitMode=x64
MinVersion=10.0

; Branding — icon from the app-image (already embedded in RestaurantPOS.exe)
SetupIconFile=src\main\resources\BizFlowPOS.ico
UninstallDisplayIcon={app}\{#MyAppExeName}
UninstallDisplayName={#MyAppName} {#MyAppVersion}

; Close app before upgrading
CloseApplications=yes
CloseApplicationsFilter={#MyAppExeName}
RestartApplications=no
CreateUninstallRegKey=yes

; Version info embedded in the Setup.exe PE header
VersionInfoVersion={#MyAppVersion}.0
VersionInfoCompany={#MyAppPublisher}
VersionInfoDescription={#MyAppName} {#MyAppVersion} Installer
VersionInfoProductName={#MyAppName}
VersionInfoProductVersion={#MyAppVersion}
VersionInfoCopyright=Copyright (C) 2024-2026 {#MyAppPublisher}

; =============================================================================
; [Languages]
; =============================================================================
[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

; =============================================================================
; [CustomMessages]
; =============================================================================
[CustomMessages]
LaunchAfterInstall=Launch {#MyAppName} now
CreateDesktopIcon=Create a &desktop shortcut
LaunchAtStartup=Launch {#MyAppName} at Windows &startup

; =============================================================================
; [Messages]
; =============================================================================
[Messages]
WelcomeLabel1=Welcome to {#MyAppName} {#MyAppVersion} Setup
WelcomeLabel2=This wizard will install {#MyAppName} {#MyAppVersion} on your computer.%n%nRestaurant POS is self-contained — no separate Java installation is required.%n%nFeatures:%n  - Dine-In, Takeaway and Delivery order management%n  - Table / cover tracking per waiter%n  - Kitchen ticket printing to a dedicated kitchen printer%n  - Menu management with category tabs%n  - M-Pesa bridge payment support%n  - Daily P&&L, best-seller and tax reports%n  - Offline-first SQLite database with optional cloud sync%n%nClick Next to continue or Cancel to exit.
FinishedLabel=Setup has finished installing {#MyAppName}.%n%nClick Finish to close this wizard.

; =============================================================================
; [Tasks]
; =============================================================================
[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}";  GroupDescription: "Additional shortcuts:"; Flags: unchecked
Name: "startupicon"; Description: "{cm:LaunchAtStartup}";    GroupDescription: "Additional shortcuts:"; Flags: unchecked

; =============================================================================
; [Dirs]
; =============================================================================
[Dirs]
; Application directory — created by [Files], listed here for ACL only
Name: "{app}"; Permissions: users-modify

; Persistent data directories — NEVER deleted during upgrades
; These hold the database, backups, product images, receipts, logs and config
Name: "{commonappdata}\{#MyDataDirName}";            Permissions: users-modify
Name: "{commonappdata}\{#MyDataDirName}\database";   Permissions: users-modify
Name: "{commonappdata}\{#MyDataDirName}\backups";     Permissions: users-modify
Name: "{commonappdata}\{#MyDataDirName}\images";      Permissions: users-modify
Name: "{commonappdata}\{#MyDataDirName}\receipts";    Permissions: users-modify
Name: "{commonappdata}\{#MyDataDirName}\logs";        Permissions: users-modify
Name: "{commonappdata}\{#MyDataDirName}\licenses";    Permissions: users-modify
Name: "{commonappdata}\{#MyDataDirName}\config";      Permissions: users-modify

; =============================================================================
; [Files]
; =============================================================================
[Files]
; Install the complete jpackage app-image recursively.
; This includes:
;   RestaurantPOS.exe          ← the launcher
;   runtime\                   ← bundled JRE  (no Java needed on end-user PC)
;   app\BizFlowPOS.jar         ← fat-jar with all dependencies
;   app\*.jar                  ← any additional jars jpackage placed here
; ignoreversion allows upgrades to overwrite files without version checks.
Source: "{#MyAppSourceDir}\*"; \
    DestDir: "{app}"; \
    Excludes: ".restaurant-pos-build"; \
    Flags: ignoreversion recursesubdirs createallsubdirs

; =============================================================================
; [Registry]
; =============================================================================
[Registry]
; DataDir — written only on first install; user may relocate afterwards
Root: HKLM64; Subkey: "{#MyRegKey}"; \
    ValueType: string; ValueName: "DataDir"; \
    ValueData: "{commonappdata}\{#MyDataDirName}"; \
    Flags: createvalueifdoesntexist uninsdeletekey

; InstallDir — written only on first install
Root: HKLM64; Subkey: "{#MyRegKey}"; \
    ValueType: string; ValueName: "InstallDir"; \
    ValueData: "{app}"; \
    Flags: createvalueifdoesntexist

; Version — always overwritten so upgrades update the registry correctly
Root: HKLM64; Subkey: "{#MyRegKey}"; \
    ValueType: string; ValueName: "Version"; \
    ValueData: "{#MyAppVersion}"

; =============================================================================
; [Icons]
; =============================================================================
[Icons]
; Start Menu — always created
Name: "{autoprograms}\{#MyAppName}"; \
    Filename: "{app}\{#MyAppExeName}"; \
    WorkingDir: "{app}"; \
    IconFilename: "{app}\{#MyAppExeName}"; \
    Comment: "Launch {#MyAppName}"

; Desktop — optional (unchecked by default)
Name: "{autodesktop}\{#MyAppName}"; \
    Filename: "{app}\{#MyAppExeName}"; \
    WorkingDir: "{app}"; \
    IconFilename: "{app}\{#MyAppExeName}"; \
    Comment: "Launch {#MyAppName}"; \
    Tasks: desktopicon

; Windows Startup folder — optional (unchecked by default)
Name: "{userstartup}\{#MyAppName}"; \
    Filename: "{app}\{#MyAppExeName}"; \
    WorkingDir: "{app}"; \
    Tasks: startupicon

; =============================================================================
; [Run]
; =============================================================================
[Run]
; Offer to launch the app at the end of Setup
Filename: "{app}\{#MyAppExeName}"; \
    Description: "{cm:LaunchAfterInstall}"; \
    Flags: nowait postinstall skipifsilent

; =============================================================================
; [UninstallDelete]
; =============================================================================
[UninstallDelete]
; Remove the application directory on uninstall.
; ProgramData is intentionally NOT listed here — it is handled in [Code] below
; so the user gets a prompt and can choose to keep their data.
Type: filesandordirs; Name: "{app}"

; =============================================================================
; [Code]
; =============================================================================
[Code]

{ Preprocessor tokens expanded to Pascal const values.
  This prevents ISCC from misinterpreting #define tokens inside proc bodies. }
const
  APP_NAME      = '{#MyAppName}';
  APP_VERSION   = '{#MyAppVersion}';
  APP_REG_KEY   = '{#MyRegKey}';
  DATA_DIR_NAME = '{#MyDataDirName}';
  APP_EXE_NAME  = '{#MyAppExeName}';

{ ── KillRestaurantPOSProcess ─────────────────────────────────────────────────
  Force-terminates RestaurantPOS.exe before file replacement during upgrades.
  CloseApplications=yes already sends WM_CLOSE; this is the hard-stop fallback
  for cases where the window does not respond quickly enough. }
procedure KillAppProcess;
var
  RC: Integer;
begin
  Exec(ExpandConstant('{sys}\taskkill.exe'), '/F /IM ' + APP_EXE_NAME,
       '', SW_HIDE, ewWaitUntilTerminated, RC);
  Sleep(1200);
end;

{ ── CurStepChanged ───────────────────────────────────────────────────────────
  Kill any running RestaurantPOS process just before Inno Setup begins writing
  files (ssInstall step). Prevents "cannot replace locked file" on upgrades. }
procedure CurStepChanged(CurStep: TSetupStep);
begin
  if CurStep = ssInstall then
    KillAppProcess;
end;

{ ── InitializeWizard ─────────────────────────────────────────────────────────
  When the wizard opens, detect an existing installation and show a friendly
  upgrade notice so the user knows their data is safe. }
procedure InitializeWizard;
var
  PrevVersion: string;
begin
  if RegQueryStringValue(HKLM64, APP_REG_KEY, 'Version', PrevVersion) then
  begin
    if PrevVersion <> APP_VERSION then
      MsgBox(
        'An existing installation of ' + APP_NAME +
        ' (version ' + PrevVersion + ') was found.' + #13#10 +
        #13#10 +
        'This installer will upgrade it to version ' + APP_VERSION + '.' + #13#10 +
        #13#10 +
        'Your database, menu items, orders, receipts and settings' + #13#10 +
        'will NOT be affected by this upgrade.',
        mbInformation, MB_OK);
  end;
end;

{ ── CurUninstallStepChanged ──────────────────────────────────────────────────
  After all application files have been removed, offer to delete the data
  directory. Default button is No so data is preserved unless intentional. }
procedure CurUninstallStepChanged(CurUninstallStep: TUninstallStep);
var
  DataDir: string;
  Answer:  Integer;
begin
  if CurUninstallStep = usPostUninstall then
  begin
    DataDir := ExpandConstant('{commonappdata}\') + DATA_DIR_NAME;

    if DirExists(DataDir) then
    begin
      Answer := MsgBox(
        'Do you want to permanently delete your Restaurant POS data?' + #13#10 +
        #13#10 +
        DataDir + #13#10 +
        #13#10 +
        'This folder contains:' + #13#10 +
        '  - Database  (all orders, menu items, customers)' + #13#10 +
        '  - Backups' + #13#10 +
        '  - Product / menu images' + #13#10 +
        '  - Receipts (PDF)' + #13#10 +
        '  - Logs' + #13#10 +
        '  - Licenses' + #13#10 +
        '  - Configuration' + #13#10 +
        #13#10 +
        'Click Yes to delete everything permanently.' + #13#10 +
        'Click No to keep your data (recommended).',
        mbConfirmation, MB_YESNO or MB_DEFBUTTON2);

      if Answer = IDYES then
        DelTree(DataDir, True, True, True);
    end;
  end;
end;
