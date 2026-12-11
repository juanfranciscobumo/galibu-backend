package com.galibu.backend.security;

import com.galibu.backend.users.User;
import com.galibu.backend.users.UserRepository;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserRepository users;

    public JwtAuthFilter(JwtService jwtService, UserRepository users) {
        this.jwtService = jwtService;
        this.users = users;
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain filterChain
    ) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7);
            try {
                Claims claims = jwtService.parseValidAccessToken(token);
                String uid = claims.getSubject();
                Integer tokenVersion = claims.get("ver", Integer.class);
                User user = users.findById(uid).orElse(null);
                int currentVersion = user == null ? -1 : user.getTokenVersion();
                if (user == null || !user.isActive()
                    || tokenVersion == null || tokenVersion != currentVersion) {
                    SecurityContextHolder.clearContext();
                } else {
                    // La autorización crítica se relee en servicios; el claim
                    // de rol se mantiene por compatibilidad, pero no basta.
                    String role = user.getRole();
                    var authorities = List.<SimpleGrantedAuthority>of(
                        new SimpleGrantedAuthority("ROLE_" + role));
                    var auth = new UsernamePasswordAuthenticationToken(uid, null, authorities);
                    SecurityContextHolder.getContext().setAuthentication(auth);
                }
            } catch (Exception ex) {
                SecurityContextHolder.clearContext();
            }
        }
        filterChain.doFilter(request, response);
    }
}
