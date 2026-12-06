param([Parameter(Mandatory)][string]$Directory)
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSHOME 'Modules\Microsoft.PowerShell.Utility') -ErrorAction Stop
$jar = Get-Item -LiteralPath (Join-Path $Directory 'koaibo.jar')
$exe = [IO.File]::OpenRead((Resolve-Path -LiteralPath (Join-Path $Directory 'koaibo.exe')).Path)
$sha = [Security.Cryptography.SHA256]::Create()
try {
    if (!$jar.Length -or $exe.Length -le $jar.Length -or $exe.ReadByte() -ne 77 -or $exe.ReadByte() -ne 90) {
        throw 'Expected a Launch4j executable with an embedded JAR.'
    }
    $exe.Position = $exe.Length - $jar.Length
    $embedded = [BitConverter]::ToString($sha.ComputeHash($exe)).Replace('-','')
    if ($embedded -ne (Get-FileHash -LiteralPath $jar.FullName).Hash) {
        throw 'Embedded JAR differs from koaibo.jar. Restage both from one build.'
    }
    Write-Host "Verified embedded and standalone JAR SHA-256 $embedded"
} finally { $sha.Dispose(); $exe.Dispose() }
