param(
    [Parameter(Mandatory)] [string] $ResourceGroup,
    [Parameter(Mandatory)] [string] $Cluster,
    [Parameter(Mandatory)] [string] $StartUtc,
    [Parameter(Mandatory)] [string] $EndUtc,
    [string] $Output = (Join-Path $PSScriptRoot '..\results\cpu')
)
. "$PSScriptRoot\common.ps1"
New-Item -ItemType Directory -Force -Path $Output | Out-Null
$nodeGroup = Invoke-Checked az @('aks', 'show', '-g', $ResourceGroup, '-n', $Cluster,
    '--query', 'nodeResourceGroup', '-o', 'tsv')
$sets = Invoke-Checked az @('vmss', 'list', '-g', $nodeGroup.Trim(), '-o', 'json') | ConvertFrom-Json
foreach ($set in $sets) {
    $instances = Invoke-Checked az @('vmss', 'list-instances', '-g', $nodeGroup.Trim(), '-n', $set.name,
        '-o', 'json') | ConvertFrom-Json
    foreach ($instance in $instances) {
        $metrics = Invoke-Checked az @('monitor', 'metrics', 'list', '--resource', $instance.id,
            '--metric', 'CPU Credits Remaining', 'CPU Credits Consumed', 'Percentage CPU',
            '--interval', 'PT1M', '--aggregation', 'Average', '--start-time', $StartUtc,
            '--end-time', $EndUtc, '-o', 'json')
        $data = $metrics | ConvertFrom-Json
        $remaining = @($data.value | Where-Object { $_.name.value -eq 'CPU Credits Remaining' })
        if ($remaining.Count -ne 1 -or @($remaining[0].timeseries).Count -eq 0) {
            throw 'CPU credits metric is unavailable; inspect metric-definitions and do not report zero.'
        }
        $points = @($remaining[0].timeseries | ForEach-Object { $_.data } |
            Where-Object { $_.PSObject.Properties.Name -contains 'average' -and $null -ne $_.average })
        if ($points.Count -eq 0) { throw 'CPU credits metric has no samples for this time interval.' }
        Write-Utf8 (Join-Path ([IO.Path]::GetFullPath($Output)) "$($set.name)-$($instance.instanceId).json") ($metrics -join "`n")
    }
}
