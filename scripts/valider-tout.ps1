param(
    [int]$Port = 5000,
    [switch]$Trace
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
$mvnw = if ($env:OS -eq "Windows_NT") { Join-Path $root "mvnw.cmd" } else { Join-Path $root "mvnw" }

Write-Host "=== 1/3 Tests JUnit ==="
& $mvnw -B test
if ($LASTEXITCODE -ne 0) {
    Write-Host "[ERROR] TESTS    Suite JUnit en echec"
    exit $LASTEXITCODE
}
Write-Host "[OK]    TESTS    Suite JUnit au vert"

$traceArgs = @()
if ($Trace) {
    $traceArgs += "-Trace"
}

Write-Host ""
Write-Host "=== 2/3 Validation integree (serveur embarque) ==="
& (Join-Path $PSScriptRoot "valider-reseau.ps1") @traceArgs
$code1 = $LASTEXITCODE
if ($code1 -ne 0) {
    Write-Host "[ERROR] VALIDATION Validation integree en echec (code $code1)"
    exit $code1
}
Write-Host "[OK]    VALIDATION Validation integree au vert"

Write-Host ""
Write-Host "=== 3/3 Validation sur serveur autonome ==="
& (Join-Path $PSScriptRoot "valider-serveur-externe.ps1") -Port $Port @traceArgs
$code2 = $LASTEXITCODE
if ($code2 -ne 0) {
    Write-Host "[ERROR] VALIDATION Validation serveur autonome en echec (code $code2)"
    exit $code2
}
Write-Host "[OK]    VALIDATION Validation serveur autonome au vert"

Write-Host ""
Write-Host "Resultat global: [OK] Tests JUnit + validation integree + validation serveur autonome"
exit 0
