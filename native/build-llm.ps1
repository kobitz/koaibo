param(
    [Parameter(Mandatory=$true)][string]$LlamaSource,
    [Parameter(Mandatory=$true)][string]$RuntimeZip,
    [Parameter(Mandatory=$true)][string]$Zig
)
$ErrorActionPreference = 'Stop'
$expectedCommit = '7dcd1aff83d2f34f4187b7c38f5e3c84554e5ee4'
$expectedZip = '8e5b4526a10411c437d0d7bf90ffded96e4b38f66c10b5ef71ac81e3fc6bc471'
$commit = (git -C $LlamaSource rev-parse HEAD).Trim()
if ($LASTEXITCODE -ne 0 -or $commit -ne $expectedCommit) { throw 'Use the pinned llama.cpp b13408 source.' }
if ((Get-FileHash -LiteralPath $RuntimeZip -Algorithm SHA256).Hash.ToLowerInvariant() -ne $expectedZip) {
    throw 'Unexpected Windows Vulkan runtime archive checksum.'
}
$version = (& $Zig version).Trim()
if ($LASTEXITCODE -ne 0 -or $version -ne '0.17.1') { throw 'Use Zig 0.17.1.' }
$work = Join-Path ([System.IO.Path]::GetTempPath()) ('koaibo-llm-build-' + [guid]::NewGuid())
New-Item -ItemType Directory $work | Out-Null
Expand-Archive -LiteralPath $RuntimeZip -DestinationPath $work
$destination = Join-Path $PSScriptRoot 'bin/llm'
New-Item -ItemType Directory -Force $destination | Out-Null
$source = Join-Path $PSScriptRoot 'koaibo_llm.c'
$bridge = Join-Path $work 'koaibo_llm.dll'
& $Zig cc -shared -O2 -Wno-deprecated-declarations "-I$LlamaSource/include" "-I$LlamaSource/ggml/include" "-I$LlamaSource/tools/mtmd" $source (Join-Path $work 'llama.dll') (Join-Path $work 'ggml.dll') (Join-Path $work 'mtmd.dll') -o $bridge
if ($LASTEXITCODE -ne 0) { throw 'Bridge compilation failed.' }
$files = Get-ChildItem -LiteralPath $work -Filter '*.dll' | Where-Object {
    $_.Name -match '^(ggml.*|llama|mtmd|libomp)\.dll$' -and $_.Name -ne 'ggml-rpc.dll'
}
foreach ($file in $files) { Copy-Item -LiteralPath $file.FullName -Destination $destination -Force }
Copy-Item -LiteralPath $bridge -Destination $destination -Force
Copy-Item -LiteralPath (Join-Path $LlamaSource 'LICENSE') -Destination (Join-Path $destination 'LICENSE-llama.cpp.txt') -Force
Copy-Item -LiteralPath (Join-Path $work 'LICENSE-LLVM-OpenMP') -Destination (Join-Path $destination 'LICENSE-LLVM-OpenMP.txt') -Force
Get-ChildItem -LiteralPath $destination -Filter '*.dll' | Sort-Object Name | ForEach-Object {
    "$($_.Name) $((Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant())"
} | Set-Content -LiteralPath (Join-Path $destination 'manifest.txt') -Encoding ascii
Write-Host "Built embedded runtime in $destination. Temporary build files are in $work."
