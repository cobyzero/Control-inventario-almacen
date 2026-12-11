-- Ejecutar solo después de que las cuentas existentes se hayan reinscrito en V9.
lock table sgai.usuario_mfa in access exclusive mode;

do $$
begin
    if exists (
        select 1 from sgai.usuario_mfa
        where algoritmo = 'SHA1'
          and (ultimo_paso is not null or vence_en > clock_timestamp())
    ) then
        raise exception 'Retiro de SHA-1 bloqueado: hay cuentas inscritas o altas pendientes con SHA-1';
    end if;
end
$$;

update sgai.usuario_mfa
set algoritmo = 'SHA256', secreto_cifrado = ''
where algoritmo = 'SHA1';

alter table sgai.usuario_mfa
    drop constraint usuario_mfa_algoritmo_check,
    alter column algoritmo set default 'SHA256',
    add constraint usuario_mfa_algoritmo_check check (algoritmo = 'SHA256');
