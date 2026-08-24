; ============================================================
; BizFlow POS  —  Inno Setup 6 installer script
; ============================================================
; Build on Windows:  build-installer.bat
; Build on Linux:    ./build-installer.sh --exe
; Direct compile:    ISCC.exe BizFlowPOS.iss
;
; The jpackage image must exist at MyAppSourceDir BEFORE
; running ISCC.  build-installer.bat/sh creates it.
; ============================================================

#define MyAppName      "BizFlow POS"
#define MyAppVersion   "2.1.0"
#define MyAppPublisher "BizFlow"
#define MyAppURL       "https://mobilemealscenter.co.ke"
#define MyAppExeName   "BizFlowPOS.exe"
#define MyAppSourceDir "target\package-image\BizFlowPOS"
#define MyDataDirName  "BizFlow POS"
#define MyRegKey       "Software\BizFlow\BizFlow POS"

; ── Build-time guards ────────────────────────────────────────────────────────
; Fail immediately if the jpackage image is incomplete.
; These three files MUST exist before ISCC is invoked.

#if !FileExists(MyAppSourceDir + "\.bizflow-icon-build")
  #error "BizFlow POS application image is missing or stale. Run build-installer.bat (or build-installer.sh) before creating the Windows installer."
#endif

#if !FileExists(MyAppSourceDir + "\BizFlowPOS.exe")
  #error "BizFlowPOS.exe not found in the package image. Run build-installer.bat first."
#endif

#if !FileExists(MyAppSourceDir + "\runtime\bin\java.exe")
  #error "BizFlow POS bundled Java runtime is missing. Run build-installer.bat and make sure jpackage creates a complete application image with a bundled JRE."
#endif

; ── [Setup] ──────────────────────────────────────────────────────────────────
[Setup]
; AppId is the upgrade identity — never change it.
AppId={{4C6B2444-83D4-49F1-B053-390991436C6D}}

AppName={#MyAppName}
AppVersion={#MyAppVersion}
AppVerName={#MyAppName} {#MyAppVersion}
AppPublisher={#MyAppPublisher}
AppPublisherURL={#MyAppURL}
AppSupportURL={#MyAppURL}
AppUpdatesURL={#MyAppURL}
AppCopyright=Copyright (C) 2024-2026 {#MyAppPublisher}

; Default install path
DefaultDirName={autopf}\{#MyAppName}
DefaultGroupName={#MyAppName}
DisableProgramGroupPage=yes

; Output
OutputDir=target\installer
OutputBaseFilename=BizFlowPOS-Setup-{#MyAppVersion}

; Compression — LZMAUseSeparateProcess omitted (fails under Wine on Linux)
Compression=lzma2/max
SolidCompression=yes

; Wizard — Classic bitmaps are present in every Inno Setup 6 install
WizardStyle=modern
WizardResizable=yes
WizardImageFile=compiler:WizClassicImage-IS.bmp
WizardSmallImageFile=compiler:WizClassicSmallImage-IS.bmp

; Platform — 64-bit Windows 10+ only (matches jpackage x64 image)
PrivilegesRequired=admin
ArchitecturesAllowed=x64
ArchitecturesInstallIn64BitMode=x64
MinVersion=10.0

; Branding
SetupIconFile=src\main\resources\BizFlowPOS.ico
UninstallDisplayIcon={app}\{#MyAppExeName}
UninstallDisplayName={#MyAppName} {#MyAppVersion}

; Close BizFlowPOS.exe before replacing files so no file is locked.
CloseApplications=yes
CloseApplicationsFilter={#MyAppExeName}
RestartApplications=no
CreateUninstallRegKey=yes

; PE version info embedded in the setup .exe
VersionInfoVersion={#MyAppVersion}.0
VersionInfoCompany={#MyAppPublisher}
VersionInfoDescription={#MyAppName} {#MyAppVersion} Installer
VersionInfoProductName={#MyAppName}
VersionInfoProductVersion={#MyAppVersion}
VersionInfoCopyright=Copyright (C) 2024-2026 {#MyAppPublisher}

; ── [Languages] ──────────────────────────────────────────────────────────────
[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

; ── [CustomMessages] ─────────────────────────────────────────────────────────
[CustomMessages]
LaunchAfterInstall=Launch {#MyAppName} now
CreateDesktopIcon=Create a &desktop shortcut
LaunchAtStartup=Launch {#MyAppName} at Windows &startup

; ── [Messages] ───────────────────────────────────────────────────────────────
[Messages]
WelcomeLabel1=Welcome to {#MyAppName} {#MyAppVersion} Setup
WelcomeLabel2=This wizard will install {#MyAppName} {#MyAppVersion}.%n%nBizFlow POS is self-contained — no separate Java installation required.%n%nFeatures:%n  - Fast sales with M-Pesa bridge%n  - Real-time inventory and purchase orders%n  - P&L analytics and market basket analysis%n  - Multi-computer sync with offline support%n%nClick Next to continue or Cancel to exit.
FinishedLabel=Setup has finished installing {#MyAppName}.%n%nClick Finish to close this wizard.

; ── [Tasks] ──────────────────────────────────────────────────────────────────
[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}";  GroupDescription: "Additional shortcuts:"; Flags: unchecked
Name: "startupicon"; Description: "{cm:LaunchAtStartup}";    GroupDescription: "Additional shortcuts:"; Flags: unchecked

; ── [Dirs] ───────────────────────────────────────────────────────────────────
[Dirs]
; Application directory — created by [Files], listed here for ACL only.
Name: "{app}"; Permissions: users-modify

; Persistent data directory — never deleted during upgrades.
Name: "{commonappdata}\{#MyDataDirName}";             Permissions: users-modify
Name: "{commonappdata}\{#MyDataDirName}\database";    Permissions: users-modify
Name: "{commonappdata}\{#MyDataDirName}\backups";     Permissions: users-modify
Name: "{commonappdata}\{#MyDataDirName}\images";      Permissions: users-modify
Name: "{commonappdata}\{#MyDataDirName}\receipts";    Permissions: users-modify
Name: "{commonappdata}\{#MyDataDirName}\logs";        Permissions: users-modify
Name: "{commonappdata}\{#MyDataDirName}\licenses";    Permissions: users-modify
Name: "{commonappdata}\{#MyDataDirName}\config";      Permissions: users-modify

; ── [Files] ──────────────────────────────────────────────────────────────────
[Files]
; Install the complete jpackage image recursively.
; This includes BizFlowPOS.exe AND the bundled JRE under runtime\.
; ignoreversion allows upgrades to overwrite existing files cleanly.
Source: "{#MyAppSourceDir}\*"; \
    DestDir: "{app}"; \
    Excludes: ".bizflow-icon-build"; \
    Flags: ignoreversion recursesubdirs createallsubdirs

; ── [Registry] ───────────────────────────────────────────────────────────────
[Registry]
; DataDir — created on first install only; user may relocate it afterwards.
Root: HKLM64; Subkey: "{#MyRegKey}"; \
    ValueType: string; ValueName: "DataDir"; \
    ValueData: "{commonappdata}\{#MyDataDirName}"; \
    Flags: createvalueifdoesntexist uninsdeletekey

; InstallDir — created on first install only.
Root: HKLM64; Subkey: "{#MyRegKey}"; \
    ValueType: string; ValueName: "InstallDir"; \
    ValueData: "{app}"; \
    Flags: createvalueifdoesntexist

; Version — NO createvalueifdoesntexist flag so it is always overwritten.
; This ensures "2.0.0 -> 2.1.0" upgrades update the registry correctly.
Root: HKLM64; Subkey: "{#MyRegKey}"; \
    ValueType: string; ValueName: "Version"; \
    ValueData: "{#MyAppVersion}"

; ── [Icons] ──────────────────────────────────────────────────────────────────
[Icons]
; Start Menu — always created
Name: "{autoprograms}\{#MyAppName}"; \
    Filename: "{app}\{#MyAppExeName}"; \
    WorkingDir: "{app}"; \
    IconFilename: "{app}\{#MyAppExeName}"; \
    Comment: "Launch {#MyAppName}"

; Desktop — optional, unchecked by default
Name: "{autodesktop}\{#MyAppName}"; \
    Filename: "{app}\{#MyAppExeName}"; \
    WorkingDir: "{app}"; \
    IconFilename: "{app}\{#MyAppExeName}"; \
    Comment: "Launch {#MyAppName}"; \
    Tasks: desktopicon

; Windows Startup folder — optional, unchecked by default
Name: "{userstartup}\{#MyAppName}"; \
    Filename: "{app}\{#MyAppExeName}"; \
    WorkingDir: "{app}"; \
    Tasks: startupicon

; ── [Run] ────────────────────────────────────────────────────────────────────
[Run]
Filename: "{app}\{#MyAppExeName}"; \
    Description: "{cm:LaunchAfterInstall}"; \
    Flags: nowait postinstall skipifsilent

; ── [UninstallDelete] ────────────────────────────────────────────────────────
[UninstallDelete]
; Remove the application directory on uninstall.
; ProgramData is intentionally NOT listed — it is handled in [Code] below.
Type: filesandordirs; Name: "{app}"

; ── [Code] ───────────────────────────────────────────────────────────────────
[Code]

{ All {#...} preprocessor tokens are expanded into Pascal const values here.
  This prevents Wine/ISPP from misinterpreting tokens inside procedure bodies. }
const
  APP_NAME      = '{#MyAppName}';
  APP_VERSION   = '{#MyAppVersion}';
  APP_REG_KEY   = '{#MyRegKey}';
  DATA_DIR_NAME = '{#MyDataDirName}';

{ ── KillBizFlowProcess ──────────────────────────────────────────────────────
  Force-terminates BizFlowPOS.exe and waits for file locks to clear.
  CloseApplications=yes sends a polite WM_CLOSE first; this is the hard stop
  safety net for cases where the window does not respond in time. }
procedure KillBizFlowProcess;
var
  RC: Integer;
begin
  Exec(ExpandConstant('{sys}\taskkill.exe'), '/F /IM BizFlowPOS.exe',
       '', SW_HIDE, ewWaitUntilTerminated, RC);
  Sleep(1500);
end;

{ ── CurStepChanged ──────────────────────────────────────────────────────────
  Kill any running BizFlowPOS process just before Inno Setup begins writing
  files (ssInstall step).  This prevents "cannot replace locked file" errors
  during upgrades. }
procedure CurStepChanged(CurStep: TSetupStep);
begin
  if CurStep = ssInstall then
    KillBizFlowProcess;
end;

{ ── InitializeWizard ────────────────────────────────────────────────────────
  When the wizard opens, check whether a previous version is already installed.
  Show an upgrade notice reassuring the user that their data is safe. }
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
        'Your database, backups, receipts and settings will not be affected.',
        mbInformation, MB_OK);
  end;
end;

{ ── CurUninstallStepChanged ─────────────────────────────────────────────────
  After all application files have been removed, offer to delete the data
  directory.  The default button is No so data is preserved by accident. }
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
        'Do you want to permanently delete your BizFlow POS data?' + #13#10 +
        #13#10 +
        DataDir + #13#10 +
        #13#10 +
        'This folder contains:' + #13#10 +
        '  - Database  (all sales, products, customers)' + #13#10 +
        '  - Backups' + #13#10 +
        '  - Product images' + #13#10 +
        '  - Receipts' + #13#10 +
        '  - Logs' + #13#10 +
        '  - Licenses' + #13#10 +
        '  - Configuration' + #13#10 +
        #13#10 +
        'Click Yes to delete everything permanently.' + #13#10 +
        'Click No to keep your data.' + #13#10 +
        #13#10 +
        'Recommendation: click No.',
        mbConfirmation, MB_YESNO or MB_DEFBUTTON2);

      if Answer = IDYES then
        DelTree(DataDir, True, True, True);
    end;
  end;
end;
