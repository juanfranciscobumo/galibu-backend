package com.galibu.backend.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private static final String SECRET = "test-secret-that-is-long-enough-for-hs256-bits!!";

    private final JwtService jwtService = new JwtService(SECRET, 60, 30);

    @Test
    void accessTokenRoundTrip() {
        String token = jwtService.generateAccessToken("user-1", "a@test.com", "CLIENT");

        Claims claims = jwtService.parseValidAccessToken(token);

        assertEquals("user-1", claims.getSubject());
        assertEquals("a@test.com", claims.get("email", String.class));
        assertEquals("CLIENT", claims.get("role", String.class));
        assertEquals("access", claims.get("typ", String.class));
    }

    @Test
    void refreshTokenIsNotAcceptedAsAccess() {
        String refresh = jwtService.generateRefreshToken("user-1");

        assertThrows(JwtException.class, () -> jwtService.parseValidAccessToken(refresh));
    }

    @Test
    void tamperedTokenIsRejected() {
        String token = jwtService.generateAccessToken("user-1", "a@test.com", "CLIENT");
        String tampered = token.substring(0, token.length() - 2) + "ab";

        assertThrows(JwtException.class, () -> jwtService.parseValidAccessToken(tampered));
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        JwtService other = new JwtService("another-secret-long-enough-for-hs256-bits!!!!", 60, 30);
        String token = other.generateAccessToken("user-1", "a@test.com", "CLIENT");

        assertThrows(JwtException.class, () -> jwtService.parseValidAccessToken(token));
    }

    @Test
    void expiredAccessTokenCanBeParsedAllowingExpiredForLogout() {
        JwtService expiredIssuer = new JwtService(SECRET, -1, 30);
        String token = expiredIssuer.generateAccessToken("user-1", "a@test.com", "CLIENT", 3);

        assertThrows(ExpiredJwtException.class, () -> jwtService.parseValidAccessToken(token));

        Claims claims = jwtService.parseAccessTokenAllowingExpired(token);

        assertEquals("user-1", claims.getSubject());
        assertEquals(3, claims.get("ver", Integer.class));
        assertEquals("access", claims.get("typ", String.class));
    }

    @Test
    void tamperedExpiredAccessTokenIsStillRejected() {
        JwtService expiredIssuer = new JwtService(SECRET, -1, 30);
        String token = expiredIssuer.generateAccessToken("user-1", "a@test.com", "CLIENT", 3);
        int pos = token.length() - 5;
        char replacement = token.charAt(pos) == 'A' ? 'B' : 'A';
        String tampered = token.substring(0, pos) + replacement + token.substring(pos + 1);

        assertThrows(JwtException.class, () -> jwtService.parseAccessTokenAllowingExpired(tampered));
    }

    @Test
    void refreshTokenIsNotAcceptedAllowingExpired() {
        String refresh = jwtService.generateRefreshToken("user-1");

        assertThrows(JwtException.class, () -> jwtService.parseAccessTokenAllowingExpired(refresh));
    }

    @Test
    void refreshTokenRoundTrip() {
        String refresh = jwtService.generateRefreshToken("user-1");

        Claims claims = jwtService.parseValidRefreshToken(refresh);

        assertEquals("user-1", claims.getSubject());
        assertEquals("refresh", claims.get("typ", String.class));
        assertTrue(jwtService.getAccessExpiresInSeconds() > 0);
    }

    @Test
    void refreshTokenCarriesExplicitJti() {
        String token = jwtService.generateRefreshToken("user-1", 3, "jti-123");

        Claims claims = jwtService.parseValidRefreshToken(token);

        assertEquals("jti-123", claims.getId());
        assertEquals(3, claims.get("ver", Integer.class));
    }

    @Test
    void defaultRefreshTokensHaveDistinctNonNullJtis() {
        String first = jwtService.generateRefreshToken("user-1", 0);
        String second = jwtService.generateRefreshToken("user-1", 0);

        String firstJti = jwtService.parseValidRefreshToken(first).getId();
        String secondJti = jwtService.parseValidRefreshToken(second).getId();

        assertTrue(firstJti != null && !firstJti.isBlank());
        assertTrue(!firstJti.equals(secondJti));
    }
}
