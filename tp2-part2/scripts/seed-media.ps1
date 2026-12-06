param(
    [Parameter(Mandatory)] [string] $Target,
    [string] $Images = (Join-Path $PSScriptRoot '..\workloads\cc-proj-test-lab5\images')
)
. "$PSScriptRoot\common.ps1"
Add-Type -AssemblyName System.Net.Http
$client = [Net.Http.HttpClient]::new()
$client.Timeout = [TimeSpan]::FromSeconds(60)
$sha = [Security.Cryptography.SHA1]::Create()
try {
    foreach ($file in Get-ChildItem -LiteralPath $Images -Filter '*.jpeg') {
        $bytes = [IO.File]::ReadAllBytes($file.FullName)
        $id = ([BitConverter]::ToString($sha.ComputeHash($bytes))).Replace('-', '').TrimStart('0').PadLeft(16, '0')
        $body = [Net.Http.ByteArrayContent]::new($bytes)
        $body.Headers.ContentType = [Net.Http.Headers.MediaTypeHeaderValue]::new('application/octet-stream')
        try {
            $response = $client.PostAsync("$($Target.TrimEnd('/'))/media", $body).GetAwaiter().GetResult()
            try {
                if ([int]$response.StatusCode -notin @(200, 409)) { throw "Upload failed for $($file.Name)." }
                if ([int]$response.StatusCode -eq 200 -and
                    $response.Content.ReadAsStringAsync().GetAwaiter().GetResult().Trim() -ne $id) {
                    throw "Unexpected media ID for $($file.Name)."
                }
            } finally { $response.Dispose() }
        } finally { $body.Dispose() }
        $download = $client.GetAsync("$($Target.TrimEnd('/'))/media/$id").GetAwaiter().GetResult()
        try {
            $saved = $download.Content.ReadAsByteArrayAsync().GetAwaiter().GetResult()
            $savedId = ([BitConverter]::ToString($sha.ComputeHash($saved))).Replace('-', '').TrimStart('0').PadLeft(16, '0')
            if ([int]$download.StatusCode -ne 200 -or $savedId -ne $id -or $saved.Length -ne $bytes.Length) {
                throw "Download verification failed for $($file.Name)."
            }
        } finally { $download.Dispose() }
        Write-Host "Verified $($file.Name): $id"
    }
} finally {
    $sha.Dispose()
    $client.Dispose()
}
