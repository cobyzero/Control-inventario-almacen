package pe.cid.sgai.seguridad.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.cid.sgai.seguridad.application.dto.CambiarPasswordRequest;
import pe.cid.sgai.seguridad.application.dto.LoginRequest;
import pe.cid.sgai.seguridad.application.dto.TokenResponse;
import pe.cid.sgai.seguridad.application.dto.VerificarMfaRequest;
import pe.cid.sgai.seguridad.application.mapper.UsuarioMapper;
import pe.cid.sgai.seguridad.domain.IntentoAcceso;
import pe.cid.sgai.seguridad.domain.CredencialMfa;
import pe.cid.sgai.seguridad.domain.RefreshToken;
import pe.cid.sgai.seguridad.domain.Usuario;
import pe.cid.sgai.seguridad.domain.UsuarioMfa;
import pe.cid.sgai.seguridad.domain.AlgoritmoTotp;
import pe.cid.sgai.seguridad.infrastructure.ContextoSeguridad;
import pe.cid.sgai.seguridad.infrastructure.JwtService;
import pe.cid.sgai.seguridad.infrastructure.TotpService;
import pe.cid.sgai.seguridad.repository.IntentoAccesoRepository;
import pe.cid.sgai.seguridad.repository.CredencialMfaRepository;
import pe.cid.sgai.seguridad.repository.RefreshTokenRepository;
import pe.cid.sgai.seguridad.repository.UsuarioRepository;
import pe.cid.sgai.seguridad.repository.UsuarioMfaRepository;
import pe.cid.sgai.shared.audit.AuditoriaService;
import pe.cid.sgai.shared.config.PropiedadesSgai;
import pe.cid.sgai.shared.exception.CodigoError;
import pe.cid.sgai.shared.exception.NegocioException;
import pe.cid.sgai.shared.exception.RecursoNoEncontradoException;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Autenticacion, renovacion transparente de sesion y cambio de contrasena
 * (HU-01 a HU-03).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    public static final Duration VIGENCIA_NAVEGADOR_MFA = Duration.ofDays(7);
    private static final Duration VIGENCIA_DESAFIO_MFA = Duration.ofMinutes(5);
    private final UsuarioRepository usuarioRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final IntentoAccesoRepository intentoAccesoRepository;
    private final ServicioPoliticaPassword politicaPassword;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final UsuarioMapper usuarioMapper;
    private final AuditoriaService auditoriaService;
    private final PropiedadesSgai propiedades;
    private final pe.cid.sgai.seguridad.infrastructure.CaptchaService captchaService;
    @org.springframework.beans.factory.annotation.Value("${sgai.mfa.alta-obligatoria:false}")
    private boolean altaMfaObligatoria;

    private final UsuarioMfaRepository mfaRepository;
    private final TotpService totp;
    private final CredencialMfaRepository credencialesMfa;

    @Transactional(noRollbackFor = RechazoAutenticacion.class)
    public InicioSesion login(LoginRequest request, java.util.function.LongFunction<String> navegadorPorUsuario) {
        captchaService.verificar(request.captchaToken(), AuditoriaService.ipActual());
        String identificador = request.usuario().trim();
        Usuario usuario = usuarioRepository.bloquearPorIdentificador(identificador)
                .flatMap(usuarioRepository::findById).orElse(null);

        if (usuario == null) {
            // Respuesta identica a credenciales erroneas: no se revela si el usuario existe.
            registrarIntento(identificador, false, "USUARIO_INEXISTENTE");
            throw new RechazoAutenticacion(CodigoError.CREDENCIALES_INVALIDAS);
        }
        if (usuario.estaBloqueado()) {
            registrarIntento(identificador, false, "CUENTA_BLOQUEADA");
            long minutos = Math.max(1, Duration.between(Instant.now(), usuario.getBloqueadoHasta()).toMinutes());
            throw new RechazoAutenticacion(CodigoError.CUENTA_BLOQUEADA,
                    "Cuenta bloqueada. Intente nuevamente en " + minutos + " minuto(s)");
        }
        if (!usuario.isActivo()) {
            registrarIntento(identificador, false, "CUENTA_INACTIVA");
            throw new RechazoAutenticacion(CodigoError.CUENTA_INACTIVA);
        }
        if (!passwordCorrecto(request.password(), usuario)) {
            throw registrarFallo(usuario, "PASSWORD_INCORRECTO", CodigoError.CREDENCIALES_INVALIDAS);
        }

        UsuarioMfa mfa = mfaRepository.findById(usuario.getId()).orElse(null);
        String versionMfa = mfa == null ? null : mfa.getVersionSesion();
        credencialesMfa.limpiarExpiradas(usuario.getId(), Instant.now());
        if (mfaActivo(mfa) && !navegadorConfiable(usuario.getId(), navegadorPorUsuario.apply(usuario.getId()))) {
            if (request.codigoMfa() == null || request.codigoMfa().isBlank()) {
                String desafio = crearCredencial(usuario.getId(), CredencialMfa.Tipo.DESAFIO, VIGENCIA_DESAFIO_MFA);
                return new InicioSesion(null, desafio);
            }
            consumirCodigo(usuario, mfa, request.codigoMfa());
        }
        return new InicioSesion(completarIngreso(usuario, versionMfa), null);
    }

    @Transactional(noRollbackFor = RechazoAutenticacion.class)
    public SegundoPaso verificarMfa(VerificarMfaRequest request) {
        String hash = jwtService.hashear(request.desafioMfa());
        CredencialMfa referencia = buscarDesafio(hash);
        Usuario usuario = usuarioRepository.bloquearParaAutenticacion(referencia.getUsuarioId())
                .flatMap(usuarioRepository::findById)
                .orElseThrow(() -> new NegocioException(CodigoError.MFA_DESAFIO_INVALIDO));
        // Se vuelve a consultar tras adquirir el bloqueo para detectar revocación o consumo concurrente.
        CredencialMfa desafio = buscarDesafio(hash);
        UsuarioMfa mfa = mfaRepository.findById(usuario.getId()).orElse(null);
        if (!usuario.isActivo() || usuario.estaBloqueado() || !mfaActivo(mfa)) {
            throw new NegocioException(CodigoError.MFA_DESAFIO_INVALIDO);
        }
        consumirCodigo(usuario, mfa, request.codigo());
        credencialesMfa.delete(desafio);
        String navegador = request.recordarNavegador()
                ? crearCredencial(usuario.getId(), CredencialMfa.Tipo.NAVEGADOR, VIGENCIA_NAVEGADOR_MFA)
                : null;
        return new SegundoPaso(completarIngreso(usuario, mfa.getVersionSesion()), navegador);
    }

    private CredencialMfa buscarDesafio(String hash) {
        return credencialesMfa.findByHashAndTipoAndExpiraEnAfter(hash, CredencialMfa.Tipo.DESAFIO, Instant.now())
                .orElseThrow(() -> new NegocioException(CodigoError.MFA_DESAFIO_INVALIDO));
    }

    private boolean navegadorConfiable(Long usuarioId, String navegador) {
        return navegador != null && navegador.matches("[a-f0-9]{64}")
                && credencialesMfa.findByHashAndTipoAndExpiraEnAfter(jwtService.hashear(navegador),
                        CredencialMfa.Tipo.NAVEGADOR, Instant.now())
                .filter(credencial -> usuarioId.equals(credencial.getUsuarioId())).isPresent();
    }

    private String crearCredencial(Long usuarioId, CredencialMfa.Tipo tipo, Duration vigencia) {
        String token = jwtService.generarRefreshToken();
        credencialesMfa.save(new CredencialMfa(jwtService.hashear(token), usuarioId, tipo, Instant.now().plus(vigencia)));
        return token;
    }

    private void consumirCodigo(Usuario usuario, UsuarioMfa mfa, String codigo) {
        Long paso = validarCodigo(mfa, codigo, Instant.now());
        if (paso == null) {
            throw registrarFallo(usuario, "MFA_INVALIDO", CodigoError.MFA_INVALIDO);
        }
        mfa.setUltimoPaso(paso);
    }

    private TokenResponse completarIngreso(Usuario usuario, String versionMfa) {
        usuario.registrarAccesoExitoso();
        usuarioRepository.save(usuario);
        registrarIntento(usuario.getUsername(), true, null);
        auditoriaService.registrar("LOGIN", "usuario", usuario.getId(), "inicio de sesion");
        return emitirTokens(usuario, versionMfa);
    }

    @Transactional(readOnly = true)
    public EstadoMfa estadoMfa() {
        return new EstadoMfa(totp.disponible(),
                mfaRepository.findById(ContextoSeguridad.idUsuarioActual()).map(this::mfaActivo).orElse(false));
    }

    @Transactional(noRollbackFor = RechazoAutenticacion.class)
    public AltaMfa iniciarMfa(String password) {
        Usuario usuario = verificarParaAlta();
        if (!passwordCorrecto(password, usuario)) {
            throw registrarFallo(usuario, "ALTA_MFA_PASSWORD_INCORRECTO", CodigoError.CREDENCIALES_INVALIDAS);
        }
        UsuarioMfa mfa = mfaRepository.findById(usuario.getId()).orElseGet(() -> new UsuarioMfa(usuario.getId()));
        verificarMfaInactivo(mfa);
        mfa.setAlgoritmo(AlgoritmoTotp.SHA256);
        byte[] secreto = totp.generarSecreto(mfa.getAlgoritmo());
        mfa.setSecretoCifrado(totp.cifrar(secreto, usuario.getId()));
        mfa.setVenceEn(Instant.now().plus(Duration.ofMinutes(10)));
        mfaRepository.save(mfa);
        credencialesMfa.deleteByUsuarioIdAndTipo(usuario.getId(), CredencialMfa.Tipo.ALTA);
        String desafio = crearCredencial(usuario.getId(), CredencialMfa.Tipo.ALTA, Duration.ofMinutes(10));
        return new AltaMfa(totp.codificarBase32(secreto), usuario.getUsername(), desafio, mfa.getAlgoritmo());
    }

    @Transactional(noRollbackFor = RechazoAutenticacion.class)
    public void confirmarMfa(String desafio, String codigo) {
        Usuario usuario = verificarParaAlta();
        var autorizacion = credencialesMfa.findByHashAndTipoAndExpiraEnAfter(
                        jwtService.hashear(desafio), CredencialMfa.Tipo.ALTA, Instant.now())
                .filter(c -> usuario.getId().equals(c.getUsuarioId()))
                .orElseThrow(() -> new NegocioException(CodigoError.ESTADO_INVALIDO,
                        "La autorización venció o ya se usó. Reinicie la configuración de MFA"));
        UsuarioMfa mfa = mfaRepository.findById(usuario.getId())
                .orElseThrow(() -> new NegocioException(CodigoError.ESTADO_INVALIDO, "Inicie la configuracion de MFA"));
        verificarMfaInactivo(mfa);
        Instant ahora = Instant.now();
        if (!mfa.getVenceEn().isAfter(ahora)) {
            throw new NegocioException(CodigoError.ESTADO_INVALIDO, "La configuracion vencio. Iniciela nuevamente");
        }
        Long paso = validarCodigo(mfa, codigo, ahora);
        if (paso == null) {
            throw registrarFallo(usuario, "ALTA_MFA_INVALIDA", CodigoError.MFA_INVALIDO);
        }
        credencialesMfa.delete(autorizacion);
        mfa.setUltimoPaso(paso);
        mfa.setVersionSesion(UUID.randomUUID().toString());
        usuario.registrarAccesoExitoso();
        refreshTokenRepository.revocarTodosDe(usuario.getId());
        auditoriaService.registrar("MFA_ACTIVADO", "usuario", usuario.getId(), "segundo factor activado");
    }

    private Usuario verificarParaAlta() {
        if (!totp.disponible()) {
            throw new NegocioException(CodigoError.ESTADO_INVALIDO, "MFA no esta configurado en el servidor");
        }
        Long usuarioId = ContextoSeguridad.idUsuarioActual();
        Usuario usuario = usuarioRepository.bloquearParaAutenticacion(usuarioId)
                .flatMap(usuarioRepository::findById)
                .orElseThrow(() -> new RecursoNoEncontradoException("usuario", usuarioId));
        if (!usuario.isActivo() || usuario.estaBloqueado() || usuario.isDebeCambiarPassword()) {
            throw new NegocioException(CodigoError.PERMISO_DENEGADO);
        }
        return usuario;
    }

    private boolean passwordCorrecto(String password, Usuario usuario) {
        return politicaPassword.longitudCompatible(password) && passwordEncoder.matches(password, usuario.getPasswordHash());
    }

    private void verificarMfaInactivo(UsuarioMfa mfa) {
        if (mfaActivo(mfa)) {
            throw new NegocioException(CodigoError.ESTADO_INVALIDO, "MFA ya esta activo");
        }
    }

    private boolean mfaActivo(UsuarioMfa mfa) {
        return mfa != null && mfa.getUltimoPaso() != null;
    }

    private Long validarCodigo(UsuarioMfa mfa, String codigo, Instant ahora) {
        return totp.pasoValido(totp.descifrar(mfa.getSecretoCifrado(), mfa.getUsuarioId()),
                codigo, ahora, mfa.getUltimoPaso(), mfa.getAlgoritmo());
    }

    private RechazoAutenticacion registrarFallo(Usuario usuario, String motivo, CodigoError codigo) {
        usuario.registrarIntentoFallido(propiedades.seguridad().maxIntentosFallidos(),
                propiedades.seguridad().bloqueoMinutos());
        registrarIntento(usuario.getUsername(), false, motivo);
        return new RechazoAutenticacion(codigo);
    }

    public record EstadoMfa(boolean disponible, boolean activo) {}

    public record AltaMfa(String secreto, String cuenta, String desafio, AlgoritmoTotp algoritmo) {}

    public record InicioSesion(TokenResponse tokens, String desafioMfa) {}

    public record SegundoPaso(TokenResponse tokens, String navegador) {}

    private static final class RechazoAutenticacion extends NegocioException {
        RechazoAutenticacion(CodigoError codigo) {
            super(codigo);
        }

        RechazoAutenticacion(CodigoError codigo, String mensaje) {
            super(codigo, mensaje);
        }
    }

    @Transactional(readOnly = true)
    public pe.cid.sgai.seguridad.application.dto.CaptchaConfigResponse configuracionCaptcha() {
        return new pe.cid.sgai.seguridad.application.dto.CaptchaConfigResponse(
                captchaService.habilitado(), captchaService.siteKey());
    }

    /** Rota el refresh token y persiste la revocacion ante un reuso. */
    @Transactional(noRollbackFor = RechazoAutenticacion.class)
    public TokenResponse refrescar(String refreshToken) {
        String hash = jwtService.hashear(refreshToken);
        refreshTokenRepository.idUsuarioDe(hash).flatMap(usuarioRepository::bloquearParaAutenticacion)
                .orElseThrow(() -> new NegocioException(CodigoError.TOKEN_INVALIDO));
        RefreshToken almacenado = refreshTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> new NegocioException(CodigoError.TOKEN_INVALIDO));

        Usuario usuario = almacenado.getUsuario();
        String versionMfa = mfaRepository.versionDe(usuario.getId());
        if (!Objects.equals(almacenado.getVersionMfa(), versionMfa)) {
            throw new NegocioException(CodigoError.TOKEN_INVALIDO);
        }
        if (!almacenado.esVigente()) {
            refreshTokenRepository.revocarTodosDe(almacenado.getUsuario().getId());
            auditoriaService.registrar("REFRESH_REUSO", "usuario", almacenado.getUsuario().getId(),
                    "intento de reuso de refresh token revocado o expirado", false);
            throw new RechazoAutenticacion(CodigoError.TOKEN_INVALIDO);
        }

        if (!usuario.isActivo()) {
            throw new NegocioException(CodigoError.CUENTA_INACTIVA);
        }
        almacenado.setRevocado(true);
        refreshTokenRepository.save(almacenado);
        return emitirTokens(usuario, versionMfa);
    }

    @Transactional
    public void logout(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            return;
        }
        refreshTokenRepository.findByTokenHash(jwtService.hashear(refreshToken)).ifPresent(token -> {
            token.setRevocado(true);
            refreshTokenRepository.save(token);
            auditoriaService.registrar("LOGOUT", "usuario", token.getUsuario().getId(), "cierre de sesion");
        });
    }

    @Transactional
    public void cambiarPassword(CambiarPasswordRequest request) {
        if (!request.coincide()) {
            throw new NegocioException(CodigoError.VALIDACION, "La confirmacion no coincide");
        }
        Long usuarioId = ContextoSeguridad.idUsuarioActual();
        Usuario usuario = usuarioRepository.bloquearParaAutenticacion(usuarioId).flatMap(usuarioRepository::findById)
                .orElseThrow(() -> new RecursoNoEncontradoException("usuario", usuarioId));

        if (!passwordCorrecto(request.passwordActual(), usuario)) {
            auditoriaService.registrar("CAMBIO_PASSWORD", "usuario", usuarioId,
                    "contrasena actual incorrecta", false);
            throw new NegocioException(CodigoError.CREDENCIALES_INVALIDAS,
                    "La contrasena actual no es correcta");
        }
        politicaPassword.validar(request.passwordNueva());
        politicaPassword.validarNoReutilizada(usuarioId, request.passwordNueva());

        String nuevoHash = passwordEncoder.encode(request.passwordNueva());
        usuario.setPasswordHash(nuevoHash);
        if (usuario.isDebeCambiarPassword() && altaMfaObligatoria) {
            if (!totp.disponible()) {
                throw new NegocioException(CodigoError.REGLA_NEGOCIO, "Sistemas debe habilitar MFA antes de cambiar la clave temporal");
            }
            usuario.setMfaObligatorio(true);
        }
        usuario.setDebeCambiarPassword(false);
        usuarioRepository.save(usuario);
        politicaPassword.registrarEnHistorico(usuarioId, nuevoHash);
        credencialesMfa.revocarDe(usuarioId);
        // Al cambiar la clave se invalidan las sesiones abiertas en otros dispositivos.
        refreshTokenRepository.revocarTodosDe(usuarioId);
        auditoriaService.registrar("CAMBIO_PASSWORD", "usuario", usuarioId, "contrasena actualizada");
    }

    @Transactional(readOnly = true)
    public pe.cid.sgai.seguridad.application.dto.UsuarioResponse perfilActual() {
        Long usuarioId = ContextoSeguridad.idUsuarioActual();
        return usuarioMapper.aResponse(usuarioRepository.findById(usuarioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("usuario", usuarioId)));
    }

    private TokenResponse emitirTokens(Usuario usuario, String versionMfa) {
        String accessToken = jwtService.generarAccessToken(usuario, versionMfa);
        String refreshPlano = jwtService.generarRefreshToken();
        refreshTokenRepository.save(RefreshToken.builder()
                .usuario(usuario)
                .tokenHash(jwtService.hashear(refreshPlano))
                .versionMfa(versionMfa)
                .expiraEn(Instant.now().plus(Duration.ofHours(propiedades.jwt().refreshTokenHoras())))
                .ip(AuditoriaService.ipActual())
                .userAgent(AuditoriaService.cabecera("User-Agent"))
                .build());
        return TokenResponse.de(accessToken, refreshPlano, jwtService.segundosDeVigencia(),
                usuarioMapper.aResponse(usuario));
    }

    private void registrarIntento(String username, boolean exitoso, String motivo) {
        intentoAccesoRepository.save(IntentoAcceso.builder()
                .username(username.length() > 60 ? username.substring(0, 60) : username)
                .exitoso(exitoso)
                .motivo(motivo)
                .ip(AuditoriaService.ipActual())
                .userAgent(AuditoriaService.cabecera("User-Agent"))
                .fecha(Instant.now())
                .build());
    }
}
