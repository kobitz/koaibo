# Copies mascot sets for a build: only the images the set's XML references (plus shime1.png, used for
# previews) and its conf\ files. Source art, previews and notes stay in the repo.
# A set without its own XML uses the root conf\, so all of its top-level images are copied.
param(
    [Parameter(Mandatory = $true)][string]$Source,
    [Parameter(Mandatory = $true)][string]$Dest,
    [switch]$Single                # $Source is one set; otherwise it is img\ (loose icons + every set)
)
$ErrorActionPreference = "Stop"

function Copy-Into($file, $root, $dstRoot) {
    $target = Join-Path $dstRoot $file.FullName.Substring($root.Length).TrimStart('\', '/')
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $target) | Out-Null
    Copy-Item -LiteralPath $file.FullName -Destination $target -Force
}

function Copy-Set($src, $dst) {
    $root = (Resolve-Path -LiteralPath $src).Path.TrimEnd('\', '/')
    $conf = Join-Path $root "conf"
    $xml = @(); if (Test-Path -LiteralPath $conf) { $xml = @(Get-ChildItem -LiteralPath $conf -Filter *.xml -File) }
    $wanted = @{ "shime1.png" = $true }          # hashtable keys are case-insensitive
    foreach ($x in $xml) {
        foreach ($m in [regex]::Matches((Get-Content -LiteralPath $x.FullName -Raw), '/([^"/\\<>]+\.png)')) { $wanted[$m.Groups[1].Value] = $true }
    }
    $hasActions = @($xml | Where-Object { $_.Name -eq "actions.xml" }).Count -gt 0
    # The hidden Moves set generates actions from its catalog and loads sprites by filename at runtime.
    $dynamicMoves = (Split-Path -Leaf $root) -eq 'moves'
    Get-ChildItem -LiteralPath $root -Filter *.png -File | Where-Object {
        $dynamicMoves -or -not $hasActions -or $wanted.ContainsKey($_.Name)
    } | ForEach-Object { Copy-Into $_ $root $dst }
    # Dynamic LED expressions are referenced by ID, not by sprite filenames in
    # XML, so preserve their PNG templates even when unused sprites are pruned.
    $expressions = Join-Path $root "expressions"
    if (Test-Path -LiteralPath $expressions) {
        Get-ChildItem -LiteralPath $expressions -Filter *.png -File | ForEach-Object { Copy-Into $_ $root $dst }
        $customExpressions = Join-Path $expressions "custom"
        if (Test-Path -LiteralPath $customExpressions) {
            Get-ChildItem -LiteralPath $customExpressions -Filter *.png -File | ForEach-Object { Copy-Into $_ $root $dst }
        }
    }
    foreach ($f in $xml) { Copy-Into $f $root $dst }
    # Keep face-authoring guides alongside their XML definitions in distributed packs.
    if (Test-Path -LiteralPath $conf) {
        Get-ChildItem -LiteralPath $conf -Filter *.md -File | ForEach-Object { Copy-Into $_ $root $dst }
    }
    $dataFiles = @("hidden.txt", "hotkeys.properties")
    if ($dynamicMoves) {
        $dataFiles += @("moves.txt", "type-colors.txt", "types.txt", "roster.txt", "abilities.txt",
            "items.txt", "status.txt", "field.txt")
    }
    foreach ($n in $dataFiles) {
        $p = Join-Path $conf $n
        if (Test-Path -LiteralPath $p) { Copy-Into (Get-Item -LiteralPath $p) $root $dst }
    }
}

if ($Single) { Copy-Set $Source $Dest }
else {
    New-Item -ItemType Directory -Force -Path $Dest | Out-Null
    Get-ChildItem -LiteralPath $Source -File | Where-Object { $_.Extension -in @(".ico", ".png") } | ForEach-Object { Copy-Item -LiteralPath $_.FullName -Destination $Dest -Force }
    Get-ChildItem -LiteralPath $Source -Directory | Where-Object { $_.Name -ne "unused" } | ForEach-Object { Copy-Set $_.FullName (Join-Path $Dest $_.Name) }
}
