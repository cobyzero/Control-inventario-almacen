-- Sincronización puntual para la base del servidor SGAI-CID.
-- Simulación: psql -X -f scripts/sincronizar-almacenes-servidor.sql
-- Aplicación aprobada: añadir -v aplicar=true a la misma orden.
-- Conectar al entorno correcto mediante los mecanismos habituales de PostgreSQL.
-- Requiere el esquema actualizado, incluida la columna almacen.archivado.
\set ON_ERROR_STOP on
\if :{?aplicar}
\else
\set aplicar false
\endif
BEGIN;
LOCK TABLE sgai.almacen, sgai.usuario, sgai.usuario_almacen IN SHARE ROW EXCLUSIVE MODE;
-- Catálogo de la instalación Railway sgai-cid-pruebas.
-- Los códigos existentes conservan sus datos, estados y referencias.
insert into sgai.almacen
    (codigo, nombre, sede, direccion, tipo_almacen, activo, permite_negativo, created_at, created_by)
values
    ('ALM-CEDI', 'CEDIMA', 'CENTRO DE DIALISIS MARIA AUXILIADORA DE CHICLAYO S.A.C.',
     'AV. JOSE LEONARDO ORTIZ NRO. 449 URB. CERCADO DE CHICLAYO LAMBAYEQUE - CHICLAYO  - CHICLAYO', 'SEDE', true, false, now(), 'importacion-railway'),
    ('ALM-CENA', 'CENAS LAS FLORES', 'CENTRO NEFROLOGICO AREQUIPA S.A.C',
     'CALL. LAS FLORES 131 MIRAFLORES, AREQUIPA', 'SEDE', true, false, now(), 'importacion-railway'),
    ('ALM-DIALI', 'DIALI MEDIC', 'DIALI MEDIC-PERU S.A.C.',
     'CAL. JOSÉ BERNARDO ALCEDO NRO. 373', 'SEDE', true, false, now(), 'importacion-railway'),
    ('ALM-LILAS', 'CENA LAS LILAS', 'CENTRO NEFROLOGICO AREQUIPA S.A.C',
     'CAL.LAS LILAS NRO. 105 AREQUIPA - AREQUIPA - YANAHUARA', 'SEDE', true, false, now(), 'importacion-railway'),
    ('ALM-MAT', 'ALMACEN MATERIALES', 'MATERIALES',
     'Av. Materiales Nro. 2727, Urbanización Industrial, Cercado de Lima', 'CENTRAL', true, false, now(), 'importacion-railway'),
    ('ALM-MOLL', 'CENA MOLLENDO', 'CENTRO NEFROLOGICO AREQUIPA S.A.C.',
     'CALLE COMERCIO 912- PROVINCIA ISLAY', 'SEDE', true, false, now(), 'importacion-railway'),
    ('ALM-SANTA-AYA', 'SANTA ANA AYACUCHO', 'CENTRO DE DIALISIS SANTA ANA S.A.C',
     'JR LA CANTUTA 121 ANDRES AVELINO CACERES - AYACUCHO', 'SEDE', true, false, now(), 'importacion-railway')
on conflict (codigo) do nothing;

CREATE TEMP TABLE alcance_objetivo (username text, codigo text) ON COMMIT DROP;

DO $$
DECLARE
    cuenta_sede text;
BEGIN
    SELECT min(username) INTO cuenta_sede
      FROM sgai.usuario
     WHERE username IN ('almacenero.sede', 'almacenero.sjl')
    HAVING count(*) = 1;
    IF cuenta_sede IS NULL THEN
        RAISE EXCEPTION 'Debe existir una sola cuenta de almacenero de sede';
    END IF;

    INSERT INTO alcance_objetivo VALUES
        (cuenta_sede, 'ALM-CENA'),
        ('almacenero.central', 'ALM-LILAS'),
        ('enfermeria.sjl', 'ALM-CENA');
    INSERT INTO alcance_objetivo
    SELECT 'jefe.almacen', codigo FROM unnest(ARRAY[
        'ALM-CEDI','ALM-CENA','ALM-DIALI','ALM-LILAS','ALM-MAT','ALM-MOLL','ALM-SANTA-AYA'
    ]) AS codigo;

    IF EXISTS (
        SELECT 1 FROM alcance_objetivo o
        LEFT JOIN sgai.usuario u ON u.username = o.username
        LEFT JOIN sgai.almacen a ON a.codigo = o.codigo
        WHERE u.id IS NULL OR a.id IS NULL OR NOT a.activo OR a.archivado
    ) THEN
        RAISE EXCEPTION 'Faltan cuentas o almacenes operativos requeridos';
    END IF;
END $$;

INSERT INTO sgai.usuario_almacen (usuario_id, almacen_id)
SELECT u.id, a.id
FROM alcance_objetivo o
JOIN sgai.usuario u ON u.username = o.username
JOIN sgai.almacen a ON a.codigo = o.codigo
ON CONFLICT DO NOTHING;

DELETE FROM sgai.usuario_almacen ua
USING sgai.usuario u
WHERE u.id = ua.usuario_id
  AND u.username IN (SELECT username FROM alcance_objetivo)
  AND NOT EXISTS (
      SELECT 1 FROM alcance_objetivo o
      JOIN sgai.almacen a ON a.codigo = o.codigo
      WHERE o.username = u.username AND a.id = ua.almacen_id
  );

UPDATE sgai.almacen
SET archivado = true, activo = false, updated_at = now(), updated_by = 'catalogo-servidor'
WHERE codigo IN ('ALM-CEN','ALM-SJL','ALM-FRI','ALM-CUA-SI','ALM-CUA-SJL','ALM-FAR-SJL','ALM-REC')
  AND (activo OR NOT archivado);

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

