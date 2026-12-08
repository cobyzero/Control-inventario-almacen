# OWASP Top 10 y autenticación multifactor

La matriz utiliza [OWASP Top 10:2025](https://top10.owasp.org/2025/0x00_2025-Introduction/) como referencia de riesgos y evidencias.

| Riesgo | Control en el proyecto | Validación o tarea operativa |
| --- | --- | --- |
| A01 · Control de acceso roto | Permisos Spring por operación y alcance por almacén | Probar usuarios con permisos y almacenes distintos |
| A02 · Configuración insegura | Docker limita la exposición de API y base de datos. Nginx protege el origen HTTPS | Confirmar DNS, firewall, CORS, secretos y cabeceras en preproducción |
| A03 · Fallos en la cadena de suministro | Lockfile npm, compilación CI y análisis SonarQube | Revisar las versiones y los avisos de dependencias en cada versión |
| A04 · Fallos criptográficos | BCrypt con coste 12, secretos TOTP mediante AES-256-GCM y TLS 1.2/1.3 en origen | Verificar versiones TLS en el dominio y custodiar las claves |
| A05 · Inyección | Validación de DTO, consultas parametrizadas y reglas administradas en Cloudflare | Revisar consultas nuevas y validar casos de entrada inválida |
| A06 · Diseño inseguro | Separación de funciones y reglas de stock en backend | Probar aprobación, anulación y tratamiento de stock inconsistente |
| A07 · Fallos de autenticación | CAPTCHA, límites de intentos, MFA por cuenta y rotación de sesión | Probar falta de segundo factor, reuso del código y revocación |
| A08 · Fallos de integridad | Git, CI, migraciones versionadas y transacciones de inventario | Proteger la rama principal y revisar migraciones y cambios de CI |
| A09 · Fallos de registro y alertas | Auditoría de accesos, cambios de MFA y eventos de Cloudflare | Definir alertas y responsables para bloqueos, reuso y eventos WAF |
| A10 · Fallos en condiciones excepcionales | Errores de negocio tipados y rechazo de login si falla Siteverify | Verificar indisponibilidad de dependencias y reversión de transacciones |

## Contraseñas y MFA

- Las contraseñas se almacenan como hashes BCrypt con salt. El sistema admite hasta 72 bytes UTF-8 en BCrypt y conserva la validación contra el historial.
- Configure `SGAI_MFA_KEY` con una clave Base64 de 32 bytes generada por separado de la clave JWT. Guárdela en el gestor de secretos y respáldela con permisos restringidos. Si pierde la clave, las cuentas inscritas requieren recuperación asistida.
- Para desarrollo con Spring Boot, puede guardar `SGAI_MFA_KEY` en `.env.local` en la raíz del repositorio. El perfil `dev` carga ese archivo al arrancar desde la raíz o desde `backend/`. Use la misma clave en los reinicios.
- En **Mi perfil**, el usuario confirma su contraseña y escanea el QR con una aplicación autenticadora. También puede agregar la clave manualmente. El alta caduca en diez minutos. La confirmación invalida las sesiones previas. Espere un código nuevo antes de ingresar.
- En cuentas inscritas, el servidor valida contraseña y CAPTCHA en el primer paso. El desafío de MFA vence en cinco minutos. Un código ya consumido se rechaza incluso si sigue visible en el autenticador.
- La opción **Recordar este navegador durante 7 días** es voluntaria. La cookie es HttpOnly y se transmite con la marca Secure por HTTPS. Al volver a iniciar sesión se verifican la contraseña y el CAPTCHA. Un cambio de contraseña, la desactivación de la cuenta o un restablecimiento de MFA revocan los navegadores recordados.
- El alta es voluntaria por cuenta. Antes de publicar el dominio, inscriba a los administradores y desactive o reemplace las credenciales precargadas.
- Si un usuario pierde su autenticador, Sistemas valida su identidad por el canal interno. Otro administrador puede filtrar y restablecer MFA en **Seguridad → Usuarios**. La operación queda en auditoría, revoca las sesiones y los navegadores recordados, y permite inscribir un autenticador nuevo desde **Mi perfil**.
