-- Retira del catálogo operativo los almacenes iniciales de esta instalación.
update sgai.almacen
   set archivado = true, activo = false, updated_at = now(), updated_by = 'catalogo-railway'
 where codigo in ('ALM-CEN', 'ALM-SJL', 'ALM-FRI', 'ALM-CUA-SI', 'ALM-CUA-SJL', 'ALM-FAR-SJL', 'ALM-REC')
   and not archivado;
