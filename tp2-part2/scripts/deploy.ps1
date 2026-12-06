param(
    [Parameter(Mandatory)] [string] $Image,
    [Parameter(Mandatory)] [string] $ExpectedContext,
    [string] $ClusterEnv = (Join-Path $PSScriptRoot '..\cluster.env')
)

& "$PSScriptRoot\prepare-cluster.ps1" -Image $Image -ExpectedContext $ExpectedContext -ClusterEnv $ClusterEnv
