package pe.cid.sgai.shared.web;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Sirve la SPA y la API desde el mismo origen en Render. */
@Controller
@Profile("render")
public class FrontendRender {
    private static final String MODULOS =
            "login|dashboard|perfil|inventario|despacho|compras|conteo|catalogo|almacenes|seguridad|alertas|reportes|auditoria|aplicaciones";
    private static final String RAIZ_MODULO = "/{modulo:" + MODULOS + "}";

    private final Resource plantilla;

    public FrontendRender(@Value("classpath:static/index.html") Resource plantilla) {
        this.plantilla = plantilla;
    }

    @GetMapping({"/", "/index.html", RAIZ_MODULO, RAIZ_MODULO + "/{*ruta}"})
    @ResponseBody
    public ResponseEntity<String> index(HttpServletRequest request,
            @PathVariable(required = false) String modulo,
            @PathVariable(required = false) String ruta) throws IOException {
        String html = plantilla.getContentAsString(StandardCharsets.UTF_8)
                .replace("<app-root", "<app-root ngCspNonce=\"" + NonceCsp.obtener(request) + "\"");
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).cacheControl(CacheControl.noStore()).body(html);
    }

    public static boolean rutaSpa(String ruta) {
        if ("/".equals(ruta)) {
            return true;
        }
        int siguiente = ruta.indexOf('/', 1);
        return (siguiente == -1 ? ruta.substring(1) : ruta.substring(1, siguiente)).matches(MODULOS);
    }

    public static boolean recurso(String ruta) {
        return ruta.startsWith("/assets/") || ruta.equals("/index.html")
                || ruta.equals("/favicon.ico") || ruta.matches("/[^/]+\\.(js|css|png|ico|woff2?)");
    }
}
