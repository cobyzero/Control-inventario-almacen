# Guía de despliegue del WAF — Cloudflare para SGAI-CID

## 1. Arquitectura prevista

Para el servicio actual de Railway, agregue un subdominio propio en **Settings → Public Networking → Custom Domain**. Registre en Cloudflare el CNAME y el TXT que Railway indique y active el proxy en el CNAME. Railway documenta el modo **Full** para esa integración. Las instrucciones **Full (strict)** de esta guía corresponden al origen Nginx de la VM. Configure Turnstile para el nuevo hostname y actualice `RENDER_EXTERNAL_HOSTNAME` al cambiar el acceso principal. Verifique el inicio de sesión y retire el dominio público directo de Railway cuando confirme que el nuevo funciona y que ninguna integración lo necesita. [Guía de dominios de Railway](https://docs.railway.com/networking/domains/working-with-domains)

**Estado real de la demostración:** frontend y API están publicados juntos en Railway, con PostgreSQL independiente. Railway proporciona HTTPS; se comprobaron TLS 1.2 y TLS 1.3. Cloudflare se utiliza para Turnstile. El WAF de Cloudflare todavía no está activado porque falta un dominio propio y su configuración de proxy. La VM y Nginx de esta guía son una alternativa de despliegue, no un requisito para que funcione la demostración actual.

Internet → Cloudflare DNS Proxy + WAF → Nginx HTTPS (Origin CA) → API Spring Boot → PostgreSQL.

El frontend queda detrás de Cloudflare. PostgreSQL y la API se mantienen enlazados al loopback del host y no deben publicarse directamente.

## 2. Requisitos previos

- Dominio propio administrado en Cloudflare.
- Registro DNS del sistema apuntando al servidor y con proxy habilitado (nube naranja).
- Certificado Cloudflare Origin CA y clave privada para el hostname del sistema.
- Firewall del proveedor o del host con acceso al puerto de origen HTTPS (443) únicamente desde los rangos oficiales de Cloudflare.
- Claves Turnstile para el hostname real.

Para el primer despliegue de pruebas, utilice una VM Linux con IP pública, acceso SSH por clave, Docker Engine con el complemento Compose y un subdominio en una zona de Cloudflare. Mantenga una base separada con datos de prueba. Anote el commit que se va a instalar y transfiera el código desde el repositorio, incluidas las migraciones más recientes. Genere los secretos del entorno en el servidor y guárdelos en el almacenamiento administrativo. [Instalación oficial de Docker en Ubuntu](https://docs.docker.com/engine/install/ubuntu/)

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
- `SGAI_MFA_KEY`: clave independiente de 32 bytes en Base64, generada con `openssl rand -base64 32`.

Antes de habilitar el acceso general, limite el subdominio de Cloudflare a las IP administrativas mediante una regla de acceso. Así podrá entrar con el hostname definitivo y validar Turnstile mientras aprovisiona las cuentas. Cambie las contraseñas de todas las cuentas precargadas que se conservarán, desactive las de demostración y habilite MFA en las cuentas privilegiadas. Mantenga al menos otro administrador autorizado para la recuperación de MFA. Use el puerto API definido en `API_PORT` si difiere de 8080.

No reutilizar las claves de desarrollo en producción.

## 5. Levantar con Nginx HTTPS de origen

Desde la raíz del proyecto:

```bash
docker compose -f docker-compose.yml -f docker-compose.cloudflare.yml config --quiet
docker compose -f docker-compose.yml -f docker-compose.cloudflare.yml up -d --build --wait
docker compose -f docker-compose.yml -f docker-compose.cloudflare.yml ps
curl -fsS http://127.0.0.1:8080/actuator/health
```

El override:
- Sustituye la configuración Nginx por `frontend/nginx-cloudflare.conf`.
- Monta el certificado y la clave Origin CA.
- Publica el puerto HTTPS 443 del host y lo dirige al puerto interno 8443 de Nginx.
- Mantiene la publicación local de la API y PostgreSQL solo en `127.0.0.1`.

Cloudflare se conecta al origen por HTTPS en el puerto 443. El puerto HTTP 8080 del contenedor queda accesible en el loopback del host y redirige a la URL HTTPS habitual. Los rangos de confianza se cargan por `cloudflare-trusted-ips.conf`, copiado por el Dockerfile.

Antes de reconstruir la imagen, ejecutar `scripts/actualizar-rangos-cloudflare.sh` para mantener sincronizados los rangos oficiales.

## 6. Configurar Cloudflare

En el panel del dominio:

1. **DNS:** activar Proxy (nube naranja) en el registro del sistema.
2. **SSL/TLS:** seleccionar `Full (strict)`. No utilizar `Flexible`.
3. **Always Use HTTPS:** habilitar.
4. **Edge Certificates:** seleccionar TLS 1.2 en Minimum TLS Version y activar TLS 1.3.
5. **WAF:** activar el Cloudflare Managed Ruleset y el conjunto de reglas OWASP disponible para el plan.
6. **Bot protection:** activar la protección de bots disponible en el plan, vigilando falsos positivos.
7. **Rate limiting:** crear una regla para `POST /api/v1/auth/login` y `POST /api/v1/auth/login/mfa` con umbral inicial de 10 solicitudes por IP en 1 minuto y acción Block durante el intervalo de mitigación disponible.
8. Añadir reglas administradas para bloquear patrones de inyección, traversal, ejecución remota y solicitudes malformadas según el conjunto de reglas administradas.
9. Revisar Security Events después de las primeras pruebas y ajustar falsos positivos sin desactivar el conjunto completo.
10. Configurar una regla de caché que omita `/api/*`, incluido el inicio de sesión y el alta de MFA.

La disponibilidad y el nombre exacto de algunas funciones de WAF, rate limiting y bot protection dependen del plan vigente de Cloudflare.

## 7. Restringir el origen

En el firewall del proveedor/servidor:

- Permitir TCP 443 solo desde los rangos IPv4 e IPv6 publicados por Cloudflare. Aplique la restricción en el firewall del proveedor o en la cadena del host que filtra puertos publicados por Docker.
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
- Confirmar que negocian TLS 1.2 y 1.3, y que TLS 1.1 queda rechazado, con `curl --tlsv1.2 --tls-max 1.2 https://HOST/login`, `curl --tlsv1.3 --tls-max 1.3 https://HOST/login` y `curl --tls-max 1.1 https://HOST/login`.
- Intentar acceder al puerto 443 del origen desde una IP que no pertenezca a Cloudflare y confirmar que el firewall lo bloquea.
- Confirmar que `https://dominio/actuator` no exponga detalles internos.

## 9. Estado de implementación

### Prueba de Turnstile en localhost

Con el perfil `dev`, el backend puede usar la pareja pública de Turnstile para pruebas exitosas, siempre que `server.address=127.0.0.1`. En el archivo ignorado `.env.local` configure esa dirección y las variables `SGAI_CAPTCHA_ENABLED`, `SGAI_CAPTCHA_SITE_KEY` y `SGAI_CAPTCHA_SECRET_KEY`. El backend sigue consultando Siteverify y acepta el hostname de demostración `example.com` solo para esa configuración. Producción requiere las claves reales del hostname publicado. [Claves oficiales de prueba](https://developers.cloudflare.com/turnstile/troubleshooting/testing/)

El repositorio incluye configuración de Nginx para TLS de origen, IP real del visitante, límites locales, cabeceras y una guía de reglas Cloudflare. **El WAF perimetral solo estará activo cuando el operador complete la configuración de Cloudflare DNS, SSL/TLS, WAF, rate limiting y firewall descrita en este documento.**
