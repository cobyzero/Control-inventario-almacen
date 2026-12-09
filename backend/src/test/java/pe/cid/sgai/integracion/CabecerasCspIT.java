package pe.cid.sgai.integracion;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import pe.cid.sgai.seguridad.infrastructure.CuentasInicialesRender;

import java.util.regex.Pattern;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"sgai.captcha.enabled=false", "sgai.cors.origenes=https://almacen.example.test",
        "sgai.jwt.secret=dGVzdC1zZWNyZXQtc2dhaS1jaWQtY29uLWxvbmdpdHVkLXN1ZmljaWVudGUtcGFyYS1oczUxMi1lbi1wcnVlYmFzLTEyMzQ1Njc4"})
@AutoConfigureMockMvc
@ActiveProfiles({"render", "test"})
class CabecerasCspIT {
    @Autowired private MockMvc mvc;
    @MockitoBean private CuentasInicialesRender cuentasIniciales;

    @Test
    void htmlYCabeceraCompartenNonceUnicoSinCache() throws Exception {
        String anterior = null;
        for (String ruta : new String[]{"/login", "/index.html", "/perfil", "/"}) {
            var respuesta = mvc.perform(get(ruta).secure(true)).andExpect(status().isOk())
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(header().exists("Strict-Transport-Security"))
                    .andReturn().getResponse();
            var coincidencia = Pattern.compile("ngCspNonce=\"([^\"]+)\"").matcher(respuesta.getContentAsString());
            assertThat(coincidencia.find()).isTrue();
            String nonce = coincidencia.group(1);
            assertThat(nonce).isNotEqualTo(anterior).hasSize(44);
            assertThat(respuesta.getHeader("Content-Security-Policy"))
                    .contains("'nonce-" + nonce + "'").doesNotContain("unsafe-inline", "unsafe-eval");
            anterior = nonce;
        }
    }

    @Test
    void apiConservaPoliticaRestrictivaYNoPermiteAnonimos() throws Exception {
        mvc.perform(get("/api/v1/almacenes")).andExpect(status().isUnauthorized())
                .andExpect(header().string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'; base-uri 'none'"));
    }
}
