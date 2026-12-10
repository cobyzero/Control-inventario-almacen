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
