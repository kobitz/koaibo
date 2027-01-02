param([Parameter(Mandatory)][string]$SupportDir,[Parameter(Mandatory)][string]$Launch4j)
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSHOME 'Modules\Microsoft.PowerShell.Utility') -ErrorAction Stop
$repo = Split-Path $PSScriptRoot -Parent
$work = (New-Item -ItemType Directory -Path (Join-Path $repo ("dist\upgrade-check-" + [guid]::NewGuid().ToString('N').Substring(0,8)))).FullName
Write-Host "Installer regression workspace: $work"
foreach ($dir in 'installer','conf') { Copy-Item -LiteralPath (Join-Path $repo $dir) -Destination $work -Recurse }
$fixtureImages = New-Item -ItemType Directory -Path (Join-Path $work 'img')
$sets = Get-Content (Join-Path $repo 'installer\mascots.txt') | ForEach-Object { $_.Trim() } |
    Where-Object { $_ -and !$_.StartsWith('#') }
foreach ($name in ($sets + 'icon.ico')) {
    Copy-Item -LiteralPath (Join-Path $repo "img\$name") -Destination $fixtureImages.FullName -Recurse
}
$fixtureTarget = New-Item -ItemType Directory -Path (Join-Path $work 'target')
Copy-Item -LiteralPath (Join-Path $repo 'target\mascot-editor.jar') -Destination $fixtureTarget.FullName
foreach ($file in 'LICENSE','whisper_server.py','wakeword_server.py','shimeji-video-tracker.xpi') { Copy-Item -LiteralPath (Join-Path $repo $file) -Destination $work }
$fixtureDocs = New-Item -ItemType Directory -Path (Join-Path $work 'docs')
foreach ($file in 'HERMES.md','TWELVEMONKEYS.txt') { Copy-Item -LiteralPath (Join-Path $repo "docs\$file") -Destination $fixtureDocs.FullName }
$stage = Join-Path $work 'dist\release-input'
& (Join-Path $PSScriptRoot 'stage-binaries.ps1') -Launch4j $Launch4j -Destination $stage
$builder = Join-Path $work 'installer\build-installer.ps1'
try {
    & $builder -Version 1.0 -Test
    throw 'Packaging accepted missing support files.'
} catch {
    if ($_.Exception.Message -notlike 'Missing required release support file:*') { throw }
    if (Test-Path (Join-Path $work 'dist\bundle')) { throw 'Validation happened after bundle assembly.' }
}
foreach ($file in 'Admin.bat','Debug.bat','TempSensor.exe','whisper_prompt.txt',
    'LibreHardwareMonitorLib.dll','sensors.dll','libgcc_s_seh-1.dll','libstdc++-6.dll','libwinpthread-1.dll','JNativeHook.x86_64.dll') {
    Copy-Item -LiteralPath (Join-Path $SupportDir $file) -Destination $stage
}
if (Test-Path (Join-Path $SupportDir 'sound')) { Copy-Item -LiteralPath (Join-Path $SupportDir 'sound') -Destination $stage -Recurse }
$iss = Join-Path $work 'installer\koaibo.iss'
[IO.File]::WriteAllText($iss,[IO.File]::ReadAllText($iss).Replace('6D1B7C52-3A4E-4F0B-9C81-2E5A7B0D4F13',[guid]::NewGuid().ToString()).Replace('koaibo (test)','koaibo (upgrade regression)'))
Copy-Item -LiteralPath (Join-Path $work 'img\koaibo') -Destination (Join-Path $work 'img\Control') -Recurse
Add-Content (Join-Path $work 'installer\mascots.txt') ([Environment]::NewLine + 'Control')
$withdrawn = Join-Path $work 'img\Withdrawn'
New-Item -ItemType Directory -Path "$withdrawn\conf" | Out-Null
Copy-Item -LiteralPath "$work\img\koaibo\shime1.png" -Destination $withdrawn
[IO.File]::WriteAllText("$withdrawn\conf\actions.xml",'<Actions/>')
$allowlist = Join-Path $work 'installer\mascots.txt'
Add-Content $allowlist 'Withdrawn'
$app = Join-Path $work ('app-' + [char]::ConvertFromUtf32(0x1F451))
function Install-Version($version) {
    & $builder -Version $version -Test *> (Join-Path $work "build-$version.log")
    $setup = Join-Path $work "dist\koaibo-Setup-$version-TEST.exe"
    $proc = Start-Process -WindowStyle Hidden -Wait -PassThru $setup -ArgumentList @('/CURRENTUSER','/VERYSILENT','/NOICONS','/SUPPRESSMSGBOXES','/NORESTART','/MERGETASKS="!desktopicon,!startupicon"',('/DIR="'+$app+'"'),('/LOG="'+$work+'\install-'+$version+'.log"'))
    if ($proc.ExitCode) { throw "Setup exited $($proc.ExitCode)" }
    & (Join-Path $PSScriptRoot 'check-binary-pair.ps1') -Directory $app
}
function Check-Hash($path,$expected) {
    if ((Get-FileHash -LiteralPath $path).Hash -ne $expected) { throw "Unexpected content: $path" }
}
$retiredSource = Join-Path $work 'img\Control\conf\obsolete-fixture.md'
[IO.File]::WriteAllText($retiredSource,'obsolete release fixture')
$retiredHash = (Get-FileHash -LiteralPath $retiredSource).Hash
Install-Version '1.0'
foreach ($file in 'LICENSE','HERMES.md','TWELVEMONKEYS.txt','wakeword_server.py') {
    Check-Hash (Join-Path $app $file) (Get-FileHash -LiteralPath (Join-Path $work "dist\bundle\$file")).Hash
}
if ('moves' -in (Get-Content -LiteralPath $allowlist)) {
    $moveInputs = @('conf\moves.txt', 'conf\type-colors.txt', 'conf\types.txt', 'conf\roster.txt',
        'conf\abilities.txt', 'conf\items.txt', 'conf\status.txt', 'conf\field.txt',
        'status_sleep.png', 'fire3.png', 'substitute_doll.png')
    $moveInputs += @(0..2 | ForEach-Object { "orb_base_$_.png" })
    $moveInputs += @(0..5 | ForEach-Object { "ring_base_$_.png" })
    foreach ($file in $moveInputs) {
        Check-Hash "$app\img\moves\$file" (Get-FileHash -LiteralPath "$work\img\moves\$file").Hash
    }
}
if ('orb-capsule' -in (Get-Content -LiteralPath $allowlist)) {
    foreach ($file in 'orb.png','shime1.png','conf\actions.xml','conf\behaviors.xml') {
        Check-Hash "$app\img\orb-capsule\$file" (Get-FileHash -LiteralPath "$work\img\orb-capsule\$file").Hash
    }
}
Check-Hash "$app\conf\settings.properties" (Get-FileHash "$work\dist\bundle\settings.default.properties").Hash
# A separate runnable tree, with its own runtime and unmodified shipped fixtures.
$other = Join-Path $work 'second-runtime'
New-Item -ItemType Directory -Path $other | Out-Null
Get-ChildItem -LiteralPath $app | Where-Object Name -notlike 'unins*' | Copy-Item -Destination $other -Recurse
$local = @{}
foreach ($file in 'conf\settings.properties','conf\hotkeys.properties','img\koaibo\conf\memory.json','img\Extra\conf\actions.xml','sound\personal.wav','img\Withdrawn\conf\memory.json','img\koaibo\shime1.png') {
    $path = Join-Path $app $file
    [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($path)) | Out-Null
    [IO.File]::AppendAllText($path,"regression sentinel")
    $local[$file] = (Get-FileHash -LiteralPath $path).Hash
}
$oldXml = (Get-FileHash "$app\img\koaibo\conf\actions.xml").Hash
foreach ($set in 'koaibo','Control') {
    $src = Join-Path $work "img\$set"
    [IO.File]::AppendAllText("$src\conf\actions.xml",'<!-- upgrade fixture -->')
    Copy-Item -LiteralPath "$src\stand_blink.png" -Destination "$src\shime1.png" -Force
}
$remainingSets = Get-Content -LiteralPath $allowlist | Where-Object { $_ -ne 'Withdrawn' }
Set-Content -LiteralPath $allowlist -Value $remainingSets
Remove-Item -LiteralPath $retiredSource
Install-Version '1.1'
Check-Hash "$app\img\Withdrawn\shime1.png" (Get-FileHash "$withdrawn\shime1.png").Hash
if (Test-Path "$app\img\Control\conf\obsolete-fixture.md") { throw 'Obsolete shipped fixture remains active.' }
Check-Hash "$app\koaibo-updates\1.1\retired\img\Control\conf\obsolete-fixture.md" $retiredHash
foreach ($file in $local.Keys) { Check-Hash (Join-Path $app $file) $local[$file] }
Check-Hash "$app\img\koaibo\conf\actions.xml" $oldXml
foreach ($file in 'shime1.png','conf\actions.xml') {
    Check-Hash "$app\img\Control\$file" (Get-FileHash "$work\img\Control\$file").Hash
    Check-Hash "$app\koaibo-updates\1.1\img\koaibo\$file" (Get-FileHash "$work\img\koaibo\$file").Hash
}
# Confirm the active inventory still describes the retained pack and the updated control.
$state = Get-Content "$app\shipped.sha256"
if ("$oldXml img\koaibo\conf\actions.xml" -notin $state) { throw 'Held pack baseline advanced.' }
if ("$((Get-FileHash "$app\img\Control\conf\actions.xml").Hash) img\Control\conf\actions.xml" -notin $state) { throw 'Updated pack baseline did not advance.' }
if (!(Test-Path "$other\jre\bin\javaw.exe")) { throw 'Clean installer did not provide Java.' }
function Start-TestJvm($tree) {
    $exe = Join-Path $tree 'jre\bin\javaw.exe'
    $jar = Join-Path $tree 'koaibo.jar'
    $testHome = New-Item -ItemType Directory -Path (Join-Path $tree 'test-home')
    Start-Process $exe -WorkingDirectory $tree -ArgumentList ('"-Duser.home='+$testHome.FullName+'" -jar "'+$jar+'"') -WindowStyle Hidden -PassThru
}
$peer = Start-TestJvm $other
$subject = Start-TestJvm $app
try {
    Start-Sleep -Seconds 6
    if ($peer.HasExited -or $subject.HasExited) { throw 'Both Koaibo JVMs must be live before uninstall.' }
    $uninstall = Start-Process "$app\unins000.exe" -WindowStyle Hidden -Wait -PassThru -ArgumentList ('/VERYSILENT /SUPPRESSMSGBOXES /NORESTART /LOG="'+$work+'\uninstall.log"')
    if (!$uninstall.ExitCode -or !(Test-Path "$app\koaibo.exe") -or $subject.HasExited -or $peer.HasExited) {
        throw 'Uninstall must leave both apps and the installation intact while the local app is running.'
    }
    $subject.CloseMainWindow() | Out-Null
    if (!$subject.WaitForExit(5000)) { $subject.Kill(); $subject.WaitForExit() }
    # Koaibo writes settings on startup and shutdown. Measure what uninstall itself preserves.
    foreach ($file in @($local.Keys)) { $local[$file] = (Get-FileHash -LiteralPath (Join-Path $app $file)).Hash }
    $uninstall = Start-Process "$app\unins000.exe" -WindowStyle Hidden -Wait -PassThru -ArgumentList ('/VERYSILENT /SUPPRESSMSGBOXES /NORESTART /LOG="'+$work+'\uninstall-closed.log"')
    if ($uninstall.ExitCode -or (Test-Path "$app\koaibo.exe") -or $peer.HasExited) {
        throw "Scoped uninstall after close failed: exit=$($uninstall.ExitCode) peerExited=$($peer.HasExited)"
    }
    foreach ($file in $local.Keys) { Check-Hash (Join-Path $app $file) $local[$file] }
} finally {
    foreach ($p in $subject,$peer) { if (!$p.HasExited) { $p.Kill(); $p.WaitForExit() } }
}
Write-Host 'PASS clean install, support validation, preservation, pack conflict, shipped updates, parity and scoped uninstall.'
