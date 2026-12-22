#!/usr/bin/env bash
set -u

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT" || exit 1

EXTERNE=0
HOTE=""
PORT=""
TRACE=0
SKIP_BUILD=0
SCENARIOS=()

while [ $# -gt 0 ]; do
    case "$1" in
        --trace)
            TRACE=1
            ;;
        --externe)
            if [ $# -lt 3 ]; then
                echo "[ERROR] ARGS     Usage: $0 --externe <hote> <port> [--trace]"
                exit 2
            fi
            EXTERNE=1
            HOTE="$2"
            PORT="$3"
            shift 2
            ;;
        --skip-build)
            SKIP_BUILD=1
            ;;
        -h|--help)
            echo "Usage: $0 [all|protocole|connexion|auth|presence|session|messages|signaux|audio|video|latence|limites|reconnexion ...] [--trace]"
            echo "       $0 --externe <hote> <port> [--trace]"
            exit 0
            ;;
        *)
            SCENARIOS+=("$1")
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

if [ "$SKIP_BUILD" -eq 0 ] || [ ! -f client/target/cp.txt ]; then
    if ! "$MVNW" -q -pl client dependency:build-classpath -Dmdep.outputFile=target/cp.txt -DincludeScope=test; then
        echo "[ERROR] BUILD    Echec generation du classpath client"
        exit 1
    fi
fi

CP="client/target/test-classes:client/target/classes:serveur/target/classes:commun/target/classes:$(tr -d '\r\n' < client/target/cp.txt)"
ARGS=()
if [ "$EXTERNE" -eq 1 ]; then
    ARGS+=(--externe "$HOTE" "$PORT")
elif [ ${#SCENARIOS[@]} -gt 0 ]; then
    ARGS+=(${SCENARIOS[@]+"${SCENARIOS[@]}"})
fi
if [ "$TRACE" -eq 1 ]; then
    ARGS+=(--trace)
fi

java -cp "$CP" ma.ensi.messagerie.client.reseau.ValidationReseau ${ARGS[@]+"${ARGS[@]}"}
exit $?
