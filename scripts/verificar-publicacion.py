"""Comprobaciones de solo lectura del despliegue. No inicia sesiones ni modifica datos."""
import argparse
import datetime
import json
import socket
import ssl
import sys
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path


def verificar(base):
    resultados = []

    def registrar(nombre, correcto, detalle):
        resultados.append({"prueba": nombre, "estado": "OK" if correcto else "FALLO", "detalle": detalle})

    def obtener(ruta):
        try:
            with urllib.request.urlopen(base + ruta, timeout=20) as respuesta:
                return respuesta.status, respuesta.headers, respuesta.read(), respuesta.url
        except urllib.error.HTTPError as error:
            return error.code, error.headers, error.read(), error.url

    for ruta, esperado in [("/login", 200), ("/actuator/health/readiness", 200),
                            ("/api/v1/auth/captcha-config", 200), ("/api/v1/almacenes", 401),
                            ("/actuator/env", 401)]:
        try:
            estado, headers, cuerpo, url = obtener(ruta)
            registrar(ruta, estado == esperado, f"HTTP {estado}; esperado {esperado}")
            registrar(f"HTTPS {ruta}", url.startswith("https://"), "URL final usa HTTPS")
            if ruta == "/login":
                for nombre in ["Content-Security-Policy", "Strict-Transport-Security", "X-Content-Type-Options",
                               "X-Frame-Options", "Referrer-Policy", "Permissions-Policy"]:
                    registrar(nombre, bool(headers.get(nombre)), headers.get(nombre, "Ausente"))
            if ruta.startswith("/api/"):
                registrar(f"Sin cache {ruta}", "no-store" in headers.get("Cache-Control", ""),
                          headers.get("Cache-Control", "Ausente"))
            if ruta.endswith("readiness"):
                datos = json.loads(cuerpo)
                registrar("Disponibilidad BD", datos.get("status") == "UP", datos.get("status", "Ausente"))
                registrar("Salud sin detalles internos", set(datos) <= {"status", "groups"}, "Solo estado publico")
            if ruta.endswith("captcha-config"):
                datos = json.loads(cuerpo)
                registrar("CAPTCHA habilitado", datos.get("enabled") is True and bool(datos.get("siteKey")),
                          "Configuracion publica; no verifica un desafio real")
        except (OSError, ValueError) as error:
            registrar(ruta, False, type(error).__name__)

    destino = urllib.parse.urlsplit(base)
    for version in [ssl.TLSVersion.TLSv1_2, ssl.TLSVersion.TLSv1_3]:
        try:
            contexto = ssl.create_default_context()
            contexto.minimum_version = contexto.maximum_version = version
            with socket.create_connection((destino.hostname, destino.port or 443), timeout=15) as tcp:
                with contexto.wrap_socket(tcp, server_hostname=destino.hostname) as tls:
                    registrar(version.name, True, f"Negociado {tls.version()}; certificado validado")
        except (OSError, ValueError) as error:
            registrar(version.name, False, type(error).__name__)
    return resultados


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--url", required=True)
    parser.add_argument("--salida", default="reports/publicacion.json")
    args = parser.parse_args()
    url = urllib.parse.urlsplit(args.url)
    if url.scheme != "https" or not url.hostname or url.username or url.password or url.query or url.fragment or url.path not in ("", "/"):
        parser.error("Indique el origen HTTPS del sistema, sin credenciales, ruta ni parametros")
    resultados = verificar(args.url.rstrip("/"))
    salida = Path(args.salida)
    salida.parent.mkdir(parents=True, exist_ok=True)
    salida.write_text(json.dumps({"fecha_utc": datetime.datetime.now(datetime.timezone.utc).isoformat(),
                                 "url": args.url, "resultados": resultados}, indent=2, ensure_ascii=False), encoding="utf-8")
    for resultado in resultados:
        print(f"{resultado['estado']:5} {resultado['prueba']}: {resultado['detalle']}")
    return int(any(r["estado"] != "OK" for r in resultados))


if __name__ == "__main__":
    sys.exit(main())
