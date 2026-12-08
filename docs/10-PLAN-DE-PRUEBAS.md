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
