package pe.cid.sgai.integracion;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import pe.cid.sgai.seguridad.domain.Permiso;
import pe.cid.sgai.seguridad.domain.Permisos;
import pe.cid.sgai.seguridad.domain.Rol;
import pe.cid.sgai.seguridad.domain.Usuario;
import pe.cid.sgai.seguridad.domain.UsuarioMfa;
import pe.cid.sgai.seguridad.infrastructure.TotpService;
import pe.cid.sgai.seguridad.infrastructure.JwtService;
import pe.cid.sgai.seguridad.repository.CredencialMfaRepository;
import pe.cid.sgai.seguridad.repository.PermisoRepository;
import pe.cid.sgai.seguridad.repository.RolRepository;
import pe.cid.sgai.seguridad.repository.UsuarioRepository;
import pe.cid.sgai.seguridad.repository.UsuarioMfaRepository;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;

/**
 * Pruebas de integracion de la cadena de seguridad: autenticacion, bloqueo por
 * intentos, cambio de contrasena obligatorio y autorizacion por permiso.
 */
@SpringBootTest(properties = {
        "SGAI_MFA_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "sgai.seguridad.login-por-minuto=60",
        "sgai.mfa.alta-obligatoria=true",
        "SGAI_SONAR_WEB_URL=http://localhost:9000"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AutenticacionIT {

    private static final String PASSWORD = "Prueba#2026Sgai";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UsuarioRepository usuarioRepository;
    @Autowired
    private RolRepository rolRepository;
    @Autowired
    private PermisoRepository permisoRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private UsuarioMfaRepository mfaRepository;
    @Autowired
    private TotpService totp;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private CredencialMfaRepository credencialesMfa;
    @Autowired
    private JwtService jwt;

    @BeforeEach
    void preparar() {
        if (usuarioRepository.existsByUsernameIgnoreCase("almacenero.prueba")) {
            return;
        }
        Permiso leerStock = permisoRepository.save(Permiso.builder()
                .codigo(Permisos.STOCK_LEER).modulo("inventario").descripcion("leer stock").build());
        Set<Permiso> permisos = new LinkedHashSet<>();
        permisos.add(leerStock);
        Rol rol = rolRepository.save(Rol.builder().nombre("ALMACENERO")
                .descripcion("Operador de almacen").esSistema(true).activo(true)
                .permisos(permisos).build());
        usuarioRepository.save(Usuario.builder()
                .username("almacenero.prueba").email("almacenero.prueba@nipromed.com")
                .passwordHash(passwordEncoder.encode(PASSWORD))
                .nombres("Carlos").apellidos("Mendoza").activo(true)
                .debeCambiarPassword(false)
                // Colecciones mutables: Hibernate necesita poder reemplazarlas al hacer merge.
                .roles(new LinkedHashSet<>(Set.of(rol)))
                .almacenIds(new LinkedHashSet<>(Set.of(1L)))
                .build());
    }

    private String cuerpoLogin(String usuario, String password) {
        return "{\"usuario\":\"%s\",\"password\":\"%s\"}".formatted(usuario, password);
    }

    @Test
    @org.springframework.test.annotation.DirtiesContext(
            methodMode = org.springframework.test.annotation.DirtiesContext.MethodMode.BEFORE_METHOD)
    void publicaTokenCsrfYEmiteAltaMfaSha256() throws Exception {
        var respuestaCsrf = mockMvc.perform(get("/api/v1/auth/csrf"))
                .andExpect(status().isOk()).andReturn().getResponse();
        var csrfJson = json.readTree(respuestaCsrf.getContentAsString());
        var cookieCsrf = respuestaCsrf.getCookie("XSRF-TOKEN");
        assertThat(cookieCsrf).isNotNull();
        assertThat(respuestaCsrf.getHeader("Cache-Control")).contains("no-store");
        String cabecera = csrfJson.get("cabecera").asText();
        String tokenCsrf = csrfJson.get("token").asText();

        var ingreso = mockMvc.perform(post("/api/v1/auth/login")
                        .cookie(cookieCsrf).header(cabecera, tokenCsrf)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpoLogin("almacenero.prueba", PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse();
        String acceso = json.readTree(ingreso.getContentAsString()).get("accessToken").asText();

        mockMvc.perform(post("/api/v1/perfil/mfa/iniciar")
                        .cookie(cookieCsrf).header(cabecera, tokenCsrf)
                        .header("Authorization", "Bearer " + acceso)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.createObjectNode().put("password", PASSWORD).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.algoritmo").value("SHA256"))
                .andExpect(jsonPath("$.desafio").isNotEmpty())
                .andExpect(jsonPath("$.secreto").isNotEmpty());
    }

    @Test
    void claveTemporalExigeAltaMfaAntesDeOperar() throws Exception {
        var usuario = usuarioRepository.findByUsernameIgnoreCase("almacenero.prueba").orElseThrow();
        usuario.setDebeCambiarPassword(true);
        usuarioRepository.saveAndFlush(usuario);
        var loginTemporal = mockMvc.perform(post("/api/v1/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(cuerpoLogin(usuario.getUsername(), PASSWORD)))
                .andExpect(status().isOk()).andReturn();
        String tokenTemporal = json.readTree(loginTemporal.getResponse().getContentAsString()).get("accessToken").asText();
        String nueva = "OtraClave#2048";
        mockMvc.perform(post("/api/v1/perfil/password").with(csrf()).header("Authorization", "Bearer " + tokenTemporal)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.createObjectNode().put("passwordActual", PASSWORD)
                                .put("passwordNueva", nueva).put("confirmacion", nueva).toString()))
                .andExpect(status().isNoContent());
        var loginNuevo = mockMvc.perform(post("/api/v1/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(cuerpoLogin(usuario.getUsername(), nueva)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usuario.configuracionMfaPendiente").value(true)).andReturn();
        String token = json.readTree(loginNuevo.getResponse().getContentAsString()).get("accessToken").asText();
        mockMvc.perform(get("/api/v1/almacenes/autorizados").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("MFA_SETUP_REQUIRED"));
        mockMvc.perform(get("/api/v1/perfil/mfa").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.activo").value(false));
    }

    @Test
    @DisplayName("el login entrega access token, refresh token y los permisos del usuario")
    void loginExitoso() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpoLogin("almacenero.prueba", PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.tipo").value("Bearer"))
                .andExpect(jsonPath("$.usuario.username").value("almacenero.prueba"))
                .andExpect(jsonPath("$.usuario.permisos[0]").value(Permisos.STOCK_LEER));
    }

    @Test
    @DisplayName("las credenciales invalidas devuelven 401 sin revelar si el usuario existe")
    void credencialesInvalidas() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpoLogin("almacenero.prueba", "ClaveIncorrecta#1")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value("CREDENCIALES_INVALIDAS"));

        mockMvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpoLogin("no.existe", "ClaveIncorrecta#1")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value("CREDENCIALES_INVALIDAS"));
    }

    @Test
    @DisplayName("sin token toda la API responde 401")
    void sinTokenNoHayAcceso() throws Exception {
        mockMvc.perform(get("/api/v1/productos"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value("TOKEN_INVALIDO"));
    }

    @Test
    @DisplayName("con token pero sin el permiso requerido responde 403")
    void sinPermisoNoHayAcceso() throws Exception {
        String respuesta = mockMvc.perform(post("/api/v1/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpoLogin("almacenero.prueba", PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String token = respuesta.split("\"accessToken\":\"")[1].split("\"")[0];

        mockMvc.perform(get("/api/v1/usuarios").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("PERMISO_DENEGADO"));

        mockMvc.perform(get("/api/v1/stock").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void enlacesDeAplicacionesSoloParaAdmin() throws Exception {
        String ruta = "/api/v1/aplicaciones";
        mockMvc.perform(get(ruta)).andExpect(status().isUnauthorized());
        var ingreso = mockMvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpoLogin("almacenero.prueba", PASSWORD)))
                .andExpect(status().isOk()).andReturn();
        String token = json.readTree(ingreso.getResponse().getContentAsString()).get("accessToken").asText();
        mockMvc.perform(get(ruta).header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(ruta).header("Authorization", "Bearer " + tokenAdministrador()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sonar").value("http://localhost:9000"));
    }

    @Test
    @DisplayName("el login valida el cuerpo de la peticion")
    void validacionDeEntrada() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("VALIDACION"))
                .andExpect(jsonPath("$.errores").isMap());
    }

    @Test
    @DisplayName("el refresh token rotado no se puede reutilizar")
    void refreshTokenRotatorio() throws Exception {
        String respuesta = mockMvc.perform(post("/api/v1/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpoLogin("almacenero.prueba", PASSWORD)))
                .andReturn().getResponse().getContentAsString();
        String refresh = respuesta.split("\"refreshToken\":\"")[1].split("\"")[0];

        mockMvc.perform(post("/api/v1/auth/refresh").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"%s\"}".formatted(refresh)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/refresh").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"%s\"}".formatted(refresh)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value("TOKEN_INVALIDO"));
    }

    @Test
    void desafioDeUnUsoYRestablecimientoRevocanNavegadorYSesion() throws Exception {
        Usuario usuario = usuarioRepository.findByUsernameIgnoreCase("almacenero.prueba").orElseThrow();
        byte[] secreto = totp.generarSecreto();
        UsuarioMfa mfa = new UsuarioMfa(usuario.getId());
        mfa.setSecretoCifrado(totp.cifrar(secreto, usuario.getId()));
        mfa.setVersionSesion("mfa-prueba");
        mfa.setVenceEn(Instant.now());
        mfa.setUltimoPaso(0L);
        mfaRepository.saveAndFlush(mfa);
        String login = cuerpoLogin(usuario.getUsername(), PASSWORD);
        String preliminar = mockMvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(login))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String desafio = json.readTree(preliminar).path("desafioMfa").asText();
        String codigo = codigoActual(secreto);
        String segundoPaso = """
                {"desafioMfa":"%s","codigo":"%s","recordarNavegador":true}
                """.formatted(desafio, codigo);
        var respuesta = mockMvc.perform(post("/api/v1/auth/login/mfa").with(csrf()).secure(true)
                        .contentType(MediaType.APPLICATION_JSON).content(segundoPaso))
                .andExpect(status().isOk())
                .andExpect(cookie().httpOnly("sgai_mfa_navegador_" + usuario.getId(), true))
                .andExpect(cookie().secure("sgai_mfa_navegador_" + usuario.getId(), true))
                .andExpect(cookie().maxAge("sgai_mfa_navegador_" + usuario.getId(), 604800))
                .andReturn().getResponse();
        Cookie navegador = respuesta.getCookie("sgai_mfa_navegador_" + usuario.getId());
        String sesion = json.readTree(respuesta.getContentAsString()).path("accessToken").asText();
        mockMvc.perform(post("/api/v1/auth/login/mfa").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(segundoPaso))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.codigo").value("MFA_DESAFIO_INVALIDO"));
        // Un navegador de otro sitio no puede iniciar la sesión con la cookie recordada.
        mockMvc.perform(post("/api/v1/auth/login").header("Sec-Fetch-Site", "cross-site")
                        .contentType(MediaType.APPLICATION_JSON).content(login).cookie(navegador))
                .andExpect(status().isForbidden());
        // Una cookie recordada por sí sola no autentica peticiones a la API.
        mockMvc.perform(get("/api/v1/perfil").cookie(navegador)).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(login).cookie(navegador))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpoLogin(usuario.getUsername(), "Incorrecta#1")).cookie(navegador))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.codigo").value("CREDENCIALES_INVALIDAS"));
        mockMvc.perform(post("/api/v1/usuarios/{id}/reset-mfa", usuario.getId()).with(csrf())
                        .header("Authorization", "Bearer " + sesion))
                .andExpect(status().isForbidden());

        String adminToken = tokenAdministrador();
        mockMvc.perform(get("/api/v1/usuarios").param("mfaActivo", "true").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElementos").value(1));
        mockMvc.perform(post("/api/v1/usuarios/{id}/reset-mfa", usuario.getId()).with(csrf())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());
        assertThat(credencialesMfa.existsById(jwt.hashear(navegador.getValue()))).isFalse();
        mockMvc.perform(get("/api/v1/perfil").header("Authorization", "Bearer " + sesion))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/usuarios").param("mfaActivo", "true").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElementos").value(0));
    }

    private String tokenAdministrador() throws Exception {
        Permiso leer = permisoRepository.save(Permiso.builder().codigo(Permisos.USUARIO_LEER)
                .modulo("seguridad").descripcion("Leer usuarios").build());
        Permiso escribir = permisoRepository.save(Permiso.builder().codigo(Permisos.USUARIO_ESCRIBIR)
                .modulo("seguridad").descripcion("Administrar usuarios").build());
        Rol admin = rolRepository.save(Rol.builder().nombre("ADMIN").descripcion("Administrador")
                .permisos(new LinkedHashSet<>(Set.of(leer, escribir))).esSistema(true).activo(true).build());
        usuarioRepository.save(Usuario.builder().username("admin.prueba").email("admin.prueba@nipromed.com")
                .passwordHash(passwordEncoder.encode(PASSWORD)).nombres("Admin").apellidos("Prueba")
                .debeCambiarPassword(false).roles(new LinkedHashSet<>(Set.of(admin))).build());
        String respuesta = mockMvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpoLogin("admin.prueba", PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(respuesta).path("accessToken").asText();
    }

    private String codigoActual(byte[] clave) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(clave, "HmacSHA256"));
        byte[] hash = mac.doFinal(ByteBuffer.allocate(Long.BYTES).putLong(Instant.now().getEpochSecond() / 30).array());
        int codigo = ByteBuffer.wrap(hash).getInt(hash[hash.length - 1] & 15) & Integer.MAX_VALUE;
        return String.format(Locale.ROOT, "%06d", codigo % 1_000_000);
    }
}
