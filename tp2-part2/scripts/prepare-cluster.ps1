param(
    [Parameter(Mandatory)] [string] $Image,
    [Parameter(Mandatory)] [string] $ExpectedContext,
    [string] $ClusterEnv = (Join-Path $PSScriptRoot '..\cluster.env')
)
. "$PSScriptRoot\common.ps1"

$context = Invoke-Checked kubectl @('config', 'current-context')
if ($context.Trim() -ne $ExpectedContext) { throw 'Unexpected Kubernetes context; no changes made.' }
if ($Image -match 'replace-me|<|>' -or $Image -notmatch '[:@]') {
    throw 'Supply a real image tag or digest.'
}

function New-SecretValue {
    $bytes = New-Object byte[] 32
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    return ([BitConverter]::ToString($bytes)).Replace('-', '').ToLowerInvariant()
}

function Protect-LocalFile {
    param([string] $Path)
    if ([System.Runtime.InteropServices.RuntimeInformation]::IsOSPlatform(
            [System.Runtime.InteropServices.OSPlatform]::Linux)) {
        [IO.File]::SetUnixFileMode($Path,
            [IO.UnixFileMode]::UserRead -bor [IO.UnixFileMode]::UserWrite)
    }
}

$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$clusterPath = [IO.Path]::GetFullPath($ClusterEnv)
$values = [ordered]@{}
if (Test-Path -LiteralPath $clusterPath) {
    $values = Read-AppEnv $clusterPath
}
foreach ($key in @('CLUSTER_REDIS_PASSWORD', 'MONGOT_PASSWORD', 'MAINTENANCE_KEY')) {
    if (-not $values.Contains($key)) { $values[$key] = New-SecretValue }
    if ($values[$key] -notmatch '^[a-f0-9]{64}$') {
        throw "$key must be a 64-character hexadecimal value in the ignored env file."
    }
}
$clusterLines = foreach ($key in $values.Keys) { "$key=$($values[$key])" }
Write-Utf8 $clusterPath (($clusterLines -join "`n") + "`n")
Protect-LocalFile $clusterPath

$runtimeEnv = Join-Path $root 'runtime.env'
Write-Utf8 $runtimeEnv @"
MONGODB_URI=mongodb://mongodb-0.mongodb:27017/cc-tp2?replicaSet=rs0
MONGODB_DATABASE=cc-tp2
MAINTENANCE_KEY=$($values['MAINTENANCE_KEY'])
CLUSTER_REDIS_PASSWORD=$($values['CLUSTER_REDIS_PASSWORD'])
"@
Protect-LocalFile $runtimeEnv

$mongotEnv = Join-Path $root 'mongot.env'
Write-Utf8 $mongotEnv "MONGOT_PASSWORD=$($values['MONGOT_PASSWORD'])`n"
Protect-LocalFile $mongotEnv

Invoke-Checked kubectl @('apply', '-f', (Join-Path $root 'k8s\namespace.yaml'))
foreach ($secret in @(
        @{ Name = 'app-settings'; EnvFile = $runtimeEnv },
        @{ Name = 'mongot-auth'; EnvFile = $mongotEnv })) {
    $json = Invoke-Checked kubectl @('create', 'secret', 'generic', $secret.Name, '-n', 'cc-tp2',
        "--from-env-file=$($secret.EnvFile)", '--dry-run=client', '-o', 'json')
    $json | & kubectl apply --server-side --field-manager=cc-tp2 -f -
    if ($LASTEXITCODE -ne 0) { throw "Failed to apply Secret $($secret.Name)." }
}

Invoke-Checked kubectl @('apply', '-f', (Join-Path $root 'k8s\media.yaml'))
Invoke-Checked kubectl @('apply', '-f', (Join-Path $root 'k8s\redis.yaml'))
Invoke-Checked kubectl @('apply', '-f', (Join-Path $root 'k8s\mongodb.yaml'))
Invoke-Checked kubectl @('-n', 'cc-tp2', 'rollout', 'status', 'statefulset/mongodb', '--timeout=300s')
Invoke-Checked kubectl @('-n', 'cc-tp2', 'exec', 'mongodb-0', '--', 'mongosh',
    '--quiet', '--host', 'mongodb-0.mongodb', '--file', '/opt/mongo-bootstrap/initialize.js')

Invoke-Checked kubectl @('apply', '-f', (Join-Path $root 'k8s\mongot.yaml'))
Invoke-Checked kubectl @('-n', 'cc-tp2', 'rollout', 'status', 'deployment/mongot', '--timeout=300s')
Invoke-Checked kubectl @('-n', 'cc-tp2', 'exec', 'mongodb-0', '--', 'mongosh',
    '--quiet', '--host', 'mongodb-0.mongodb', '--file', '/opt/mongo-bootstrap/search-index.js')

$manifest = [IO.File]::ReadAllText((Join-Path $root 'k8s\application.yaml'))
$manifest.Replace('cc-functions:replace-me', (ConvertTo-Json -InputObject $Image -Compress)) |
    & kubectl apply -f -
if ($LASTEXITCODE -ne 0) { throw 'Failed to apply application Deployment and Service.' }
Invoke-Checked kubectl @('apply', '-f', (Join-Path $root 'k8s\cronjobs.yaml'))

foreach ($workload in @('redis', 'application')) {
    Invoke-Checked kubectl @('-n', 'cc-tp2', 'rollout', 'status', "deployment/$workload", '--timeout=600s')
}
Invoke-Checked kubectl @('-n', 'cc-tp2', 'get', 'pods', '-o', 'wide')
Invoke-Checked kubectl @('-n', 'cc-tp2', 'get', 'services')
Invoke-Checked kubectl @('-n', 'cc-tp2', 'get', 'cronjobs')

Write-Host 'Cluster prepared. Keep cluster.env, runtime.env, and mongot.env private and untracked.'
