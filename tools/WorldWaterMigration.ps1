#requires -Version 5.1
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$ServerDirectory,
    [Parameter(Mandatory)][string]$WorldCopy,
    [Parameter(Mandatory)][string]$JavaExecutable,
    [ValidateSet('scan', 'apply', 'verify')][string]$Mode = 'scan',
    [string]$OriginalWorldCopy
)

$ErrorActionPreference = 'Stop'
$libraries = Join-Path (Get-Item -LiteralPath $ServerDirectory).FullName 'libraries'
$minecraft = Join-Path $libraries 'net/minecraft/server/1.21.1-20240808.144430/server-1.21.1-20240808.144430-srg.jar'
$neoForge = Join-Path $libraries 'net/neoforged/neoforge/21.1.264/neoforge-21.1.264-server.jar'
foreach ($required in $minecraft, $neoForge, $JavaExecutable) {
    if (-not (Test-Path -LiteralPath $required -PathType Leaf)) { throw "Required file missing: $required" }
}

$dependencyDirectories = @(
    'com/google/guava', 'com/google/code/gson', 'com/mojang', 'org/apache/commons',
    'commons-io', 'io/netty', 'it/unimi', 'org/slf4j', 'org/joml', 'org/lz4', 'net/neoforged/neoform'
)
$classPath = @($minecraft)
foreach ($directory in $dependencyDirectories) {
    $path = Join-Path $libraries $directory
    if (Test-Path -LiteralPath $path) {
        $classPath += Get-ChildItem -LiteralPath $path -Filter '*.jar' -Recurse -File | ForEach-Object FullName
    }
}
$classPath += $neoForge

$world = (Get-Item -LiteralPath $WorldCopy).FullName
$worldArguments = @($world)
if ($Mode -eq 'verify') {
    if (-not $OriginalWorldCopy) { throw 'Verification requires -OriginalWorldCopy.' }
    $worldArguments = @((Get-Item -LiteralPath $OriginalWorldCopy).FullName, $world)
}
& $JavaExecutable -cp ($classPath -join [IO.Path]::PathSeparator) `
    (Join-Path $PSScriptRoot 'WorldWaterMigration.java') $Mode @worldArguments
if ($LASTEXITCODE -ne 0) { throw "Water migration exited with code $LASTEXITCODE" }
