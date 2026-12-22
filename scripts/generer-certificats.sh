#!/usr/bin/env bash
set -euo pipefail
RACINE="$(cd "$(dirname "$0")/.." && pwd)"
KEYSTORE="$RACINE/serveur/src/main/resources/tls/serveur.p12"
TRUSTSTORE="$RACINE/client/src/main/resources/tls/client-truststore.p12"
CERTIFICAT="$(mktemp)"
MOT_DE_PASSE="changeit"

mkdir -p "$(dirname "$KEYSTORE")" "$(dirname "$TRUSTSTORE")"
rm -f "$KEYSTORE" "$TRUSTSTORE"

keytool -genkeypair -alias serveur -keyalg RSA -keysize 3072 -sigalg SHA256withRSA -validity 825 -storetype PKCS12 -keystore "$KEYSTORE" -storepass "$MOT_DE_PASSE" -keypass "$MOT_DE_PASSE" -dname "CN=localhost, OU=GInfo, O=ENSI, L=Rabat, C=MA" -ext "SAN=dns:localhost,ip:127.0.0.1" -ext "BC=ca:true" -ext "KU=digitalSignature,keyEncipherment,keyCertSign" -ext "EKU=serverAuth"
keytool -exportcert -alias serveur -keystore "$KEYSTORE" -storepass "$MOT_DE_PASSE" -rfc -file "$CERTIFICAT"
keytool -importcert -noprompt -alias serveur -file "$CERTIFICAT" -storetype PKCS12 -keystore "$TRUSTSTORE" -storepass "$MOT_DE_PASSE"
rm -f "$CERTIFICAT"
echo "Certificats TLS generes."
