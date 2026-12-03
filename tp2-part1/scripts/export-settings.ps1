param(
    [Parameter(Mandatory)] [string] $ResourceGroup,
    [Parameter(Mandatory)] [string] $FunctionApp,
    [ValidatePattern('^[a-z0-9][a-z0-9-]{0,30}[a-z0-9]$')]
    [string] $HostId = 'cc-tp2-local',
    [string] $Output = (Join-Path $PSScriptRoot '..\app.env')
)
. "$PSScriptRoot\common.ps1"
if (Test-Path -LiteralPath $Output) { throw 'Output already exists; preserve it or remove it explicitly first.' }
$settings = Invoke-Checked az @('functionapp', 'config', 'appsettings', 'list',
    '-g', $ResourceGroup, '-n', $FunctionApp, '-o', 'json') | ConvertFrom-Json
$required = @('AzureWebJobsStorage', 'BlobStoreConnection', 'COSMOSDB_URL', 'COSMOSDB_KEY',
    'COSMOSDB_DATABASE', 'REDIS_HOST', 'REDIS_KEY', 'SEARCH_URL', 'SEARCH_KEY', 'SEARCH_INDEX')
$lines = foreach ($name in $required) {
    $matching = @($settings | Where-Object { $_.name -eq $name })
    if ($matching.Count -ne 1 -or [string]::IsNullOrWhiteSpace($matching[0].value)) {
        throw "Missing application setting: $name"
    }
    $value = $matching[0].value
    if ($value -match "[`r`n]") { throw "Multiline setting is unsupported: $name" }
    "$name=$value"
}
foreach ($name in @('REDIS_PORT', 'REDIS_TLS')) {
    $matching = @($settings | Where-Object { $_.name -eq $name })
    if ($matching.Count -eq 1) { $lines += "$name=$($matching[0].value)" }
}
$lines += "AzureFunctionsWebHost__hostid=$HostId"
$lines += 'FUNCTIONS_WORKER_RUNTIME=java'
Write-Utf8 ([IO.Path]::GetFullPath($Output)) (($lines -join "`n") + "`n")
Write-Host 'Settings exported. Keep this local env file private; do not commit or send it.'
