package pe.cid.sgai.seguridad.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import pe.cid.sgai.seguridad.domain.UsuarioMfa;

public interface UsuarioMfaRepository extends JpaRepository<UsuarioMfa, Long> {
    @Query("select m.versionSesion from UsuarioMfa m where m.usuarioId = :usuarioId")
    String versionDe(Long usuarioId);
}
