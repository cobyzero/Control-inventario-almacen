package pe.cid.sgai.seguridad.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.http.ResponseCookie;
import org.springframework.http.HttpHeaders;
import org.springframework.web.util.WebUtils;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.http.CacheControl;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pe.cid.sgai.seguridad.application.AuthService;
import pe.cid.sgai.seguridad.application.dto.LoginRequest;
import pe.cid.sgai.seguridad.application.dto.CaptchaConfigResponse;
import pe.cid.sgai.seguridad.application.dto.RefreshRequest;
import pe.cid.sgai.seguridad.application.dto.TokenResponse;
import pe.cid.sgai.seguridad.application.dto.VerificarMfaRequest;
import pe.cid.sgai.shared.web.ApiRutas;

@Tag(name = "Autenticacion", description = "Inicio de sesion, renovacion y cierre de sesion")
@RestController
@RequestMapping(ApiRutas.AUTH)
@RequiredArgsConstructor
public class AuthController {

    private static final String COOKIE_MFA = "sgai_mfa_navegador";
    private final AuthService authService;
    private final Environment environment;

    @SecurityRequirements
    @GetMapping("/csrf")
    public ResponseEntity<TokenCsrf> csrf(CsrfToken token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new TokenCsrf(token.getHeaderName(), token.getToken()));
    }

    private record TokenCsrf(String cabecera, String token) {}

    @SecurityRequirements
    @GetMapping("/captcha-config")
    public ResponseEntity<CaptchaConfigResponse> configuracionCaptcha() {
        return ResponseEntity.ok(authService.configuracionCaptcha());
    }

    @SecurityRequirements
    @Operation(summary = "Inicia sesion y entrega access y refresh token")
    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest request,
                                    HttpServletRequest servletRequest) {
        var resultado = authService.login(request, usuarioId -> {
            var cookie = WebUtils.getCookie(servletRequest, COOKIE_MFA + "_" + usuarioId);
            if (cookie == null) cookie = WebUtils.getCookie(servletRequest, COOKIE_MFA);
            return cookie == null ? null : cookie.getValue();
        });
        return resultado.desafioMfa() == null
                ? ResponseEntity.ok(resultado.tokens())
                : ResponseEntity.accepted().body(new DesafioMfa(resultado.desafioMfa()));
    }

    @SecurityRequirements
    @PostMapping("/login/mfa")
    public ResponseEntity<TokenResponse> verificarMfa(@Valid @RequestBody VerificarMfaRequest request,
                                                      HttpServletRequest servletRequest) {
        var resultado = authService.verificarMfa(request);
        var respuesta = ResponseEntity.ok();
        if (resultado.navegador() != null) {
            ResponseCookie cookie = ResponseCookie.from(COOKIE_MFA + "_" + resultado.tokens().usuario().id(), resultado.navegador())
                    .httpOnly(true)
                    .secure(servletRequest.isSecure() || environment.acceptsProfiles(Profiles.of("prod")))
                    .sameSite("Lax")
                    .path(ApiRutas.AUTH + "/login")
                    .maxAge(AuthService.VIGENCIA_NAVEGADOR_MFA)
                    .build();
            respuesta.header(HttpHeaders.SET_COOKIE, cookie.toString());
        }
        return respuesta.body(resultado.tokens());
    }

    private record DesafioMfa(String desafioMfa) {}

    @SecurityRequirements
    @Operation(summary = "Renueva el access token (sesion transitiva) rotando el refresh token")
    @PostMapping("/refresh")
    public ResponseEntity<TokenResponse> refrescar(@Valid @RequestBody RefreshRequest request) {
        return ResponseEntity.ok(authService.refrescar(request.refreshToken()));
    }

    @Operation(summary = "Cierra la sesion y revoca el refresh token")
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@RequestBody(required = false) RefreshRequest request) {
        authService.logout(request == null ? null : request.refreshToken());
        return ResponseEntity.noContent().build();
    }
}
