package com.galibu.backend.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.filter.OncePerRequestFilter;

/** Fuerza renderizado/emisión del token CSRF aunque sea `CsrfToken` deferred. */
public final class CsrfCookieFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
        throws ServletException, IOException {
        CsrfToken csrfToken = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        if (csrfToken != null) {
            // `CsrfFilter` sólo persiste XSRF-TOKEN si se obtiene el token.
            // Sin esto, form login puede renderizar _csrf vacío + no emitir cookie.
            csrfToken.getToken();
        }
        filterChain.doFilter(request, response);
    }
}
