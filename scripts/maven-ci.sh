#!/usr/bin/env bash
# Reintenta solo si Maven Central limita una descarga.
set -euo pipefail

registro=$(mktemp)
trap 'rm -f "$registro"' EXIT
for intento in 1 2 3; do
    if mvn -B "$@" 2>&1 | tee "$registro"; then
        exit 0
    else
        codigo=${PIPESTATUS[0]}
    fi
    if (( intento == 3 )) || ! grep -Eq 'Too Many Requests|status code: 429' "$registro"; then
        exit "$codigo"
    fi
    espera=$((intento * 20))
    echo "Maven recibió HTTP 429. Reintento en ${espera}s."
    sleep "$espera"
done
