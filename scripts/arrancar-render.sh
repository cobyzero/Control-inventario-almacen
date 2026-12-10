#!/bin/sh
set -eu

case "${SGAI_RENDER_DATABASE_URL:-}" in
  postgresql://*@*/*) ;;
  *)
    echo 'Render debe proporcionar la URL interna de PostgreSQL.' >&2
    exit 1
    ;;
esac

# El usuario y la contraseña llegan por variables independientes.
destino=${SGAI_RENDER_DATABASE_URL##*@}
export SGAI_RENDER_JDBC_URL="jdbc:postgresql://${destino%%\?*}?sslmode=require"
exec java -XX:MaxRAMPercentage=50 -Duser.timezone=America/Lima -jar /app/sgai.jar
