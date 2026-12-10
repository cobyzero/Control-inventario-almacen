package pe.cid.sgai.seguridad;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import pe.cid.sgai.seguridad.infrastructure.ContextoSeguridad;
import pe.cid.sgai.seguridad.infrastructure.UsuarioAutenticado;
import pe.cid.sgai.shared.exception.CodigoError;
import pe.cid.sgai.shared.exception.NegocioException;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContextoSeguridadTest {

    @AfterEach
    void limpiarContexto() {
        SecurityContextHolder.clearContext();
    }

    private void autenticar(Set<String> roles, Set<Long> almacenes) {
        UsuarioAutenticado principal = new UsuarioAutenticado(7L, "usuario.prueba", "Usuario Prueba",
                roles, Set.of("inventario:stock:leer"), almacenes, false);
        var autenticacion = UsernamePasswordAuthenticationToken.authenticated(
                principal, null, List.of());
        SecurityContextHolder.getContext().setAuthentication(autenticacion);
    }

    @Test
    @DisplayName("un usuario con un solo almacen obtiene el filtro automaticamente")
    void resuelveAlmacenUnico() {
        autenticar(Set.of("ALMACENERO"), Set.of(12L));

        assertThat(ContextoSeguridad.resolverAlmacen(null)).isEqualTo(12L);
    }

    @Test
    @DisplayName("un usuario con varios almacenes debe seleccionar uno")
    void exigeSeleccionCuandoTieneVariosAlmacenes() {
        autenticar(Set.of("ALMACENERO"), Set.of(12L, 13L));

        assertThatThrownBy(() -> ContextoSeguridad.resolverAlmacen(null))
                .isInstanceOfSatisfying(NegocioException.class,
                        ex -> assertThat(ex.getCodigo()).isEqualTo(CodigoError.VALIDACION));
    }

    @Test
    @DisplayName("no permite consultar un almacen ajeno aunque se envie su identificador")
    void rechazaAlmacenAjeno() {
        autenticar(Set.of("ALMACENERO"), Set.of(12L));

        assertThatThrownBy(() -> ContextoSeguridad.resolverAlmacen(99L))
                .isInstanceOfSatisfying(NegocioException.class,
                        ex -> assertThat(ex.getCodigo()).isEqualTo(CodigoError.ALMACEN_NO_AUTORIZADO));
    }

    @Test
    @DisplayName("los roles globales pueden omitir el filtro")
    void permiteVistaGlobal() {
        autenticar(Set.of("AUDITOR"), Set.of());

        assertThat(ContextoSeguridad.resolverAlmacen(null)).isNull();
    }
}
