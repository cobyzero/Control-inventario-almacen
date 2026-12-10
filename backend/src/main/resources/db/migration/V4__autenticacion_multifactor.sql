create table sgai.usuario_mfa (
    usuario_id bigint primary key references sgai.usuario(id) on delete cascade,
    secreto_cifrado varchar(128) not null,
    vence_en timestamp with time zone not null,
    version_sesion varchar(36),
    ultimo_paso bigint
);

alter table sgai.refresh_token add column version_mfa varchar(36);
