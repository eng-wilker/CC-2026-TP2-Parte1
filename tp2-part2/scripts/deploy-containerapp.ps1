param(
    [Parameter(Mandatory)] [string] $ResourceGroup,
    [Parameter(Mandatory)] [string] $Environment,
    [Parameter(Mandatory)] [string] $Name,
    [Parameter(Mandatory)] [string] $Image,
    [Parameter(Mandatory)] [switch] $AcceptAzureCharges,
    [string] $AppEnv = (Join-Path $PSScriptRoot '..\app.env')
)
. "$PSScriptRoot\common.ps1"
if (-not $AcceptAzureCharges) { throw 'Explicit acceptance of Azure charges is required.' }
$settings = Read-AppEnv $AppEnv
$settings['AzureFunctionsWebHost__hostid'] = 'cc-tp2-aca'
$settings['FUNCTIONS_WORKER_RUNTIME'] = 'java'
$environmentId = Invoke-Checked az @('containerapp', 'env', 'show', '-g', $ResourceGroup,
    '-n', $Environment, '--query', 'id', '-o', 'tsv')
$secrets = @()
$variables = @()
$index = 0
foreach ($key in $settings.Keys) {
    $secretName = "setting-$index"
    $secrets += @{ name = $secretName; value = $settings[$key] }
    $variables += @{ name = $key; secretRef = $secretName }
    $index++
}
$definition = @{
    properties = @{
        managedEnvironmentId = $environmentId.Trim()
        configuration = @{
            activeRevisionsMode = 'Single'
            ingress = @{ external = $true; targetPort = 80; transport = 'http'; allowInsecure = $false }
            secrets = $secrets
        }
        template = @{
            containers = @(@{ name = 'functions'; image = $Image; env = $variables
                resources = @{ cpu = 0.5; memory = '1Gi' } })
            scale = @{ minReplicas = 1; maxReplicas = 1 }
        }
    }
}
$file = Join-Path $PSScriptRoot 'containerapp.secret.json'
if (Test-Path -LiteralPath $file) { throw 'Remove the previous secret definition explicitly before continuing.' }
try {
    Write-Utf8 $file ($definition | ConvertTo-Json -Depth 20)
    Invoke-Checked az @('containerapp', 'create', '-g', $ResourceGroup, '-n', $Name,
        '--yaml', $file, '--query', 'properties.configuration.ingress.fqdn', '-o', 'tsv')
} finally {
    if (Test-Path -LiteralPath $file) { Remove-Item -LiteralPath $file }
}
