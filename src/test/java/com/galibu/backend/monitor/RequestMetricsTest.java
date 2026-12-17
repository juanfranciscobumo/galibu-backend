package com.galibu.backend.monitor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RequestMetricsTest {

    @Test
    void normalizesDynamicSegments() {
        assertEquals("/api/jobs/{id}/bids",
            RequestMetrics.normalize("/api/jobs/job_82f8a94208594ac0bde79ff845292553/bids"));
        assertEquals("/api/users/{id}",
            RequestMetrics.normalize("/api/users/3552d9d7-1219-4bb5-829a-727a3bdb6422"));
        assertEquals("/api/geo/municipalities/{id}",
            RequestMetrics.normalize("/api/geo/municipalities/12"));
        assertEquals("/api/jobs", RequestMetrics.normalize("/api/jobs"));
        assertEquals("/api/jobs", RequestMetrics.normalize("/api/jobs?status=OPEN"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void aggregatesTrafficByEndpointAndStatus() {
        RequestMetrics metrics = new RequestMetrics();
        metrics.record("GET", "/api/jobs", 200, 10, "10.0.0.1");
        metrics.record("GET", "/api/jobs", 200, 30, "10.0.0.1");
        metrics.record("POST", "/api/jobs/job_abcdef123456/accept", 500, 90, "10.0.0.2");
        metrics.record("GET", "/api/monitor/data", 200, 1, "10.0.0.1");

        Map<String, Object> snapshot = metrics.snapshot();
        Map<String, Object> totals = (Map<String, Object>) snapshot.get("totals");
        assertEquals(3L, totals.get("requests"));
        assertEquals(1L, totals.get("errors"));
        assertEquals(43.33, (double) totals.get("avgMs"), 0.01);
        assertEquals(90L, totals.get("maxMs"));
        // Con solo 3 muestras el p95 (nearest-rank) cae en la máxima.
        assertEquals(90.0, (double) totals.get("p95Ms"), 0.001);

        List<Map<String, Object>> endpoints =
            (List<Map<String, Object>>) snapshot.get("endpoints");
        assertEquals(2, endpoints.size());
        Map<String, Object> top = endpoints.get(0);
        assertEquals("GET", top.get("method"));
        assertEquals("/api/jobs", top.get("path"));
        assertEquals(2L, top.get("count"));
        assertEquals(20.0, (double) top.get("avgMs"), 0.01);

        Map<String, Object> series = (Map<String, Object>) snapshot.get("series");
        List<Map<String, Object>> perSecond =
            (List<Map<String, Object>>) series.get("perSecond");
        assertEquals(120, perSecond.size());
        Map<String, Object> last = perSecond.get(perSecond.size() - 1);
        assertEquals(3L, last.get("count"));
        assertEquals(1L, last.get("errors"));

        List<Map<String, Object>> codes =
            (List<Map<String, Object>>) snapshot.get("statusCodes");
        assertTrue(codes.stream()
            .anyMatch(code -> ((Number) code.get("code")).intValue() == 500));

        assertEquals(3, ((List<?>) snapshot.get("recent")).size());
    }

    @Test
    @SuppressWarnings("unchecked")
    void keepsErrorDetailsAndIgnoresFavicon() {
        RequestMetrics metrics = new RequestMetrics();
        metrics.record("POST", "/api/auth/login", 400, 8, "10.0.0.5",
            "Validación fallida: email: no debe estar vacío", "trx_login_1");
        metrics.record("GET", "/favicon.ico", 404, 1, "10.0.0.5");

        Map<String, Object> snapshot = metrics.snapshot();
        Map<String, Object> totals = (Map<String, Object>) snapshot.get("totals");
        assertEquals(1L, totals.get("requests"));
        assertEquals(1L, totals.get("errors"));

        List<Map<String, Object>> errors =
            (List<Map<String, Object>>) snapshot.get("errors");
        assertEquals(1, errors.size());
        Map<String, Object> error = errors.get(0);
        assertEquals(400, ((Number) error.get("status")).intValue());
        assertEquals("/api/auth/login", error.get("path"));
        assertEquals("Validación fallida: email: no debe estar vacío", error.get("detail"));
        assertEquals("trx_login_1", error.get("requestId"));

        metrics.reset();
        assertEquals(0, ((List<?>) metrics.snapshot().get("errors")).size());
    }

    @Test
    @SuppressWarnings("unchecked")
    void resetClearsCounters() {
        RequestMetrics metrics = new RequestMetrics();
        metrics.record("GET", "/api/jobs", 200, 10, "10.0.0.1");

        metrics.reset();

        Map<String, Object> totals = (Map<String, Object>) metrics.snapshot().get("totals");
        assertEquals(0L, totals.get("requests"));
        assertEquals(0L, totals.get("errors"));
        assertEquals(0.0, (double) totals.get("avgMs"), 0.001);
    }

    @Test
    @SuppressWarnings("unchecked")
    void keepsExternalScanTrafficOutOfApiMetrics() {
        RequestMetrics metrics = new RequestMetrics();
        metrics.record("GET", "/api/jobs", 200, 10, "10.0.0.1");
        metrics.record("GET", "/", 401, 1, "45.198.224.125");
        metrics.recordExternal("GET", "/", 204, "45.198.224.125");
        metrics.recordExternal("GET", "/wp-login.php", 404, "172.233.20.229");

        Map<String, Object> snapshot = metrics.snapshot();
        Map<String, Object> totals = (Map<String, Object>) snapshot.get("totals");
        assertEquals(1L, totals.get("requests"));
        assertEquals(0L, totals.get("errors"));

        Map<String, Object> external = (Map<String, Object>) snapshot.get("external");
        assertEquals(2L, external.get("total"));
        List<Map<String, Object>> paths = (List<Map<String, Object>>) external.get("paths");
        assertEquals("GET /", paths.get(0).get("name"));
        assertEquals(1L, paths.get(0).get("count"));
        List<Map<String, Object>> clients = (List<Map<String, Object>>) external.get("clients");
        assertEquals(2, clients.size());
        assertEquals(2, ((List<?>) external.get("recent")).size());

        metrics.reset();
        Map<String, Object> afterReset = (Map<String, Object>) metrics.snapshot().get("external");
        assertEquals(0L, afterReset.get("total"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void filteredSummaryFiltersByEndpointAndRange() {
        RequestMetrics metrics = new RequestMetrics();
        metrics.record("GET", "/api/jobs", 200, 10, "10.0.0.1");
        metrics.record("GET", "/api/jobs", 500, 30, "10.0.0.1");
        metrics.record("POST", "/api/jobs/job_abcdef123456/accept", 200, 50, "10.0.0.2");

        long now = System.currentTimeMillis();

        Map<String, Object> all = metrics.filteredSummary(now - 60_000, now + 60_000, null);
        Map<String, Object> totals = (Map<String, Object>) all.get("totals");
        assertEquals(3L, totals.get("requests"));
        assertEquals(1L, totals.get("errors"));

        Map<String, Object> one = metrics.filteredSummary(now - 60_000, now + 60_000, "GET /api/jobs");
        Map<String, Object> oneTotals = (Map<String, Object>) one.get("totals");
        assertEquals(2L, oneTotals.get("requests"));
        assertEquals(1L, oneTotals.get("errors"));
        List<Map<String, Object>> rows = (List<Map<String, Object>>) one.get("endpoints");
        assertEquals(1, rows.size());
        assertEquals(2L, rows.get(0).get("count"));
        List<Map<String, Object>> filteredErrors = (List<Map<String, Object>>) one.get("errors");
        assertEquals(1, filteredErrors.size());

        Map<String, Object> past = metrics.filteredSummary(now - 3_600_000, now - 3_000_000, null);
        assertEquals(0L, ((Map<String, Object>) past.get("totals")).get("requests"));
    }
}
