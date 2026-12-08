package pe.cid.sgai.shared.web;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** Sirve la SPA y la API desde el mismo origen en Render. */
@Controller
@Profile("render")
public class FrontendRender {
    private static final String MODULOS =
            "login|dashboard|perfil|inventario|despacho|compras|conteo|catalogo|almacenes|seguridad|alertas|reportes|auditoria";
    private static final String RAIZ_MODULO = "/{modulo:" + MODULOS + "}";

    @GetMapping({"/", RAIZ_MODULO, RAIZ_MODULO + "/{*ruta}"})
    public String index() {
        return "forward:/index.html";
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
