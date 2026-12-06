param(
    [Parameter(Mandatory)] [string] $Baseline,
    [Parameter(Mandatory)] [string] $Cluster,
    [ValidateRange(1, 20)] [int] $Repetitions = 3,
    [string] $Output = (Join-Path $PSScriptRoot '..\results')
)
. "$PSScriptRoot\common.ps1"
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$lab3 = Join-Path $root 'workloads\cc-proj-test-lab3'
$lab5 = Join-Path $root 'workloads\cc-proj-test-lab5'
$users = Join-Path $lab5 'users.data'
if (-not (Test-Path -LiteralPath $users)) { throw 'Load the shared baseline data with lab5 first (users.data missing).' }
Copy-Item -LiteralPath $users -Destination (Join-Path $lab3 'users.data') -Force
$oldNodePath = $env:NODE_PATH
$env:NODE_PATH = Join-Path $lab5 'node_modules'
$outputPath = [IO.Path]::GetFullPath($Output)
New-Item -ItemType Directory -Force -Path $outputPath | Out-Null
$version = Invoke-Checked artillery @('--version')
$manifest = [Collections.Generic.List[object]]::new()
try {
    for ($run = 1; $run -le $Repetitions; $run++) {
        $targets = @(@{ label = 'baseline'; url = $Baseline }, @{ label = 'cluster'; url = $Cluster })
        if ($run % 2 -eq 0) { [Array]::Reverse($targets) }
        foreach ($workload in @(@{ dir = $lab3; file = 'workload1-fun.yml' }, @{ dir = $lab5; file = 'search-fun.yml' })) {
            foreach ($target in $targets) {
                $name = "$($target.label)-$($workload.file)-$run.json"
                $destination = Join-Path $outputPath $name
                if (Test-Path -LiteralPath $destination) { throw "Refusing to overwrite $name." }
                $start = [DateTime]::UtcNow
                Push-Location $workload.dir
                try {
                    Invoke-Checked artillery @('run', '-t', $target.url, '-o', $destination, $workload.file)
                } finally { Pop-Location }
                $manifest.Add(@{ file = $name; target = $target.url; workload = $workload.file
                    run = $run; startUtc = $start.ToString('o'); endUtc = [DateTime]::UtcNow.ToString('o') })
                Write-Utf8 (Join-Path $outputPath 'runs.json') (@{
                    client = $env:COMPUTERNAME; artillery = $version; runs = $manifest
                } | ConvertTo-Json -Depth 10)
            }
        }
    }
} finally { $env:NODE_PATH = $oldNodePath }
