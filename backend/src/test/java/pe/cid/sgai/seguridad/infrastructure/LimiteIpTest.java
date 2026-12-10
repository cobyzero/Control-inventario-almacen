package pe.cid.sgai.seguridad.infrastructure;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import pe.cid.sgai.shared.audit.AuditoriaService;
import pe.cid.sgai.shared.config.PropiedadesSgai;
import java.util.concurrent.atomic.AtomicInteger;
import static org.assertj.core.api.Assertions.assertThat;

class LimiteIpTest {
    @Test
    void cambiarCabeceraNoEvadeLimiteNiFalsificaAuditoria() throws Exception {
        var props = new PropiedadesSgai(null, new PropiedadesSgai.Seguridad(5, 15, 15, 3, 2),
                null, null, null, null, null, null);
        var filtro = new FiltroLimiteIntentos(props);
        var aceptadas = new AtomicInteger();
        for (int intento = 0; intento < 3; intento++) {
            var request = new MockHttpServletRequest("POST", "/api/v1/auth/login");
            request.setRemoteAddr("192.0.2.10");
            request.addHeader("X-Forwarded-For", "198.51.100." + intento);
            var response = new MockHttpServletResponse();
            filtro.doFilter(request, response, (req, res) -> aceptadas.incrementAndGet());
            if (intento == 2) {
                assertThat(response.getStatus()).isEqualTo(429);
                assertThat(response.getHeader("Retry-After")).isEqualTo("60");
            }
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
            try { assertThat(AuditoriaService.ipActual()).isEqualTo("192.0.2.10"); }
            finally { RequestContextHolder.resetRequestAttributes(); }
        }
        assertThat(aceptadas).hasValue(2);
    }
}
