package pe.cid.sgai.seguridad.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "usuario_mfa")
@Getter
@Setter
@NoArgsConstructor
public class UsuarioMfa {
    @Id
    private Long usuarioId;

    @Column(nullable = false, length = 128)
    private String secretoCifrado;

    @Column(nullable = false)
    private Instant venceEn;

    @Column(length = 36)
    private String versionSesion;

    private Long ultimoPaso;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 6)
    private AlgoritmoTotp algoritmo = AlgoritmoTotp.SHA1;

    public UsuarioMfa(Long usuarioId) {
        this.usuarioId = usuarioId;
    }
}
