param(
    [string]$Version = "2.2.0",
    [string]$InstallDir = "",
    [string]$Iscc = "",
    [string]$ImgSource = "",      # clean mascot sets (default: <repo>\img). NOT the personal install folder
    [int]$JreFeature = 21,        # Java version the installer downloads (LTS)
    [switch]$Test,                # throwaway test installer: own app id + dist\test-install, never touches a real install
    [switch]$BundleJre,           # ship the Java runtime inside the installer
    [string]$SupportDir = ""      # reviewed distribution inputs, separate from the binary stage
)
$ErrorActionPreference = "Stop"
Import-Module (Join-Path $PSHOME 'Modules\Microsoft.PowerShell.Utility') -ErrorAction Stop
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$repo = Split-Path -Parent $here
if (-not $ImgSource) { $ImgSource = Join-Path $repo "img" }
if (-not (Test-Path $ImgSource)) { throw "Mascot source folder not found: $ImgSource" }

# Keep the public homepage in sync with stable installers. Test and prerelease
# packages can be built without changing the public release announcement.
if (!$Test -and $Version -match '^\d+\.\d+\.\d+$') {
    $homepage = Get-Content -LiteralPath (Join-Path $repo 'docs\index.html') -Raw
    $announcement = [regex]::Match($homepage, '(?s)<section id="whats-new"(?=[\s>])[^>]*>(.*?)</section>')
    $releaseLink = 'href="https://github.com/kobitz/koaibo/releases/tag/v' + $Version + '"'
    $headingVersion = '<h2\b[^>]*>[^<]*(?<![\d.])' + [regex]::Escape($Version) + '(?![\d.])[^<]*</h2>'
    if (!$announcement.Success -or $announcement.Groups[1].Value -notmatch $headingVersion -or
        !$announcement.Groups[1].Value.Contains($releaseLink)) {
        throw "Update the What's New heading and release notes link in docs/index.html for v$Version. See WEBSITE_SETUP.md."
    }
}

# Stage a matched release pair independently of any personal installation.
if (-not $InstallDir) { $InstallDir = Join-Path $repo "dist\release-input" }
if (-not $SupportDir) { $SupportDir = Join-Path $repo "dist\release-support" }
& (Join-Path $here "check-binary-pair.ps1") -Directory $InstallDir
Write-Host "Build output (exe/jar) from: $InstallDir"
Write-Host "Clean conf\ and mascot sets from: $repo"

# --- locate Inno Setup ----------------------------------------------------------------------------
if (-not $Iscc) {
    $cands = @("$env:LOCALAPPDATA\Programs\Inno Setup 6\ISCC.exe", "${env:ProgramFiles(x86)}\Inno Setup 6\ISCC.exe", "$env:ProgramFiles\Inno Setup 6\ISCC.exe")
    $cmd = Get-Command iscc -ErrorAction SilentlyContinue
    if ($cmd) { $Iscc = $cmd.Source } else { $Iscc = $cands | Where-Object { Test-Path $_ } | Select-Object -First 1 }
}
if (-not $Iscc) { throw "Inno Setup 6 (ISCC.exe) not found. Install it from https://jrsoftware.org/isinfo.php" }

# Resolve every input before touching an existing bundle. Release-owned scripts
# and native dependencies come from an explicitly prepared distribution stage.
$required = @('Admin.bat','Debug.bat','TempSensor.exe',
    'whisper_prompt.txt','LibreHardwareMonitorLib.dll','sensors.dll',
    'libgcc_s_seh-1.dll','libstdc++-6.dll','libwinpthread-1.dll','JNativeHook.x86_64.dll')
function Find-SupportFile([string]$RelativePath) {
    foreach ($directory in $InstallDir, $SupportDir) {
        $path = Join-Path $directory $RelativePath
        if ((Test-Path -LiteralPath $path -PathType Leaf) -and (Get-Item -LiteralPath $path).Length) {
            return $path
        }
    }
}

$inputs = @(Join-Path $InstallDir 'koaibo.exe'; Join-Path $InstallDir 'koaibo.jar')
$editor = Join-Path $InstallDir 'Mascot Editor.exe'
if (!(Test-Path -LiteralPath $editor -PathType Leaf)) { throw "Missing editor launcher: $editor. Restage the binaries." }
$inputs += $editor
foreach ($file in 'Setup.bat','README.txt') {
    $path = Join-Path $here $file
    if (!(Test-Path -LiteralPath $path -PathType Leaf)) { throw "Missing installer input: $path" }
    $inputs += $path
}
foreach ($f in $required) {
    $path = Find-SupportFile $f
    if (!$path) {
        throw "Missing required release support file: $f. Supply it from a reviewed distribution in '$SupportDir' or '$InstallDir'. See TECHNICAL.md (Building)."
    }
    $inputs += $path
}
foreach ($f in 'whisper_server.py','wakeword_server.py','docs/HERMES.md','docs/TWELVEMONKEYS.txt','LICENSE','shimeji-video-tracker.xpi','conf\settings.properties','img\icon.ico') {
    if (!(Test-Path -LiteralPath (Join-Path $repo $f) -PathType Leaf)) { throw "Missing required repository input: $f" }
}
if ($BundleJre -and !(Test-Path -LiteralPath (Join-Path $InstallDir 'jre\bin\javaw.exe'))) { throw 'Missing bundled Java runtime.' }
$sets = Get-Content (Join-Path $here "mascots.txt") | ForEach-Object { $_.Trim() } | Where-Object { $_ -and -not $_.StartsWith("#") }
$waves = New-Object System.Collections.Generic.HashSet[string]
foreach ($s in $sets) {
    $src = Join-Path $ImgSource $s
    if (!(Test-Path -LiteralPath $src -PathType Container)) { throw "Missing release mascot set: $s" }
    foreach ($xml in Get-ChildItem -LiteralPath $src -Recurse -Filter *.xml -File) {
        [regex]::Matches([IO.File]::ReadAllText($xml.FullName), '/([^"/\\<>]+\.wav)') | ForEach-Object { [void]$waves.Add($_.Groups[1].Value) }
    }
}
$sounds = foreach ($w in $waves) {
    $p = Join-Path $repo "sound\$w"
    if (!(Test-Path -LiteralPath $p -PathType Leaf)) { $p = Find-SupportFile "sound\$w" }
    if (!$p) { throw "Missing referenced sound: $w. Supply it in the sound folder of the release support directory or binary stage." }
    $p
}

$dist = Join-Path $repo "dist"
$out = Join-Path $dist "bundle"
if (Test-Path $out) {
    $existing = Get-Item -LiteralPath $out
    $overlappingInput = @($inputs + $sounds | Where-Object {
        (Resolve-Path -LiteralPath $_).Path.StartsWith($existing.FullName + '\',[StringComparison]::OrdinalIgnoreCase)
    })
    if ($BundleJre -and (Resolve-Path -LiteralPath (Join-Path $InstallDir 'jre')).Path.StartsWith($existing.FullName + '\',[StringComparison]::OrdinalIgnoreCase)) {
        throw "Bundled Java input overlaps the bundle output: $out"
    }
    if ($existing.FullName -ne (Join-Path $repo 'dist\bundle') -or
        ($existing.Attributes -band [IO.FileAttributes]::ReparsePoint) -or
        $overlappingInput.Count) {
        throw "Unsafe bundle output or overlapping staging directory: $out"
    }
    Remove-Item -LiteralPath $existing.FullName -Recurse -Force
}
New-Item -ItemType Directory -Path $out | Out-Null

function Copy-Tree($src, $dst, [string[]]$xf = @(), [string[]]$xd = @()) {
    # /XJ skips junctions/symlink loops, /R:2 /W:1 keeps a locked file from stalling the build.
    $rc = @($src, $dst, "/E", "/XJ", "/R:2", "/W:1", "/NP", "/NDL", "/NJH")
    if ($xf.Count) { $rc += "/XF"; $rc += $xf }
    if ($xd.Count) { $rc += "/XD"; $rc += $xd }
    $log = & robocopy @rc
    $code = $LASTEXITCODE
    if ($code -ge 8) {
        $log | Select-Object -Last 25 | ForEach-Object { Write-Host "  robocopy: $_" }
        throw "robocopy failed copying $src (exit code $code)"
    }
}
$scrubFiles = @("memory.json", "memory.json.bak", "*.bak", "*.log", "*.log.*", "chat.log", "relationship_journal.txt", "driveindex.txt", "driveembed.txt", "claude history.txt", "api.properties", "agent-*.tsv", "*- Copy*", "Thumbs.db", "desktop.ini")

# --- allowlist: top-level files ------------------------------------------------------------------
Copy-Item -LiteralPath $inputs -Destination $out
Copy-Item -LiteralPath (Join-Path $repo 'whisper_server.py'),(Join-Path $repo 'wakeword_server.py'),(Join-Path $repo 'docs/HERMES.md'),(Join-Path $repo 'docs/TWELVEMONKEYS.txt'),(Join-Path $repo 'shimeji-video-tracker.xpi'),(Join-Path $repo 'LICENSE') -Destination $out
& (Join-Path $here "check-binary-pair.ps1") -Directory $out

# --- allowlist: folders ---------------------------------------------------------------------------
if ($BundleJre) {
    if (-not (Test-Path (Join-Path $InstallDir "jre"))) { throw "Missing jre\ in the install folder." }
    Copy-Tree (Join-Path $InstallDir "jre") (Join-Path $out "jre")
}
# conf\ comes from the repo, never from the personal install. settings.properties is handled separately below.
Copy-Tree (Join-Path $repo "conf") (Join-Path $out "conf") ($scrubFiles + @("settings.properties"))

# --- img: loose files + the sets in mascots.txt ----------------------------------------------------
$imgOut = Join-Path $out "img"; New-Item -ItemType Directory -Path $imgOut | Out-Null
# loose files in img\: icons only (the personal install keeps zips and scratch files here)
Get-ChildItem $ImgSource -File | Where-Object { $_.Extension -in @(".ico", ".png") } | ForEach-Object { Copy-Item $_.FullName $imgOut }
foreach ($s in $sets) {
    $src = Join-Path $ImgSource $s
    & (Join-Path $here "copy-mascots.ps1") -Source $src -Dest (Join-Path $imgOut $s) -Single
    Write-Host "  + $s"
}
# --- sound: only what the included mascots reference -----------------------------------------------
$soundOut = Join-Path $out "sound"; New-Item -ItemType Directory -Path $soundOut | Out-Null
foreach ($p in $sounds) { Copy-Item -LiteralPath $p -Destination $soundOut }

# --- settings: the repo's conf\settings.properties is the default; the app reads/writes conf\settings.properties ----
# Shipped as settings.default.properties; the installer puts it at {app}\conf\settings.properties only if none exists yet.
$sp = Join-Path $repo "conf\settings.properties"
if (-not (Test-Path $sp)) { throw "Default settings not found: $sp" }
$lines = Get-Content $sp | Where-Object { $_ -notmatch '^\s*(SavedMascot\.|SaveData\.imageset\.|PinnedMascot\.|FaceExpression\.PinnedMascot\.|FaceColorSource\.PinnedMascot\.|AiApiKey\s*=|AiRemoteAcknowledged\s*=|[^#=]*\.mascot\d+\s*=)' }
$lines = $lines | ForEach-Object { if ($_ -match '^\s*WeatherLocation\s*=') { 'WeatherLocation=auto' } else { $_ } }
[IO.File]::WriteAllLines((Join-Path $out "settings.default.properties"), $lines, (New-Object Text.UTF8Encoding $false))
$activeLine = $lines | Where-Object { $_ -match '^\s*ActiveShimeji\s*=' } | Select-Object -First 1
if ($activeLine) {
    foreach ($a in (($activeLine -replace '^\s*ActiveShimeji\s*=', '') -split '/')) {
        $a = $a.Trim()
        if ($a -and -not (Test-Path (Join-Path $imgOut $a))) { throw "Default settings start with mascot '$a', but it is not in the bundle. Add it to mascots.txt (and put it in $ImgSource) or fix ActiveShimeji in conf\settings.properties." }
    }
}
Write-Host "Default settings: $sp (ActiveShimeji: $(if ($activeLine) { $activeLine.Split('=', 2)[1] } else { 'none, chooser opens' }))"

# --- scrub verification: refuse to build if any personal file slipped in ----------------------------
$bad = Get-ChildItem $out -Recurse -File | Where-Object {
    $n = $_.Name
    $n -in @("memory.json", "chat.log", "relationship_journal.txt", "driveindex.txt", "driveembed.txt", "claude history.txt", "api.properties") -or
    $n -like "agent-*.tsv" -or $n -like "*.bak" -or $n -like "*.log" -or $n -like "*- Copy*" -or $n -like "koaiboLog*" -or $n -like "ShimejieeLog*"
}
if ($bad) { $bad | ForEach-Object { Write-Host "  PERSONAL FILE: $($_.FullName)" }; throw "Scrub check failed: personal files in the bundle." }
$mb = [math]::Round(((Get-ChildItem $out -Recurse -File | Measure-Object Length -Sum).Sum) / 1MB)
Write-Host "Bundle assembled: $out ($mb MB), scrub check passed."

# --- Java runtime: pin the exact Temurin build the installer will download (URL + SHA-256) ---------------
$isccArgs = @("/DAppVersion=$Version", "/DSourceDir=$out")
if ($Test) { $isccArgs += "/DTestBuild=1"; $isccArgs += "/DTestDir=$(Join-Path $dist 'test-install')" }
if (-not $BundleJre) {
    Write-Host "Looking up the latest Temurin $JreFeature JRE (x64, Windows)..."
    $api = "https://api.adoptium.net/v3/assets/latest/$JreFeature/hotspot?architecture=x64&image_type=jre&os=windows"
    $rel = (Invoke-RestMethod -Uri $api -UseBasicParsing) | Select-Object -First 1
    $pkg = $rel.binary.package
    if (-not $pkg -or -not $pkg.link -or -not $pkg.checksum) { throw "Adoptium API returned no JRE package; re-run with -BundleJre or check $api" }
    Write-Host "  $($rel.release_name): $($pkg.name) ($([math]::Round($pkg.size / 1MB)) MB) sha256 $($pkg.checksum)"
    $isccArgs += "/DJreUrl=$($pkg.link)"
    $isccArgs += "/DJreSha256=$($pkg.checksum)"
}

# Inno embeds the same source once, even when a customized file is routed to
# a separate review directory. Use compiler-generated, literal relative paths.
$managed = Get-ChildItem (Join-Path $out 'img'),(Join-Path $out 'conf'),(Join-Path $out 'sound') -Recurse -File
$manifest = foreach ($file in $managed) {
    $relative = $file.FullName.Substring($out.Length + 1)
    if ($relative -match '[{}";''\x00-\x1f]') { throw "Unsupported installer asset name: $relative" }
    "$((Get-FileHash -LiteralPath $file.FullName).Hash) $relative"
}
[IO.File]::WriteAllLines((Join-Path $out 'shipped.sha256'),[string[]]$manifest,(New-Object Text.UTF8Encoding($true)))
$entries = foreach ($file in $managed) {
    $relative = $file.FullName.Substring($out.Length + 1)
    $dir = Split-Path -Parent $relative
    "Source: ""{#SourceDir}\$relative""; DestDir: ""{code:AssetRoot|$relative}\$dir""; Flags: ignoreversion uninsneveruninstall"
}
[IO.File]::WriteAllLines((Join-Path $dist 'assets.iss'),[string[]]$entries,(New-Object Text.UTF8Encoding($true)))
# --- compile -----------------------------------------------------------------------------------------
& $Iscc @isccArgs (Join-Path $here "koaibo.iss")
if ($LASTEXITCODE -ne 0) { throw "ISCC failed." }
$suffix = if ($Test) { "-TEST" } else { "" }
$exe = Join-Path $dist "koaibo-Setup-$Version$suffix.exe"
$hash = (Get-FileHash $exe -Algorithm SHA256).Hash
Write-Host ""
Write-Host "Installer: $exe"
Write-Host "SHA-256:   $hash"
if ($Test) { Write-Host ""; Write-Host "TEST installer: it installs to $(Join-Path $dist 'test-install') under its own name, separate from any real install." }
