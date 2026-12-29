# Run from any directory with JAVA_HOME pointing to a JDK that supports release 17.
param([switch]$ListTests)
$ErrorActionPreference = 'Stop'
$repo = $PSScriptRoot
$testRoot = Join-Path $repo 'test'
$sources = @(Get-ChildItem $testRoot -Recurse -File -Filter *.java)
$tests = @($sources | Where-Object BaseName -like '*Test' | Sort-Object FullName | ForEach-Object {
    $_.FullName.Substring($testRoot.Length + 1) -replace '\.java$','' -replace '[\\/]','.'
})
if (!$tests) { throw 'No tests found.' }
$expected = @(Get-Content (Join-Path $testRoot 'expected-suites.txt'))
if (!$expected) { throw 'Expected suite list is empty.' }
$missing = @($expected | Where-Object { $_ -cnotin $tests })
if ($missing) { throw "Missing expected suites: $($missing -join ', ')" }
if ($ListTests) { $tests; exit 0 }
if (!$env:JAVA_HOME) { throw 'Set JAVA_HOME to the JDK directory.' }
$suffix = if ($env:OS -eq 'Windows_NT') { '.exe' } else { '' }
$java = Join-Path $env:JAVA_HOME "bin/java$suffix"
$javac = Join-Path $env:JAVA_HOME "bin/javac$suffix"
if (!(Test-Path $javac)) { throw "Missing compiler: $javac" }
& ant -f (Join-Path $repo 'build.xml') jar
if ($LASTEXITCODE) { throw 'Ant build failed.' }

$run = Join-Path $repo ('target\regression\' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $run | Out-Null
Push-Location $run
try {
    New-Item -ItemType Directory -Path classes,fixtures | Out-Null
    # Include tracked and new nonignored inputs; use working-tree bytes.
    $fixtures = git -C $repo -c core.quotepath=false ls-files --cached --others --exclude-standard -- conf img ':(exclude)img/Bitz' ':(exclude)img/Hu Tihu'
    if ($LASTEXITCODE -or !$fixtures) { throw 'Cannot enumerate project fixtures.' }
    foreach ($file in $fixtures) {
        if ($file -match '(?:^|/)(?:api\.properties|memory\.json(?:\.bak)?|chat\.log|relationship_journal\.txt)$') { continue }
        $source = Join-Path $repo $file
        if (!(Test-Path -LiteralPath $source -PathType Leaf)) { continue }
        $destination = Join-Path "$run\fixtures" $file
        [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($destination)) | Out-Null
        Copy-Item -LiteralPath $source -Destination $destination
    }
    $classpath = @("$repo/target/classes", "$repo/target/mascot-editor.jar", "$repo/lib/*") -join [IO.Path]::PathSeparator
    $runtime = @("$run/classes", $classpath, 'conf', '.') -join [IO.Path]::PathSeparator
    & $javac --release 17 -encoding UTF-8 -cp $classpath -d classes $sources.FullName
    if ($LASTEXITCODE) { throw 'Test compilation failed.' }
    $failures = @()
    foreach ($class in $tests) {
        $work = Join-Path $run $class
        Copy-Item -LiteralPath "$run\fixtures" -Destination $work -Recurse
        Push-Location $work
        try {
            New-Item -ItemType Directory -Path home,tmp | Out-Null
            & $java -ea '-Djava.awt.headless=true' "-Duser.home=$work/home" "-Djava.io.tmpdir=$work/tmp" -cp $runtime $class
        } finally { Pop-Location }
        if ($LASTEXITCODE) {
            Write-Host "FAIL $class ($LASTEXITCODE)"
            $failures += $class
        } else { Write-Host "PASS $class" }
    }
    Write-Host "$($tests.Count - $failures.Count)/$($tests.Count) passed. Failures: $($failures -join ', ')"
    if ($failures.Count) { exit 1 }
} finally { Pop-Location }
