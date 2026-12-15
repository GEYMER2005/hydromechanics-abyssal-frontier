#requires -Version 5.1
[CmdletBinding()]
param([Parameter(Mandatory)][string]$ProfileDirectory)

$ErrorActionPreference = 'Stop'
$profile = (Get-Item -LiteralPath $ProfileDirectory).FullName
$mods = Join-Path $profile 'mods'
$config = Join-Path $profile 'config'
$legacy = Join-Path $mods 'flowing_fluids-1.0.8-1.21-neoforge.jar'
$next = Join-Path $mods 'flowing_fluids-2.0.3-1.21-neoforge.jar'
$launch = Join-Path $config 'flowing_fluids_launch.json'
$manifest = Get-Content -LiteralPath (Join-Path $PSScriptRoot '../client.mods.json') -Raw | ConvertFrom-Json
$release = $manifest | Where-Object file -eq (Split-Path -Leaf $next)
if (-not (Test-Path -LiteralPath $config -PathType Container) -or -not $release) {
    throw 'The target must be an existing Hydromechanics profile and the release manifest must be available.'
}
if (-not (Test-Path -LiteralPath $legacy -PathType Leaf)) {
    if ((Test-Path -LiteralPath $next -PathType Leaf) -and
            (Get-FileHash -LiteralPath $next -Algorithm SHA1).Hash -ieq $release.sha1 -and
            (Test-Path -LiteralPath $launch -PathType Leaf) -and
            (Get-Content -LiteralPath $launch -Raw | ConvertFrom-Json).leveledWaterloggingMaxBlockStates -eq 0) {
        Write-Output 'Flowing Fluids 2.0.3 is already installed with the matching launch setting.'
        return
    }
    throw 'The expected Flowing Fluids 1.0.8 jar was not found.'
}
$enabledJars = @(Get-ChildItem -LiteralPath $mods -Filter 'flowing_fluids*.jar' -File)
if ($enabledJars.Count -ne 1) { throw 'Multiple enabled Flowing Fluids jars were found.' }

$rollback = Join-Path $profile ('water-upgrade-backup-' + (Get-Date -Format 'yyyyMMdd-HHmmssfff'))
New-Item -Path $rollback -ItemType Directory | Out-Null
$download = Join-Path $rollback $release.file
$oldConfig = Join-Path $rollback 'flowing_fluids_launch.json'
$oldJar = Join-Path $rollback (Split-Path -Leaf $legacy)
$hadLaunchConfig = Test-Path -LiteralPath $launch -PathType Leaf
if ($hadLaunchConfig) { Copy-Item -LiteralPath $launch -Destination $oldConfig }
Invoke-WebRequest -UseBasicParsing -Uri $release.download -OutFile $download
if ((Get-FileHash -LiteralPath $download -Algorithm SHA1).Hash -ine $release.sha1) {
    throw 'The downloaded jar does not match the release manifest.'
}

Move-Item -LiteralPath $legacy -Destination $oldJar
try {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot '../overrides/config/flowing_fluids_launch.json') -Destination $launch -Force
    Move-Item -LiteralPath $download -Destination $next
} catch {
    if ($hadLaunchConfig) { Copy-Item -LiteralPath $oldConfig -Destination $launch -Force }
    elseif (Test-Path -LiteralPath $launch) { Remove-Item -LiteralPath $launch }
    Move-Item -LiteralPath $oldJar -Destination $legacy
    throw
}
Write-Output "Installed Flowing Fluids 2.0.3. Previous client files: $rollback"
