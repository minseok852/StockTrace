param(
    [string]$ConfigRoot = (Split-Path $PSScriptRoot),
    [string]$Project = $env:GOOGLE_CLOUD_PROJECT,
    [string]$Date
)
$ErrorActionPreference = 'Stop'
$config = (Resolve-Path -LiteralPath $ConfigRoot).Path
$repo = Split-Path $PSScriptRoot
if (!$env:DATA_GO_KR_SERVICE_KEY) {
    $entry = @(Get-Content -LiteralPath (Join-Path $config '.env') -Encoding UTF8 |
        Where-Object { $_ -match '^\s*DATA_GO_KR_SERVICE_KEY\s*=' })
    if ($entry.Count -ne 1) { throw 'Expected one DATA_GO_KR_SERVICE_KEY in .env.' }
    $env:DATA_GO_KR_SERVICE_KEY = ($entry[0] -split '=', 2)[1].Trim().Trim([char]34, [char]39)
}
if (!$Project) {
    $android = Get-Content -Raw -LiteralPath (Join-Path $config 'app/google-services.json') | ConvertFrom-Json
    $Project = $android.project_info.project_id
}
if (!$Project) { throw 'Set -Project or GOOGLE_CLOUD_PROJECT.' }
$env:GOOGLE_CLOUD_PROJECT = $Project
if (!$env:STOCK_SNAPSHOT_PATH) { $env:STOCK_SNAPSHOT_PATH = Join-Path $config 'build/stocks/catalog.json' }
$command = 'collect-stocks'
if ($Date) {
    $null = [datetime]::ParseExact($Date, 'yyyy-MM-dd', [cultureinfo]::InvariantCulture)
    $command += " $Date"
}
& (Join-Path $repo 'gradlew.bat') -p (Join-Path $repo 'backend') run "--args=$command"
exit $LASTEXITCODE
