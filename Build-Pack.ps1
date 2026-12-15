#requires -Version 5.1
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$BaseDirectory,
    [Parameter(Mandatory)][string]$Destination,
    [ValidateSet('client', 'server')][string]$Side = 'client',
    [ValidateSet('standard', 'low')][string]$Preset = 'standard',
    [string[]]$CacheDirectory = @(),
    [string]$JavaExecutable = 'java'
)

$ErrorActionPreference = 'Stop'
$base = (Get-Item -LiteralPath $BaseDirectory).FullName
$destinationPath = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($Destination)
if ($Preset -eq 'low' -and $Side -ne 'client') { throw 'The low preset applies only to the client.' }
if (Test-Path -LiteralPath $destinationPath) { throw 'Use a new destination directory.' }
if ($Side -eq 'client') {
    $java = Get-Command $JavaExecutable -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $java) { throw 'The client builder needs JDK 21. Set -JavaExecutable to its java.exe if Java is not on PATH.' }
    $javaModules = & $java.Source --list-modules
    if ($LASTEXITCODE -ne 0 -or -not ($javaModules -match '^jdk\.compiler@21(?:\.|$)')) {
        throw 'The client builder needs Java 21 with the jdk.compiler module. Set -JavaExecutable to a JDK 21 java.exe.'
    }
}
foreach ($directory in 'mods', 'config', 'defaultconfigs', 'kubejs') {
    if (-not (Test-Path -LiteralPath (Join-Path $base $directory) -PathType Container)) {
        throw "The installed The Modern Colony 3.0.1 profile must contain $directory."
    }
}

$mods = Get-Content -LiteralPath (Join-Path $PSScriptRoot "$Side.mods.json") -Raw | ConvertFrom-Json
$index = @{}
$sources = @((Join-Path $base 'mods')) + $CacheDirectory
foreach ($directory in $sources) {
    foreach ($file in Get-ChildItem -LiteralPath $directory -Filter '*.jar' -File) {
        $hash = (Get-FileHash -LiteralPath $file.FullName -Algorithm SHA1).Hash
        $index[$hash] = $file.FullName
    }
}
$missing = @($mods | Where-Object { -not $_.download -and -not $index.ContainsKey($_.sha1) })
if ($missing.Count) {
    $names = ($missing | ForEach-Object file) -join "`n"
    throw "Install the exact CurseForge base 3.0.1 or add the following files to a cache directory:`n$names"
}

$parent = Split-Path -Parent $destinationPath
New-Item -Path $parent -ItemType Directory -Force | Out-Null
$staging = Join-Path $parent ('.hydro-build-' + [guid]::NewGuid())
try {
    $modDirectory = Join-Path $staging 'mods'
    New-Item -Path $modDirectory -ItemType Directory -Force | Out-Null
    foreach ($mod in $mods) {
        $target = Join-Path $modDirectory $mod.file
        if ($index.ContainsKey($mod.sha1)) {
            Copy-Item -LiteralPath $index[$mod.sha1] -Destination $target
        } else {
            Invoke-WebRequest -UseBasicParsing -Uri $mod.download -OutFile $target
        }
        if ((Get-FileHash -LiteralPath $target -Algorithm SHA1).Hash -ne $mod.sha1) {
            throw "Hash mismatch: $($mod.file)"
        }
    }

    foreach ($directory in 'config', 'defaultconfigs', 'kubejs') {
        Copy-Item -LiteralPath (Join-Path $base $directory) -Destination $staging -Recurse
    }
    $config = Join-Path $staging 'config'
    $overrides = Join-Path $PSScriptRoot 'overrides/config'
    foreach ($name in 'dynamicwaters-common.toml', 'streamsreflowing.properties', 'flowing_fluids.json', 'flowing_fluids_launch.json') {
        Copy-Item -LiteralPath (Join-Path $overrides $name) -Destination $config -Force
    }
    if ($Side -eq 'client') {
        $asm = Join-Path $staging 'asm-9.8.jar'
        $asmUrl = 'https://repo.maven.apache.org/maven2/org/ow2/asm/asm/9.8/asm-9.8.jar'
        Invoke-WebRequest -UseBasicParsing -Uri $asmUrl -OutFile $asm
        $asmSha256 = '876eab6a83daecad5ca67eb9fcabb063c97b5aeb8cf1fca7a989ecde17522051'
        if ((Get-FileHash -LiteralPath $asm -Algorithm SHA256).Hash -ne $asmSha256) {
            throw 'Hash mismatch: ASM 9.8'
        }
        $original = Join-Path $modDirectory 'Reoreganized%201.21.1-4.4.1.jar'
        $patched = Join-Path $staging 'Reoreganized-patched.jar'
        $patcher = Join-Path $PSScriptRoot 'tools/ReoreganizedPonderFix.java'
        & $java.Source '-cp' $asm $patcher $original $patched
        if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $patched -PathType Leaf)) {
            throw 'Failed to apply the Reoreganized Ponder fix.'
        }
        Copy-Item -LiteralPath $patched -Destination $original -Force
        Remove-Item -LiteralPath @($patched, $asm)

        $options = Get-Content -LiteralPath (Join-Path $PSScriptRoot "presets/$Preset.json") -Raw | ConvertFrom-Json
        $lines = $options.minecraft.PSObject.Properties | ForEach-Object { "$($_.Name):$("$($_.Value)".ToLowerInvariant())" }
        [IO.File]::WriteAllLines((Join-Path $staging 'options.txt'), [string[]]$lines)
        $winds = Get-Content -LiteralPath (Join-Path $overrides 'aeronauticswinds-client.toml') -Raw
        $wake = "$($options.shipWakes)".ToLowerInvariant()
        $winds = $winds -replace '(?m)^(\s*shipWakes\s*=\s*)(?:true|false)', ('${1}' + $wake)
        [IO.File]::WriteAllText((Join-Path $config 'aeronauticswinds-client.toml'), $winds)
    } else {
        $datapacks = Join-Path $staging 'world/datapacks'
        New-Item -Path $datapacks -ItemType Directory -Force | Out-Null
        Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'server/datapacks/hydromechanics-data-fixes') -Destination $datapacks -Recurse
        Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'server/server.properties') -Destination $staging
    }
    Move-Item -LiteralPath $staging -Destination $destinationPath
    Write-Output "Built $Side with $($mods.Count) verified mods: $destinationPath"
} finally {
    if (Test-Path -LiteralPath $staging) {
        Remove-Item -LiteralPath $staging -Recurse -Force
    }
}
