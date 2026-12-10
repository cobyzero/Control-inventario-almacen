package pe.cid.sgai.seguridad.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pe.cid.sgai.seguridad.domain.Usuario;

import java.util.Optional;

public interface UsuarioRepository extends JpaRepository<Usuario, Long> {

    @Query(value = "select id from sgai.usuario where id = :id for update", nativeQuery = true)
    Optional<Long> bloquearParaAutenticacion(Long id);

    @Query(value = """
            select id from sgai.usuario
            where lower(username) = lower(:identificador) or lower(email) = lower(:identificador)
            for update
            """, nativeQuery = true)
    Optional<Long> bloquearPorIdentificador(String identificador);

    Optional<Usuario> findByUsernameIgnoreCase(String username);

    Optional<Usuario> findByEmailIgnoreCase(String email);

    @Query("""
            select u from Usuario u
            where lower(u.username) = lower(:identificador)
               or lower(u.email) = lower(:identificador)
            """)
    Optional<Usuario> buscarPorUsernameOEmail(@Param("identificador") String identificador);

    boolean existsByUsernameIgnoreCase(String username);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByUsernameIgnoreCaseAndIdNot(String username, Long id);

    boolean existsByEmailIgnoreCaseAndIdNot(String email, Long id);

    @Query("""
            select distinct u from Usuario u left join u.roles r
            where (:texto is null
                   or lower(u.username) like lower(concat('%', cast(:texto as string), '%'))
                   or lower(u.nombres) like lower(concat('%', cast(:texto as string), '%'))
                   or lower(u.apellidos) like lower(concat('%', cast(:texto as string), '%'))
                   or lower(u.email) like lower(concat('%', cast(:texto as string), '%')))
              and (:rolId is null or r.id = :rolId)
              and (:activo is null or u.activo = :activo)
              and (:mfaActivo is null or :mfaActivo = case when exists (
                    select 1 from UsuarioMfa m where m.usuarioId = u.id and m.ultimoPaso is not null
                  ) then true else false end)
            """)
    Page<Usuario> buscar(@Param("texto") String texto,
                         @Param("rolId") Long rolId,
                         @Param("activo") Boolean activo,
                         @Param("mfaActivo") Boolean mfaActivo,
                         Pageable pageable);

    @Query("select count(u) from Usuario u join u.roles r where r.id = :rolId")
    long contarPorRol(@Param("rolId") Long rolId);
}
