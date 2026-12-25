# Build the six XML/PNG packs and their installable archive with JDK 17 or newer.
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$dist = Join-Path $repo 'dist'
$archive = Join-Path $dist 'koaibo-dice-shimeji-ee.zip'
$javac = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/javac.exe' } else { 'javac' }
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/java.exe' } else { 'java' }
$dice = Join-Path $repo 'src/com/group_finity/mascot/dice'
$build = Join-Path $dist ('.dice-build-' + [Guid]::NewGuid().ToString('N'))
$classes = Join-Path $build 'classes'
$pack = Join-Path $build 'pack'
New-Item -ItemType Directory -Path $classes, $pack | Out-Null
try {
    & $javac --release 17 -encoding UTF-8 -d $classes "$dice/Polyhedron.java" "$dice/DieRenderer.java" "$dice/DieThemePainter.java" "$dice/DiceTheme.java" "$PSScriptRoot/GenerateDicePack.java"
    if ($LASTEXITCODE) { throw 'Dice generator compilation failed.' }
    & $java '-Djava.awt.headless=true' -cp $classes GenerateDicePack $pack
    if ($LASTEXITCODE) { throw 'Dice generation failed.' }
    Copy-Item -LiteralPath "$PSScriptRoot/README.md", "$repo/licence.txt" -Destination $pack
    Compress-Archive -Path "$pack/img", "$pack/README.md", "$pack/licence.txt" -DestinationPath "$build/pack.zip"
    Move-Item -LiteralPath "$build/pack.zip" -Destination $archive -Force
    Write-Output $archive
} finally {
    $resolvedBuild = (Resolve-Path -LiteralPath $build).Path
    if ($resolvedBuild.StartsWith((Resolve-Path -LiteralPath $dist).Path + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) {
        Remove-Item -LiteralPath $resolvedBuild -Recurse -Force
    }
}
