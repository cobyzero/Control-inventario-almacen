package pe.cid.sgai.seguridad.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record VerificarMfaRequest(
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}") String desafioMfa,
        @NotBlank @Pattern(regexp = "[0-9]{6}") String codigo,
        boolean recordarNavegador
) {}
