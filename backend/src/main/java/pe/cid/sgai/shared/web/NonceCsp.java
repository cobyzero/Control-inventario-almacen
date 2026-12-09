package pe.cid.sgai.shared.web;

import jakarta.servlet.http.HttpServletRequest;
import java.security.SecureRandom;
import java.util.Base64;

/** Un valor impredecible por respuesta, compartido entre HTML y cabecera CSP. */
public final class NonceCsp {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String ATRIBUTO = NonceCsp.class.getName();

    private NonceCsp() { }

    public static String obtener(HttpServletRequest request) {
        String nonce = (String) request.getAttribute(ATRIBUTO);
        if (nonce == null) {
            byte[] bytes = new byte[32];
            RANDOM.nextBytes(bytes);
            nonce = Base64.getEncoder().encodeToString(bytes);
            request.setAttribute(ATRIBUTO, nonce);
        }
        return nonce;
    }
}
