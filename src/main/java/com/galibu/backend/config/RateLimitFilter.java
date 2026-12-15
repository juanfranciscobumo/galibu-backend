package com.galibu.backend.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Rate limiter simple para endpoints de autenticación.
 * Limita a 5 intentos por IP cada 60 segundos en /api/auth/login y /api/auth/register.
 *
 * OJO (instancia única): contadores en memoria del proceso; con N instancias
 * el límite efectivo se multiplica por N. Mover a Redis al escalar.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final int MAX_ATTEMPTS = 5;
    private static final int FRONT_LOG_MAX_BATCHES_PER_MINUTE = 120;
    private static final long WINDOW_MS = 60_000L;

    private final ConcurrentHashMap<String, List<Long>> attempts = new ConcurrentHashMap<>();

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain filterChain
    ) throws ServletException, IOException {
        String path = request.getRequestURI();
        boolean authPath = path.equals("/api/auth/login") || path.equals("/api/auth/register")
            || path.equals("/api/auth/google") || path.equals("/api/auth/forgot-password")
            || path.equals("/api/auth/reset-password")
            || path.equals("/api/auth/reactivate")
            || path.equals("/api/auth/reactivate-google");
        boolean frontLogs = path.equals("/api/front-logs");
        if (!authPath && !frontLogs) {
            filterChain.doFilter(request, response);
            return;
        }

        int maxAttempts = frontLogs ? FRONT_LOG_MAX_BATCHES_PER_MINUTE : MAX_ATTEMPTS;
        String ip = getClientIp(request);
        String attemptsKey = ip + "::" + (frontLogs ? "front-logs" : "auth");
        long now = System.currentTimeMillis();

        if (attempts.size() > 10_000) {
            attempts.forEach((key, value) -> {
                synchronized (value) {
                    value.removeIf(ts -> now - ts > WINDOW_MS);
                }
            });
            attempts.values().removeIf(List::isEmpty);
        }

        List<Long> timestamps = attempts.computeIfAbsent(attemptsKey, k -> new ArrayList<>());
        synchronized (timestamps) {
            // Remove expired entries
            timestamps.removeIf(ts -> now - ts > WINDOW_MS);

            if (timestamps.size() >= maxAttempts) {
                long oldest = timestamps.get(0);
                long retryAfter = (WINDOW_MS - (now - oldest)) / 1000;
                response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
                response.setContentType("application/json;charset=UTF-8");
                response.setCharacterEncoding("UTF-8");
                response.setHeader("Retry-After", String.valueOf(retryAfter));
                response.getWriter().write(
                    "{\"status\":429,\"error\":\"Too Many Requests\"," +
                    "\"message\":\"Demasiados intentos. Intenta de nuevo en " + retryAfter + " segundos.\"}");
                return;
            }

            timestamps.add(now);
        }

        filterChain.doFilter(request, response);
    }

    private String getClientIp(HttpServletRequest request) {
        // No confiar en X-Forwarded-For/X-Real-IP sin proxy verificado.
        // Configurar server.forward-headers-strategy + proxy que sobrescriba headers.
        String remoteAddr = request.getRemoteAddr();
        return remoteAddr == null || remoteAddr.isBlank() ? "unknown" : remoteAddr;
    }
}