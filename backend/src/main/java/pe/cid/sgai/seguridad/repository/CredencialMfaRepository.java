package pe.cid.sgai.seguridad.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import pe.cid.sgai.seguridad.domain.CredencialMfa;

import java.time.Instant;
import java.util.Optional;

public interface CredencialMfaRepository extends JpaRepository<CredencialMfa, String> {
    Optional<CredencialMfa> findByHashAndTipoAndExpiraEnAfter(String hash, CredencialMfa.Tipo tipo, Instant ahora);

    void deleteByUsuarioIdAndTipo(Long usuarioId, CredencialMfa.Tipo tipo);

    @Modifying
    @Query("delete from CredencialMfa c where c.usuarioId = :usuarioId")
    void revocarDe(Long usuarioId);

    @Modifying
    @Query("delete from CredencialMfa c where c.usuarioId = :usuarioId and c.expiraEn <= :ahora")
    void limpiarExpiradas(Long usuarioId, Instant ahora);
}
