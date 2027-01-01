package com.galibu.backend.common;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.galibu.backend.auth.SessionReplacedException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

class GlobalExceptionHandlerTest {

    @Test
    void sessionReplacedReturns401WithStableCode() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/api/auth/refresh");

        ResponseEntity<Map<String, Object>> response =
            new GlobalExceptionHandler().handleSessionReplaced(new SessionReplacedException(), request);

        assertEquals(401, response.getStatusCode().value());
        assertEquals(SessionReplacedException.CODE, response.getBody().get("code"));
        assertEquals(SessionReplacedException.MESSAGE, response.getBody().get("message"));
    }
}
