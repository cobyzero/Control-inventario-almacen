package pe.cid.sgai.seguridad.infrastructure;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;

/** RFC 6238: SHA-1, seis digitos y pasos de 30 segundos. */
@Service
public class TotpService {
    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final int NONCE_BYTES = 12;
    private final SecureRandom random = new SecureRandom();
    private final SecretKeySpec clave;

    public TotpService(@Value("${SGAI_MFA_KEY:}") String claveBase64) {
        clave = claveBase64.isBlank() ? null : leerClave(claveBase64);
    }

    private static SecretKeySpec leerClave(String valor) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(valor);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("SGAI_MFA_KEY debe contener 32 bytes en Base64");
        }
        if (bytes.length != 32) {
            throw new IllegalArgumentException("SGAI_MFA_KEY debe contener 32 bytes en Base64");
        }
        return new SecretKeySpec(bytes, "AES");
    }

    public boolean disponible() {
        return clave != null;
    }

    public byte[] generarSecreto() {
        return random.generateSeed(20);
    }

    public String codificarBase32(byte[] secreto) {
        StringBuilder salida = new StringBuilder();
        int acumulado = 0;
        int bits = 0;
        for (byte valor : secreto) {
            acumulado = (acumulado << 8) | Byte.toUnsignedInt(valor);
            bits += 8;
            while (bits >= 5) {
                bits -= 5;
                salida.append(BASE32.charAt((acumulado >> bits) & 31));
            }
        }
        if (bits > 0) {
            salida.append(BASE32.charAt((acumulado << (5 - bits)) & 31));
        }
        return salida.toString();
    }

    public String cifrar(byte[] secreto, long usuarioId) {
        byte[] nonce = random.generateSeed(NONCE_BYTES);
        byte[] cifrado = procesar(Cipher.ENCRYPT_MODE, nonce, secreto, usuarioId);
        return Base64.getEncoder().encodeToString(ByteBuffer.allocate(nonce.length + cifrado.length)
                .put(nonce).put(cifrado).array());
    }

    public byte[] descifrar(String secreto, long usuarioId) {
        ByteBuffer datos = ByteBuffer.wrap(Base64.getDecoder().decode(secreto));
        byte[] nonce = new byte[NONCE_BYTES];
        datos.get(nonce);
        byte[] cifrado = new byte[datos.remaining()];
        datos.get(cifrado);
        return procesar(Cipher.DECRYPT_MODE, nonce, cifrado, usuarioId);
    }

    private byte[] procesar(int modo, byte[] nonce, byte[] datos, long usuarioId) {
        if (!disponible()) {
            throw new IllegalStateException("SGAI_MFA_KEY no configurada");
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(modo, clave, new GCMParameterSpec(128, nonce));
            cipher.updateAAD(ByteBuffer.allocate(Long.BYTES).putLong(usuarioId).array());
            return cipher.doFinal(datos);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("No se pudo procesar el secreto MFA", ex);
        }
    }

    public Long pasoValido(byte[] secreto, String codigo, Instant ahora, Long ultimoPaso) {
        if (codigo == null || !codigo.matches("[0-9]{6}")) {
            return null;
        }
        long actual = ahora.getEpochSecond() / 30;
        byte[] presentado = codigo.getBytes(StandardCharsets.US_ASCII);
        for (long paso = actual + 1; paso >= actual - 1; paso--) {
            if ((ultimoPaso == null || paso > ultimoPaso)
                    && MessageDigest.isEqual(presentado, codigo(secreto, paso))) {
                return paso;
            }
        }
        return null;
    }

    private byte[] codigo(byte[] secreto, long paso) {
        try {
            // HMAC-SHA1 es el algoritmo TOTP interoperable de RFC 6238, no un hash de contrasena.
            // Las contrasenas usan BCrypt y los secretos TOTP se almacenan con AES-GCM.
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secreto, "HmacSHA1"));
            byte[] hash = mac.doFinal(ByteBuffer.allocate(Long.BYTES).putLong(paso).array());
            int offset = hash[hash.length - 1] & 15;
            int numero = ByteBuffer.wrap(hash).getInt(offset) & Integer.MAX_VALUE;
            return String.format(Locale.ROOT, "%06d", numero % 1_000_000)
                    .getBytes(StandardCharsets.US_ASCII);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("TOTP no disponible", ex);
        }
    }
}
