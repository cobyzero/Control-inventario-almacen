package pe.cid.sgai.almacen.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import pe.cid.sgai.almacen.domain.Almacen;
import pe.cid.sgai.almacen.domain.TipoAlmacen;

import java.util.List;
import java.util.Optional;

public interface AlmacenRepository extends JpaRepository<Almacen, Long> {

    Optional<Almacen> findByCodigoIgnoreCase(String codigo);

    boolean existsByCodigoIgnoreCase(String codigo);

    boolean existsByCodigoIgnoreCaseAndIdNot(String codigo, Long id);

    List<Almacen> findAllByActivoTrueOrderByNombreAsc();

    Page<Almacen> findAllByArchivadoFalse(Pageable pageable);

    org.springframework.data.domain.Page<Almacen> findAllByIdInAndActivoTrue(
            java.util.Collection<Long> ids, org.springframework.data.domain.Pageable pageable);

    List<Almacen> findAllByTipoAlmacenAndActivoTrue(TipoAlmacen tipoAlmacen);

    Optional<Almacen> findFirstByTipoAlmacenAndSedeIgnoreCaseAndActivoTrue(TipoAlmacen tipo, String sede);
}
