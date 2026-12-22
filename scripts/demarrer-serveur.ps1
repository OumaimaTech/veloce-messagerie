param(
    [int]$Port = 5000,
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
$cpFile = Join-Path $root "serveur\target\cp.txt"
if ((-not $SkipBuild) -or (-not (Test-Path $cpFile))) {
    Invoke-Maven @("-q", "-pl", "serveur", "dependency:build-classpath", "-Dmdep.outputFile=target/cp.txt", "-DincludeScope=runtime")
}

$separator = [IO.Path]::PathSeparator
$serverCp = @(
    (Join-Path $root "serveur\target\classes"),
    (Join-Path $root "commun\target\classes"),
    (Get-Content $cpFile -Raw).Trim()
) -join $separator

Write-Host "Demarrage du serveur sur le port $Port (Ctrl+C pour arreter)"
& java -cp $serverCp ma.ensi.messagerie.serveur.ServeurMain "$Port"
exit $LASTEXITCODE
