alter table sgai.credencial_mfa drop constraint credencial_mfa_tipo_check;
alter table sgai.credencial_mfa add constraint credencial_mfa_tipo_check
    check (tipo in ('DESAFIO', 'NAVEGADOR', 'ALTA'));
