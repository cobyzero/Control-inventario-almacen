package pe.cid.sgai.seguridad.infrastructure;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import pe.cid.sgai.shared.config.PropiedadesSgai;
import pe.cid.sgai.shared.exception.CodigoError;
import pe.cid.sgai.shared.exception.NegocioException;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;

/** Prueba el contrato HTTP real sin llamar Cloudflare ni usar secretos reales. */
class CaptchaServiceTest {
    private HttpServer servidor;
    private CaptchaService servicio;
    private final MockEnvironment entorno = new MockEnvironment();
    private final AtomicInteger peticiones = new AtomicInteger();
    private int estado = 200;
    private String respuesta = "{\"success\":true,\"hostname\":\"almacen.example.test\"}";
    private String cuerpo;

    @BeforeEach
    void iniciar() throws Exception {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/siteverify", intercambio -> {
            peticiones.incrementAndGet();
            cuerpo = new String(intercambio.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            byte[] datos = respuesta.getBytes(StandardCharsets.UTF_8);
            intercambio.getResponseHeaders().set("Content-Type", "application/json");
            intercambio.sendResponseHeaders(estado, datos.length);
            try (var salida = intercambio.getResponseBody()) { salida.write(datos); }
        });
        servidor.start();
        servicio = crear(true, "sitio-prueba", "secreto-prueba");
    }

    @AfterEach
    void cerrar() { servidor.stop(0); }

    private CaptchaService crear(boolean habilitado, String sitio, String secreto) {
        var propiedades = new PropiedadesSgai(null, null,
                new PropiedadesSgai.Cors(List.of("https://almacen.example.test")),
                new PropiedadesSgai.Captcha(habilitado, sitio, secreto,
                        "http://127.0.0.1:" + servidor.getAddress().getPort() + "/siteverify"),
                null, null, null, null);
        return new CaptchaService(propiedades, entorno, new ObjectMapper());
    }

    private void rechazar(String token) {
        assertThatThrownBy(() -> servicio.verificar(token, "127.0.0.1"))
                .isInstanceOfSatisfying(NegocioException.class,
                        error -> assertThat(error.getCodigo()).isEqualTo(CodigoError.CAPTCHA_INVALIDO));
    }

    @Test
    void validaHostnameYEnviaTokenCodificado() {
        servicio.verificar("token+con&simbolos", "127.0.0.1");
        assertThat(cuerpo).contains("response=token%2Bcon%26simbolos", "secret=secreto-prueba", "remoteip=127.0.0.1");
    }

    @Test
    void rechazaAusentesYExcesivosSinConsultarProveedor() {
        rechazar(null);
        rechazar(" ");
        rechazar("x".repeat(2049));
        assertThat(peticiones).hasValue(0);
    }

    @Test
    void rechazaTokensExpiradosOReutilizados() {
        respuesta = "{\"success\":false,\"error-codes\":[\"timeout-or-duplicate\"]}";
        rechazar("expirado");
    }

    @Test
    void rechazaHostnameAjenoAunqueProveedorApruebe() {
        respuesta = "{\"success\":true,\"hostname\":\"ajeno.example.test\"}";
        rechazar("valido-otro-sitio");
    }

    @Test
    void rechazaRespuestaIncompletaOMalformada() {
        respuesta = "{\"success\":true}";
        rechazar("sin-host");
        respuesta = "no es json";
        rechazar("respuesta-invalida");
    }

    @Test
    void fallaCerradoAnteCaidaDelProveedor() {
        estado = 503;
        rechazar("proveedor-caido");
        servidor.stop(0);
        rechazar("conexion-rechazada");
    }

    @Test
    void produccionExigeCaptchaYClaves() {
        entorno.setActiveProfiles("prod");
        assertThatThrownBy(() -> crear(false, "", "").validarConfiguracionProduccion()).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> crear(true, "sitio", "").validarConfiguracionProduccion()).isInstanceOf(IllegalStateException.class);
        assertThatCode(servicio::validarConfiguracionProduccion).doesNotThrowAnyException();
    }

    @Test
    void clavesPublicasDePruebaSoloEnDesarrolloLoopback() {
        servicio = crear(true, "1x00000000000000000000AA", "1x0000000000000000000000000000000AA");
        entorno.setActiveProfiles("dev");
        entorno.setProperty("server.address", "0.0.0.0");
        assertThatThrownBy(servicio::validarConfiguracionProduccion).isInstanceOf(IllegalStateException.class);
        entorno.setProperty("server.address", "127.0.0.1");
        assertThatCode(servicio::validarConfiguracionProduccion).doesNotThrowAnyException();
        entorno.setActiveProfiles("dev", "prod");
        assertThatThrownBy(servicio::validarConfiguracionProduccion).isInstanceOf(IllegalStateException.class);
    }
}
