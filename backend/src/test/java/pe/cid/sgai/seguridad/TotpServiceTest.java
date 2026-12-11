package pe.cid.sgai.seguridad;

import org.junit.jupiter.api.Test;
import pe.cid.sgai.seguridad.infrastructure.TotpService;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TotpServiceTest {
    private static final byte[] SECRETO = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);
    private final TotpService totp = new TotpService(Base64.getEncoder().encodeToString(new byte[32]));

    @Test
    void validaVectorSha256YRechazaReusoOVencimiento() {
        byte[] secreto = "12345678901234567890123456789012".getBytes(StandardCharsets.US_ASCII);
        Instant ahora = Instant.ofEpochSecond(59);
        assertThat(totp.pasoValido(secreto, "119246", ahora, null)).isEqualTo(1L);
        assertThat(totp.pasoValido(secreto, "119246", ahora, 1L)).isNull();
        assertThat(totp.pasoValido(secreto, "119246", ahora.plusSeconds(60), null)).isNull();
        assertThat(totp.codificarBase32(SECRETO)).isEqualTo("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
    }

    @Test
    void cifraConNonceAleatorioYVinculaSecretoALaCuenta() {
        String cifrado = totp.cifrar(SECRETO, 1L);
        assertThat(totp.cifrar(SECRETO, 1L)).isNotEqualTo(cifrado);
        assertThat(totp.descifrar(cifrado, 1L)).isEqualTo(SECRETO);
        assertThatThrownBy(() -> totp.descifrar(cifrado, 2L)).isInstanceOf(IllegalStateException.class);
    }
}
