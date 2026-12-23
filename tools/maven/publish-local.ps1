[CmdletBinding()]
param(
    [string]$EnvFile = (Join-Path $PWD ".env"),
    [switch]$Upload,
    [string[]]$Artifacts
)

$ErrorActionPreference = "Stop"
if (-not (Test-Path -LiteralPath $EnvFile)) {
    throw "Missing $EnvFile. Copy .env.example to .env and fill in local values."
}

foreach ($line in Get-Content -LiteralPath $EnvFile) {
    if ($line -match '^\s*#' -or $line -notmatch '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)\s*$') { continue }
    $name = $Matches[1]
    $value = $Matches[2].Trim()
    if ($value.Length -ge 2 -and (($value[0] -eq '"' -and $value[-1] -eq '"') -or ($value[0] -eq "'" -and $value[-1] -eq "'"))) {
        $value = $value.Substring(1, $value.Length - 2)
    }
    [Environment]::SetEnvironmentVariable($name, $value, "Process")
}

foreach ($required in @("CENTRAL_SIGNING_FINGERPRINT", "CENTRAL_SIGNING_KEY_FILE", "REVO_FONT_TAG", "REVO_UI_TAG", "REVO_TYPST_TAG")) {
    if (-not [Environment]::GetEnvironmentVariable($required)) { throw "Missing $required in $EnvFile" }
}

$root = (Resolve-Path (Join-Path $PSScriptRoot "../..")).Path
$gnupg = Join-Path $root "tools/maven/local-gnupg"
New-Item -ItemType Directory -Force -Path $gnupg | Out-Null
$env:GNUPGHOME = $gnupg
gpg --batch --import $env:CENTRAL_SIGNING_KEY_FILE
if ($LASTEXITCODE -ne 0) { throw "Could not import the local Maven signing key" }

$assetRoot = Join-Path $root "build/central-inputs"
foreach ($entry in @(
    @($env:REVO_FONT_TAG, "main"),
    @($env:REVO_UI_TAG, "uie"),
    @($env:REVO_TYPST_TAG, "typst")
)) {
    $target = Join-Path $assetRoot $entry[1]
    New-Item -ItemType Directory -Force -Path $target | Out-Null
    gh release download $entry[0] --repo AndreaFrederica/NeoFontRender --dir $target --clobber
    if ($LASTEXITCODE -ne 0) { throw "Could not download release $($entry[0])" }
}

$arguments = @(
    "tools/maven/central_bundle.py",
    "--font-tag", $env:REVO_FONT_TAG,
    "--ui-tag", $env:REVO_UI_TAG,
    "--typst-tag", $env:REVO_TYPST_TAG,
    "--assets", "build/central-inputs",
    "--output", "build/maven-central.zip",
    "--signing-key", $env:CENTRAL_SIGNING_FINGERPRINT
)
if ($Artifacts) { $arguments += @("--only") + $Artifacts }
python @arguments
if ($LASTEXITCODE -ne 0) { throw "Maven bundle creation failed" }

if ($Upload) {
    foreach ($required in @("CENTRAL_TOKEN_USERNAME", "CENTRAL_TOKEN_PASSWORD")) {
        if (-not [Environment]::GetEnvironmentVariable($required)) { throw "Missing $required in $EnvFile" }
    }
    $pair = "{0}:{1}" -f $env:CENTRAL_TOKEN_USERNAME, $env:CENTRAL_TOKEN_PASSWORD
    $token = [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes($pair))
    $response = curl.exe --fail-with-body --silent --show-error -H "Authorization: Bearer $token" -F "bundle=@build/maven-central.zip" "https://central.sonatype.com/api/v1/publisher/upload?publishingType=USER_MANAGED"
    if ($LASTEXITCODE -ne 0) { throw "Central Portal upload failed" }
    Write-Host "Central Portal deployment: $response"
}
