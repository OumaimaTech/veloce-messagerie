# Démarre le serveur Veloce pour qu'un autre PC du même réseau puisse s'y connecter.
# Le certificat du projet n'est valable que pour localhost : on en crée un pour les adresses
# actuelles de ce PC, signé par la clé du projet que tous les clients connaissent déjà.
param([switch]$CertificatSeul)
$ErrorActionPreference = "Stop"
$racine = Split-Path -Parent $PSScriptRoot
$java = Get-ChildItem "$env:USERPROFILE\.jdks\*\bin\java.exe" -ErrorAction SilentlyContinue | Select-Object -Last 1 -ExpandProperty FullName
if (-not $java) { $java = (Get-Command java).Source }
$keytool = Join-Path (Split-Path $java) "keytool.exe"
$dossier = Join-Path $racine "tls-local"
$magasin = Join-Path $dossier "serveur-reseau.p12"
$passe = "changeit"

$adresses = @(Get-NetIPAddress -AddressFamily IPv4 -AddressState Preferred | Where-Object { $_.IPAddress -ne "127.0.0.1" } | Select-Object -ExpandProperty IPAddress)
$noms = @("dns:localhost", "ip:127.0.0.1") + @($adresses | ForEach-Object { "ip:$_" })

New-Item -ItemType Directory -Force $dossier | Out-Null
Copy-Item (Join-Path $racine "serveur\src\main\resources\tls\serveur.p12") $magasin -Force
$ErrorActionPreference = "Continue"  # keytool écrit ses avertissements sur la sortie d'erreur
& $keytool -genkeypair -alias reseau -signer serveur -keyalg RSA -keysize 3072 -validity 90 -keystore $magasin -storepass $passe -dname "CN=Veloce" -ext "SAN=$($noms -join ',')" -ext "EKU=serverAuth"
if ($LASTEXITCODE -ne 0) { throw "Certificat impossible à créer" }
& $keytool -delete -alias serveur -keystore $magasin -storepass $passe
if ($LASTEXITCODE -ne 0) { throw "Certificat impossible à créer" }

Write-Host "Sur l'autre PC, clique sur « Serveur » en bas de l'écran de connexion et écris l'une de ces adresses :"
$adresses | ForEach-Object { Write-Host "    $_   port 5000" }
if ($CertificatSeul) { return }
Set-Location $racine
& $java "--enable-native-access=ALL-UNNAMED" "-Dveloce.ecoute=0.0.0.0" "-Dmessagerie.tls.keystore=$magasin" -jar (Join-Path $racine "serveur\target\serveur.jar")
