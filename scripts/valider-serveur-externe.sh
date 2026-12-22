#!/usr/bin/env bash
set -u

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT" || exit 1

PORT=5000
HOTE="localhost"
TRACE=0
SKIP_BUILD=0

while [ $# -gt 0 ]; do
    case "$1" in
        --port)
            PORT="$2"
            shift
            ;;
        --hote)
            HOTE="$2"
            shift
            ;;
        --trace)
            TRACE=1
            ;;
        --skip-build)
            SKIP_BUILD=1
            ;;
        -h|--help)
            echo "Usage: $0 [--port 5000] [--hote localhost] [--trace] [--skip-build]"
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
if [ "$SKIP_BUILD" -eq 0 ] || [ ! -f client/target/cp.txt ]; then
    if ! "$MVNW" -q -pl client dependency:build-classpath -Dmdep.outputFile=target/cp.txt -DincludeScope=test; then
        echo "[ERROR] BUILD    Echec generation du classpath client"
        exit 1
    fi
fi

SERVER_CP="serveur/target/classes:commun/target/classes:$(tr -d '\r\n' < serveur/target/cp.txt)"
CLIENT_CP="client/target/test-classes:client/target/classes:serveur/target/classes:commun/target/classes:$(tr -d '\r\n' < client/target/cp.txt)"

OUT_LOG="serveur/target/validation-serveur.out"
ERR_LOG="serveur/target/validation-serveur.err"
java -cp "$SERVER_CP" ma.ensi.messagerie.serveur.ServeurMain "$PORT" > "$OUT_LOG" 2> "$ERR_LOG" &
SERVER_PID=$!

arreter_serveur() {
    if kill -0 "$SERVER_PID" 2>/dev/null; then
        kill "$SERVER_PID" 2>/dev/null
        wait "$SERVER_PID" 2>/dev/null
    fi
}
trap arreter_serveur EXIT

READY=0
for _ in $(seq 1 100); do
    if ! kill -0 "$SERVER_PID" 2>/dev/null; then
        break
    fi
    if [ -f "$OUT_LOG" ] && grep -q "Serveur pret" "$OUT_LOG" 2>/dev/null; then
        READY=1
        break
    fi
    sleep 0.15
done

if [ "$READY" -ne 1 ]; then
    echo "[ERROR] SERVEUR  Le serveur autonome n'a pas demarre sur le port $PORT"
    tail -n 20 "$OUT_LOG" 2>/dev/null
    tail -n 20 "$ERR_LOG" 2>/dev/null
    exit 1
fi

echo "=== Serveur autonome demarre sur ${HOTE}:${PORT} (PID ${SERVER_PID}) ==="
ARGS=(--externe "$HOTE" "$PORT")
if [ "$TRACE" -eq 1 ]; then
    ARGS+=(--trace)
fi
java -cp "$CLIENT_CP" ma.ensi.messagerie.client.reseau.ValidationReseau ${ARGS[@]+"${ARGS[@]}"}
CODE=$?
echo "Logs serveur : $OUT_LOG"
exit "$CODE"
