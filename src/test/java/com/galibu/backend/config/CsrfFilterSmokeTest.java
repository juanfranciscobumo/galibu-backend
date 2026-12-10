package com.galibu.backend.config;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

class CsrfFilterSmokeTest {

    @Test
    void realCsrfFilterPlusCsrfCookieFilterEmitsXsrfCookie() throws Exception {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookieCustomizer(cookie -> cookie.sameSite("Strict").secure(false));
        CsrfFilter csrfFilter = new CsrfFilter(repository);
        csrfFilter.setRequestHandler(new CsrfTokenRequestAttributeHandler());
        CsrfCookieFilter csrfCookieFilter = new CsrfCookieFilter();

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/monitor/login");
        request.setServletPath("/monitor/login");
        MockHttpServletResponse response = new MockHttpServletResponse();

        csrfFilter.doFilter(request, response, (ServletRequest req, ServletResponse res) ->
            csrfCookieFilter.doFilter(req, res, (ServletRequest req2, ServletResponse res2) -> { }));

        assertThat(response.getCookies()).anySatisfy(cookie -> {
            assertThat(cookie.getName()).isEqualTo("XSRF-TOKEN");
            assertThat(cookie.getValue()).isNotBlank();
            assertThat(cookie.isHttpOnly()).isFalse();
            assertThat(cookie.getAttribute("SameSite")).isEqualTo("Strict");
        });
    }
}
