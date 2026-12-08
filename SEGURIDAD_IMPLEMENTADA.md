# Implementación de seguridad — SGAI-CID

Esta entrega refuerza la seguridad del proyecto existente sin sustituir Spring Security, JWT ni el modelo de permisos.

## Controles incorporados

1. **Filtrado por almacén en backend.** Las consultas de inventario, movimientos, kardex, compras, recepciones, despacho, transferencias, lotes, conteos, alertas y reportes resuelven el almacén desde el contexto autenticado. Los usuarios con un solo almacén asignado lo aplican automáticamente; quienes tienen varios deben seleccionar uno. Los IDs de documentos también validan que el usuario tenga alcance sobre el almacén correspondiente.
2. **Catálogo de almacenes y ubicaciones.** La lista de almacenes se limita a las asignaciones del usuario, y las operaciones de ubicación validan el almacén de origen y destino.
3. **Login con Cloudflare Turnstile.** Angular carga el desafío cuando el backend informa que está habilitado. Spring Boot verifica el token contra Siteverify; no confía en el token del navegador. También revisa que el hostname pertenezca a un origen configurado.
4. **Política de seguridad.** Se documentan contraseñas, bloqueo de intentos, rotación de refresh tokens, autorización, auditoría, cabeceras, CORS, rate limiting y operación segura en `docs/05-SEGURIDAD.md`.
5. **Preparación del WAF.** Se incorpora configuración Nginx con límites de peticiones, cabeceras y TLS para Cloudflare Origin CA, además de un override de Docker Compose. La guía operativa está en `docs/08-WAF-CLOUDFLARE.md`.
6. **Menor exposición de servicios.** PostgreSQL y la API se publican en el loopback del host mediante Docker Compose; no se deben exponer directamente a Internet.

## Configuración necesaria antes de producción

- Copiar `.env.example` a `.env` y reemplazar todos los valores de ejemplo.
- Configurar `SGAI_CORS_ORIGINS` con el origen HTTPS real del frontend.
- Crear claves Turnstile para el hostname real y configurar `SGAI_CAPTCHA_ENABLED=true`, `SGAI_CAPTCHA_SITE_KEY` y `SGAI_CAPTCHA_SECRET_KEY`.
- Generar un `SGAI_JWT_SECRET` aleatorio (mínimo 64 bytes) y una contraseña robusta de PostgreSQL.
- Para Cloudflare WAF: generar un certificado Origin CA, guardarlo en `certs/` sin subirlo al repositorio, desplegar el override `docker-compose.cloudflare.yml`, activar Proxy DNS, SSL/TLS Full (strict), reglas administradas WAF y rate limiting, y restringir el puerto de origen al tráfico proveniente de Cloudflare.
- Actualizar los rangos IP oficiales de Cloudflare con `scripts/actualizar-rangos-cloudflare.sh` antes del despliegue y cuando cambien.

El WAF perimetral requiere configurar la zona Cloudflare y el firewall del servidor. La aplicación también admite MFA por cuenta mediante TOTP desde **Mi perfil**. Consulte la [matriz OWASP y operación de MFA](docs/09-OWASP-Y-MFA.md) y el [plan de pruebas y ramas](docs/10-PLAN-DE-PRUEBAS.md).

## Verificaciones locales

- `mvn -B clean verify` completó 50 pruebas.
- Angular compiló en modo de producción y Karma completó 25 pruebas.
- Flyway aplicó las cuatro migraciones en PostgreSQL 18 y Hibernate validó el esquema.
- La suite funcional de API completó 73 verificaciones.
- Selenium en Chrome verificó alta de MFA, rechazo de un código reutilizado, login con un código nuevo y restauración de sesión.

Quedan pendientes el análisis contra una instancia de SonarQube y la aceptación de Turnstile, WAF y TLS en el dominio de destino.
