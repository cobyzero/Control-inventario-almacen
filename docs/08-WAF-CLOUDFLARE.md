# Guía de despliegue del WAF — Cloudflare para SGAI-CID

## 1. Arquitectura prevista

Internet → Cloudflare DNS Proxy + WAF → Nginx HTTPS (Origin CA) → API Spring Boot → PostgreSQL.

El frontend queda detrás de Cloudflare. PostgreSQL y la API se mantienen enlazados al loopback del host y no deben publicarse directamente.

## 2. Requisitos previos

- Dominio propio administrado en Cloudflare.
- Registro DNS del sistema apuntando al servidor y con proxy habilitado (nube naranja).
- Certificado Cloudflare Origin CA y clave privada para el hostname del sistema.
- Firewall del servidor con acceso al puerto de origen HTTPS (8443) únicamente desde los rangos oficiales de Cloudflare.
- Claves Turnstile para el hostname real.

Los rangos oficiales de Cloudflare se publican en:
- https://www.cloudflare.com/ips-v4
- https://www.cloudflare.com/ips-v6

Nginx carga `frontend/cloudflare-trusted-ips.conf`, compartido por las dos configuraciones. Antes del despliegue y cada vez que Cloudflare publique cambios, ejecute `scripts/actualizar-rangos-cloudflare.sh` para regenerarlo desde los endpoints oficiales.

## 3. Preparar el certificado de origen

1. En Cloudflare, abrir SSL/TLS → Origin Server.
2. Generar un certificado Origin CA para el hostname real del sistema.
3. Guardar el certificado como `certs/cloudflare-origin.pem`.
4. Guardar la clave privada como `certs/cloudflare-origin-key.pem`.
5. No subir esos archivos al repositorio. El contenedor Nginx sin privilegios requiere lectura del certificado y clave; asigne la clave al UID/GID de Nginx del contenedor (imagen `nginx-unprivileged`, normalmente UID 101) con permisos restrictivos, por ejemplo `0640` y grupo de lectura dedicado.

## 4. Configurar variables

Copiar `.env.example` a `.env` y reemplazar los valores de ejemplo:

- `POSTGRES_PASSWORD`: contraseña robusta de base de datos.
- `SGAI_JWT_SECRET`: secreto aleatorio de al menos 64 bytes.
- `SGAI_CORS_ORIGINS`: origen HTTPS exacto del frontend, por ejemplo `https://almacen.midominio.pe`.
- `SGAI_CAPTCHA_ENABLED=true`.
- `SGAI_CAPTCHA_SITE_KEY` y `SGAI_CAPTCHA_SECRET_KEY`: claves Turnstile del hostname del sistema.

No reutilizar las claves de desarrollo en producción.

## 5. Levantar con Nginx HTTPS de origen

Desde la raíz del proyecto:

```bash
docker compose -f docker-compose.yml -f docker-compose.cloudflare.yml up -d --build
```

El override:
- Sustituye la configuración Nginx por `frontend/nginx-cloudflare.conf`.
- Monta el certificado y la clave Origin CA.
- Publica el puerto de origen HTTPS 8443.
- Mantiene la publicación local de la API y PostgreSQL solo en `127.0.0.1`.

El puerto HTTP 8080 de Nginx redirige a HTTPS 8443. Cloudflare debe utilizar el puerto HTTPS 8443 del origen. Los rangos de confianza se cargan por `cloudflare-trusted-ips.conf`, copiado por el Dockerfile.

Antes de reconstruir la imagen, ejecutar `scripts/actualizar-rangos-cloudflare.sh` para mantener sincronizados los rangos oficiales.

## 6. Configurar Cloudflare

En el panel del dominio:

1. **DNS:** activar Proxy (nube naranja) en el registro del sistema.
2. **SSL/TLS:** seleccionar `Full (strict)`. No utilizar `Flexible`.
3. **Always Use HTTPS:** habilitar.
4. **Minimum TLS Version:** seleccionar TLS 1.2 o superior.
5. **WAF:** activar el Cloudflare Managed Ruleset y el conjunto de reglas OWASP disponible para el plan.
6. **Bot protection:** activar la protección de bots disponible en el plan, vigilando falsos positivos.
7. **Rate limiting:** crear una regla para `POST /api/v1/auth/login` con umbral inicial de 10 solicitudes por IP en 1 minuto y acción Managed Challenge o Block durante el intervalo de mitigación disponible.
8. Añadir reglas administradas para bloquear patrones de inyección, traversal, ejecución remota y solicitudes malformadas según el conjunto de reglas administradas.
9. Revisar Security Events después de las primeras pruebas y ajustar falsos positivos sin desactivar el conjunto completo.

La disponibilidad y el nombre exacto de algunas funciones de WAF, rate limiting y bot protection dependen del plan vigente de Cloudflare.

## 7. Restringir el origen

En el firewall del proveedor/servidor:

- Permitir TCP 8443 solo desde los rangos IPv4 e IPv6 publicados por Cloudflare.
- No exponer PostgreSQL (5432) ni API (8080) a Internet.
- Mantener acceso administrativo por SSH restringido a las IP de administración.
- No publicar el puerto HTTP local 8081.

La restricción del firewall es esencial: si el origen acepta conexiones públicas directas, un atacante podría evitar el WAF conectándose a la IP real del servidor.

## 8. Verificación después del despliegue

- Navegar al dominio y confirmar certificado válido en navegador.
- Comprobar que la conexión Cloudflare→origen está en Full (strict).
- Comprobar encabezados HTTP de seguridad y CSP.
- Probar login sin CAPTCHA y verificar rechazo.
- Probar login con Turnstile correcto y con un token vencido.
- Generar solicitudes repetidas a `/api/v1/auth/login` y verificar que la limitación actúe.
- Intentar acceder al puerto 8443 del origen desde una IP que no pertenezca a Cloudflare y confirmar que el firewall lo bloquea.
- Confirmar que `https://dominio/actuator` no exponga detalles internos.

## 9. Estado de implementación

El repositorio incluye configuración de Nginx para TLS de origen, IP real del visitante, límites locales, cabeceras y una guía de reglas Cloudflare. **El WAF perimetral solo estará activo cuando el operador complete la configuración de Cloudflare DNS, SSL/TLS, WAF, rate limiting y firewall descrita en este documento.**
