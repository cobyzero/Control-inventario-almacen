package pe.cid.sgai.seguridad.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import pe.cid.sgai.shared.web.ApiRutas;

import java.net.URI;

@RestController
public class AplicacionesController {
    private final String sonar;
    private final String qallpameet;

    public AplicacionesController(@Value("${SGAI_SONAR_WEB_URL:http://localhost:9000}") String sonar,
                                   @Value("${SGAI_QALLPAMEET_URL:}") String qallpameet) {
        this.sonar = enlace(sonar);
        this.qallpameet = enlace(qallpameet);
    }

    @GetMapping(ApiRutas.V1 + "/aplicaciones")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Enlaces> consultar() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Enlaces(sonar, qallpameet));
    }

    private static String enlace(String valor) {
        try {
            URI uri = URI.create(valor.strip());
            String host = uri.getHost();
            boolean local = "localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host)
                    || "[::1]".equals(host);
            if (host != null && uri.getUserInfo() == null
                    && ("https".equalsIgnoreCase(uri.getScheme())
                    || local && "http".equalsIgnoreCase(uri.getScheme()))) {
                return uri.toASCIIString();
            }
        } catch (IllegalArgumentException ignorado) {
            // Una URL inválida deja la tarjeta sin enlace.
        }
        return null;
    }

    public record Enlaces(String sonar, String qallpameet) {}
}
