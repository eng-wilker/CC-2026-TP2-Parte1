param(
    [Parameter(Mandatory)] [string] $Prices,
    [ValidateRange(1, 1000000000)] [double] $RequestsPerSecond = 1
)
. "$PSScriptRoot\common.ps1"
$p = Get-Content -LiteralPath $Prices -Raw | ConvertFrom-Json
$required = @('vm_hour', 'disk_month', 'files_month', 'load_balancer_hour', 'public_ips_hour',
    'aks_control_plane_hour', 'registry_month', 'stopped_month', 'managed_redis_month',
    'functions_per_million', 'functions_per_gb_second', 'gb_seconds_per_request',
    'free_executions', 'free_gb_seconds', 'month_hours')
foreach ($key in $required) {
    if (-not ($p.PSObject.Properties.Name -contains $key) -or $null -eq $p.$key -or
        $p.$key -is [string] -or [double]$p.$key -lt 0) {
        throw "Fill a non-negative numeric price/measurement: $key"
    }
}
if ($p.month_hours -le 0 -or $p.gb_seconds_per_request -le 0) {
    throw 'Month hours and measured GB-seconds/request must be positive.'
}
$hours = [double]$p.month_hours
$clusterMonth = (2 * $p.vm_hour + $p.load_balancer_hour + $p.public_ips_hour +
    $p.aks_control_plane_hour) * $hours + 2 * $p.disk_month + $p.files_month + $p.registry_month
function Baseline-Cost([double] $Requests) {
    return $p.managed_redis_month +
        [Math]::Max([double]0, [double]($Requests - $p.free_executions)) * $p.functions_per_million / 1000000 +
        [Math]::Max([double]0, [double]($Requests * $p.gb_seconds_per_request - $p.free_gb_seconds)) * $p.functions_per_gb_second
}
$threshold = $null
$interpretation = 'No finite break-even with the supplied execution prices.'
if ((Baseline-Cost 0) -ge $clusterMonth) {
    $threshold = 0
    $interpretation = 'Cluster costs no more even with no requests under these assumptions.'
} elseif ($p.functions_per_million -gt 0 -or $p.functions_per_gb_second -gt 0) {
    $low = 0.0
    $high = 1000000.0
    while ((Baseline-Cost $high) -lt $clusterMonth) { $high *= 2 }
    for ($i = 0; $i -lt 80; $i++) {
        $mid = ($low + $high) / 2
        if ((Baseline-Cost $mid) -lt $clusterMonth) { $low = $mid } else { $high = $mid }
    }
    $threshold = $high / ($hours * 3600)
    $interpretation = 'Economic intersection only; verify this request rate fits measured cluster capacity.'
}
[pscustomobject]@{
    region = $p.region; currency = $p.currency
    cluster_running_hour = $clusterMonth / $hours
    cluster_running_month = $clusterMonth
    cluster_stopped_hour = $p.stopped_month / $hours
    cluster_stopped_month = $p.stopped_month
    baseline_month_at_given_rate = Baseline-Cost ($RequestsPerSecond * $hours * 3600)
    requests_per_second = $RequestsPerSecond
    break_even_requests_per_second = $threshold
    interpretation = $interpretation
} | ConvertTo-Json
