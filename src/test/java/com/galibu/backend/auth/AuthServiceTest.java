package com.galibu.backend.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.galibu.backend.auth.dto.AuthResponse;
import com.galibu.backend.auth.dto.GoogleLoginRequest;
import com.galibu.backend.auth.dto.LoginRequest;
import com.galibu.backend.auth.dto.RegisterRequest;
import com.galibu.backend.security.JwtService;
import com.galibu.backend.users.User;
import com.galibu.backend.users.UserRepository;
import com.galibu.backend.wallet.WalletService;
import io.jsonwebtoken.Claims;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

/**
 * Reglas de identidad de Fase 4: una cuenta nace con la capacidad elegida y,
 * si no se elige, nace como CLIENT (nunca PROFESSIONAL por omisión).
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository users;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    private AuthService service;

    @BeforeEach
    void setUp() {
        service = new AuthService(users, passwordEncoder, jwtService, "");
    }

    private RegisterRequest registerRequest(String role) {
        RegisterRequest req = new RegisterRequest();
        req.setName("Ana");
        req.setEmail("Nuevo@Test.com");
        req.setPassword("password123");
        req.setRole(role);
        return req;
    }

    private GoogleIdToken.Payload googlePayload(String email, boolean verified, String name) {
        GoogleIdToken.Payload payload = new GoogleIdToken.Payload();
        payload.put("email", email);
        payload.put("email_verified", verified);
        payload.put("name", name);
        return payload;
    }

    private void stubNewUser() {
        when(users.save(any(User.class))).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void registerWithoutRoleDefaultsToClient() {
        when(users.findByEmail("nuevo@test.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("password123")).thenReturn("hash");
        stubNewUser();

        AuthResponse response = service.register(registerRequest(null));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users, atLeastOnce()).save(saved.capture());
        assertEquals("CLIENT", saved.getValue().getRole());
        assertEquals(WalletService.INITIAL_BALANCE, saved.getValue().getBalance());
        assertEquals("CLIENT", response.getUser().getRole());
    }

    @Test
    void registerAsProfessionalGrantsFreeServices() {
        when(users.findByEmail("nuevo@test.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("password123")).thenReturn("hash");
        stubNewUser();

        service.register(registerRequest("professional"));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users, atLeastOnce()).save(saved.capture());
        // El registro LOCAL permite elegir PROFESSIONAL.
        // Los 3 servicios gratis vienen por defecto (subscriptionPlan=FREE, status=NONE).
        assertEquals("PROFESSIONAL", saved.getValue().getRole());
        assertEquals(WalletService.INITIAL_BALANCE, saved.getValue().getBalance());
        assertEquals("FREE", saved.getValue().getSubscriptionPlan());
        assertEquals("NONE", saved.getValue().getSubscriptionStatus());
    }

    @Test
    void registerWithInvalidRoleIsRejected() {
        when(users.findByEmail("nuevo@test.com")).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.register(registerRequest("ADMIN")));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    @Test
    void newGoogleAccountDefaultsToClient() {
        AuthService spyService = spy(service);
        doReturn(googlePayload("google@test.com", true, "Ana Google"))
            .when(spyService).verifyGoogleToken("id-token");
        when(users.findByEmail("google@test.com")).thenReturn(Optional.empty());
        stubNewUser();

        GoogleLoginRequest req = new GoogleLoginRequest();
        req.idToken = "id-token";
        req.mode = "REGISTER";

        AuthResponse response = spyService.loginWithGoogle(req);

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users, atLeastOnce()).save(saved.capture());
        assertEquals("CLIENT", saved.getValue().getRole());
        assertEquals(WalletService.INITIAL_BALANCE, saved.getValue().getBalance());
        assertEquals("GOOGLE", saved.getValue().getAuthProvider());
        assertEquals("CLIENT", response.getUser().getRole());
    }

    @Test
    void newGoogleAccountIgnoresRoleSentByApp() {
        AuthService spyService = spy(service);
        doReturn(googlePayload("google@test.com", true, "Ana Google"))
            .when(spyService).verifyGoogleToken("id-token");
        when(users.findByEmail("google@test.com")).thenReturn(Optional.empty());
        stubNewUser();

        GoogleLoginRequest req = new GoogleLoginRequest();
        req.idToken = "id-token";
        req.mode = "REGISTER";
        req.role = "PROFESSIONAL"; // ignorado por el backend

        spyService.loginWithGoogle(req);

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users, atLeastOnce()).save(saved.capture());
        // La cuenta nueva de Google SIEMPRE nace CLIENT
        assertEquals("CLIENT", saved.getValue().getRole());
    }

    @Test
    void existingGoogleAccountKeepsItsRole() {
        AuthService spyService = spy(service);
        doReturn(googlePayload("google@test.com", true, "Ana Google"))
            .when(spyService).verifyGoogleToken("id-token");
        User existing = new User();
        existing.setId("u1");
        existing.setEmail("google@test.com");
        existing.setRole("CLIENT");
        existing.setAuthProvider("GOOGLE");
        when(users.findByEmail("google@test.com")).thenReturn(Optional.of(existing));

        GoogleLoginRequest req = new GoogleLoginRequest();
        req.idToken = "id-token";
        req.mode = "LOGIN";
        req.role = "PROFESSIONAL";

        AuthResponse response = spyService.loginWithGoogle(req);

        assertEquals("CLIENT", response.getUser().getRole());
    }

    @Test
    void loginDeactivatedAccountIsRejectedEvenWithCorrectPassword() {
        User user = new User();
        user.setId("u1");
        user.setEmail("ana@test.com");
        user.setPasswordHash("hash");
        user.setAuthProvider("LOCAL");
        user.setAccountStatus(User.STATUS_DEACTIVATED);
        user.setPurgeAt(System.currentTimeMillis() + 86_400_000L);
        when(users.findByEmail("ana@test.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("password123", "hash")).thenReturn(true);

        LoginRequest req = new LoginRequest();
        req.setEmail("ana@test.com");
        req.setPassword("password123");

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.login(req));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
    }

    @Test
    void loginWithBlockedAccountIsRejectedAfterPasswordCheck() {
        User user = new User();
        user.setId("u1");
        user.setEmail("ana@test.com");
        user.setPasswordHash("hash");
        user.setAuthProvider("LOCAL");
        user.setAccountStatus(User.STATUS_BLOCKED);
        when(users.findByEmail("ana@test.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("password123", "hash")).thenReturn(true);

        LoginRequest req = new LoginRequest();
        req.setEmail("ana@test.com");
        req.setPassword("password123");

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.login(req));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
        assertTrue(ex.getReason().contains("bloqueada"));
    }

    @Test
    void loginIncrementsTokenVersionAndInvalidatesPreviousSession() {
        User user = new User();
        user.setId("u1");
        user.setEmail("ana@test.com");
        user.setRole("CLIENT");
        user.setPasswordHash("hash");
        user.setAuthProvider("LOCAL");
        user.setTokenVersion(4);
        user.setCurrentRefreshJti("old-jti");
        when(users.findByEmail("ana@test.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("password123", "hash")).thenReturn(true);
        when(users.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

        LoginRequest req = new LoginRequest();
        req.setEmail("ana@test.com");
        req.setPassword("password123");

        service.login(req);

        assertEquals(5, user.getTokenVersion());
        assertTrue(user.getCurrentRefreshJti() != null);
        assertTrue(!"old-jti".equals(user.getCurrentRefreshJti()));
    }

    @Test
    void existingGoogleLoginIncrementsTokenVersionAndInvalidatesPreviousSession() {
        AuthService spyService = spy(service);
        doReturn(googlePayload("google@test.com", true, "Ana Google"))
            .when(spyService).verifyGoogleToken("id-token");
        User existing = new User();
        existing.setId("u1");
        existing.setEmail("google@test.com");
        existing.setRole("CLIENT");
        existing.setAuthProvider("GOOGLE");
        existing.setTokenVersion(2);
        existing.setCurrentRefreshJti("old-jti");
        when(users.findByEmail("google@test.com")).thenReturn(Optional.of(existing));
        when(users.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

        GoogleLoginRequest req = new GoogleLoginRequest();
        req.idToken = "id-token";
        req.mode = "LOGIN";

        spyService.loginWithGoogle(req);

        assertEquals(3, existing.getTokenVersion());
        assertTrue(existing.getCurrentRefreshJti() != null);
        assertTrue(!"old-jti".equals(existing.getCurrentRefreshJti()));
    }

    @Test
    void refreshFromReplacedSessionDoesNotRevokeCurrentSession() {
        User user = refreshUser("jti-b");
        user.setTokenVersion(3);
        Claims claims = mock(Claims.class);
        when(claims.getSubject()).thenReturn("u1");
        when(claims.get("ver", Integer.class)).thenReturn(2);
        when(jwtService.parseValidRefreshToken("rt")).thenReturn(claims);
        when(users.findById("u1")).thenReturn(Optional.of(user));

        SessionReplacedException ex = assertThrows(SessionReplacedException.class,
            () -> service.refresh("rt"));

        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatusCode());
        assertEquals(3, user.getTokenVersion());
        assertEquals("jti-b", user.getCurrentRefreshJti());
        verify(users, never()).save(any(User.class));
    }

    @Test
    void reactivateWithinGraceRestoresAccountAndRevokesOldTokens() {
        User user = new User();
        user.setId("u1");
        user.setEmail("ana@test.com");
        user.setPasswordHash("hash");
        user.setAuthProvider("LOCAL");
        user.setAccountStatus(User.STATUS_DEACTIVATED);
        user.setDeactivatedAt(1_000L);
        user.setPurgeAt(System.currentTimeMillis() + 86_400_000L);
        when(users.findByEmail("ana@test.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("password123", "hash")).thenReturn(true);
        when(users.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

        LoginRequest req = new LoginRequest();
        req.setEmail("ana@test.com");
        req.setPassword("password123");

        AuthResponse response = service.reactivate(req);

        assertEquals(User.STATUS_ACTIVE, user.getAccountStatus());
        assertEquals(null, user.getDeactivatedAt());
        assertEquals(null, user.getPurgeAt());
        assertEquals(1, user.getTokenVersion());
        assertEquals(User.STATUS_ACTIVE, response.getUser().getAccountStatus());
    }

    @Test
    void reactivateAfterGraceWindowIsRejected() {
        User user = new User();
        user.setId("u1");
        user.setEmail("ana@test.com");
        user.setPasswordHash("hash");
        user.setAuthProvider("LOCAL");
        user.setAccountStatus(User.STATUS_DEACTIVATED);
        user.setPurgeAt(System.currentTimeMillis() - 1_000L);
        when(users.findByEmail("ana@test.com")).thenReturn(Optional.of(user));

        LoginRequest req = new LoginRequest();
        req.setEmail("ana@test.com");
        req.setPassword("password123");

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.reactivate(req));
        assertEquals(HttpStatus.GONE, ex.getStatusCode());
    }

    @Test
    void logoutWithMatchingVersionRevokesTokens() {
        User user = new User();
        user.setId("u1");
        user.setTokenVersion(2);
        when(users.findById("u1")).thenReturn(Optional.of(user));
        when(users.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

        assertTrue(service.logout("u1", 2));
        assertEquals(3, user.getTokenVersion());
    }

    @Test
    void logoutWithStaleVersionDoesNotRevokeAgain() {
        User user = new User();
        user.setId("u1");
        user.setTokenVersion(5);
        when(users.findById("u1")).thenReturn(Optional.of(user));

        assertFalse(service.logout("u1", 2));
        assertEquals(5, user.getTokenVersion());
        verify(users, never()).save(any(User.class));
    }

    @Test
    void logoutUnknownUserIsNoOp() {
        when(users.findById("missing")).thenReturn(Optional.empty());

        assertFalse(service.logout("missing", 0));
        verify(users, never()).save(any(User.class));
    }

    private User refreshUser(String storedJti) {
        User user = new User();
        user.setId("u1");
        user.setEmail("ana@test.com");
        user.setRole("CLIENT");
        user.setTokenVersion(2);
        user.setCurrentRefreshJti(storedJti);
        return user;
    }

    private Claims refreshClaims(String jti) {
        Claims claims = mock(Claims.class);
        when(claims.getSubject()).thenReturn("u1");
        when(claims.get("ver", Integer.class)).thenReturn(2);
        when(claims.getId()).thenReturn(jti);
        return claims;
    }

    @Test
    void refreshWithCurrentJtiRotatesToNewJti() {
        User user = refreshUser("jti-1");
        Claims claims = refreshClaims("jti-1");
        when(jwtService.parseValidRefreshToken("rt")).thenReturn(claims);
        when(users.findById("u1")).thenReturn(Optional.of(user));
        when(users.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

        service.refresh("rt");

        assertEquals(2, user.getTokenVersion());
        assertTrue(user.getCurrentRefreshJti() != null && !"jti-1".equals(user.getCurrentRefreshJti()));
    }

    @Test
    void refreshWithReusedOldJtiRevokesWholeSession() {
        User user = refreshUser("jti-2");
        Claims claims = refreshClaims("jti-1");
        when(jwtService.parseValidRefreshToken("rt")).thenReturn(claims);
        when(users.findById("u1")).thenReturn(Optional.of(user));
        when(users.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.refresh("rt"));

        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatusCode());
        assertEquals(3, user.getTokenVersion());
        assertEquals(null, user.getCurrentRefreshJti());
    }

    @Test
    void refreshLegacyTokenWithoutJtiRotates() {
        User user = refreshUser(null);
        Claims claims = refreshClaims(null);
        when(jwtService.parseValidRefreshToken("rt")).thenReturn(claims);
        when(users.findById("u1")).thenReturn(Optional.of(user));
        when(users.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

        service.refresh("rt");

        assertEquals(2, user.getTokenVersion());
        assertTrue(user.getCurrentRefreshJti() != null);
    }
}