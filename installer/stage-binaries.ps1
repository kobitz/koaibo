param(
    [Parameter(Mandatory)][string]$Launch4j,
    [string]$Destination = (Join-Path $PSScriptRoot '..\dist\release-input')
)
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
$jar = Get-Item -LiteralPath (Join-Path $repo 'target\koaibo.jar')
$compiler = (Get-Item -LiteralPath $Launch4j).FullName
# A fresh directory prevents a stale EXE or personal support file entering the package.
$stage = New-Item -ItemType Directory -Path $Destination -ErrorAction Stop
Copy-Item -LiteralPath $jar.FullName -Destination $stage.FullName
$config = [xml]@"
<launch4jConfig>
  <dontWrapJar>false</dontWrapJar>
  <headerType>gui</headerType>
  <jar>input</jar>
  <outfile>output</outfile>
  <icon>icon</icon>
  <chdir>.</chdir>
  <jre>
    <path>jre</path>
    <requires64Bit>true</requires64Bit>
    <minVersion>17</minVersion>
    <opt>-Xms256m</opt>
    <opt>-Xmx768m</opt>
    <opt>-XX:+UseG1GC</opt>
    <opt>-XX:MaxGCPauseMillis=10</opt>
    <opt>-XX:G1HeapRegionSize=1m</opt>
    <opt>-XX:+TieredCompilation</opt>
    <opt>-XX:+UseStringDeduplication</opt>
    <opt>-Djavax.accessibility.assistive_technologies=</opt>
    <opt>-Dsun.java2d.d3d=false</opt>
  </jre>
</launch4jConfig>
"@
$config.launch4jConfig.jar = [string](Join-Path $stage.FullName 'koaibo.jar')
$config.launch4jConfig.outfile = [string](Join-Path $stage.FullName 'koaibo.exe')
$config.launch4jConfig.icon = [string](Join-Path $repo 'img\icon.ico')
$xml = Join-Path $stage.FullName 'launch4j.xml'
$config.Save($xml)
& $compiler $xml
if ($LASTEXITCODE) { throw 'Launch4j failed.' }
& (Join-Path $PSScriptRoot 'check-binary-pair.ps1') -Directory $stage.FullName
& (Join-Path $PSScriptRoot 'build-editor-launcher.ps1') -Launch4j $compiler -Directory $stage.FullName
