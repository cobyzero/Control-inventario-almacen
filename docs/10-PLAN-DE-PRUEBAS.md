# Plan de pruebas y control de versiones

Ejecutar sobre una base limpia y desechable para las pruebas de API y Selenium. El conjunto de API cambia contraseñas, crea documentos y modifica stock.

| Caso | Nivel | Resultado esperado | Evidencia |
| --- | --- | --- | --- |
| SEG-01 · Credenciales y bloqueo | Integración | Error de credenciales, intento registrado y cuenta bloqueada según el umbral | Maven, `AutenticacionIT` |
| SEG-02 · Alta y acceso MFA | Funcional/integral | Alta confirmada, sesión previa cerrada, reuso rechazado y acceso con un código nuevo | Selenium en Chrome y `TotpServiceTest` |
| SEG-03 · CAPTCHA | Preproducción | Login sin token o con token expirado devuelve rechazo. Turnstile válido permite continuar | Respuesta del navegador y logs de API |
| SEG-04 · WAF y HTTPS | Preproducción | Proxy enruta por HTTPS, TLS 1.2/1.3 funcionan, TLS anterior y acceso directo al origen quedan bloqueados | Eventos Cloudflare y resultados TLS de la guía WAF |
| FUN-01 · Abastecimiento | Funcional API | Orden, recepción y control de calidad actualizan stock y documentos | Script de API y registros de auditoría |
| FUN-02 · Movimientos y conciliación | Funcional API | Despacho, transferencia y conteo actualizan lotes, saldos y kardex | Script de API |
| FUN-03 · Permisos | Funcional API | Usuario de sede puede operar su almacén y recibe 403 en otro | Script de API |
| INT-01 · Datos y esquema | Integral | Flyway aplica en PostgreSQL y Hibernate valida el esquema | Job `PostgreSQL, API funcional y Selenium` |
| CAL-01 · Análisis estático | Calidad | SonarQube importa JaCoCo y LCOV y el Quality Gate aprueba | Job SonarQube y panel del proyecto |

## Ejecutar

1. Backend desde `backend` con `mvn -B clean verify`. El informe queda en `backend/target/site/jacoco`.
2. Frontend desde `frontend` con `npm ci`, `npm run build` y `npm test -- --watch=false --code-coverage`. Use Chrome y defina `CHROME_BIN` si Karma no lo encuentra.
3. Para las pruebas integrales, levante PostgreSQL limpio y el backend con perfil `dev` en loopback, CAPTCHA apagado y una `SGAI_MFA_KEY` exclusiva de la prueba. Use `SGAI_LOGIN_POR_MINUTO=60` en este entorno para ejecutar las dos suites consecutivas desde la misma IP. Levante Angular con `npm start`.
4. Desde la raíz, defina `SGAI_E2E_API=http://localhost:8080/api/v1` y ejecute `python backend/src/test/resources/prueba-funcional-e2e.py`.
5. Instale `python -m pip install -r frontend/e2e/requirements.txt`. Defina `SGAI_E2E_USUARIO` y `SGAI_E2E_PASSWORD` con la cuenta de prueba activa, sin cambio de clave pendiente y sin MFA inscrito. El CI ejecuta Selenium con el administrador de la base desechable tras el paso 4. Ejecute `python frontend/e2e/selenium_mfa.py`. El sitio por defecto es `http://localhost:4200` y puede cambiarse con `SGAI_E2E_WEB`. Selenium Manager resuelve el controlador de Chrome, o se puede indicar uno con `SGAI_CHROMEDRIVER`.
6. Cree el proyecto `sgai-cid` en SonarQube Server. En GitHub Actions configure la variable `SONAR_HOST_URL` y el secreto `SONAR_TOKEN` con permiso de análisis. El runner debe poder llegar al servidor. Ejecute el flujo SonarQube desde la rama predeterminada. También corre en los pushes a esa rama.
7. Para la aceptación del dominio, complete las pruebas de [Cloudflare y TLS](08-WAF-CLOUDFLARE.md) y registre fecha, versión, dominio, resultado y evidencia. Conserve la salida de CI y el enlace al Quality Gate junto con la versión.

## Flujo Git

Mantenga una rama predeterminada estable y cree una rama por cambio con el prefijo `codex/`. Abra un pull request hacia la rama predeterminada, ejecute CI y revise el cambio antes de fusionar. Configure en GitHub la protección de esa rama para exigir revisión y los trabajos de CI. Etiquete las versiones liberadas con `vMAJOR.MINOR.PATCH`. La rama de este cambio es `codex/seguridad-y-pruebas`.

## Evidencia y pendientes de despliegue

| Requisito | Estado | Evidencia o verificación pendiente |
| --- | --- | --- |
| Inicio de sesión, filtrado por almacén y MFA | Verificado localmente | Login en dos pasos, alta por QR, navegador recordado siete días y revocación al restablecer MFA. Los permisos de API limitan las operaciones al almacén asignado. |
| CAPTCHA | Implementado; configuración pública comprobada en Railway | Pruebas HTTP del verificador: token ausente, expirado, reutilizado, hostname ajeno, JSON inválido y caída del proveedor. El análisis público confirma activación, no sustituye un desafío humano con las claves reales. |
| Contraseñas y política de seguridad | Implementado | Hash BCrypt para contraseñas, AES-GCM para secretos TOTP, bloqueo por intentos y cabeceras de seguridad. Consulte la [política de seguridad](05-SEGURIDAD.md). |
| OWASP Top 10 e inyección SQL | Controles identificados | Las consultas de negocio usan parámetros. La [matriz OWASP](09-OWASP-Y-MFA.md) documenta los controles y las comprobaciones pendientes. |
| WAF y TLS 1.2/1.3 | TLS verificado; WAF pendiente | Railway negocia TLS 1.2 y TLS 1.3 con certificado válido. Turnstile no equivale a WAF. Falta dominio propio, proxy y reglas Cloudflare; el rechazo de TLS antiguos requiere comprobación separada. |
| Git, ramas y seis sprints | Parcial | Repositorio versionado y rama de cambios creada. El [plan de seis sprints](01-PLAN-DE-IMPLEMENTACION.md) existe. Quedan por evidenciar la protección remota de la rama, las revisiones y el cierre de los sprints. |
| Pruebas unitarias e integrales | Verificado localmente | 63 pruebas Java, 25 Angular, 73 verificaciones funcionales de API sobre PostgreSQL 18 limpio con V6 y Selenium con frontend compilado, QR, MFA, navegador recordado y CSP. No se ejecutan escrituras de prueba en Railway. |
| SonarQube | Ejecutado localmente; Quality Gate no aprobado | Community Build 26.11, JaCoCo y LCOV. Cero bugs pendientes tras corregir seis hallazgos. Cobertura global 22,0%, frente al umbral de 80%; permanecen dos alertas de revisión sobre CSRF y HMAC-SHA1 en TOTP y un aviso de mantenibilidad. Consulte los reportes de esta ejecución. |
| OWASP ZAP | Verificado en Railway | ZAP 2.17.1 descubrió 33 URLs en el recorrido pasivo sin autenticar. Las dos alertas medias sobre CSP e integridad de la fuente externa desaparecieron. El reporte final contiene dos avisos informativos. |
| Dependencias frontend | Revisadas y actualizadas | Avisos npm reducidos de 27 a 16: 15 moderados y 1 alto en herramientas de desarrollo. Cero avisos reportados con `npm audit --omit=dev`. Pendiente migración compatible de herramientas, incluido `tar` transitivo de Angular CLI. |
| Auditoría y monitoreo | Parcial | Corregida persistencia independiente de auditoría ante rollback y confianza de IP. Script de comprobación de disponibilidad, HTTPS y seguridad disponible. No hay monitoreo continuo ni envío de alertas configurado; falta servicio externo y canal/responsable. Elastic pendiente de confirmar alcance. |
| Protección antimalware y detección de documentos | Pendiente de definir alcance | No se encontraron endpoints de carga de archivos. Los reportes descargables no son un sistema de carga documental. Definir protección del host administrado por el proveedor o un futuro flujo de cargas antes de incorporar antivirus. |

Para la aceptación, registre el commit, la URL, la fecha, el resultado y el enlace a la evidencia. Verifique HTTPS, WAF y CAPTCHA en el dominio antes de ejecutar Selenium con cuentas de prueba. Ejecute la suite de API con una base desechable, ZAP en el subdominio de pruebas y SonarQube contra el mismo commit. Registre los hallazgos y sus correcciones en el tablero del sprint.

## Ejecución del 8–9 de diciembre de 2026 (America/Lima)

Railway publicó el commit `1048d7f` de la rama `codex/seguridad-y-pruebas` en `https://sgai-web-production.up.railway.app`. El despliegue `fd184333-de2a-4958-9708-d26e1f61aeff` quedó en estado `SUCCESS`.

El último análisis de SonarQube corresponde al commit `557a19b`. Su Quality Gate sigue pendiente por cobertura y dos alertas de revisión. Con el commit `1048d7f` se repitieron las 73 comprobaciones de API y el flujo MFA de Selenium con las fuentes locales.

Tras publicar `1048d7f`, pasaron las 23 comprobaciones públicas de disponibilidad, HTTPS, TLS 1.2 y 1.3 y configuración de seguridad. Los dos archivos WOFF2 respondieron con HTTP 200. El resultado final de ZAP quedó en `reports/zap-fuentes-locales/zap.html` y `reports/zap-fuentes-locales/zap.json`. El recorrido usó el spider tradicional. El complemento de Firefox registró un aviso de inicio y no se usó en esta prueba.

Cambios de seguridad:

- El HTML servido por Spring usa un nonce aleatorio nuevo por respuesta, compartido con Angular mediante `ngCspNonce`. La política CSP de Railway ya no necesita `unsafe-inline` para estilos. El HTML no se almacena en caché. Las configuraciones Nginx alternativas aún requieren adaptar esta misma protección antes de utilizarlas.
- El script de tema inicial se sirve como archivo externo. La fuente Inter (WOFF2 Latin y Latin Extended) se aloja en el proyecto con su licencia SIL OFL, sin solicitudes a Google Fonts ni estilos en línea insertados por la compilación.
- El límite de login y la auditoría utilizan la IP resuelta por el contenedor, sin aceptar directamente `X-Forwarded-For` del cliente. En otro proveedor se debe validar la configuración de proxies confiables.
- Ambas entradas del servicio de auditoría abren una transacción independiente; la regresión demuestra que el registro sobrevive a una reversión del negocio.
- Se conserva la señal de interrupción al cancelarse una consulta CAPTCHA. Las navegaciones de conteo manejan sus errores.

Los reportes locales están en `reports/` (ignorados por Git): `maven.log`, `angular.log`, `integrales/api-pruebas.log`, `integrales/selenium.log`, `publicacion.json`, `zap/zap.html`, `zap/zap.json`, `sonar-quality-gate.json`, `sonar-metricas.json`, `sonar-incidencias.json` y `npm-audit.json`. No subir sesiones ZAP ni credenciales a Git. Un análisis limpio cubre solo las rutas y reglas efectivamente ejecutadas.

### Repetir sin GitHub

Desde PowerShell en la raíz:

```powershell
# Solo lectura del despliegue, sin usuario ni contraseña.
python scripts/verificar-publicacion.py --url https://sgai-web-production.up.railway.app

# Después de compilar backend (verify y dependency:copy-dependencies) y frontend.
# Requiere PostgreSQL local, Chrome y frontend/e2e/requirements.txt instalado.
pwsh -File scripts/pruebas-integrales.ps1 -Publicacion

# Paquete oficial portátil de ZAP previamente descargado y verificado.
python scripts/zap-pasivo.py --url https://sgai-web-production.up.railway.app --zap-jar RUTA_AL_JAR_DE_ZAP

# En SonarQube, seleccione Locally y genere un token para sgai-cid.
$env:SONAR_HOST_URL = 'http://localhost:9000'
$env:SONAR_TOKEN = Read-Host 'Token de análisis de SonarQube' -MaskInput
try {
    & ./scripts/analizar-sonar.ps1
} finally {
    Remove-Item Env:SONAR_TOKEN
}
```

El runner integral crea una base independiente en un directorio temporal, usa puertos 15439/18081 y detiene sus procesos al finalizar. No apunta a la base local de trabajo ni a Railway. El análisis SonarQube falla si el Quality Gate no aprueba o no tiene condiciones evaluadas: un resultado vacío no es evidencia de calidad.

Las dos alertas de autenticación siguen abiertas y requieren revisión:

- **CSRF (S4502).** Spring usa su protección predeterminada para métodos de escritura. Angular y las pruebas de API obtienen el token en `GET /api/v1/auth/csrf`, conservan la cookie y envían la cabecera indicada. La cookie de navegador recordado no sustituye al token Bearer. El siguiente análisis debe confirmar el estado de la alerta.
- **TOTP (S4790).** El commit de transición `50da898` conserva SHA-1 para las inscripciones existentes y usa SHA-256 para las nuevas. En un entorno con cuentas antiguas, aplique primero esa versión y coordine su restablecimiento y reinscripción con un autenticador compatible. Luego publique la versión final. V10 bloquea el cambio si encuentra una inscripción SHA-1 confirmada o pendiente sin vencer, incluso si la cuenta está desactivada. La versión final valida exclusivamente SHA-256. Vuelva a ejecutar SonarQube para verificar el cierre del hallazgo.

Fuentes de ejecución: [ZAP Automation Framework](https://www.zaproxy.org/docs/automate/automation-framework/), [CSP en Angular](https://angular.dev/best-practices/security), [SonarQube Community Build](https://docs.sonarsource.com/sonarqube-community-build/try-out-sonarqube). La verificación de despliegue de [Railway](https://docs.railway.com/deployments/healthchecks) no constituye monitoreo continuo.

### Accesos de administración

En **Administración → Aplicaciones**, ADMIN puede abrir SonarQube y Qallpameet en pestañas nuevas. El endpoint requiere rol ADMIN y las herramientas mantienen su propio inicio de sesión.

- `SGAI_SONAR_WEB_URL` apunta por defecto a `http://localhost:9000`. Abra SGAI-CID en la computadora donde Docker publica ese puerto. Para otro equipo, use una instancia compartida con HTTPS y acceso privado, por ejemplo mediante la red corporativa o una VPN.
- `SGAI_QALLPAMEET_URL` contiene la URL HTTPS de Qallpameet. La tarjeta indica que falta configurar la dirección cuando la variable está vacía.

### Evidencia de Reporting para SGAI-CID

El análisis local de referencia registró la revisión `e7a9dbb` con pruebas de frontend aún sin confirmar en Git. El Quality Gate aprobó con **80,0 % de cobertura en código nuevo**, **0,0 % de duplicación nueva** y **0 incidencias nuevas**. En el código global se registraron **24,6 % de cobertura**, **0,3 % de duplicación** y **0 vulnerabilidades, bugs y hotspots de seguridad**.

Conserve `reports/sonar-quality-gate.json` y `reports/sonar-metricas.json` junto con el identificador del commit, la fecha del análisis y la referencia de código nuevo. En el panel local, **Reporting → Measures** muestra las métricas, **Activity** muestra su evolución y **Quality gate history** registra la aprobación. La cobertura del código nuevo y la cobertura global tienen denominadores distintos.
