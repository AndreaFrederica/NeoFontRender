[CmdletBinding()]
param(
    [switch]$Baseline,
    [string]$GameDir,
    [string]$GradleUserHome
)

$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../..')).Path
if (-not $GameDir) {
    $GameDir = Join-Path $repo 'run/pipeline-benchmark'
}
$instance = (Resolve-Path -LiteralPath $GameDir).Path
$mods = Join-Path $instance 'mods'
if (-not (Test-Path -LiteralPath $mods -PathType Container)) {
    throw "Missing mods directory in the selected test instance: $mods"
}

$gradleArgs = @('--configure-on-demand', '-I', (Join-Path $PSScriptRoot 'launch.gradle'),
    "-Pcleanroom_dev_mods_dir=$mods", ':runClient', '--console=plain')
if ($GradleUserHome) {
    $gradleArgs = @('-g', $GradleUserHome) + $gradleArgs
}

$previousInstance = $env:NFR_F3_GAME_DIR
$previousManualMode = $env:NFR_F3_MANUAL
Push-Location -LiteralPath $repo
try {
    $env:NFR_F3_GAME_DIR = $instance
    $env:NFR_F3_MANUAL = if ($Baseline) { 'baseline' } else { 'batch' }
    & (Join-Path $repo 'gradlew.bat') @gradleArgs
    $gradleResult = $LASTEXITCODE
} finally {
    $env:NFR_F3_MANUAL = $previousManualMode
    $env:NFR_F3_GAME_DIR = $previousInstance
    Pop-Location
}
exit $gradleResult
