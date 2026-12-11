-- Sincronización puntual para la base del servidor SGAI-CID.
-- Simulación: psql -X -f scripts/sincronizar-almacenes-servidor.sql
-- Aplicación aprobada: añadir -v aplicar=true a la misma orden.
-- Conectar al entorno correcto mediante los mecanismos habituales de PostgreSQL.
-- Alternativa de despliegue tras revisar la simulación, solo para esta instalación:
-- SPRING_FLYWAY_LOCATIONS=classpath:db/migration,classpath:db/cid-instalacion
-- Conservar en la lista cualquier ubicación adicional que el entorno ya utilice.
-- Requiere el esquema actualizado, incluida la columna almacen.archivado.
\set ON_ERROR_STOP on
\if :{?aplicar}
\else
\set aplicar false
\endif
BEGIN;
\ir ../backend/src/main/resources/db/cid-instalacion/V11__sincronizar_almacenes_cid.sql

SELECT codigo, nombre FROM sgai.almacen WHERE activo AND NOT archivado ORDER BY codigo;
SELECT u.username, string_agg(a.codigo, ', ' ORDER BY a.codigo) AS almacenes
FROM sgai.usuario u
JOIN sgai.usuario_almacen ua ON ua.usuario_id = u.id
JOIN sgai.almacen a ON a.id = ua.almacen_id
WHERE u.username IN (SELECT username FROM alcance_objetivo)
GROUP BY u.username ORDER BY u.username;
\if :aplicar
COMMIT;
\else
ROLLBACK;
\endif
