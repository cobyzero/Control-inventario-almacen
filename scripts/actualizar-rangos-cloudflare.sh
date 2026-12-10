#!/usr/bin/env sh
# Descarga las listas oficiales y regenera el include Nginx de proxies confiables.
# Ejecutar desde cualquier directorio: scripts/actualizar-rangos-cloudflare.sh
set -eu
ROOT="$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)"
DEST="$ROOT/frontend/cloudflare-trusted-ips.conf"
TMP="$(mktemp)"
trap 'rm -f "$TMP"' EXIT

fetch_ranges() {
  url="$1"
  curl --fail --silent --show-error --location --max-time 15 "$url" \
    | awk 'NF { gsub(/[[:space:]]/, ""); print }'
}
{
  echo '# Rangos oficiales de Cloudflare. Generado por scripts/actualizar-rangos-cloudflare.sh.'
  fetch_ranges 'https://www.cloudflare.com/ips-v4' | while IFS= read -r cidr; do
    printf 'set_real_ip_from %s;\n' "$cidr"
  done
  fetch_ranges 'https://www.cloudflare.com/ips-v6' | while IFS= read -r cidr; do
    printf 'set_real_ip_from %s;\n' "$cidr"
  done
  echo 'real_ip_header CF-Connecting-IP;'
  echo 'real_ip_recursive on;'
} > "$TMP"

grep -q '^set_real_ip_from ' "$TMP"
grep -q '^real_ip_header CF-Connecting-IP;$' "$TMP"
install -m 0644 "$TMP" "$DEST"
printf 'Rangos Cloudflare actualizados en %s\n' "$DEST"
