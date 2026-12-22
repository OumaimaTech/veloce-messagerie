param(
    [string[]]$Scenarios = @(),
    [switch]$Trace,
    [string]$Hote = "",
    [int]$Port = 0,
    [switch]$SkipBuild
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
$mvnw = if ($env:OS -eq "Windows_NT") { Join-Path $root "mvnw.cmd" } else { Join-Path $root "mvnw" }

function Invoke-Maven {
    param([string[]]$MavenArgs)
    & $mvnw @MavenArgs
    if ($LASTEXITCODE -ne 0) {
        Write-Host "[ERROR] BUILD    Echec Maven ($($MavenArgs -join ' '))"
        exit $LASTEXITCODE
    }
}

if (-not $SkipBuild) {
    Invoke-Maven @("-q", "-DskipTests", "install")
}
$cpFile = Join-Path $root "client\target\cp.txt"
if ((-not $SkipBuild) -or (-not (Test-Path $cpFile))) {
    Invoke-Maven @("-q", "-pl", "client", "dependency:build-classpath", "-Dmdep.outputFile=target/cp.txt", "-DincludeScope=test")
}

$separator = [IO.Path]::PathSeparator
$cpParts = @(
    (Join-Path $root "client\target\test-classes"),
    (Join-Path $root "client\target\classes"),
    (Join-Path $root "serveur\target\classes"),
    (Join-Path $root "commun\target\classes"),
    (Get-Content $cpFile -Raw).Trim()
)
$cp = $cpParts -join $separator
$javaArgs = @("-cp", $cp, "ma.ensi.messagerie.client.reseau.ValidationReseau")

if ($Hote -ne "" -or $Port -gt 0) {
    if ($Hote -eq "" -or $Port -le 0 -or $Port -gt 65535) {
        Write-Host "[ERROR] ARGS     Mode externe : fournir -Hote et -Port valides"
        exit 2
    }
    $javaArgs += @("--externe", $Hote, "$Port")
    if ($Trace) {
        $javaArgs += "--trace"
    }
} else {
    foreach ($scenario in $Scenarios) {
        if (-not [string]::IsNullOrWhiteSpace($scenario)) {
            $javaArgs += $scenario
        }
    }
    if ($Trace) {
        $javaArgs += "--trace"
    }
}

& java @javaArgs
exit $LASTEXITCODE
