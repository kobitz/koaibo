param(
    [Parameter(Mandatory)][string]$Launch4j,
    [Parameter(Mandatory)][string]$Directory
)
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
$compiler = (Get-Item -LiteralPath $Launch4j).FullName
$directoryPath = (Get-Item -LiteralPath $Directory).FullName
$editorJar = (Get-Item -LiteralPath (Join-Path $repo 'target\mascot-editor.jar')).FullName

$config = [xml]@"
<launch4jConfig>
  <dontWrapJar>false</dontWrapJar>
  <headerType>gui</headerType>
  <jar>input</jar>
  <outfile>output</outfile>
  <errTitle>Mascot Editor</errTitle>
  <icon>icon</icon>
  <chdir>.</chdir>
  <stayAlive>true</stayAlive>
  <jre>
    <path>jre;%JAVA_HOME%;%PATH%</path>
    <requires64Bit>true</requires64Bit>
    <minVersion>17</minVersion>
  </jre>
</launch4jConfig>
"@
# Launch4j may remove its output on failure. Never give it the live launcher.
$destination = Join-Path $directoryPath 'Mascot Editor.exe'
$prefix = Join-Path $directoryPath ('launch4j-editor-' + [guid]::NewGuid().ToString('N'))
$outfile = "$prefix.exe"
$config.launch4jConfig.SelectSingleNode('jar').InnerText = $editorJar
$config.launch4jConfig.SelectSingleNode('outfile').InnerText = $outfile
$config.launch4jConfig.SelectSingleNode('icon').InnerText = Join-Path $repo 'img\icon-editor.ico'
$xml = "$prefix.xml"
try {
    $config.Save($xml)
    & $compiler $xml
    if ($LASTEXITCODE -or !(Test-Path -LiteralPath $outfile -PathType Leaf)) {
        throw 'Launch4j failed to build Mascot Editor.exe.'
    }

    # Publish in one same-volume operation. Retry short file locks, never kill the editor.
    $installed = $false
    for ($attempt = 0; ; $attempt++) {
        try {
            if ([IO.File]::Exists($destination)) {
                [IO.File]::Replace($outfile, $destination, "$prefix.bak")
            } else {
                [IO.File]::Move($outfile, $destination)
            }
            $installed = $true
            break
        } catch [IO.IOException], [UnauthorizedAccessException] {
            if ($attempt -ge 8) {
                throw "Cannot install Mascot Editor.exe. Save your work, close the editor and retry. $($_.Exception.Message)"
            }
            Start-Sleep -Milliseconds 250
        }
    }
} finally {
    $cleanup = @($xml, $outfile)
    if ($installed) { $cleanup += "$prefix.bak" }
    foreach ($file in $cleanup) {
        if (Test-Path -LiteralPath $file -PathType Leaf) {
            try { Remove-Item -LiteralPath $file } catch { Write-Warning $_.Exception.Message }
        }
    }
}
