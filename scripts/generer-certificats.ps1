$ErrorActionPreference = "Stop"
$racine = Split-Path -Parent $PSScriptRoot
$keystore = Join-Path $racine "serveur/src/main/resources/tls/serveur.p12"
$truststore = Join-Path $racine "client/src/main/resources/tls/client-truststore.p12"
$certificat = Join-Path ([System.IO.Path]::GetTempPath()) "messagerie-serveur.cer"
$motDePasse = "changeit"

New-Item -ItemType Directory -Force -Path (Split-Path -Parent $keystore) | Out-Null
New-Item -ItemType Directory -Force -Path (Split-Path -Parent $truststore) | Out-Null
Remove-Item $keystore, $truststore, $certificat -ErrorAction SilentlyContinue

keytool -genkeypair -alias serveur -keyalg RSA -keysize 3072 -sigalg SHA256withRSA -validity 825 -storetype PKCS12 -keystore $keystore -storepass $motDePasse -keypass $motDePasse -dname "CN=localhost, OU=GInfo, O=ENSI, L=Rabat, C=MA" -ext "SAN=dns:localhost,ip:127.0.0.1" -ext "BC=ca:true" -ext "KU=digitalSignature,keyEncipherment,keyCertSign" -ext "EKU=serverAuth"
keytool -exportcert -alias serveur -keystore $keystore -storepass $motDePasse -rfc -file $certificat
keytool -importcert -noprompt -alias serveur -file $certificat -storetype PKCS12 -keystore $truststore -storepass $motDePasse
Remove-Item $certificat -ErrorAction SilentlyContinue
Write-Host "Certificats TLS generes."
