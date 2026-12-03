$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
. "$root\scripts\common.ps1"
$temporary = Join-Path ([IO.Path]::GetTempPath()) ("cc-tp2-tests-" + [Guid]::NewGuid())
New-Item -ItemType Directory -Path $temporary | Out-Null
function Assert($Condition, [string] $Message) {
    if (-not $Condition) { throw $Message }
}
try {
    $envFile = Join-Path $temporary 'test.env'
    Write-Utf8 $envFile "KEY=value=with=equals`nOTHER=test`n"
    $settings = Read-AppEnv $envFile
    Assert ($settings['KEY'] -eq 'value=with=equals') 'Env values were split incorrectly.'
    Write-Utf8 $envFile "KEY=a`nKEY=b`n"
    $rejected = $false
    try { $null = Read-AppEnv $envFile } catch { $rejected = $true }
    Assert $rejected 'Duplicate env settings must be rejected.'

    $pricesFile = Join-Path $temporary 'prices.json'
    $prices = @{
        region = 'test-fixture'; currency = 'TEST'; month_hours = 730
        vm_hour = 0.1; disk_month = 5; files_month = 2; load_balancer_hour = 0.02
        public_ips_hour = 0.01; aks_control_plane_hour = 0; registry_month = 0
        stopped_month = 12; managed_redis_month = 50; functions_per_million = 0.2
        functions_per_gb_second = 0.000016; gb_seconds_per_request = 0.1
        free_executions = 1000000; free_gb_seconds = 400000
    }
    Write-Utf8 $pricesFile ($prices | ConvertTo-Json)
    $cost = & "$root\scripts\costs.ps1" -Prices $pricesFile -RequestsPerSecond 5 | ConvertFrom-Json
    Assert ([Math]::Abs($cost.cluster_running_month - 179.9) -lt 0.000001) 'Cluster pricing formula is incorrect.'
    Assert ($cost.cluster_stopped_month -eq 12) 'Stopped costs must not be silently zeroed.'
    $count = $cost.break_even_requests_per_second * 730 * 3600
    $expected = 50 + [Math]::Max([double]0, [double]($count - 1000000)) * 0.2 / 1000000 +
        [Math]::Max([double]0, [double]($count * 0.1 - 400000)) * 0.000016
    Assert ([Math]::Abs($expected - 179.9) -lt 0.000001) "Break-even does not satisfy the cost equation: N=$count; cost=$expected; output=$($cost | ConvertTo-Json -Compress)"
    $prices.managed_redis_month = 200
    Write-Utf8 $pricesFile ($prices | ConvertTo-Json)
    $cost = & "$root\scripts\costs.ps1" -Prices $pricesFile | ConvertFrom-Json
    Assert ($cost.break_even_requests_per_second -eq 0) 'Already-cheaper cluster must have zero break-even.'
    $rejected = $false
    try { $null = & "$root\scripts\costs.ps1" -Prices "$root\prices.example.json" } catch { $rejected = $true }
    Assert $rejected 'Unfilled prices must never produce a cost estimate.'

    $input = Join-Path $temporary 'reports'
    New-Item -ItemType Directory -Path $input | Out-Null
    $report = @{ aggregate = @{
        summaries = @{ 'plugins.metrics-by-endpoint.response_time.GET:/media' = @{ median = 10; p95 = 20; p99 = 30 } }
        counters = @{ 'http.codes.409' = 7; 'errors.ETIMEDOUT' = 2 }
    } }
    Write-Utf8 (Join-Path $input 'sample.json') ($report | ConvertTo-Json -Depth 10)
    & "$root\scripts\summarize-results.ps1" -InputDirectory $input
    $rows = @(Import-Csv -LiteralPath (Join-Path $input 'latencies.csv'))
    Assert ($rows.Count -eq 1 -and $rows[0].p99_ms -eq 30 -and $rows[0].median_ms -eq 10) 'Latency export is incorrect.'
    $counts = @(Import-Csv -LiteralPath (Join-Path $input 'counters.csv'))
    Assert (@($counts | Where-Object { $_.metric -eq 'http.codes.409' -and $_.count -eq 7 }).Count -eq 1) '409 counters were lost.'
    $report.aggregate.summaries['plugins.metrics-by-endpoint.response_time.GET:/media'].Remove('p99')
    Write-Utf8 (Join-Path $input 'sample.json') ($report | ConvertTo-Json -Depth 10)
    $rejected = $false
    try { & "$root\scripts\summarize-results.ps1" -InputDirectory $input } catch { $rejected = $true }
    Assert $rejected 'Missing percentiles must not be fabricated.'
    Write-Host 'PASS: env parsing, duplicate rejection, costs, break-even, missing prices, latency/counter exports.'
} finally {
    Remove-Item -LiteralPath $temporary -Recurse -Force
}
