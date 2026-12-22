#!/bin/bash
# Crée un jeu de certificats distinct pour la démonstration sur le réseau local.
set -eu
umask 077
ip=${1:?Indiquer une adresse IPv4 du serveur}
dossier=${2:-tls-v1}
if ! [[ "$ip" =~ ^([0-9]{1,3}\.){3}[0-9]{1,3}$ ]]; then
    echo "Adresse IPv4 attendue" >&2
    exit 1
fi
mkdir "$dossier"
export MESSAGERIE_KEYSTORE_PASSWORD=${MESSAGERIE_KEYSTORE_PASSWORD:-changeit}
export MESSAGERIE_TRUSTSTORE_PASSWORD=${MESSAGERIE_TRUSTSTORE_PASSWORD:-changeit}
keytool -genkeypair -alias serveur -keyalg RSA -keysize 3072 -validity 60 -storetype PKCS12 \
    -keystore "$dossier/serveur.p12" -storepass:env MESSAGERIE_KEYSTORE_PASSWORD \
    -dname "CN=Veloce-V1" -ext "SAN=dns:localhost,ip:127.0.0.1,ip:$ip" -ext "EKU=serverAuth"
keytool -exportcert -alias serveur -keystore "$dossier/serveur.p12" \
    -storepass:env MESSAGERIE_KEYSTORE_PASSWORD -file "$dossier/serveur.cer"
keytool -importcert -noprompt -alias serveur -file "$dossier/serveur.cer" -storetype PKCS12 \
    -keystore "$dossier/client.p12" -storepass:env MESSAGERIE_TRUSTSTORE_PASSWORD
echo "Copier uniquement $dossier/client.p12 sur les postes clients."
