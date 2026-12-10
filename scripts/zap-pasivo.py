"""Ejecuta ZAP portatil sin escaneo activo, con alcance al origen indicado y reportes locales."""
import argparse
import json
import subprocess
import urllib.parse
from pathlib import Path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--url", required=True)
    parser.add_argument("--zap-jar", required=True, type=Path)
    parser.add_argument("--salida", type=Path, default=Path("reports/zap"))
    args = parser.parse_args()
    origen = urllib.parse.urlsplit(args.url)
    if origen.scheme not in ("https", "http") or not origen.hostname or origen.username or origen.password or origen.query or origen.fragment or origen.path not in ("", "/"):
        parser.error("Indique solo el origen del sistema autorizado")
    if not args.zap_jar.is_file():
        parser.error("No se encontro el JAR de ZAP")
    base = args.url.rstrip("/")
    salida = args.salida.resolve()
    salida.mkdir(parents=True, exist_ok=True)
    plan = {
        "env": {"contexts": [{"name": "sgai", "urls": [base]}],
                "parameters": {"failOnError": True, "failOnWarning": False}},
        "jobs": [
            {"type": "passiveScan-config", "parameters": {"scanOnlyInScope": True}},
            {"type": "requestor", "requests": [
                {"url": base + ruta, "method": "GET", "responseCode": estado}
                for ruta, estado in [("/login", 200), ("/api/v1/auth/captcha-config", 200),
                                     ("/actuator/health/readiness", 200), ("/api/v1/almacenes", 401)]]},
            {"type": "spider", "parameters": {"context": "sgai", "url": base + "/login", "maxDuration": 1,
                                                   "maxDepth": 2, "threadCount": 1, "processForm": False,
                                                   "postForm": False}},
            {"type": "passiveScan-wait", "parameters": {"maxDuration": 5}},
            *[{"type": "report", "parameters": {"template": plantilla, "reportDir": str(salida),
                                                   "reportFile": nombre, "reportTitle": "SGAI - Analisis pasivo sin autenticar"}}
              for plantilla, nombre in [("traditional-html", "zap.html"), ("traditional-json", "zap.json")]],
            {"type": "exitStatus", "parameters": {"errorLevel": "High", "warnLevel": "Medium"}}
        ]
    }
    archivo = salida / "plan.yaml"
    # JSON es un subconjunto de YAML; evita interpolar URLs en codigo o comandos.
    archivo.write_text(json.dumps(plan, indent=2), encoding="utf-8")
    proceso = subprocess.run(["java", "-Xmx512m", "-jar", str(args.zap_jar.resolve()), "-cmd",
                              "-dir", str(salida / "sesion"), "-host", "127.0.0.1", "-port", "18090",
                              "-autorun", str(archivo)], timeout=900, check=False)
    return proceso.returncode


if __name__ == "__main__":
    raise SystemExit(main())
