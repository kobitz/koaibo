# Invoked from the installer's private temporary directory before copying files.
param([Parameter(Mandatory)][string]$App,[Parameter(Mandatory)][string]$Incoming)
# The parent may be PowerShell 7 with a different PSModulePath. Setup launches
# Windows PowerShell; use its own built-in modules for hashing and enumeration.
$env:PSModulePath = Join-Path $PSHOME 'Modules'
$ErrorActionPreference = 'Stop'
trap {
    [IO.File]::WriteAllText((Join-Path $PSScriptRoot 'asset-error.txt'), $_.Exception.Message)
    exit 1
}
function Read-Manifest($path) {
    $map = @{}
    if (Test-Path -LiteralPath $path) {
        foreach ($line in [IO.File]::ReadAllLines($path)) {
            if ($line -notmatch '^([A-Fa-f0-9]{64}) ((?:conf|img|sound)\\.+)$') { throw 'Invalid asset manifest.' }
            $hash = $Matches[1]
            $name = $Matches[2]
            if ($name -match '[:/]' -or ($name.Split('\') | Where-Object { !$_ -or $_ -match '[. ]$' })) {
                throw 'Invalid asset manifest path.'
            }
            if ($name -eq 'conf\settings.properties' -or [IO.Path]::GetFileName($name) -match '^(api\.properties|memory\.json(?:\.bak)?|chat\.log|relationship_journal\.txt)$') {
                throw 'Personal state cannot be a managed installer asset.'
            }
            $map[$name] = $hash
        }
    }
    return $map
}
function Group-Name($name) {
    if ($name -match '^(img\\[^\\]+)\\') { return $Matches[1] }
    return $name
}
$reviewRoot = Join-Path $App 'koaibo-updates'
if ((Test-Path -LiteralPath $reviewRoot) -and ((Get-Item -LiteralPath $reviewRoot -Force).Attributes -band [IO.FileAttributes]::ReparsePoint)) {
    throw 'The upgrade review folder must be inside the installation.'
}
$old = Read-Manifest (Join-Path $App 'shipped.sha256')
$new = Read-Manifest $Incoming
if (!$new.Count) { throw 'Empty incoming manifest.' }
$hold = @{}
$retired = @{}
foreach ($name in @($old.Keys) + @($new.Keys) | Sort-Object -Unique) {
    $p = Join-Path $App $name
    $group = Group-Name $name
    # Never traverse a linked directory into another installation.
    for ($ancestor = $p; $ancestor.Length -ge $App.Length; $ancestor = Split-Path -Parent $ancestor) {
        if ((Test-Path -LiteralPath $ancestor) -and ((Get-Item -LiteralPath $ancestor -Force).Attributes -band [IO.FileAttributes]::ReparsePoint)) {
            throw "Linked asset path requires manual review: $ancestor"
        }
    }
    if (Test-Path -LiteralPath $p -PathType Leaf) {
        $actual = (Get-FileHash -LiteralPath $p).Hash
        if ($actual -ne $old[$name] -and $actual -ne $new[$name]) { $hold[$group] = $true }
        if (!$new.ContainsKey($name)) { $retired[$name] = $actual }
    } elseif ($old.ContainsKey($name) -and $new.ContainsKey($name)) {
        $hold[$group] = $true # Respect a deliberately removed shipped file.
    }
}
# A new version may introduce a whole pack whose name a user already owns.
$incomingGroups = @($new.Keys | ForEach-Object { Group-Name $_ } | Sort-Object -Unique)
# Removing a mascot from the release allowlist must not uninstall it or strand its memory.
foreach ($group in $old.Keys | Where-Object { $_ -match '^img\\[^\\]+\\' } | ForEach-Object { Group-Name $_ } | Sort-Object -Unique) {
    if ($group -notin $incomingGroups) { $hold[$group] = $true }
}
foreach ($group in $incomingGroups) {
    if ($group -like 'img\*' -and (Test-Path -LiteralPath (Join-Path $App $group) -PathType Container) -and
        !@($old.Keys | Where-Object { (Group-Name $_) -eq $group }).Count) { $hold[$group] = $true }
}
# Additional authored poses or XML can depend on the active pack's layout.
# Ignore user state such as memory.json when deciding pack compatibility.
foreach ($pack in @($new.Keys | Where-Object { $_ -match '^img\\[^\\]+\\' } | ForEach-Object { Group-Name $_ } | Sort-Object -Unique)) {
    $root = Join-Path $App $pack
    if ($hold[$pack] -or !(Test-Path -LiteralPath $root -PathType Container)) { continue }
    $dirs = New-Object 'System.Collections.Generic.Stack[string]'
    $dirs.Push($root)
    while ($dirs.Count -and !$hold[$pack]) {
        foreach ($entry in Get-ChildItem -LiteralPath $dirs.Pop() -Force) {
            if ($entry.Attributes -band [IO.FileAttributes]::ReparsePoint) { $hold[$pack] = $true; break }
            if ($entry.PSIsContainer) { $dirs.Push($entry.FullName); continue }
            $relative = $entry.FullName.Substring($App.Length + 1)
            if ($entry.Extension -in '.xml','.png' -and !$old.ContainsKey($relative) -and !$new.ContainsKey($relative)) {
                $hold[$pack] = $true; break
            }
        }
    }
}
$skip = @($new.Keys | Where-Object { $hold.ContainsKey((Group-Name $_)) })
[IO.File]::WriteAllLines((Join-Path $PSScriptRoot 'held.txt'),[string[]]$skip,(New-Object Text.UTF8Encoding($true)))
# Only retire files positively identified as old, unchanged distribution files.
$remove = @($retired.Keys | Where-Object { !$hold.ContainsKey((Group-Name $_)) -and $retired[$_] -eq $old[$_] })
[IO.File]::WriteAllLines((Join-Path $PSScriptRoot 'retired.txt'),[string[]]@($remove | ForEach-Object { "$($old[$_]) $_" }),(New-Object Text.UTF8Encoding($true)))

# Only advance the baseline for files that will really be deployed. Keep the
# prior baseline for held packs, including poses removed from the new release.
$baseline = foreach ($name in @($old.Keys) + @($new.Keys) | Sort-Object -Unique) {
    $hash = if ($hold[(Group-Name $name)]) { $old[$name] } else { $new[$name] }
    if ($hash) { "$hash $name" }
}
[IO.File]::WriteAllLines((Join-Path $PSScriptRoot 'next.sha256'),[string[]]$baseline,(New-Object Text.UTF8Encoding($true)))
