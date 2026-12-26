param([Parameter(Mandatory)][string]$Directory)
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSHOME 'Modules\Microsoft.PowerShell.Utility') -ErrorAction Stop
function Assert-Wrapper($jarPath, $exeName) {
    $jar = Get-Item -LiteralPath $jarPath
    $exe = [IO.File]::OpenRead((Resolve-Path -LiteralPath (Join-Path $Directory $exeName)).Path)
    $sha = [Security.Cryptography.SHA256]::Create()
    try {
        if (!$jar.Length -or $exe.Length -le $jar.Length -or $exe.ReadByte() -ne 77 -or $exe.ReadByte() -ne 90) {
            throw 'Expected a Launch4j executable with an embedded JAR.'
        }
        $exe.Position = $exe.Length - $jar.Length
        $embedded = [BitConverter]::ToString($sha.ComputeHash($exe)).Replace('-','')
        if ($embedded -ne (Get-FileHash -LiteralPath $jar.FullName).Hash) {
            throw "Embedded JAR mismatch in $exeName. Restage from one build."
        }
        Write-Host "Verified embedded and standalone JAR SHA-256 $embedded"
    } finally { $sha.Dispose(); $exe.Dispose() }
}
Assert-Wrapper (Join-Path $Directory 'koaibo.jar') 'koaibo.exe'
Assert-Wrapper (Join-Path $PSScriptRoot '..\target\mascot-editor.jar') 'Mascot Editor.exe'
