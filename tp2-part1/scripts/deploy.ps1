param(
    [Parameter(Mandatory)] [string] $Image,
    [Parameter(Mandatory)] [string] $ExpectedContext,
    [string] $AppEnv = (Join-Path $PSScriptRoot '..\app.env')
)
. "$PSScriptRoot\common.ps1"
$context = Invoke-Checked kubectl @('config', 'current-context')
if ($context.Trim() -ne $ExpectedContext) { throw 'Unexpected Kubernetes context; no changes made.' }
if ($Image -match 'replace-me|<|>' -or $Image -notmatch '[:@]') { throw 'Supply a real image tag or digest.' }
$settings = Read-AppEnv $AppEnv
foreach ($key in @('AzureWebJobsStorage', 'COSMOSDB_URL', 'COSMOSDB_KEY', 'COSMOSDB_DATABASE',
    'BlobStoreConnection', 'SEARCH_URL', 'SEARCH_KEY', 'SEARCH_INDEX')) {
    if (-not $settings.Contains($key) -or [string]::IsNullOrWhiteSpace($settings[$key])) {
        throw "Missing setting: $key"
    }
}
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$clusterEnv = Join-Path $root 'cluster.env'
if (-not (Test-Path -LiteralPath $clusterEnv)) {
    $bytes = New-Object byte[] 32
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    $password = ([BitConverter]::ToString($bytes)).Replace('-', '').ToLowerInvariant()
    Write-Utf8 $clusterEnv "CLUSTER_REDIS_PASSWORD=$password`n"
}
$cluster = Read-AppEnv $clusterEnv
if (-not $cluster.Contains('CLUSTER_REDIS_PASSWORD') -or
    $cluster['CLUSTER_REDIS_PASSWORD'] -notmatch '^[a-f0-9]{64}$') {
    throw 'cluster.env must contain a generated 64-character hexadecimal Redis password.'
}
Invoke-Checked kubectl @('apply', '-f', (Join-Path $root 'k8s\namespace.yaml'))
$secret = Invoke-Checked kubectl @('create', 'secret', 'generic', 'app-settings', '-n', 'cc-tp2',
    "--from-env-file=$AppEnv", "--from-env-file=$clusterEnv", '--dry-run=client', '-o', 'json')
$secret | & kubectl apply --server-side --field-manager=cc-tp2 -f -
if ($LASTEXITCODE -ne 0) { throw 'Failed to apply application Secret.' }
Invoke-Checked kubectl @('apply', '-f', (Join-Path $root 'k8s\media.yaml'))
Invoke-Checked kubectl @('apply', '-f', (Join-Path $root 'k8s\redis.yaml'))
$manifest = [IO.File]::ReadAllText((Join-Path $root 'k8s\application.yaml'))
# JSON strings are valid YAML strings and keep image names from changing the YAML structure.
$manifest.Replace('cc-functions:replace-me', (ConvertTo-Json -InputObject $Image -Compress)) |
    & kubectl apply -f -
if ($LASTEXITCODE -ne 0) { throw 'Failed to apply application Deployment.' }
foreach ($deployment in @('redis', 'application')) {
    Invoke-Checked kubectl @('-n', 'cc-tp2', 'rollout', 'status', "deployment/$deployment", '--timeout=600s')
}
Invoke-Checked kubectl @('-n', 'cc-tp2', 'get', 'pods', '-o', 'wide')
Invoke-Checked kubectl @('-n', 'cc-tp2', 'get', 'services')
