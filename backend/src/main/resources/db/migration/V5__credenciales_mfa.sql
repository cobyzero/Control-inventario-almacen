create table sgai.credencial_mfa (
    hash varchar(64) primary key,
    usuario_id bigint not null references sgai.usuario(id) on delete cascade,
    tipo varchar(12) not null check (tipo in ('DESAFIO', 'NAVEGADOR')),
    expira_en timestamp with time zone not null
);

create index ix_credencial_mfa_usuario on sgai.credencial_mfa (usuario_id, expira_en);
