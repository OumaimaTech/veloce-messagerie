#!/usr/bin/env bash
set -u

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT" || exit 1

PORT=5000
SKIP_BUILD=0

while [ $# -gt 0 ]; do
    case "$1" in
        --port)
            PORT="$2"
            shift
            ;;
        --skip-build)
            SKIP_BUILD=1
            ;;
        -h|--help)
            echo "Usage: $0 [--port 5000] [--skip-build]"
            exit 0
            ;;
        *)
            echo "[ERROR] ARGS     Option inconnue : $1"
            exit 2
            ;;
    esac
    shift
done

MVNW="./mvnw"
if [ ! -x "$MVNW" ]; then
    MVNW="mvn"
fi

if [ "$SKIP_BUILD" -eq 0 ]; then
    if ! "$MVNW" -q -DskipTests install; then
        echo "[ERROR] BUILD    Echec Maven install"
        exit 1
    fi
fi

if [ "$SKIP_BUILD" -eq 0 ] || [ ! -f serveur/target/cp.txt ]; then
    if ! "$MVNW" -q -pl serveur dependency:build-classpath -Dmdep.outputFile=target/cp.txt -DincludeScope=runtime; then
        echo "[ERROR] BUILD    Echec generation du classpath serveur"
        exit 1
    fi
fi

SERVER_CP="serveur/target/classes:commun/target/classes:$(tr -d '\r\n' < serveur/target/cp.txt)"
echo "Demarrage du serveur sur le port $PORT (Ctrl+C pour arreter)"
java -cp "$SERVER_CP" ma.ensi.messagerie.serveur.ServeurMain "$PORT"
exit $?
