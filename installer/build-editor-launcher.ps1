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
$outfile = Join-Path $directoryPath 'Mascot Editor.exe'
$config.launch4jConfig.SelectSingleNode('jar').InnerText = $editorJar
$config.launch4jConfig.SelectSingleNode('outfile').InnerText = $outfile
$config.launch4jConfig.SelectSingleNode('icon').InnerText = Join-Path $repo 'img\icon-editor.ico'
$xml = Join-Path $directoryPath 'launch4j-editor.xml'
try {
    $config.Save($xml)
    & $compiler $xml
    if ($LASTEXITCODE -or !(Test-Path -LiteralPath $outfile -PathType Leaf)) {
        throw 'Launch4j failed to build Mascot Editor.exe.'
    }
} finally {
    if (Test-Path -LiteralPath $xml -PathType Leaf) {
        Remove-Item -LiteralPath $xml
    }
}
