package com.galibu.backend.monitor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RequestTraceStoreTest {

    private static RequestTraceStore.CallData call(
        String requestId,
        long at,
        String method,
        String path,
        int status,
        String responseBody
    ) {
        return new RequestTraceStore.CallData(
            requestId,
            at,
            method,
            path,
            status,
            12,
            "127.0.0.1",
            "user-1",
            "galibu",
            "android",
            "1.0.228",
            "Xiaomi",
            "okhttp/5.5.0",
            "application/json",
            "application/json",
            new byte[0],
            responseBody.getBytes(StandardCharsets.UTF_8)
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void retainsErrorTracesWhenSuccessTrafficFillsWindow() {
        RequestTraceStore store = new RequestTraceStore(new ObjectMapper());
        store.record(call(
            "err_402",
            1_000,
            "POST",
            "/api/jobs/chat_1/professional-accept",
            402,
            "{\"message\":\"Usaste tus 3 servicios gratis. Activa Bues Pro para seguir tomando trabajos.\"}"
        ));
        for (int i = 0; i < 350; i++) {
            store.record(call(
                "ok_" + i,
                2_000 + i,
                "GET",
                "/api/presence/users/u1",
                200,
                "{\"online\":false}"
            ));
        }

        assertNotNull(store.detail("err_402"));
        Map<String, Object> summary = store.summary();
        assertEquals(1, ((Number) summary.get("errorTransactions")).intValue());
        assertEquals(301, ((Number) summary.get("transactions")).intValue());

        List<Map<String, Object>> errorsOnly = store.search("", true, 10);
        assertEquals(1, errorsOnly.size());
        assertEquals("err_402", errorsOnly.get(0).get("requestId"));

        List<Map<String, Object>> byStatus = store.search("402", false, 10);
        assertTrue(byStatus.stream().anyMatch(t -> "err_402".equals(t.get("requestId"))));

        List<Map<String, Object>> byMessage = store.search("Bues Pro", false, 10);
        assertTrue(byMessage.stream().anyMatch(t -> "err_402".equals(t.get("requestId"))));

        List<Map<String, Object>> byPath = store.search("professional-accept", false, 10);
        assertTrue(byPath.stream().anyMatch(t -> "err_402".equals(t.get("requestId"))));

        Map<String, Object> detail = store.detail("err_402");
        List<Map<String, Object>> calls = (List<Map<String, Object>>) detail.get("calls");
        assertEquals(1, calls.size());
        assertEquals(402, ((Number) calls.get(0).get("status")).intValue());
    }

    @Test
    void capsRetainedErrorTraces() {
        RequestTraceStore store = new RequestTraceStore(new ObjectMapper());
        for (int i = 0; i < 160; i++) {
            store.record(call(
                "err_" + i,
                1_000 + i,
                "POST",
                "/api/jobs/" + i + "/professional-accept",
                402,
                "{\"message\":\"cuota agotada\"}"
            ));
        }

        assertEquals(150, ((Number) store.summary().get("errorTransactions")).intValue());
        assertNull(store.detail("err_0"));
        assertNotNull(store.detail("err_159"));
    }

    @Test
    void groupsCallsUnderSameRequestIdAndFlagsErrors() {
        RequestTraceStore store = new RequestTraceStore(new ObjectMapper());
        store.record(call("trx_1", 1_000, "GET", "/api/jobs/job_1", 200, "{\"id\":\"job_1\"}"));
        store.record(call("trx_1", 1_050, "POST", "/api/jobs/job_1/professional-accept", 402,
            "{\"message\":\"Activa Bues Pro\"}"));

        Map<String, Object> summary = store.search("trx_1", false, 5).get(0);
        assertEquals(2, ((Number) summary.get("calls")).intValue());
        assertEquals(1, ((Number) summary.get("errors")).intValue());
        assertEquals(402, ((Number) summary.get("lastStatus")).intValue());
        assertEquals(1, store.search("", true, 10).size());
    }
}
