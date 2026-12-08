# Política de seguridad y controles técnicos — SGAI-CID

## 1. Objetivo y alcance

Esta política establece los controles de autenticación, autorización, protección de datos, seguridad de la API y operación del SGAI-CID. El sistema administra información de abastecimiento e inventarios; las existencias y movimientos se organizan por almacén, producto, lote y ubicación.

El control de acceso por almacén se aplica en el backend. La interfaz Angular puede ocultar opciones, pero nunca sustituye la validación de autorización del servidor.

## 2. Autenticación y acceso

| Control | Implementación |
|---|---|
| Sesiones | API sin estado mediante Spring Security y JWT Bearer. |
| Access token | JWT firmado con HS512; duración configurada en `sgai.jwt.access-token-minutos` (15 minutos por defecto). |
| Refresh token | Token opaco aleatorio; en base de datos se conserva el hash SHA-256. Cada renovación rota el token anterior; el reuso de uno revocado invalida las sesiones del usuario. |
| Contraseñas | BCrypt con factor 12. Mínimo de 10 caracteres y combinación de mayúsculas, minúsculas, números y símbolos. |
| Historial | Se impide reutilizar las últimas 3 contraseñas, según configuración. |
| Primer acceso | La contraseña temporal obliga a cambiarla antes de acceder a las funciones operativas. |
| Bloqueo por usuario | 5 intentos incorrectos dentro de 15 minutos provocan bloqueo temporal de 15 minutos (valores configurables). |
| Límite por IP | Filtro de backend configurable y limitación adicional en Nginx para el endpoint de login. |
| CAPTCHA | Cloudflare Turnstile. Si está habilitado, el backend exige y verifica el token directamente contra Siteverify. En perfil `prod` el backend no inicia si CAPTCHA no está habilitado y no hay claves configuradas. |

El mensaje de credenciales incorrectas no revela si el usuario existe. Los intentos exitosos y fallidos se registran con usuario, IP, agente de usuario y fecha cuando corresponde.

## 3. Autorización y filtrado de datos

El sistema utiliza RBAC con permisos granulares (`módulo:recurso:acción`) y alcance por almacén.

### 3.1. Reglas de alcance

- `ADMIN`, `JEFE_ALMACEN` y `AUDITOR` mantienen visión global según la definición de roles del sistema.
- Los demás usuarios solo consultan u operan sobre los almacenes incluidos en sus asignaciones.
- Si el usuario tiene un solo almacén asignado, el backend puede aplicar ese almacén automáticamente cuando la consulta no envía `almacenId`.
- Si tiene varios almacenes, debe seleccionar uno. Una consulta sin filtro no se interpreta como acceso global.
- Si se solicita un `almacenId` ajeno, el backend rechaza la operación con `403 ALMACEN_NO_AUTORIZADO`.
- La API valida el alcance también al consultar documentos por identificador (órdenes, recepciones, requerimientos, movimientos, transferencias, despachos, conteos y lotes).
- Las requisiciones de un solicitante se limitan a las creadas por él; el personal operativo consulta las requisiciones que debe atender en un almacén autorizado.
- La administración de almacenes devuelve solo los almacenes autorizados al usuario sin visión global.

La resolución central se implementa en `ContextoSeguridad.resolverAlmacen(...)` y `ContextoSeguridad.verificarAlmacen(...)`. Las rutas de lectura de inventario, movimientos, kardex, compras, recepción, despacho, transferencias, conteos, alertas y reportes aplican ese contexto.

### 3.2. Roles y segregación

- Las decisiones de acceso se ejecutan en Spring Security con `@PreAuthorize` y en los servicios de aplicación.
- Ocultar un botón o una ruta en Angular no concede ni revoca permisos reales.
- La auditoría detallada se limita a los roles de administración y auditoría con el permiso correspondiente.
- Se mantiene la separación de funciones de compra, aprobación, recepción, liberación sanitaria y despacho.

## 4. Protección del login y CAPTCHA

### 4.1. Flujo de autenticación

1. Angular consulta `GET /api/v1/auth/captcha-config` para conocer si Turnstile está habilitado y obtener únicamente la clave pública.
2. El usuario completa sus credenciales y el desafío Turnstile.
3. Angular envía `captchaToken` junto con usuario y contraseña a `POST /api/v1/auth/login`.
4. Spring Boot verifica el token en Cloudflare Siteverify, comprueba `success` y valida que el hostname devuelto corresponda a uno de los orígenes autorizados en `SGAI_CORS_ORIGINS`.
5. Solo después de superar CAPTCHA se realiza la validación de credenciales y la emisión de tokens.

El secreto de Turnstile nunca se envía al navegador. Si el servicio externo falla o rechaza el token, el login falla de forma segura. Cada intento nuevo requiere un token nuevo.

### 4.2. Configuración

Variables:

- `SGAI_CAPTCHA_ENABLED=true`
- `SGAI_CAPTCHA_SITE_KEY`
- `SGAI_CAPTCHA_SECRET_KEY`

En desarrollo local se puede mantener el valor `false` mientras se trabaja con credenciales de prueba. El perfil `prod` exige habilitarlo y proporcionar claves no vacías. Las claves reales se guardan solo en `.env` o en el gestor de secretos del entorno, nunca en Git.

## 5. Protección de la aplicación y la API

| Control | Aplicación |
|---|---|
| Validación de entradas | Bean Validation en DTOs de entrada. |
| Consultas | JPA/JPQL parametrizado; el `almacenId` se valida en servidor antes de consultar. |
| CORS | Lista explícita de orígenes, métodos y cabeceras permitidas mediante `SGAI_CORS_ORIGINS`. |
| CSRF | API stateless con Bearer token en cabecera; no utiliza cookies de sesión. |
| Cabeceras | CSP, `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`, `Permissions-Policy`, COOP/CORP y no-cache para API. |
| Rate limiting | Nginx limita login y tráfico de API; Spring mantiene un límite complementario por IP. |
| Tamaño de solicitud | Nginx limita el cuerpo de solicitudes a 2 MB por defecto. |
| Errores | Respuestas de error controladas; no se deben exponer trazas de ejecución, secretos ni tokens. |
| Idempotencia | Las operaciones de inventario utilizan claves de idempotencia para evitar duplicados en reintentos. |
| Dependencias | Ejecutar `mvn clean verify`, `npm ci`, `npm test` y auditoría de dependencias antes de liberar. |

## 6. WAF perimetral — Cloudflare

La configuración Nginx base incorpora cabeceras, CSP, rate limiting y reconocimiento de IP del visitante cuando la petición proviene de los rangos oficiales de Cloudflare. También se añade `nginx-cloudflare.conf` y `docker-compose.cloudflare.yml` para publicar el origen por HTTPS con certificado Cloudflare Origin CA.

**Importante:** el WAF de Cloudflare no se activa solo por incluir archivos en el repositorio. Para que exista protección perimetral real deben configurarse el dominio, el proxy DNS, las reglas WAF y el firewall del servidor. El procedimiento está en `docs/08-WAF-CLOUDFLARE.md`.

## 7. Auditoría y trazabilidad

- Las operaciones relevantes se registran con el aspecto `@Auditado` y la tabla `auditoria_log`.
- Los intentos de autenticación se conservan en el módulo de seguridad.
- Los cambios de estado sanitario exigen motivo y registran responsable.
- El kardex conserva el historial de movimientos; las correcciones se realizan mediante movimientos inversos y no editando el historial.
- No se deben registrar contraseñas, secretos ni tokens en logs.

## 8. Operación segura

- Mantener `.env` fuera del repositorio y restringir sus permisos.
- En Docker Compose, los puertos de PostgreSQL y API se enlazan a `127.0.0.1`; la aplicación web queda disponible localmente en el puerto configurado. El despliegue Cloudflare publica HTTPS en el puerto 443 y lo dirige al puerto interno 8443.
- No publicar PostgreSQL ni el puerto directo de API a Internet.
- Utilizar TLS en el proxy de producción y restringir el acceso al origen a los rangos oficiales de Cloudflare.
- Aplicar respaldos cifrados y probar restauraciones periódicamente.
- Mantener actualizados sistema operativo, imágenes Docker, dependencias Java/Node y rangos IP de Cloudflare.

## 9. Controles que deben verificarse antes de producción

- Probar con un usuario asignado a un almacén y otro usuario con almacén diferente; la consulta cruzada debe responder 403.
- Probar consultas sin `almacenId` para usuarios con uno y varios almacenes.
- Probar detalles por ID de documentos ajenos.
- Probar login sin token CAPTCHA, con token inválido, con token vencido y con hostname ajeno.
- Verificar bloqueo por intentos fallidos y rate limiting.
- Confirmar que PostgreSQL y API no sean accesibles desde Internet.
- Confirmar que Cloudflare DNS esté en modo proxied, WAF administrado y reglas de limitación activas.
- Revisar CSP, TLS y cabeceras en el dominio real.
