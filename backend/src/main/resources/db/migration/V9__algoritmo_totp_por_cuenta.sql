alter table sgai.usuario_mfa add column algoritmo varchar(6) not null default 'SHA1'
    check (algoritmo in ('SHA1', 'SHA256'));
