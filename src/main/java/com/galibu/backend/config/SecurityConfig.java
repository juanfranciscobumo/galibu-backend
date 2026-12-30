package com.galibu.backend.config;

import com.galibu.backend.config.RateLimitFilter;
import com.galibu.backend.security.JwtAuthFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /**
     * Cadena exclusiva del dashboard de monitoreo: login por formulario con
     * un usuario en memoria. No afecta la API (que sigue siendo JWT).
     */
    @Bean
    @Order(1)
    public SecurityFilterChain monitorFilterChain(
        HttpSecurity http,
        @Value("${app.monitor.username:monitor}") String monitorUser,
        @Value("${app.monitor.password:}") String monitorPassword,
        @Value("${app.monitor.remember-me-key:}") String monitorRememberMeKey,
        @Value("${SESSION_COOKIE_SECURE:false}") boolean sessionCookieSecure
    ) throws Exception {
        String safeMonitorPassword = monitorPassword == null || monitorPassword.isBlank()
            ? java.util.UUID.randomUUID().toString()
            : monitorPassword;
        String safeRememberMeKey = monitorRememberMeKey == null || monitorRememberMeKey.isBlank()
            ? java.util.UUID.randomUUID().toString()
            : monitorRememberMeKey;
        UserDetails user = User.withUsername(monitorUser)
            .password(new BCryptPasswordEncoder().encode(safeMonitorPassword))
            .roles("MONITOR")
            .build();
        InMemoryUserDetailsManager userDetailsManager = new InMemoryUserDetailsManager(user);
        CookieCsrfTokenRepository csrfTokenRepository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfTokenRepository.setCookieCustomizer(cookie -> cookie
            .sameSite("Strict")
            .secure(sessionCookieSecure));
        http
            .securityMatcher("/monitor/**", "/api/monitor/**")
            .csrf(csrf -> csrf
                .csrfTokenRepository(csrfTokenRepository)
                // Form `_csrf` + XSRF-TOKEN raw + X-XSRF-TOKEN usan token bruto.
                // XOR sólo si renderizado `_csrf` enmascarado server-side.
                .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
            .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class)
            .headers(headers -> headers
                .contentTypeOptions(Customizer.withDefaults())
                // El monitor incrusta el prototipo (/monitor/prototipo/) en un iframe del mismo origen.
                .frameOptions(frame -> frame.sameOrigin())
                .referrerPolicy(referrer -> referrer.policy(
                    ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                .permissionsPolicyHeader(permissions -> permissions.policy(
                    "camera=(), microphone=(), geolocation=(), payment=(), usb=()"))
                .contentSecurityPolicy(csp -> csp.policyDirectives(
                    "default-src 'self'; " +
                    "script-src 'self' 'unsafe-inline'; " +
                    "style-src 'self' 'unsafe-inline'; " +
                    "img-src 'self' data: https:; " +
                    "connect-src 'self'; " +
                    "form-action 'self'; " +
                    "frame-ancestors 'self'; " +
                    "base-uri 'none'"))
                .httpStrictTransportSecurity(hsts -> hsts
                    .includeSubDomains(true)
                    .maxAgeInSeconds(31536000)))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/monitor/login").permitAll()
                .anyRequest().hasRole("MONITOR"))
            .sessionManagement(sm -> sm
                .sessionFixation().migrateSession())
            .rememberMe(rm -> rm
                .key(safeRememberMeKey)
                .tokenValiditySeconds(30 * 24 * 60 * 60)
                .alwaysRemember(true)
                .userDetailsService(userDetailsManager))
            .formLogin(form -> form
                .loginPage("/monitor/login")
                .loginProcessingUrl("/monitor/login")
                .defaultSuccessUrl("/monitor", true)
                .failureUrl("/monitor/login?error")
                .permitAll())
            .logout(logout -> logout
                .logoutUrl("/monitor/logout")
                .logoutSuccessUrl("/monitor/login?logout")
                .permitAll())
            .exceptionHandling(e -> e.authenticationEntryPoint((request, response, ex) -> {
                if (request.getRequestURI().startsWith("/api/monitor")) {
                    response.setStatus(401);
                } else {
                    response.sendRedirect("/monitor/login");
                }
            }))
            .userDetailsService(userDetailsManager);
        return http.build();
    }

    @Bean
    @Order(2)
    public SecurityFilterChain filterChain(HttpSecurity http, JwtAuthFilter jwtFilter, RateLimitFilter rateLimitFilter) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .headers(headers -> headers
                .contentTypeOptions(Customizer.withDefaults())
                .frameOptions(frame -> frame.deny())
                .referrerPolicy(referrer -> referrer.policy(
                    ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                .httpStrictTransportSecurity(hsts -> hsts
                    .includeSubDomains(true)
                    .maxAgeInSeconds(31536000))
                .cacheControl(Customizer.withDefaults()))
            .exceptionHandling(e -> e.authenticationEntryPoint((request, response, ex) -> {
                response.setStatus(401);
                response.setContentType("application/json;charset=UTF-8");
                response.setCharacterEncoding("UTF-8");
                response.getWriter().write(
                    "{\"status\":401,\"error\":\"Unauthorized\",\"message\":\"Autenticación requerida\"}");
            }))
            .authorizeHttpRequests(auth -> auth
                // Ingesta pública de logs (POST) sí, lectura (GET) no: el monitor
                // usa su propia ruta protegida /api/monitor/front-logs.
                .requestMatchers(org.springframework.http.HttpMethod.GET, "/api/front-logs").hasRole("MONITOR")
                .requestMatchers(org.springframework.http.HttpMethod.POST, "/api/geo/**").hasAnyRole("PROFESSIONAL", "BOTH")
                .requestMatchers(
                    "/api/auth/register",
                    "/api/auth/login",
                    "/api/auth/google",
                    "/api/auth/reactivate",
                    "/api/auth/reactivate-google",
                    "/api/auth/logout",
                    "/api/auth/refresh",
                    "/api/auth/forgot-password",
                    "/api/auth/reset-password",
                    "/api/geo/**",
                    "/api/config/public",
                    "/api/front-logs",
                    "/api/wallet/bold/webhook",
                    "/actuator/health",
                    "/",
                    "/error")
                .permitAll()
                .anyRequest().authenticated())
            .addFilterBefore(rateLimitFilter, UsernamePasswordAuthenticationFilter.class)
            .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
