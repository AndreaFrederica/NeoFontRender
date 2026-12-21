[CmdletBinding()]
param(
    [string]$Repository = 'AndreaFrederica/NeoFontRender',
    [string]$ApiBase = 'https://lunapost.sirrus.cc/api/v1',
    [switch]$SkipMavenBindings
)

$ErrorActionPreference = 'Stop'

$email = Read-Host 'LunaPost admin email'
$securePwd = Read-Host 'LunaPost password' -AsSecureString
$bstr = [System.Runtime.InteropServices.Marshal]::SecureStringToBSTR($securePwd)
try {
    $plainPwd = [System.Runtime.InteropServices.Marshal]::PtrToStringAuto($bstr)
} finally {
    [System.Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)
}

$loginBody = @{ email = $email; password = $plainPwd } | ConvertTo-Json
$plainPwd = $null
$login = Invoke-RestMethod -Method Post -Uri "$ApiBase/auth/login" -ContentType 'application/json' -Body $loginBody
$headers = @{ Authorization = "Bearer $($login.accessToken)" }

if (-not $SkipMavenBindings) {
    $bindings = @(
        @{ slug = 'modularui'; group = 'io.github.andreafrederica'; artifact = 'modularui' },
        @{ slug = 'modularui'; group = 'io.github.andreafrederica'; artifact = 'modularui-otl' },
        @{ slug = 'neo-font-render'; group = 'io.github.andreafrederica'; artifact = 'neofontrender' },
        @{ slug = 'neo-font-render'; group = 'io.github.andreafrederica'; artifact = 'neofontrender-resources' },
        @{ slug = 'revo-ui'; group = 'io.github.andreafrederica'; artifact = 'neofontrender-ui-enhancements' },
        @{ slug = 'revo-ui-extras'; group = 'io.github.andreafrederica'; artifact = 'neofontrender-ui-enhancements-extras' },
        @{ slug = 'revo-ui-controller'; group = 'io.github.andreafrederica'; artifact = 'neofontrender-ui-enhancements-controller' },
        @{ slug = 'revo-ui-server'; group = 'io.github.andreafrederica'; artifact = 'neofontrender-ui-enhancements-server' },
        @{ slug = 'electric-elytra'; group = 'io.github.andreafrederica'; artifact = 'neofontrender-electric-elytra' },
        @{ slug = 'mui-xml-showcase'; group = 'io.github.andreafrederica'; artifact = 'neofontrender-mui-xml-showcase' },
        @{ slug = 'revo-typst'; group = 'io.github.andreafrederica'; artifact = 'neofontrender-typst-renderer' }
    )
    foreach ($b in $bindings) {
        $payload = @{ projectSlug = $b.slug; group = $b.group; artifact = $b.artifact } | ConvertTo-Json
        try {
            Invoke-RestMethod -Method Put -Uri "$ApiBase/admin/maven/bindings" -Headers $headers -ContentType 'application/json' -Body $payload | Out-Null
            Write-Host "BOUND: $($b.group):$($b.artifact) -> $($b.slug)"
        } catch {
            $code = $_.Exception.Response.StatusCode.value__
            Write-Host "BIND_SKIP ($code): $($b.group):$($b.artifact) -> $($b.slug)"
        }
    }
}

$targets = @(
    @{ slug = 'neo-font-render'; secret = 'LUNAPOST_FONT_TOKEN' },
    @{ slug = 'revo-ui'; secret = 'LUNAPOST_UI_TOKEN' },
    @{ slug = 'revo-ui-extras'; secret = 'LUNAPOST_UI_EXTRAS_TOKEN' },
    @{ slug = 'revo-ui-controller'; secret = 'LUNAPOST_UI_CONTROLLER_TOKEN' },
    @{ slug = 'revo-ui-server'; secret = 'LUNAPOST_UI_SERVER_TOKEN' },
    @{ slug = 'electric-elytra'; secret = 'LUNAPOST_ELECTRIC_ELYTRA_TOKEN' },
    @{ slug = 'mui-xml-showcase'; secret = 'LUNAPOST_MUI_XML_SHOWCASE_TOKEN' },
    @{ slug = 'modularui'; secret = 'LUNAPOST_MUI_TOKEN' },
    @{ slug = 'revo-typst'; secret = 'LUNAPOST_TYPST_TOKEN' }
)

$tokenBody = '{"name":"github-actions-release","scopes":["release:write","maven:publish"]}'
foreach ($t in $targets) {
    $issued = Invoke-RestMethod -Method Post -Uri "$ApiBase/projects/$($t.slug)/publish-tokens" -Headers $headers -ContentType 'application/json' -Body $tokenBody
    gh secret set $t.secret --repo $Repository --body $issued.token
    if ($LASTEXITCODE -ne 0) { throw "Failed to set GitHub secret $($t.secret)" }
    Write-Host "SECRET_SET: $($t.secret) -> $($t.slug) (tokenId=$($issued.tokenInfo.id))"
}
