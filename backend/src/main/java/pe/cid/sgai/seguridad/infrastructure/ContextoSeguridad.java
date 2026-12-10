package pe.cid.sgai.seguridad.infrastructure;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import pe.cid.sgai.shared.exception.CodigoError;
import pe.cid.sgai.shared.exception.NegocioException;

import java.util.Optional;
import java.util.Set;

/** Acceso tipado al usuario autenticado. */
public final class ContextoSeguridad {

    private ContextoSeguridad() {
    }

    public static Optional<UsuarioAutenticado> usuarioActual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof UsuarioAutenticado usuario) {
            return Optional.of(usuario);
        }
        return Optional.empty();
    }

    public static UsuarioAutenticado requerido() {
        return usuarioActual().orElseThrow(() -> new NegocioException(CodigoError.CREDENCIALES_INVALIDAS,
                "No hay una sesion activa"));
    }

    public static Long idUsuarioActual() {
        return requerido().id();
    }

    public static String username() {
        return usuarioActual().map(UsuarioAutenticado::username).orElse("sistema");
    }

    public static Set<Long> almacenesPermitidos() {
        return requerido().almacenIds();
    }

    /**
     * Resuelve el filtro obligatorio de almacen para consultas multi-tenant.
     * Los roles con vision global pueden omitirlo. Para el resto, se valida el
     * almacen solicitado; si solo tiene uno asignado se aplica automaticamente.
     * Si tiene varios, debe seleccionar uno: nunca se interpreta null como acceso global.
     */
    public static Long resolverAlmacen(Long almacenSolicitado) {
        UsuarioAutenticado usuario = requerido();
        if (usuario.tieneVisionGlobal()) {
            return almacenSolicitado;
        }
        if (almacenSolicitado != null) {
            verificarAlmacen(almacenSolicitado);
            return almacenSolicitado;
        }
        Set<Long> asignados = usuario.almacenIds();
        if (asignados == null || asignados.isEmpty()) {
            throw new NegocioException(CodigoError.ALMACEN_NO_AUTORIZADO,
                    "El usuario no tiene almacenes asignados");
        }
        if (asignados.size() == 1) {
            return asignados.iterator().next();
        }
        throw new NegocioException(CodigoError.VALIDACION,
                "Seleccione un almacen para consultar la informacion");
    }

    /** Permite consultar un documento si el usuario tiene alcance sobre al menos uno de sus almacenes. */
    public static void verificarAlcanceEnUnoDe(Long... almacenIds) {
        UsuarioAutenticado usuario = requerido();
        if (usuario.tieneVisionGlobal()) {
            return;
        }
        if (almacenIds != null) {
            for (Long id : almacenIds) {
                if (id != null && usuario.almacenIds().contains(id)) {
                    return;
                }
            }
        }
        throw new NegocioException(CodigoError.ALMACEN_NO_AUTORIZADO,
                "No tiene acceso al documento desde los almacenes asignados");
    }

    /** Verifica el alcance por almacen (HU-14). */
    public static void verificarAlmacen(Long almacenId) {
        UsuarioAutenticado usuario = requerido();
        if (!usuario.puedeOperarAlmacen(almacenId)) {
            throw new NegocioException(CodigoError.ALMACEN_NO_AUTORIZADO,
                    "No tiene asignado el almacen solicitado").con("almacenId", almacenId);
        }
    }
}
