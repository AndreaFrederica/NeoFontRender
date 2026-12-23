[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('font', 'ui', 'ui-extras', 'ui-controller', 'ui-server', 'electric-elytra', 'mui-xml-showcase', 'mui', 'typst')]
    [string]$Target,

    [Parameter(Mandatory = $true)]
    [string]$Tag,

    [string]$Repository = '',
    [string]$ApiBase = 'https://lunapost.sirrus.cc/api/v1',
    [string]$WorkDir = '',
    [switch]$Replace,
    [switch]$DryRun
)

$ErrorActionPreference = 'Stop'

$slug = switch ($Target) {
    'font' { 'neo-font-render' }
    'ui' { 'revo-ui' }
    'ui-extras' { 'revo-ui-extras' }
    'ui-controller' { 'revo-ui-controller' }
    'ui-server' { 'revo-ui-server' }
    'electric-elytra' { 'electric-elytra' }
    'mui-xml-showcase' { 'mui-xml-showcase' }
    'mui' { 'modularui' }
    'typst' { 'revo-typst' }
}
if ([string]::IsNullOrWhiteSpace($Repository)) {
    $Repository = if ($Target -eq 'mui') { 'AndreaFrederica/ModularUI' } else { 'AndreaFrederica/NeoFontRender' }
}
$version = if ($Tag -match '^(?:uie|typst|electric-elytra|uie-server)/(.+)$') {
    $Matches[1]
} elseif ($Tag -match '^v(.+)$') {
    $Matches[1]
} else {
    $Tag
}
$versionId = "$slug-$version"

$token = if ($null -eq $env:LUNAPOST_PUBLISH_TOKEN) { '' } else { ($env:LUNAPOST_PUBLISH_TOKEN -replace '[^A-Za-z0-9_.-]', '') }
if (-not $DryRun -and [string]::IsNullOrWhiteSpace($token)) {
    throw 'Missing LUNAPOST_PUBLISH_TOKEN environment variable.'
}

$headers = if ([string]::IsNullOrWhiteSpace($token)) { @{} } else { @{ Authorization = "Bearer $token" } }

function Send-LunaPostJson([string]$Url, $Data) {
    $json = $Data | ConvertTo-Json -Depth 15
    return Invoke-RestMethod -Method Post -Uri $Url -Headers $headers -ContentType 'application/json; charset=utf-8' -Body $json
}

function Get-FileDescription([string]$FileName) {
    $loaderHint = if ($FileName -like '*-otl.jar') { ' (Outlands)' } else { ' (Cleanroom)' }
    if ($FileName -like 'neofontrender-*-full*.jar') { return "NeoFontRender Full$loaderHint" }
    if ($FileName -like 'neofontrender-*-core*.jar') { return "NeoFontRender Core$loaderHint" }
    if ($FileName -like 'neofontrender-resources-*.jar') { return 'NeoFontRender Resources' }
    if ($FileName -like 'neofontrender-ui-enhancements-extras-*.jar') { return "Revo UI Extras$loaderHint" }
    if ($FileName -like 'neofontrender-ui-enhancements-controller-*.jar') { return "Revo UI Controller$loaderHint" }
    if ($FileName -like 'neofontrender-ui-enhancements-server-*.jar') { return "Revo UI Server$loaderHint" }
    if ($FileName -like 'neofontrender-ui-enhancements-*.jar') { return "Revo UI$loaderHint" }
    if ($FileName -like 'neofontrender-electric-elytra-*.jar') { return "Electric Elytra$loaderHint" }
    if ($FileName -like 'neofontrender-mui-xml-showcase-*.jar') { return "ModularUI XML Showcase$loaderHint" }
    if ($FileName -like 'neofontrender-typst-renderer-*.jar') { return "Revo Typst$loaderHint" }
    if ($FileName -like 'modularui-*.jar') { return "ModularUI Fork$loaderHint" }
    return $FileName
}

function Upload-ToLunaPost([System.IO.FileInfo]$JarFile, [string]$Sha256Lower) {
    $upload = Send-LunaPostJson "$ApiBase/publish/uploads?project=$slug" @{
        filename = $JarFile.Name
        size = $JarFile.Length
        sha256 = $Sha256Lower
        contentType = 'application/java-archive'
    }
    $uri = "$ApiBase/publish/uploads/$($upload.uploadId)"
    if ($upload.uploadUrl -ne $uri) {
        throw "Unexpected uploadUrl '$($upload.uploadUrl)', expected '$uri'."
    }
    if (-not $upload.partSize) {
        $done = Invoke-RestMethod -Method Put -Uri $uri -Headers $headers -ContentType 'application/octet-stream' -InFile $JarFile.FullName
    } else {
        $stream = $JarFile.OpenRead()
        $parts = @()
        try {
            $number = 1
            while ($stream.Position -lt $stream.Length) {
                $length = [int][Math]::Min([long]$upload.partSize, ($stream.Length - $stream.Position))
                $buf = [byte[]]::new($length)
                $offset = 0
                while ($offset -lt $length) {
                    $n = $stream.Read($buf, $offset, $length - $offset)
                    if (-not $n) { throw "Unexpected EOF reading $($JarFile.Name)" }
                    $offset += $n
                }
                $part = Invoke-RestMethod -Method Put -Uri "$uri/parts/$number" -Headers $headers -ContentType 'application/octet-stream' -Body $buf
                $parts += @{ partNumber = $number; etag = $part.etag }
                $number++
            }
        } finally {
            $stream.Dispose()
        }
        $done = Send-LunaPostJson "$uri/complete" @{ parts = $parts }
    }
    if ($done.status -ne 'complete') {
        throw "Upload did not complete for $($JarFile.Name): status=$($done.status)"
    }
    return $upload.uploadId
}

if ([string]::IsNullOrWhiteSpace($WorkDir)) {
    $WorkDir = Join-Path ([System.IO.Path]::GetTempPath()) "lunapost-$slug-$version-$([Guid]::NewGuid().ToString('N').Substring(0, 8))"
}
New-Item -ItemType Directory -Force -Path $WorkDir | Out-Null

$releaseJson = gh release view $Tag -R $Repository --json assets,body,publishedAt
if ($LASTEXITCODE -ne 0) {
    throw "Failed to fetch GitHub release '$Tag' from '$Repository'."
}
function Test-MatchesTarget([string]$FileName, [string]$TargetName) {
    switch ($TargetName) {
        'font' { return $FileName -like 'neofontrender-*.jar' -and $FileName -notlike 'neofontrender-ui-enhancements-*' -and $FileName -notlike 'neofontrender-electric-elytra-*' -and $FileName -notlike 'neofontrender-mui-xml-showcase-*' -and $FileName -notlike 'neofontrender-typst-renderer-*' }
        'ui' { return $FileName -match '^neofontrender-ui-enhancements-[0-9]+\.[0-9]+\.[0-9]+(?:-otl)?\.jar$' }
        'ui-extras' { return $FileName -like 'neofontrender-ui-enhancements-extras-*.jar' }
        'ui-controller' { return $FileName -like 'neofontrender-ui-enhancements-controller-*.jar' }
        'ui-server' { return $FileName -like 'neofontrender-ui-enhancements-server-*.jar' }
        'electric-elytra' { return $FileName -like 'neofontrender-electric-elytra-*.jar' }
        'mui-xml-showcase' { return $FileName -like 'neofontrender-mui-xml-showcase-*.jar' }
        'mui' { return $FileName -match '^modularui-[0-9]+\.[0-9]+\.[0-9]+(?:-otl)?\.jar$' }
        'typst' { return $FileName -like 'neofontrender-typst-renderer-*.jar' }
        default { return $true }
    }
}

$release = $releaseJson | ConvertFrom-Json
$jarAssets = @($release.assets | Where-Object { $_.name -like '*.jar' -and (Test-MatchesTarget $_.name $Target) })
if ($jarAssets.Count -eq 0) {
    throw "No matching .jar assets found in GitHub release '$Tag' for target '$Target'."
}

$detectedVersion = $version
if ($jarAssets[0].name -match '([0-9]+\.[0-9]+\.[0-9]+)') {
    $detectedVersion = $Matches[1]
}
$version = $detectedVersion
$versionId = "$slug-$version"

gh release download $Tag -R $Repository --pattern '*.jar' --dir $WorkDir --clobber
if ($LASTEXITCODE -ne 0) {
    throw "Failed to download .jar assets for release '$Tag'."
}

$primaryName = switch ($Target) {
    'font' { "neofontrender-$version-full.jar" }
    'ui' { "neofontrender-ui-enhancements-$version.jar" }
    'ui-extras' { "neofontrender-ui-enhancements-extras-$version.jar" }
    'ui-controller' { "neofontrender-ui-enhancements-controller-$version.jar" }
    'ui-server' { "neofontrender-ui-enhancements-server-$version.jar" }
    'electric-elytra' { "neofontrender-electric-elytra-$version.jar" }
    'mui-xml-showcase' { "neofontrender-mui-xml-showcase-$version.jar" }
    'mui' { "modularui-$version.jar" }
    'typst' { "neofontrender-typst-renderer-$version.jar" }
}

$hasOutlands = $false
$files = @()
$primaryAssigned = $false

foreach ($asset in $jarAssets) {
    $jarPath = Join-Path $WorkDir $asset.name
    if (-not (Test-Path -LiteralPath $jarPath)) {
        throw "Downloaded asset missing: $jarPath"
    }
    $jar = Get-Item -LiteralPath $jarPath
    $sha256 = (Get-FileHash -LiteralPath $jar.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($asset.digest -and $asset.digest.StartsWith('sha256:')) {
        $expectedSha256 = $asset.digest.Substring(7).ToLowerInvariant()
        if ($sha256 -ne $expectedSha256) {
            throw "SHA-256 mismatch for $($jar.Name): expected $expectedSha256, got $sha256"
        }
    }
    $sha1 = (Get-FileHash -LiteralPath $jar.FullName -Algorithm SHA1).Hash.ToLowerInvariant()
    $sha512 = (Get-FileHash -LiteralPath $jar.FullName -Algorithm SHA512).Hash.ToLowerInvariant()

    if ($jar.Name -like '*-otl.jar') {
        $hasOutlands = $true
    }

    $isPrimary = ($jar.Name -eq $primaryName)
    if ($isPrimary) { $primaryAssigned = $true }

    $safeSuffix = ($jar.BaseName -replace '[^A-Za-z0-9._-]', '-')
    $fileId = "$versionId-$safeSuffix"
    $encodedAsset = [Uri]::EscapeDataString($jar.Name)
    $encodedTag = ($Tag -split '/' | ForEach-Object { [Uri]::EscapeDataString($_) }) -join '/'
    $githubUrl = "https://github.com/$Repository/releases/download/$encodedTag/$encodedAsset"

    $fileEntry = [ordered]@{
        id = $fileId
        name = $jar.Name
        description = Get-FileDescription $jar.Name
        size = $jar.Length
        primary = $isPrimary
        fileType = if ($Target -ne 'mui' -and $jar.Name -like 'modularui-*.jar') { 'unknown' } else { 'mod' }
        sha1 = $sha1
        sha512 = $sha512
        sources = @(
            @{
                id = "$fileId-github"
                kind = 'github_release'
                region = 'GLOBAL'
                priority = 100
                url = $githubUrl
            }
        )
    }

    if (-not $DryRun) {
        Write-Host "Uploading $($jar.Name) ($($jar.Length) bytes) to LunaPost storage..."
        $uploadId = Upload-ToLunaPost -JarFile $jar -Sha256Lower $sha256
        $fileEntry.uploadId = $uploadId
        $fileEntry.filename = $jar.Name
    }

    $files += $fileEntry
}

if (-not $primaryAssigned -and $files.Count -gt 0) {
    $files[0].primary = $true
}

$loaders = @('cleanroom', 'forge')
if ($hasOutlands) {
    $loaders += 'outlands'
}

$changelog = if (-not [string]::IsNullOrWhiteSpace($release.body)) {
    $release.body
} else {
    "Release $Tag from https://github.com/$Repository/releases/tag/$Tag"
}

$publishedAt = if (-not [string]::IsNullOrWhiteSpace($release.publishedAt)) {
    $release.publishedAt
} else {
    [DateTime]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ss.fffZ')
}

$payload = @{
    replace = [bool]$Replace
    version = @{
        id = $versionId
        version = $version
        type = 'release'
        status = 'listed'
        gameVersions = @('1.12.2')
        loaders = $loaders
        publishedAt = $publishedAt
        changelog = $changelog
        dependencies = @()
        files = $files
    }
}

if ($DryRun) {
    Write-Host "DryRun payload for $slug ($versionId):"
    $payload | ConvertTo-Json -Depth 15
    exit 0
}

Write-Host "Publishing $slug version $version ($($files.Count) files, dual-source: LunaPost storage + GitHub Release)..."
$result = Send-LunaPostJson "$ApiBase/projects/$slug/publish" $payload
$result | Select-Object releaseId, project, versionId, status | Format-List
if (-not $result.version.files[0].sources.Count) {
    throw 'Published version is missing download sources.'
}
