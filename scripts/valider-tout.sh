#!/usr/bin/env bash
set -u

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT" || exit 1

PORT=5000
TRACE_ARGS=()

while [ $# -gt 0 ]; do
    case "$1" in
        --port)
            PORT="$2"
            shift
            ;;
        --trace)
            TRACE_ARGS+=(--trace)
            ;;
        -h|--help)
            echo "Usage: $0 [--port 5000] [--trace]"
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

echo "=== 1/3 Tests JUnit ==="
if ! "$MVNW" -B test; then
    echo "[ERROR] TESTS    Suite JUnit en echec"
    exit 1
fi
echo "[OK]    TESTS    Suite JUnit au vert"

echo ""
echo "=== 2/3 Validation integree (serveur embarque) ==="
"$ROOT/scripts/valider-reseau.sh" ${TRACE_ARGS[@]+"${TRACE_ARGS[@]}"}
CODE1=$?
if [ "$CODE1" -ne 0 ]; then
    echo "[ERROR] VALIDATION Validation integree en echec (code $CODE1)"
    exit "$CODE1"
fi
echo "[OK]    VALIDATION Validation integree au vert"

echo ""
echo "=== 3/3 Validation sur serveur autonome ==="
"$ROOT/scripts/valider-serveur-externe.sh" --port "$PORT" ${TRACE_ARGS[@]+"${TRACE_ARGS[@]}"}
CODE2=$?
if [ "$CODE2" -ne 0 ]; then
    echo "[ERROR] VALIDATION Validation serveur autonome en echec (code $CODE2)"
    exit "$CODE2"
fi
echo "[OK]    VALIDATION Validation serveur autonome au vert"

echo ""
echo "Resultat global: [OK] Tests JUnit + validation integree + validation serveur autonome"
exit 0
