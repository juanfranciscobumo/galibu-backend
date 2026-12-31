package com.galibu.backend.monitor;

import com.galibu.backend.notifications.NotificationService;
import com.google.firebase.FirebaseApp;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;

/** API que alimenta el dashboard de monitoreo. */
@RestController
@RequestMapping("/api/monitor")
public class MonitorController {

    private final RequestMetrics metrics;
    private final JvmMetrics jvm;
    private final DatabaseMetrics database;
    private final LogCapture logCapture;
    private final EndpointCatalog catalog;
    private final RequestTraceStore traces;
    private final FrontLogStore frontLogs;
    private final AppStatsService appStats;
    private final JdbcTemplate jdbc;
    private final AlertService alerts;
    private final MetricsHistoryStore metricsHistory;
    private final AppConfigService config;
    private final TestReportService testReport;
    private final NotificationService notifications;

    public MonitorController(
        RequestMetrics metrics,
        JvmMetrics jvm,
        DatabaseMetrics database,
        LogCapture logCapture,
        EndpointCatalog catalog,
        RequestTraceStore traces,
        FrontLogStore frontLogs,
        AppStatsService appStats,
        JdbcTemplate jdbc,
        AlertService alerts,
        MetricsHistoryStore metricsHistory,
        AppConfigService config,
        TestReportService testReport,
        NotificationService notifications
    ) {
        this.metrics = metrics;
        this.jvm = jvm;
        this.database = database;
        this.logCapture = logCapture;
        this.catalog = catalog;
        this.traces = traces;
        this.frontLogs = frontLogs;
        this.appStats = appStats;
        this.jdbc = jdbc;
        this.alerts = alerts;
        this.metricsHistory = metricsHistory;
        this.config = config;
        this.testReport = testReport;
        this.notifications = notifications;
    }

    /**
     * Envía un push de prueba a los dispositivos registrados de un usuario.
     * Útil para verificar Firebase Admin y el token FCM de un teléfono concreto
     * sin esperar a un evento real del ciclo de vida del servicio.
     */
    @PostMapping("/push-test")
    public Map<String, Object> pushTest(
        @RequestParam String userId,
        @RequestParam(defaultValue = "Prueba de Bues App") String title,
        @RequestParam(defaultValue = "Si ves esto, las notificaciones push funcionan.") String body
    ) {
        var report = notifications.send(userId, title, body, null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("firebase", FirebaseApp.getApps().isEmpty() ? "deshabilitado" : "inicializado");
        out.put("tokens", report.tokens());
        out.put("sent", report.sent());
        out.put("errors", report.errors());
        return out;
    }

    @GetMapping("/data")
    public Map<String, Object> data() {
        Map<String, Object> snapshot = metrics.snapshot();
        mergeCatalog(snapshot);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("serverTime", System.currentTimeMillis());
        out.put("metrics", snapshot);
        out.put("jvm", jvm.snapshot());
        out.put("db", database.snapshot());
        out.put("logs", logCapture.summary());
        out.put("traces", traces.summary());
        return out;
    }

    /** Resumen de APIs filtrado por rango de fechas y endpoint (pestaña APIs). */
    @GetMapping("/apis-summary")
    public Map<String, Object> apisSummary(
        @RequestParam(required = false) Long from,
        @RequestParam(required = false) Long to,
        @RequestParam(required = false) String endpoint
    ) {
        return metrics.filteredSummary(
            from == null ? 0 : from, to == null ? 0 : to, endpoint);
    }

    /** Lista/resumen de transacciones. Acepta búsqueda por request id o texto. */
    @GetMapping("/traces")
    public Map<String, Object> traces(
        @RequestParam(value = "q", required = false) String query,
        @RequestParam(value = "requestId", required = false) String requestId,
        @RequestParam(value = "errors", defaultValue = "false") boolean onlyErrors,
        @RequestParam(value = "from", required = false) Long from,
        @RequestParam(value = "to", required = false) Long to,
        @RequestParam(value = "endpoint", required = false) String endpoint,
        @RequestParam(defaultValue = "40") int limit
    ) {
        String needle = requestId != null && !requestId.isBlank() ? requestId : query;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("query", needle == null ? "" : needle);
        out.put("items", traces.search(
            needle, onlyErrors, from, to, endpoint, Math.max(1, Math.min(limit, 100))));
        out.put("summary", traces.summary());
        out.put("endpoints", traces.endpoints());
        return out;
    }

    @GetMapping("/traces/{requestId}")
    public ResponseEntity<Map<String, Object>> trace(@PathVariable String requestId) {
        Map<String, Object> detail = traces.detail(requestId);
        return detail == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(detail);
    }

    @GetMapping("/front-logs")
    public Map<String, Object> frontLogs(
        @RequestParam(defaultValue = "ALL") String level,
        @RequestParam(defaultValue = "ALL") String app,
        @RequestParam(value = "q", required = false) String query,
        @RequestParam(defaultValue = "300") int limit
    ) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", frontLogs.recent(level, app, query, Math.max(1, Math.min(limit, 500))));
        out.put("summary", frontLogs.summary());
        out.put("status", frontLogs.status());
        return out;
    }

    @GetMapping("/app-stats")
    public Map<String, Object> appStats() {
        return appStats.snapshot();
    }

    /** Busca usuarios por id, email o nombre para el buscador del perfil 360. */
    @GetMapping("/users")
    public Map<String, Object> users(@RequestParam(defaultValue = "") String q) {
        String like = "%" + q.trim() + "%";
        List<Map<String, Object>> items = jdbc.queryForList(
            "select id, name, email, role, subscription_plan from users"
                + " where id like ? or email like ? or name like ?"
                + " order by created_at desc limit 20",
            like, like, like);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items);
        return out;
    }

    /**
     * Perfil 360 de un usuario: datos de cuenta, suscripción, solicitudes como
     * cliente y como profesional, ofertas, calificaciones, logs del front y
     * trazas del backend. Útil para depurar un usuario concreto desde el monitor.
     */
    @GetMapping("/user-profile/{userId}")
    public Map<String, Object> userProfile(@PathVariable String userId) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("userId", userId);

        try {
            Map<String, Object> user = jdbc.queryForMap(
                "select id, name, email, phone, role, auth_provider, is_verified, rating, completed_jobs, balance,"
                    + " subscription_plan, subscription_status, subscription_expires_at, department, municipality,"
                    + " work_category, hourly_rate, created_at, updated_at,"
                    + " account_status, professional_blocked, blocked_at, blocked_reason,"
                    + " custom_monthly_price, custom_yearly_price from users where id = ?",
                userId);
            out.put("user", user);
        } catch (Exception ex) {
            out.put("user", Map.of("error", ex.getMessage()));
        }

        try {
            List<Map<String, Object>> subs = jdbc.queryForList(
                "select id, plan, status, amount, started_at, expires_at, bold_order_id, created_at, updated_at from subscriptions where user_id = ? order by created_at desc",
                userId);
            out.put("subscriptions", subs);
        } catch (Exception ex) {
            out.put("subscriptions", List.of(Map.of("error", ex.getMessage())));
        }

        try {
            List<Map<String, Object>> jobsAsClient = jdbc.queryForList(
                "select id, title, category, status, budget_min, final_price, professional_id, professional_name, created_at, updated_at from jobs where client_id = ? order by created_at desc limit 20",
                userId);
            out.put("jobsAsClient", jobsAsClient);
        } catch (Exception ex) {
            out.put("jobsAsClient", List.of(Map.of("error", ex.getMessage())));
        }

        try {
            List<Map<String, Object>> jobsAsPro = jdbc.queryForList(
                "select id, title, category, status, budget_min, final_price, client_id, client_name, created_at, updated_at from jobs where professional_id = ? order by created_at desc limit 20",
                userId);
            out.put("jobsAsProfessional", jobsAsPro);
        } catch (Exception ex) {
            out.put("jobsAsProfessional", List.of(Map.of("error", ex.getMessage())));
        }

        try {
            List<Map<String, Object>> ratingsGiven = jdbc.queryForList(
                "select id, job_id, rated_id, stars, comment, created_at from ratings where rater_id = ? order by created_at desc limit 20",
                userId);
            out.put("ratingsGiven", ratingsGiven);
        } catch (Exception ex) {
            out.put("ratingsGiven", List.of(Map.of("error", ex.getMessage())));
        }

        try {
            List<Map<String, Object>> ratingsReceived = jdbc.queryForList(
                "select id, job_id, rater_id, stars, comment, created_at from ratings where rated_id = ? order by created_at desc limit 20",
                userId);
            out.put("ratingsReceived", ratingsReceived);
        } catch (Exception ex) {
            out.put("ratingsReceived", List.of(Map.of("error", ex.getMessage())));
        }

        try {
            List<Map<String, Object>> frontLogsItems = frontLogs.recentExtended(
                "ALL", "ALL", null, userId, null, null, null, null, null, null,
                null, null, 100);
            out.put("frontLogs", frontLogsItems);
            Set<String> devices = new java.util.LinkedHashSet<>();
            for (Map<String, Object> item : frontLogsItems) {
                Object device = item.get("device");
                if (device != null && !String.valueOf(device).isBlank()) {
                    devices.add(String.valueOf(device));
                }
            }
            out.put("devices", new ArrayList<>(devices));
        } catch (Exception ex) {
            out.put("frontLogs", List.of(Map.of("error", ex.getMessage())));
            out.put("devices", List.of());
        }

        try {
            List<Map<String, Object>> userTraces = traces.searchByUserId(userId, 50);
            out.put("traces", userTraces);
        } catch (Exception ex) {
            out.put("traces", List.of(Map.of("error", ex.getMessage())));
        }

        return out;
    }

    @GetMapping("/alerts")
    public Map<String, Object> alerts() {
        return alerts.current();
    }

    @PostMapping("/alerts/{id}/ack")
    public Map<String, Object> acknowledgeAlert(@PathVariable long id) {
        alerts.acknowledge(id);
        return Map.of("ok", true, "id", id);
    }

    @GetMapping("/alerts/history")
    public Map<String, Object> alertHistory(@RequestParam(defaultValue = "100") int limit) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", alerts.history(limit));
        return out;
    }

    @GetMapping("/metrics-history")
    public Map<String, Object> metricsHistory(@RequestParam(defaultValue = "24") int hours) {
        int window = Math.max(1, Math.min(hours, 168));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("hours", window);
        out.put("items", metricsHistory.recent(window));
        return out;
    }

    @GetMapping("/config")
    public Map<String, Object> config() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", config.list());
        return out;
    }

    @PutMapping("/config/{key}")
    public Map<String, Object> updateConfig(
        @PathVariable String key,
        @RequestBody Map<String, Object> body
    ) {
        String value = body == null ? null : String.valueOf(body.get("value"));
        Object changedByRaw = body == null ? null : body.get("changedBy");
        String changedBy = changedByRaw == null ? null : String.valueOf(changedByRaw);
        Map<String, Object> updated = config.update(key, value, changedBy);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("item", updated);
        return out;
    }

    @GetMapping("/config/audit")
    public Map<String, Object> configAudit(@RequestParam(defaultValue = "100") int limit) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", config.audit(limit));
        return out;
    }

    @GetMapping("/tests")
    public Map<String, Object> tests() {
        return testReport.summary();
    }
    /**
     * Agrega al listado de métricas las rutas registradas que todavía no han
     * recibido tráfico, para poder ver la cobertura completa de la API.
     */
    @SuppressWarnings("unchecked")
    private void mergeCatalog(Map<String, Object> snapshot) {
        List<Map<String, Object>> used = (List<Map<String, Object>>) snapshot.get("endpoints");
        Map<String, Map<String, Object>> pending = new LinkedHashMap<>();
        for (Map<String, Object> row : used) {
            pending.put(row.get("method") + " " + row.get("path"), row);
        }
        List<Map<String, Object>> all = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (EndpointCatalog.Endpoint endpoint : catalog.endpoints()) {
            String key = endpoint.key();
            if (!seen.add(key)) {
                continue;
            }
            Map<String, Object> row = pending.remove(key);
            if (row == null) {
                row = emptyEndpoint(endpoint);
            }
            row.put("registered", true);
            all.add(row);
        }
        for (Map<String, Object> row : pending.values()) {
            row.put("registered", false);
            all.add(row);
        }
        snapshot.put("endpoints", all);
        snapshot.put("catalogSize", seen.size());
    }

    private static Map<String, Object> emptyEndpoint(EndpointCatalog.Endpoint endpoint) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("method", endpoint.method());
        row.put("path", endpoint.path());
        row.put("count", 0L);
        row.put("errors", 0L);
        row.put("rps", 0.0);
        row.put("avgMs", 0.0);
        row.put("p95Ms", 0L);
        row.put("maxMs", 0L);
        row.put("lastStatus", 0);
        row.put("lastMs", 0L);
        row.put("lastAt", 0L);
        return row;
    }

    @GetMapping("/logs")
    public List<Map<String, Object>> logs(
        @RequestParam(defaultValue = "ALL") String level,
        @RequestParam(defaultValue = "250") int limit
    ) {
        return logCapture.recent(level, Math.max(1, Math.min(limit, 600)));
    }

    @PostMapping("/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset() {
        metrics.reset();
        traces.clear();
    }
}
