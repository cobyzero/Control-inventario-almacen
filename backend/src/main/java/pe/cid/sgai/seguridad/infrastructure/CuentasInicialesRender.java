package pe.cid.sgai.seguridad.infrastructure;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Sustituye las credenciales de muestra antes de que la instancia esté lista. */
@Component
@Profile("render")
public class CuentasInicialesRender implements ApplicationRunner {
    private static final String HASH_ADMIN_SEMILLA =
            "$2a$12$Pu0uKWNwZJIcht/Ff/auXukT6lqc1RQmK3GCs88B9ONmlOgpyP7z2";
    private static final String HASH_ALMACEN_SEMILLA =
            "$2a$12$XJ6LBBT4cmlPlswM/6RHMe01zegIp7jrrQ9opPaRFn9sp4jZ/jnLC";
    private static final String HASH_OPERADOR_SEMILLA =
            "$2a$12$WhOtSt4spjytXrXLeixOHOKaUbZQtL/0KWFg2rX6Bjoh/wpqIc1J.";

    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final String password;

    public CuentasInicialesRender(JdbcTemplate jdbc, PasswordEncoder encoder,
                                  @Value("${SGAI_RENDER_ADMIN_PASSWORD}") String password) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!password.matches("[A-Za-z0-9+/]{43}=")) {
            throw new IllegalStateException("SGAI_RENDER_ADMIN_PASSWORD debe ser un valor aleatorio Base64 de 32 bytes");
        }
        jdbc.update("""
                update sgai.usuario set activo = false
                where created_by = 'migracion' and password_hash in (?, ?) and activo = true
                """, HASH_ALMACEN_SEMILLA, HASH_OPERADOR_SEMILLA);
        Boolean requiereAlta = jdbc.queryForObject("""
                select exists (select 1 from sgai.usuario where username = 'admin' and password_hash = ?)
                """, Boolean.class, HASH_ADMIN_SEMILLA);
        if (!Boolean.TRUE.equals(requiereAlta)) {
            return;
        }
        String hash = encoder.encode(password);
        int actualizado = jdbc.update("""
                update sgai.usuario set password_hash = ?, debe_cambiar_password = true
                where username = 'admin' and password_hash = ?
                """, hash, HASH_ADMIN_SEMILLA);
        if (actualizado == 1) {
            jdbc.update("""
                    insert into sgai.password_historico (usuario_id, password_hash, fecha)
                    select id, password_hash, now() from sgai.usuario where username = 'admin'
                    """);
        }
    }
}
