package com.galibu.backend.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

    private final SecretKey key;
    private final long accessMinutes;
    private final long refreshDays;

    public JwtService(
        @Value("${app.jwt.secret}") String secret,
        @Value("${app.jwt.access-minutes:60}") long accessMinutes,
        @Value("${app.jwt.refresh-days:30}") long refreshDays
    ) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("app.jwt.secret / JWT_SECRET debe ser aleatorio y tener al menos 32 bytes");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.accessMinutes = accessMinutes;
        this.refreshDays = refreshDays;
    }

    public String generateAccessToken(String userId, String email, String role) {
        return generateAccessToken(userId, email, role, 0);
    }

    public String generateAccessToken(String userId, String email, String role, int tokenVersion) {
        Instant now = Instant.now();
        return Jwts.builder()
            .subject(userId)
            .claim("email", email)
            .claim("role", role)
            .claim("typ", "access")
            .claim("ver", tokenVersion)
            .issuedAt(Date.from(now))
            .expiration(Date.from(now.plusSeconds(accessMinutes * 60)))
            .signWith(key)
            .compact();
    }

    public String generateRefreshToken(String userId) {
        return generateRefreshToken(userId, 0);
    }

    public String generateRefreshToken(String userId, int tokenVersion) {
        return generateRefreshToken(userId, tokenVersion, java.util.UUID.randomUUID().toString());
    }

    public String generateRefreshToken(String userId, int tokenVersion, String jti) {
        Instant now = Instant.now();
        return Jwts.builder()
            .id(jti)
            .subject(userId)
            .claim("typ", "refresh")
            .claim("ver", tokenVersion)
            .issuedAt(Date.from(now))
            .expiration(Date.from(now.plusSeconds(refreshDays * 24 * 60 * 60)))
            .signWith(key)
            .compact();
    }

    public Claims parseValidAccessToken(String token) {
        Claims claims = parse(token);
        if (!"access".equals(claims.get("typ", String.class))) {
            throw new JwtException("Not an access token");
        }
        return claims;
    }

    /**
     * Parsea un access token verificando firma y {@code typ}, pero tolerando
     * la expiración. Solo se usa en logout: permite revocar la sesión
     * (incrementar {@code tokenVersion}) aunque el access token ya haya
     * vencido, para que el refresh token tampoco sobreviva. Un token con
     * firma inválida sigue siendo rechazado (JJWT verifica la firma antes
     * de chequear la expiración).
     */
    public Claims parseAccessTokenAllowingExpired(String token) {
        try {
            return parseValidAccessToken(token);
        } catch (ExpiredJwtException e) {
            Claims claims = e.getClaims();
            if (claims == null || !"access".equals(claims.get("typ", String.class))) {
                throw new JwtException("Not an access token");
            }
            return claims;
        }
    }

    public Claims parseValidRefreshToken(String token) {
        Claims claims = parse(token);
        if (!"refresh".equals(claims.get("typ", String.class))) {
            throw new JwtException("Not a refresh token");
        }
        return claims;
    }

    private Claims parse(String token) {
        return Jwts.parser()
            .verifyWith(key)
            .build()
            .parseSignedClaims(token)
            .getPayload();
    }

    public long getAccessExpiresInSeconds() {
        return accessMinutes * 60;
    }
}
