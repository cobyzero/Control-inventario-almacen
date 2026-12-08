alter table sgai.almacen add column archivado boolean not null default false;

alter table sgai.almacen add constraint ck_almacen_archivado_inactivo
    check (not archivado or not activo);
