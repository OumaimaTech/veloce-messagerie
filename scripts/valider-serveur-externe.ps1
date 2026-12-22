param(
    [int]$Port = 5000,
    [string]$Hote = "localhost",
    [switch]$Trace,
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
$serverCpFile = Join-Path $root "serveur\target\cp.txt"
$clientCpFile = Join-Path $root "client\target\cp.txt"
if ((-not $SkipBuild) -or (-not (Test-Path $serverCpFile))) {
    Invoke-Maven @("-q", "-pl", "serveur", "dependency:build-classpath", "-Dmdep.outputFile=target/cp.txt", "-DincludeScope=runtime")
}
if ((-not $SkipBuild) -or (-not (Test-Path $clientCpFile))) {
    Invoke-Maven @("-q", "-pl", "client", "dependency:build-classpath", "-Dmdep.outputFile=target/cp.txt", "-DincludeScope=test")
}

$probe = New-Object System.Net.Sockets.TcpClient
$busy = $false
try {
    $probe.Connect("127.0.0.1", $Port)
    $busy = $true
} catch {
} finally {
    $probe.Close()
}
if ($busy) {
    Write-Host "[ERROR] SERVEUR  Port $Port deja utilise"
    exit 1
}

$separator = [IO.Path]::PathSeparator
$serverCp = @(
    (Join-Path $root "serveur\target\classes"),
    (Join-Path $root "commun\target\classes"),
    (Get-Content $serverCpFile -Raw).Trim()
) -join $separator
$clientCp = @(
    (Join-Path $root "client\target\test-classes"),
    (Join-Path $root "client\target\classes"),
    (Join-Path $root "serveur\target\classes"),
    (Join-Path $root "commun\target\classes"),
    (Get-Content $clientCpFile -Raw).Trim()
) -join $separator

$outLog = Join-Path $root "serveur\target\validation-serveur.out"
$errLog = Join-Path $root "serveur\target\validation-serveur.err"
$proc = Start-Process -FilePath "java" -ArgumentList @("-cp", $serverCp, "ma.ensi.messagerie.serveur.ServeurMain", "$Port") -PassThru -RedirectStandardOutput $outLog -RedirectStandardError $errLog -NoNewWindow

$code = 1
try {
    $ready = $false
    $deadline = (Get-Date).AddSeconds(15)
    while ((Get-Date) -lt $deadline) {
        if ($proc.HasExited) {
            break
        }
        if (Test-Path $outLog) {
            $contenu = Get-Content $outLog -Raw -ErrorAction SilentlyContinue
            if ($contenu -and $contenu -match "Serveur pret") {
                $ready = $true
                break
            }
        }
        Start-Sleep -Milliseconds 150
    }
    if (-not $ready) {
        Write-Host "[ERROR] SERVEUR  Le serveur autonome n'a pas demarre sur le port $Port"
        if (Test-Path $outLog) {
            Get-Content $outLog | Select-Object -Last 20 | ForEach-Object { Write-Host "        $_" }
        }
        if (Test-Path $errLog) {
            Get-Content $errLog | Select-Object -Last 20 | ForEach-Object { Write-Host "        $_" }
        }
    } else {
        Write-Host "=== Serveur autonome demarre sur ${Hote}:${Port} (PID $($proc.Id)) ==="
        $javaArgs = @("-cp", $clientCp, "ma.ensi.messagerie.client.reseau.ValidationReseau", "--externe", $Hote, "$Port")
        if ($Trace) {
            $javaArgs += "--trace"
        }
        & java @javaArgs
        $code = $LASTEXITCODE
    }
} finally {
    if ($proc -and -not $proc.HasExited) {
        Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue
        $proc.WaitForExit(5000) | Out-Null
    }
}
Write-Host "Logs serveur : $outLog"
exit $code
