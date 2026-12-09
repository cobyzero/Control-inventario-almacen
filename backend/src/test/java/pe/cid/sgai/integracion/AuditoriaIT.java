package pe.cid.sgai.integracion;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import pe.cid.sgai.shared.audit.AuditoriaService;
import pe.cid.sgai.shared.audit.AuditoriaLogRepository;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class AuditoriaIT {
    @Autowired private AuditoriaService auditoria;
    @Autowired private AuditoriaLogRepository repository;
    @Autowired private PlatformTransactionManager transacciones;

    @Test
    void ambasFirmasConservanBitacoraAunqueNegocioRevierte() {
        String id = UUID.randomUUID().toString();
        try {
            assertThatThrownBy(() -> new TransactionTemplate(transacciones).executeWithoutResult(estado -> {
                auditoria.registrar("PRUEBA", "regresion", id, "firma abreviada");
                auditoria.registrar("PRUEBA", "regresion", id, "firma completa", false);
                throw new IllegalStateException("Reversion de negocio deliberada");
            })).isInstanceOf(IllegalStateException.class);
            var eventos = auditoria.historialDe("regresion", id);
            assertThat(eventos).hasSize(2);
            assertThat(eventos).extracting("exitoso").containsExactlyInAnyOrder(true, false);
        } finally {
            repository.deleteAll(auditoria.historialDe("regresion", id));
        }
    }
}
