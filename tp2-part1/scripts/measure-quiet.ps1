param(
    [Parameter(Mandatory)] [string] $BaselineUrl,
    [Parameter(Mandatory)] [string] $ClusterUrl,
    [ValidateRange(1, 7200)] [int] $QuietSeconds = 900,
    [ValidateRange(1, 20)] [int] $Repetitions = 3,
    [string] $Output = (Join-Path $PSScriptRoot '..\results\quiet.csv')
)
. "$PSScriptRoot\common.ps1"
Add-Type -AssemblyName System.Net.Http
$rows = [Collections.Generic.List[object]]::new()
New-Item -ItemType Directory -Force -Path (Split-Path -Parent ([IO.Path]::GetFullPath($Output))) | Out-Null
for ($run = 1; $run -le $Repetitions; $run++) {
    Write-Host "No workload requests for $QuietSeconds seconds. Do not run other clients."
    Start-Sleep -Seconds $QuietSeconds
    $targets = @(@{ name = 'baseline'; url = $BaselineUrl }, @{ name = 'cluster'; url = $ClusterUrl })
    if ($run % 2 -eq 0) { [Array]::Reverse($targets) }
    foreach ($target in $targets) {
        $client = [Net.Http.HttpClient]::new()
        $client.Timeout = [TimeSpan]::FromSeconds(120)
        try {
            foreach ($phase in @('first-after-quiet', 'immediate-repeat')) {
                $watch = [Diagnostics.Stopwatch]::StartNew()
                $response = $client.GetAsync($target.url).GetAwaiter().GetResult()
                try {
                    $null = $response.Content.ReadAsByteArrayAsync().GetAwaiter().GetResult()
                    $watch.Stop()
                    $rows.Add([pscustomobject]@{ run = $run; target = $target.name; url = $target.url
                        phase = $phase; status = [int]$response.StatusCode; elapsed_ms = $watch.Elapsed.TotalMilliseconds
                        utc = [DateTime]::UtcNow.ToString('o'); quiet_seconds = $QuietSeconds })
                } finally { $response.Dispose() }
            }
        } finally { $client.Dispose() }
    }
    $rows | Export-Csv -NoTypeInformation -Encoding UTF8 -Path $Output
}
