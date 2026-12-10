package pe.cid.sgai.seguridad;

import org.junit.jupiter.api.Test;
import pe.cid.sgai.seguridad.domain.AlgoritmoTotp;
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
    void aceptaVectorRfc6238YRechazaReutilizacion() {
        Instant ahora = Instant.ofEpochSecond(59);
        // El vector SHA-1 de ocho digitos es 94287082; a seis digitos, 287082.
        assertThat(totp.pasoValido(SECRETO, "287082", ahora, null, AlgoritmoTotp.SHA1)).isEqualTo(1L);
        assertThat(totp.pasoValido(SECRETO, "287082", ahora, 1L, AlgoritmoTotp.SHA1)).isNull();
        assertThat(totp.pasoValido(SECRETO, "287082", ahora.plusSeconds(60), null, AlgoritmoTotp.SHA1)).isNull();
        assertThat(totp.codificarBase32(SECRETO)).isEqualTo("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
    }

    @Test
    void validaVectorSha256SinAceptarSha1ParaLaMismaCuenta() {
        byte[] secreto = "12345678901234567890123456789012".getBytes(StandardCharsets.US_ASCII);
        Instant ahora = Instant.ofEpochSecond(59);
        assertThat(totp.pasoValido(secreto, "119246", ahora, null, AlgoritmoTotp.SHA256)).isEqualTo(1L);
        assertThat(totp.pasoValido(secreto, "119246", ahora, 1L, AlgoritmoTotp.SHA256)).isNull();
        assertThat(totp.pasoValido(secreto, "119246", ahora, null, AlgoritmoTotp.SHA1)).isNull();
    }

    @Test
    void cifraConNonceAleatorioYVinculaSecretoALaCuenta() {
        String cifrado = totp.cifrar(SECRETO, 1L);
        assertThat(totp.cifrar(SECRETO, 1L)).isNotEqualTo(cifrado);
        assertThat(totp.descifrar(cifrado, 1L)).isEqualTo(SECRETO);
        assertThatThrownBy(() -> totp.descifrar(cifrado, 2L)).isInstanceOf(IllegalStateException.class);
    }
}
