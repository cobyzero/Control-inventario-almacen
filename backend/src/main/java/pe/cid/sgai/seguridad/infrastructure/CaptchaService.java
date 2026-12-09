package pe.cid.sgai.seguridad.infrastructure;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;
import pe.cid.sgai.shared.config.PropiedadesSgai;
import pe.cid.sgai.shared.exception.CodigoError;
import pe.cid.sgai.shared.exception.NegocioException;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

/** Verificacion server-side de Cloudflare Turnstile. El token del navegador nunca se considera confiable. */
@Slf4j
@Service
@RequiredArgsConstructor
public class CaptchaService {

    private static final String CLAVE_PRUEBA = "1x0000000000000000000000000000000AA";
    private static final String SITEKEY_PRUEBA = "1x00000000000000000000AA";

    private final PropiedadesSgai propiedades;
    private final Environment environment;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    @PostConstruct
    void validarConfiguracionProduccion() {
        boolean produccion = List.of(environment.getActiveProfiles()).contains("prod");
        if (propiedades.captcha().enabled() && CLAVE_PRUEBA.equals(propiedades.captcha().secretKey())
                && !modoPruebaLocal()) {
            throw new IllegalStateException("La clave Turnstile de prueba requiere perfil dev y servidor en 127.0.0.1");
        }
        if (produccion && (!propiedades.captcha().enabled()
                || propiedades.captcha().siteKey() == null || propiedades.captcha().siteKey().isBlank()
                || propiedades.captcha().secretKey() == null || propiedades.captcha().secretKey().isBlank())) {
            throw new IllegalStateException("En produccion configure SGAI_CAPTCHA_ENABLED=true, "
                    + "SGAI_CAPTCHA_SITE_KEY y SGAI_CAPTCHA_SECRET_KEY");
        }
    }

    public boolean habilitado() {
        return propiedades.captcha().enabled();
    }

    public String siteKey() {
        return habilitado() ? propiedades.captcha().siteKey() : null;
    }

    public void verificar(String token, String ip) {
        if (!habilitado()) {
            return;
        }
        if (token == null || token.isBlank() || token.length() > 2048) {
            throw new NegocioException(CodigoError.CAPTCHA_INVALIDO);
        }
        try {
            String body = "secret=" + codificar(propiedades.captcha().secretKey())
                    + "&response=" + codificar(token)
                    + (ip == null || ip.isBlank() ? "" : "&remoteip=" + codificar(ip));
            HttpRequest request = HttpRequest.newBuilder(URI.create(propiedades.captcha().verifyUrl()))
                    .timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> response = httpClient.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                throw new IllegalStateException("Turnstile devolvio HTTP " + response.statusCode());
            }
            JsonNode json = objectMapper.readTree(response.body());
            if (!json.path("success").asBoolean(false)) {
                log.warn("Turnstile rechazo el desafio. Codigos: {}", json.path("error-codes"));
                throw new NegocioException(CodigoError.CAPTCHA_INVALIDO);
            }
            String hostname = json.path("hostname").asText("");
            if (!hostnamePermitido(hostname) && !(modoPruebaLocal() && "example.com".equals(hostname))) {
                log.warn("Turnstile valido con hostname no autorizado: {}", hostname);
                throw new NegocioException(CodigoError.CAPTCHA_INVALIDO);
            }
        } catch (NegocioException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new NegocioException(CodigoError.CAPTCHA_INVALIDO,
                    "La validacion del CAPTCHA fue interrumpida. Intente nuevamente.");
        } catch (Exception ex) {
            log.warn("No fue posible validar Turnstile: {}", ex.getClass().getSimpleName());
            throw new NegocioException(CodigoError.CAPTCHA_INVALIDO,
                    "No se pudo validar el CAPTCHA. Intente nuevamente.");
        }
    }

    private boolean modoPruebaLocal() {
        return environment.acceptsProfiles(Profiles.of("dev & !prod"))
                && "127.0.0.1".equals(environment.getProperty("server.address"))
                && SITEKEY_PRUEBA.equals(propiedades.captcha().siteKey())
                && CLAVE_PRUEBA.equals(propiedades.captcha().secretKey());
    }

    /** El hostname del token debe coincidir con un origen CORS autorizado. */
    private boolean hostnamePermitido(String hostname) {
        return propiedades.cors().origenes() != null
                && propiedades.cors().origenes().stream()
                .map(origen -> {
                    try {
                        return URI.create(origen).getHost();
                    } catch (IllegalArgumentException ex) {
                        return null;
                    }
                })
                .filter(host -> host != null && !host.isBlank())
                .anyMatch(host -> host.equalsIgnoreCase(hostname));
    }

    private String codificar(String valor) {
        return URLEncoder.encode(valor, StandardCharsets.UTF_8);
    }
}
