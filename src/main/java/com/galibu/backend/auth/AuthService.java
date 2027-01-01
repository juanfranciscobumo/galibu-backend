package com.galibu.backend.auth;

import com.galibu.backend.common.TextUtils;
import com.galibu.backend.auth.dto.AuthResponse;
import com.galibu.backend.auth.dto.GoogleLoginRequest;
import com.galibu.backend.auth.dto.LoginRequest;
import com.galibu.backend.auth.dto.RegisterRequest;
import com.galibu.backend.auth.dto.UserDto;
import com.galibu.backend.security.JwtService;
import com.galibu.backend.users.User;
import com.galibu.backend.users.UserRepository;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import io.jsonwebtoken.Claims;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import com.galibu.backend.wallet.WalletService;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private static final List<String> VALID_ROLES = List.of("CLIENT", "PROFESSIONAL", "BOTH");

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final List<String> googleClientIds;

    public AuthService(
        UserRepository users,
        PasswordEncoder passwordEncoder,
        JwtService jwtService,
        @Value("${app.auth.google-client-ids:}") String googleClientIds
    ) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.googleClientIds = Arrays.stream(googleClientIds.split(","))
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .toList();
    }

    @Transactional
    public AuthResponse register(RegisterRequest req) {
        String email = req.getEmail().trim().toLowerCase();
        User existing = users.findByEmail(email).orElse(null);
        if (existing != null) {
            log.warn("register rejected role={} reason=already_registered", req.getRole());
            if (existing.isDeactivated()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Esta cuenta está desactivada. Inicia sesión para reactivarla.");
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El correo ya está registrado");
        }
        String role = normalizeRole(req.getRole());
        log.info("register role={}", role);
        User user = new User();
        user.setId(UUID.randomUUID().toString());
        user.setName(TextUtils.capitalizeFirst(req.getName().trim()));
        user.setEmail(email);
        user.setPhone(req.getPhone());
        user.setPasswordHash(passwordEncoder.encode(req.getPassword()));
        user.setAuthProvider("LOCAL");
        user.setRole(role);
        user.setDepartment(TextUtils.capitalizeFirst(req.getDepartment()));
        user.setMunicipality(TextUtils.capitalizeFirst(req.getMunicipality()));
        user.setAddress(TextUtils.capitalizeFirst(req.getAddress()));
        user.setVerified(true);
        user.setVerificationStatus("VERIFIED");
        user.setBalance(WalletService.INITIAL_BALANCE);
        try {
            users.saveAndFlush(user);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            // Carrera: otro registro con el mismo correo confirmó primero.
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El correo ya está registrado");
        }
        log.info("register success role={} userId={}", role, user.getId());
        return tokensFor(user);
    }

    @Transactional
    public AuthResponse login(LoginRequest req) {
        String email = req.getEmail().trim().toLowerCase();
        log.info("login");
        User user = users.findByEmail(email).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Correo o contraseña incorrectos"));
        if (user.getPasswordHash() == null
            || !passwordEncoder.matches(req.getPassword(), user.getPasswordHash())) {
            log.warn("login failed reason=invalid_credentials");
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Correo o contraseña incorrectos");
        }
        requireUsableStatus(user);
        log.info("login success userId={}", user.getId());
        return newSessionFor(user);
    }

    @Transactional
    public AuthResponse loginWithGoogle(GoogleLoginRequest req) {
        GoogleIdToken.Payload payload = verifyGoogleToken(req.idToken);
        String email = payload.getEmail();
        if (email == null || !Boolean.TRUE.equals(payload.getEmailVerified())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Cuenta de Google sin correo verificado");
        }
        email = email.trim().toLowerCase();
        boolean allowCreate = "REGISTER".equalsIgnoreCase(req.mode);
        log.info("loginWithGoogle requestedRole={} mode={}", req.role, req.mode);
        User user = users.findByEmail(email).orElse(null);
        boolean newAccount = false;
        if (user != null && user.isDeactivated()) {
            if (allowCreate) {
                log.warn("loginWithGoogle rejected reason=account_deactivated");
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Esta cuenta está desactivada. Inicia sesión para reactivarla.");
            }
            log.warn("loginWithGoogle rejected reason=account_deactivated");
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "ACCOUNT_DEACTIVATED");
        }
        if (user != null && user.isBlocked()) {
            log.warn("loginWithGoogle rejected reason=account_blocked");
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Esta cuenta está bloqueada. Contacta a soporte.");
        }
        if (user == null) {
            if (!allowCreate) {
                // El login con Google no crea cuentas: si el correo no existe,
                // el usuario debe registrarse primero.
                log.warn("loginWithGoogle rejected reason=account_not_found");
                throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "No existe una cuenta con este correo. Regístrate primero.");
            }
            // Una cuenta nueva creada desde Google nace SIEMPRE como CLIENT.
            // El rol que envía la app no se usa aquí: la capacidad profesional
            // solo se activa de forma explícita desde el onboarding/Perfil con
            // POST /users/me/roles.
            String role = "CLIENT";
            user = new User();
            user.setId(UUID.randomUUID().toString());
            user.setName(firstNonBlank(
                (String) payload.get("name"),
                email.substring(0, email.indexOf('@'))));
            user.setEmail(email);
            user.setAuthProvider("GOOGLE");
            user.setRole(role);
            user.setProfilePhotoUrl((String) payload.get("picture"));
            user.setVerified(true);
            user.setVerificationStatus("VERIFIED");
            user.setBalance(WalletService.INITIAL_BALANCE);
            users.save(user);
            newAccount = true;
            log.info("loginWithGoogle new role={} userId={}", role, user.getId());
        } else if (allowCreate) {
            // El registro no debe "adoptar" una cuenta existente en silencio.
            log.warn("loginWithGoogle rejected reason=already_registered");
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "El correo ya está registrado. Inicia sesión.");
        } else if (!"GOOGLE".equals(user.getAuthProvider())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Esta cuenta usa contraseña. Inicia sesión con contraseña o vincula Google de forma explícita.");
        } else {
            log.info("loginWithGoogle existing role={} userId={}", user.getRole(), user.getId());
        }
        return newAccount ? tokensFor(user) : newSessionFor(user);
    }

    /**
     * Revoca la sesión incrementando {@code tokenVersion} (invalida access y
     * refresh vigentes). Si se pasa versión esperada y ya no coincide con la
     * actual, la sesión ya fue revocada por otra vía: no se incrementa de
     * nuevo para no invalidar tokens nuevos de otras sesiones.
     *
     * @return true si revocó, false si no había nada que revocar.
     */
    @Transactional
    public boolean logout(String uid, Integer expectedTokenVersion) {
        User user = users.findById(uid).orElse(null);
        if (user == null) {
            return false;
        }
        if (expectedTokenVersion != null && expectedTokenVersion != user.getTokenVersion()) {
            return false;
        }
        user.setTokenVersion(user.getTokenVersion() + 1);
        user.setCurrentRefreshJti(null);
        users.save(user);
        return true;
    }

    /**
     * Reactiva una cuenta DEACTIVATED dentro del periodo de gracia. El usuario
     * debe demostrar que controla la cuenta con su contraseña.
     */
    @Transactional
    public AuthResponse reactivate(LoginRequest req) {
        String email = req.getEmail().trim().toLowerCase();
        User user = users.findByEmail(email).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Correo o contraseña incorrectos"));
        if (!user.isDeactivated()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "La cuenta no está desactivada");
        }
        requireReactivationWindow(user);
        if (user.getPasswordHash() == null
            || !passwordEncoder.matches(req.getPassword(), user.getPasswordHash())) {
            log.warn("reactivate failed reason=invalid_credentials");
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Correo o contraseña incorrectos");
        }
        return activate(user);
    }

    /**
     * Reactivación para cuentas creadas con Google. Se vuelve a verificar el
     * ID token: no se confía en el correo que envía la app.
     */
    @Transactional
    public AuthResponse reactivateWithGoogle(GoogleLoginRequest req) {
        GoogleIdToken.Payload payload = verifyGoogleToken(req.idToken);
        String email = payload.getEmail();
        if (email == null || !Boolean.TRUE.equals(payload.getEmailVerified())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Cuenta de Google sin correo verificado");
        }
        email = email.trim().toLowerCase();
        User user = users.findByEmail(email).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND,
                "No existe una cuenta con este correo. Regístrate primero."));
        if (!user.isDeactivated()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "La cuenta no está desactivada");
        }
        requireReactivationWindow(user);
        if (!"GOOGLE".equals(user.getAuthProvider())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Esta cuenta usa contraseña. Reactívala con tu contraseña.");
        }
        return activate(user);
    }

    @Transactional
    public AuthResponse refresh(String refreshToken) {
        Claims claims;
        try {
            claims = jwtService.parseValidRefreshToken(refreshToken);
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token inválido o expirado");
        }
        User user = users.findById(claims.getSubject()).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Usuario no existe"));
        requireUsableStatus(user);
        Integer tokenVersion = claims.get("ver", Integer.class);
        if (tokenVersion == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token inválido o revocado");
        }
        if (tokenVersion != user.getTokenVersion()) {
            // La sesión fue reemplazada por un inicio de sesión más reciente
            // (u otra revocación de acceso). No se incrementa la versión aquí
            // para no invalidar los tokens de la sesión nueva.
            throw new SessionReplacedException();
        }
        // Rotación con detección de reúso: si el jti presentado no es el vigente
        // almacenado, es un refresh ya rotado (posible robo) -> revocar todo.
        String presentedJti = claims.getId();
        String storedJti = user.getCurrentRefreshJti();
        if (storedJti != null && !storedJti.equals(presentedJti)) {
            user.setTokenVersion(user.getTokenVersion() + 1);
            user.setCurrentRefreshJti(null);
            users.save(user);
            log.warn("Reuso de refresh token detectado user={}: sesion revocada", user.getId());
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token inválido o revocado");
        }
        return tokensFor(user);
    }

    private void requireUsableStatus(User user) {
        if (user.isBlocked()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Esta cuenta está bloqueada. Contacta a soporte.");
        }
        if (user.isDeactivated()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "ACCOUNT_DEACTIVATED");
        }
        if (!user.isActive()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Usuario no existe");
        }
    }

    private void requireReactivationWindow(User user) {
        if (user.isAnonymized()) {
            throw new ResponseStatusException(HttpStatus.GONE,
                "El plazo de reactivación terminó. Crea una cuenta nueva.");
        }
        long purgeAt = user.getPurgeAt() == null ? 0L : user.getPurgeAt();
        if (purgeAt > 0L && purgeAt <= System.currentTimeMillis()) {
            throw new ResponseStatusException(HttpStatus.GONE,
                "El plazo de reactivación terminó. Crea una cuenta nueva.");
        }
    }

    private AuthResponse activate(User user) {
        user.setAccountStatus(User.STATUS_ACTIVE);
        user.setDeactivatedAt(null);
        user.setPurgeAt(null);
        user.setAnonymizedAt(null);
        // Invalida cualquier token emitido antes de la reactivación.
        user.setTokenVersion(user.getTokenVersion() + 1);
        users.save(user);
        log.info("reactivate success userId={}", user.getId());
        return tokensFor(user);
    }

    /**
     * Emite tokens para un inicio de sesión nuevo. Incrementa {@code tokenVersion}
     * para invalidar los access/refresh de cualquier sesión anterior: solo queda
     * activa la sesión del dispositivo donde se acaba de iniciar sesión.
     */
    private AuthResponse newSessionFor(User user) {
        user.setTokenVersion(user.getTokenVersion() + 1);
        user.setCurrentRefreshJti(null);
        return tokensFor(user);
    }

    private AuthResponse tokensFor(User user) {
        int tokenVersion = user.getTokenVersion();
        String refreshJti = java.util.UUID.randomUUID().toString();
        user.setCurrentRefreshJti(refreshJti);
        users.save(user);
        return new AuthResponse(
            jwtService.generateAccessToken(user.getId(), user.getEmail(), user.getRole(), tokenVersion),
            jwtService.generateRefreshToken(user.getId(), tokenVersion, refreshJti),
            "Bearer",
            jwtService.getAccessExpiresInSeconds(),
            UserDto.from(user)
        );
    }

    GoogleIdToken.Payload verifyGoogleToken(String idToken) {
        try {
            GoogleIdTokenVerifier verifier = new GoogleIdTokenVerifier.Builder(
                new NetHttpTransport(), GsonFactory.getDefaultInstance())
                .setAudience(googleClientIds)
                .build();
            GoogleIdToken token = verifier.verify(idToken);
            if (token == null) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token de Google inválido");
            }
            return token.getPayload();
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "No se pudo verificar el token de Google");
        }
    }

    /**
     * Normaliza la intención de registro. Un rol vacío es válido y significa
     * CLIENT: es el default seguro para que una cuenta nueva nunca nazca como
     * profesional (ni reciba cortesías) sin haberlo elegido.
     */
    private String normalizeRole(String role) {
        String upper = role == null ? "" : role.trim().toUpperCase();
        if (upper.isEmpty()) {
            return "CLIENT";
        }
        if (!VALID_ROLES.contains(upper)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rol inválido (CLIENT, PROFESSIONAL o BOTH)");
        }
        if ("BOTH".equals(upper)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "BOTH solo se habilita por upgrade explícito, no en el registro");
        }
        return upper;
    }

    private String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return "";
    }
}
