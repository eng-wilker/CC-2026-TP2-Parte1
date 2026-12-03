param(
    [Parameter(Mandatory)] [string] $ReplicaA,
    [Parameter(Mandatory)] [string] $ReplicaB,
    [string] $Output = (Join-Path $PSScriptRoot '..\results\media-check.json')
)
. "$PSScriptRoot\common.ps1"
Add-Type -AssemblyName System.Net.Http
$client = [Net.Http.HttpClient]::new()
$client.Timeout = [TimeSpan]::FromSeconds(60)
$evidence = [Collections.Generic.List[object]]::new()

function New-Payload {
    $bytes = New-Object byte[] (1024 * 1024)
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    return ,$bytes
}

function Get-MediaId([byte[]] $Bytes) {
    $sha = [Security.Cryptography.SHA1]::Create()
    try {
        return ([BitConverter]::ToString($sha.ComputeHash($Bytes))).Replace('-', '').TrimStart('0').PadLeft(16, '0')
    } finally { $sha.Dispose() }
}

function Send-Upload([string] $Target, [byte[]] $Bytes) {
    $body = [Net.Http.ByteArrayContent]::new($Bytes)
    $body.Headers.ContentType = [Net.Http.Headers.MediaTypeHeaderValue]::new('application/octet-stream')
    return @{ Task = $client.PostAsync("$($Target.TrimEnd('/'))/media", $body); Body = $body }
}

function Complete-Upload($Pending) {
    try {
        $response = $Pending.Task.GetAwaiter().GetResult()
        try {
            return @{ Status = [int]$response.StatusCode
                Id = $response.Content.ReadAsStringAsync().GetAwaiter().GetResult().Trim() }
        } finally { $response.Dispose() }
    } finally { $Pending.Body.Dispose() }
}

function Assert-Download([string] $Target, [string] $Id, [byte[]] $Expected) {
    $response = $client.GetAsync("$($Target.TrimEnd('/'))/media/$Id").GetAwaiter().GetResult()
    try {
        $bytes = $response.Content.ReadAsByteArrayAsync().GetAwaiter().GetResult()
        if ([int]$response.StatusCode -ne 200 -or $bytes.Length -ne $Expected.Length -or
            (Get-MediaId $bytes) -ne (Get-MediaId $Expected) -or
            $response.Content.Headers.ContentType.MediaType -ne 'application/octet-stream') {
            throw 'Replica returned missing, corrupted or incorrectly typed media.'
        }
    } finally { $response.Dispose() }
}

try {
    foreach ($pair in @(@($ReplicaA, $ReplicaB), @($ReplicaB, $ReplicaA))) {
        $bytes = New-Payload
        $id = Get-MediaId $bytes
        $result = Complete-Upload (Send-Upload $pair[0] $bytes)
        if ($result.Status -ne 200 -or $result.Id -ne $id) { throw 'New upload failed.' }
        Assert-Download $pair[1] $id $bytes
        $evidence.Add(@{ check = 'cross-replica'; writer = $pair[0]; reader = $pair[1]; id = $id; result = 'PASS' })
    }
    $bytes = New-Payload
    $id = Get-MediaId $bytes
    $pending = @()
    for ($i = 0; $i -lt 8; $i++) {
        $target = $ReplicaA
        if ($i % 2 -eq 1) { $target = $ReplicaB }
        $pending += Send-Upload $target $bytes
    }
    $responses = @($pending | ForEach-Object { Complete-Upload $_ })
    if (@($responses | Where-Object { $_.Status -eq 200 }).Count -ne 1 -or
        @($responses | Where-Object { $_.Status -eq 409 -and $_.Id -eq $id }).Count -ne 7) {
        throw 'Concurrent upload must have one success and seven conflicts with the same ID.'
    }
    Assert-Download $ReplicaA $id $bytes
    Assert-Download $ReplicaB $id $bytes
    $evidence.Add(@{ check = 'concurrent-duplicate'; result = 'PASS'; responses = $responses })
    foreach ($target in @($ReplicaA, $ReplicaB)) {
        foreach ($case in @(@{ id = 'INVALID'; status = 400 }, @{ id = (Get-MediaId (New-Payload)); status = 404 })) {
            $response = $client.GetAsync("$($target.TrimEnd('/'))/media/$($case.id)").GetAwaiter().GetResult()
            try {
                if ([int]$response.StatusCode -ne $case.status) { throw "Expected status $($case.status)." }
            } finally { $response.Dispose() }
        }
    }
    $evidence.Add(@{ check = 'invalid-and-missing'; result = 'PASS' })
    $parent = Split-Path -Parent ([IO.Path]::GetFullPath($Output))
    New-Item -ItemType Directory -Force -Path $parent | Out-Null
    Write-Utf8 ([IO.Path]::GetFullPath($Output)) (@{
        utc = [DateTime]::UtcNow.ToString('o'); checks = $evidence
    } | ConvertTo-Json -Depth 10)
    Write-Host "Media checks passed; evidence: $Output"
} finally { $client.Dispose() }
