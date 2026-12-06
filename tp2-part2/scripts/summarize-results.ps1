param(
    [Parameter(Mandatory)] [string] $InputDirectory,
    [string] $OutputDirectory = $InputDirectory
)
. "$PSScriptRoot\common.ps1"
New-Item -ItemType Directory -Force -Path $OutputDirectory | Out-Null
$latencies = [Collections.Generic.List[object]]::new()
$counters = [Collections.Generic.List[object]]::new()
foreach ($file in Get-ChildItem -LiteralPath $InputDirectory -Filter '*.json') {
    $document = Get-Content -LiteralPath $file.FullName -Raw | ConvertFrom-Json
    if (-not ($document.PSObject.Properties.Name -contains 'aggregate')) { continue }
    $aggregate = $document.aggregate
    foreach ($metric in $aggregate.summaries.PSObject.Properties) {
        if ($metric.Name -notmatch 'response_time') { continue }
        foreach ($required in @('median', 'p95', 'p99')) {
            if (-not ($metric.Value.PSObject.Properties.Name -contains $required)) {
                throw "Missing $required in $($file.Name): $($metric.Name)"
            }
        }
        $latencies.Add([pscustomobject]@{ run = $file.Name; metric = $metric.Name
            median_ms = $metric.Value.median; p95_ms = $metric.Value.p95; p99_ms = $metric.Value.p99 })
    }
    foreach ($counter in $aggregate.counters.PSObject.Properties) {
        $counters.Add([pscustomobject]@{ run = $file.Name; metric = $counter.Name; count = $counter.Value })
    }
}
if ($latencies.Count -eq 0) { throw 'No Artillery latency summaries found; no results generated.' }
$latencies | Export-Csv -NoTypeInformation -Encoding UTF8 -Path (Join-Path $OutputDirectory 'latencies.csv')
$counters | Export-Csv -NoTypeInformation -Encoding UTF8 -Path (Join-Path $OutputDirectory 'counters.csv')
Write-Host 'Exported per-run percentiles and counters. Do not average percentiles as if they were pooled samples.'
