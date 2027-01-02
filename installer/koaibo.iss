; Follow TECHNICAL.md (Building) to validate the release stage and generate the file list before compiling.
; With /DJreUrl the installer downloads the Java runtime (SHA-256 verified) into {app}\jre instead of
; the bundle carrying it. Without /DJreUrl the bundle must already contain jre\ (offline installer).

#ifndef AppVersion
  #define AppVersion "2.1.6"
#endif
#ifndef JreUrl
  #define JreUrl ""
#endif
#ifndef JreSha256
  #define JreSha256 ""
#endif
#ifdef TestBuild
  ; Throwaway test installer: its own app id, folder, shortcut names and file name, so running it can
  ; never touch (or replace the uninstall entry of) a real install. Build with build-installer.bat <ver> test.
  #define SetupId "{{6D1B7C52-3A4E-4F0B-9C81-2E5A7B0D4F13}"
  #define DisplayName "koaibo (test)"
  #define OutName "koaibo-Setup-" + AppVersion + "-TEST"
  #ifndef TestDir
    #define TestDir "..\dist\test-install"
  #endif
  #define DefaultDir TestDir
#else
  #define SetupId "{{1F6928A0-56AC-49AF-9D6D-A8CDC0A17D6E}"
  #define DisplayName "koaibo"
  #define OutName "koaibo-Setup-" + AppVersion
  #define DefaultDir "{autopf}\koaibo"
#endif
#ifndef SourceDir
  #define SourceDir "..\dist\bundle"
#endif

[Setup]
AppId={#SetupId}
AppName={#DisplayName}
AppVersion={#AppVersion}
AppPublisher=Ko (kobitz)
AppPublisherURL=https://github.com/kobitz/koaibo
AppSupportURL=https://github.com/kobitz/koaibo/issues
; Per-user by default (no admin prompt). The app writes settings.properties, memory.json and logs
; next to itself, so it must NOT live under C:\Program Files. "Install for all users" is offered
; by the dialog but then needs a writable folder of your choosing.
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=dialog
DefaultDirName={#DefaultDir}
; Always show the folder page (pre-filled with the default or the previous location) so people can pick where it goes.
DisableDirPage=no
#ifdef TestBuild
UsePreviousAppDir=no
#endif
DisableProgramGroupPage=yes
DefaultGroupName={#DisplayName}
OutputBaseFilename={#OutName}
OutputDir=..\dist
Compression=lzma2/max
SolidCompression=yes
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
WizardStyle=modern
LicenseFile=..\LICENSE
SetupIconFile={#SourceDir}\img\icon.ico
UninstallDisplayIcon={app}\koaibo.exe
UninstallDisplayName={#DisplayName}
; Replace pre-foundation uninstall logs, which contained a global image-name kill.
UninstallLogMode=overwrite
CloseApplications=no
RestartApplications=no

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[InstallDelete]
; Program files from before the rename to koaibo.
Type: files; Name: "{app}\Shimeji.exe"
Type: files; Name: "{app}\Shimeji-ee.jar"

[Tasks]
Name: "desktopicon"; Description: "Create a &desktop shortcut for Koaibo"; GroupDescription: "Shortcuts:"
Name: "editordesktopicon"; Description: "Create a desktop shortcut for &Mascot Editor"; GroupDescription: "Shortcuts:"; Flags: unchecked
Name: "startupicon"; Description: "Start koaibo when I sign in to Windows"; GroupDescription: "Shortcuts:"; Flags: unchecked
Name: "localmodel"; Description: "Download the local AI model (4.34 GB)"; GroupDescription: "Optional local AI"; Flags: unchecked

[Files]
; Everything except the default settings: reinstalling/upgrading must never clobber the user's settings.
Source: "{#SourceDir}\*"; DestDir: "{app}"; Excludes: "settings.default.properties,\conf\*,\img\*,\sound\*,shipped.sha256"; Flags: recursesubdirs createallsubdirs ignoreversion
; The app reads and writes conf\settings.properties; the bundled default is only installed when none exists.
Source: "{#SourceDir}\settings.default.properties"; DestDir: "{app}\conf"; DestName: "settings.properties"; Flags: onlyifdoesntexist uninsneveruninstall

Source: "{#SourceDir}\shipped.sha256"; DestDir: "{tmp}"; Flags: dontcopy
Source: "plan-assets.ps1"; Flags: dontcopy
#include "..\dist\assets.iss"
; Written after the managed files. The next upgrade compares against this release.
Source: "{tmp}\next.sha256"; DestDir: "{app}"; DestName: "shipped.sha256"; Flags: external ignoreversion

[Icons]
; WorkingDir matters: the app resolves img/, conf/ and settings relative to its working directory.
Name: "{autoprograms}\{#DisplayName}"; Filename: "{app}\koaibo.exe"; WorkingDir: "{app}"
Name: "{autoprograms}\{#DisplayName} Mascot Editor"; Filename: "{app}\Mascot Editor.exe"; WorkingDir: "{app}"
Name: "{autoprograms}\{#DisplayName} (Administrator - hardware sensors)"; Filename: "{app}\Admin.bat"; WorkingDir: "{app}"; IconFilename: "{app}\koaibo.exe"
Name: "{autoprograms}\Set up local voice recognition"; Filename: "{app}\Setup.bat"; WorkingDir: "{app}"; IconFilename: "{app}\koaibo.exe"
Name: "{autoprograms}\Uninstall {#DisplayName}"; Filename: "{uninstallexe}"
Name: "{autodesktop}\{#DisplayName}"; Filename: "{app}\koaibo.exe"; WorkingDir: "{app}"; Tasks: desktopicon
Name: "{autodesktop}\{#DisplayName} Mascot Editor"; Filename: "{app}\Mascot Editor.exe"; WorkingDir: "{app}"; Tasks: editordesktopicon
Name: "{userstartup}\{#DisplayName}"; Filename: "{app}\koaibo.exe"; WorkingDir: "{app}"; Tasks: startupicon

[Run]
Filename: "{app}\koaibo.exe"; Description: "Launch koaibo"; WorkingDir: "{app}"; Flags: nowait postinstall skipifsilent

[UninstallDelete]
; The downloaded runtime is not in the file list, so remove it explicitly.
Type: filesandordirs; Name: "{app}\jre"
Type: filesandordirs; Name: "{app}\jre-tmp"

[Code]
var
  Held: TStringList;
  ReviewDir: String;

function CheckLocalProcessesClosed(AppDir: String): Boolean;
var
  rc: Integer;
begin
  if not DirExists(AppDir) then begin Result := True; Exit; end;
  Result := Exec(ExpandConstant('{sys}\WindowsPowerShell\v1.0\powershell.exe'),
    '-NoProfile -NonInteractive -Command "$env:PSModulePath=Join-Path $PSHOME ''Modules''; $ErrorActionPreference=''Stop''; ' +
    '$root=(Get-Location).Path; $editor=Join-Path $root ''Mascot Editor.exe''; ' +
    'if(Get-Process -Name ''Mascot Editor'' -ErrorAction SilentlyContinue | Where-Object Path -eq $editor){exit 2}; ' +
    '$native=@((Join-Path $root ''koaibo.exe''),(Join-Path $root ''TempSensor.exe'')); ' +
    '$jvm=@((Join-Path $root ''jre\bin\java.exe''),(Join-Path $root ''jre\bin\javaw.exe'')); ' +
    'foreach($p in @(Get-Process -Name koaibo,TempSensor,java,javaw -ErrorAction SilentlyContinue)) {' +
    '$image=$p.Path; $stop=$image -in $native; if($image -in $jvm){' +
    '$cmd=(Get-CimInstance Win32_Process -Filter (''ProcessId=''+$p.Id)).CommandLine; ' +
    'if($cmd -match ''\s-jar\s+(.+)$''){ $jar=$Matches[1].Trim().Trim([char]34); ' +
    '$stop=$jar -in @(''koaibo.jar'',''koaibo.exe'',(Join-Path $root ''koaibo.jar''),(Join-Path $root ''koaibo.exe'')) }}; ' +
    'if($stop -and !$p.HasExited){exit 2} }; exit 0"',
    AppDir, SW_HIDE, ewWaitUntilTerminated, rc) and (rc = 0);
end;

function InitializeUninstall(): Boolean;
begin
  Result := CheckLocalProcessesClosed(ExpandConstant('{app}'));
  if not Result then SuppressibleMsgBox('Close koaibo and Mascot Editor in this installation and retry.', mbError, MB_OK, IDOK);
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
var
  rc, suffix: Integer;
  base: String;
  detail: AnsiString;
begin
  Result := '';
  if not CheckLocalProcessesClosed(ExpandConstant('{app}')) then begin
    Result := 'Close koaibo and Mascot Editor in this installation and retry.'; Exit;
  end;
  ExtractTemporaryFile('plan-assets.ps1');
  ExtractTemporaryFile('shipped.sha256');
  if not Exec(ExpandConstant('{sys}\WindowsPowerShell\v1.0\powershell.exe'),
    '-NoProfile -NonInteractive -ExecutionPolicy Bypass -File "' +
    ExpandConstant('{tmp}\plan-assets.ps1') + '" -App "' + ExpandConstant('{app}') +
    '" -Incoming "' + ExpandConstant('{tmp}\shipped.sha256') + '"',
    ExpandConstant('{tmp}'), SW_HIDE, ewWaitUntilTerminated, rc) or (rc <> 0) then begin
    Result := 'Could not verify the existing asset inventory. Upgrade stopped.';
    if LoadStringFromFile(ExpandConstant('{tmp}\asset-error.txt'), detail) then Result := Result + ' ' + String(detail);
    Exit;
  end;
  Held := TStringList.Create;
  Held.LoadFromFile(ExpandConstant('{tmp}\held.txt'));
  Held.Sorted := True;
  base := ExpandConstant('{app}\koaibo-updates\{#AppVersion}');
  ReviewDir := base;
  suffix := 0;
  while DirExists(ReviewDir) or FileExists(ReviewDir) do begin
    suffix := suffix + 1;
    ReviewDir := base + '-' + IntToStr(suffix);
  end;
  if Held.Count > 0 then begin
    Log('Customized files retained. Incoming replacements: ' + ReviewDir);
    SuppressibleMsgBox('Local changes were found. Customized mascot sets will stay together. ' +
      'Review complete incoming sets and other replacements in ' + ReviewDir,
      mbInformation, MB_OK, IDOK);
  end;
end;

function AssetRoot(Name: String): String;
begin
  Result := ExpandConstant('{app}');
  if Held <> nil then
    if Held.IndexOf(Name) >= 0 then Result := ReviewDir;
end;

procedure RetireUnmodifiedFiles;
var
  lines: TStringList;
  i: Integer;
  p, line, backup: String;
begin
  lines := TStringList.Create;
  try
    lines.LoadFromFile(ExpandConstant('{tmp}\retired.txt'));
    for i := 0 to lines.Count - 1 do begin
      line := lines[i];
      p := ExpandConstant('{app}\') + Copy(line, 66, Length(line));
      if FileExists(p) then
        if CompareText(GetSHA256OfFile(p), Copy(line, 1, 64)) = 0 then
          begin
            backup := ReviewDir + '\retired\' + Copy(line, 66, Length(line));
            if not ForceDirectories(ExtractFileDir(backup)) or not RenameFile(p, backup) then
              RaiseException('Unable to archive old shipped file: ' + p);
          end;
    end;
  finally
    lines.Free;
  end;
end;

// ---- Java runtime: downloaded at install time (keeps the installer small) -----------------------------
// Skipped when {app}\jre\bin\javaw.exe already exists (upgrade, or an offline installer that bundles it).
function OnJreProgress(const Url, FileName: String; const Progress, ProgressMax: Int64): Boolean;
begin
  if ProgressMax > 0 then
    WizardForm.StatusLabel.Caption := 'Downloading the Java runtime... ' +
      IntToStr(Progress div 1048576) + ' of ' + IntToStr(ProgressMax div 1048576) + ' MB'
  else
    WizardForm.StatusLabel.Caption := 'Downloading the Java runtime... ' + IntToStr(Progress div 1048576) + ' MB';
  Result := True;
end;

function PsQuote(const S: String): String;
var
  T: String;
begin
  // single-quoted PowerShell literal: double any single quote inside the text
  T := S;
  StringChangeEx(T, '''', '''''', True);
  Result := '''' + T + '''';
end;

procedure InstallJre;
var
  zip, appDir, tmpDir, jreDir, cmd: String;
  rc: Integer;
begin
  appDir := ExpandConstant('{app}');
  jreDir := appDir + '\jre';
  tmpDir := appDir + '\jre-tmp';
  if FileExists(jreDir + '\bin\javaw.exe') then Exit;
  if '{#JreUrl}' = '' then Exit;

  try
    WizardForm.StatusLabel.Caption := 'Downloading the Java runtime...';
    DownloadTemporaryFile('{#JreUrl}', 'jre.zip', '{#JreSha256}', @OnJreProgress);
    zip := ExpandConstant('{tmp}\jre.zip');
    WizardForm.StatusLabel.Caption := 'Unpacking the Java runtime...';
    cmd := '-NoProfile -ExecutionPolicy Bypass -Command "$env:PSModulePath=Join-Path $PSHOME ''Modules''; Expand-Archive -LiteralPath ' + PsQuote(zip) +
           ' -DestinationPath ' + PsQuote(tmpDir) + ' -Force; ' +
           '$d = Get-ChildItem -LiteralPath ' + PsQuote(tmpDir) + ' -Directory | Select-Object -First 1; ' +
           'Move-Item -LiteralPath $d.FullName -Destination ' + PsQuote(jreDir) + '; ' +
           'Remove-Item -LiteralPath ' + PsQuote(tmpDir) + ' -Recurse -Force"';
    if (not Exec(ExpandConstant('{sys}\WindowsPowerShell\v1.0\powershell.exe'), cmd, '', SW_HIDE, ewWaitUntilTerminated, rc))
       or (rc <> 0) or (not FileExists(jreDir + '\bin\javaw.exe')) then
      RaiseException('Could not unpack the Java runtime (exit code ' + IntToStr(rc) + ').');
  except
    DelTree(tmpDir, True, True, True);
    RaiseException('Java setup failed. Retry with Internet access or use the offline installer. ' + GetExceptionMessage);
  end;
end;

function RunJava(const AppDir, Java, Params: String; Visible: Boolean; var ExitCode: Integer): Boolean;
var
  cmd: String;
  showCmd: Integer;
begin
  // Pass Java's executable and working directory through PowerShell's Unicode-aware process handling.
  cmd := '$ErrorActionPreference = ''Stop''; Set-Location -LiteralPath ' + PsQuote(AppDir) +
         '; & ' + PsQuote(Java) + ' ' + Params + '; exit $LASTEXITCODE';
  showCmd := SW_HIDE;
  if Visible then showCmd := SW_SHOWNORMAL;
  Result := Exec(ExpandConstant('{sys}\WindowsPowerShell\v1.0\powershell.exe'),
    '-NoProfile -ExecutionPolicy Bypass -Command "' + cmd + '"', '', showCmd,
    ewWaitUntilTerminated, ExitCode);
end;

procedure VerifyJava;
var
  rc: Integer;
  java, appDir: String;
begin
  appDir := ExpandConstant('{app}');
  java := appDir + '\jre\bin\java.exe';
  if not FileExists(appDir + '\jre\bin\javaw.exe') or
     not FileExists(java) or
     not RunJava(appDir, java, '--dry-run -jar koaibo.jar', False, rc) or
     (rc <> 0) then
    RaiseException('Cannot start koaibo with the installed Java runtime. Repair the runtime with the offline installer.');
end;

procedure InstallLocalModel;
var
  appDir, java: String;
  rc: Integer;
begin
  if not WizardIsTaskSelected('localmodel') then Exit;
  appDir := ExpandConstant('{app}');
  if FileExists(appDir + '\models\gemma-4-E2B_q4_0-it.gguf') and
     FileExists(appDir + '\models\gemma-4-E2B-it-mmproj.gguf') then Exit;

  WizardForm.StatusLabel.Caption := 'Downloading and verifying the local AI model...';
  java := appDir + '\jre\bin\java.exe';
  rc := -1;
  if not FileExists(java) or not RunJava(appDir, java,
       '-cp koaibo.jar com.group_finity.mascot.assistant.EmbeddedModelDownload', True, rc) or (rc <> 0) then
    SuppressibleMsgBox('The local AI download did not finish. You can retry from Settings > Chat & AI > Provider & Models. Choose Built-in llama.cpp and Download Gemma 4 E2B IT QAT.',
      mbInformation, MB_OK, IDOK);
end;

procedure CurStepChanged(CurStep: TSetupStep);
begin
  if CurStep = ssPostInstall then begin
    InstallJre;
    VerifyJava;
    RetireUnmodifiedFiles;
    InstallLocalModel;
  end;
end;

// Leave user files and customized packs intact on uninstall.
