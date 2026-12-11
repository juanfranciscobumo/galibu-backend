package com.galibu.backend.monitor;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FrontLogStoreTest {

    @Test
    void allFiltersAreOptionalAndCanCombineAnyCriteria() {
        FrontLogStore store = new FrontLogStore();
        long at = System.currentTimeMillis();
        store.addAll(List.of(
            entry(at - 5000, "ERROR", "client", "fatal crash", "user-1", "Samsung SM-A54", "1.0.176", "Inicio", "app.start"),
            entry(at - 4000, "ERROR", "client", "fatal other", "user-2", "Xiaomi Redmi", "1.0.175", "Perfil", "app.stop"),
            entry(at - 3000, "INFO", "professional", "fatal crash", "user-1", "Samsung SM-A54", "1.0.176", "Inicio", "app.start"),
            entry(at - 2000, "WARN", "client", "warning", "user-1", "Samsung SM-A54", "1.0.176", "Inicio", "app.start")
        ));

        // No filters except `level=ALL`, app=ALL, blank rest.
        assertThat(filter(store, "ALL", "ALL", null, null, null, null, null, null, null, null, null, null)).hasSize(4);

        // Level only; all remaining fields blank/optional.
        assertThat(filter(store, "ERROR", "ALL", "", "", "", "", "", "", "", "", null, null)).hasSize(2);

        // `level=ERROR` + one optional field.
        assertThat(filter(store, "ERROR", "ALL", null, "user-1", null, null, null, null, null, null, null, null)).hasSize(1);

        // `level=ERROR` + app + query + userId + device + brand + model + version + screen + event + dates combined `AND`.
        assertThat(filter(
            store, "ERROR", "client", "fatal", "user-1", null, "Samsung", "SM-A54",
            "1.0.176", "Inicio", "app.start", at - 6000, at - 1000
        )).singleElement().satisfies(item -> assertThat(item.get("message")).isEqualTo("fatal crash"));

        // Free query can find message + case-insensitive substring + other built-in fields.
        assertThat(filter(store, "ALL", "ALL", "FATAL", null, null, null, null, null, null, null, null, null)).hasSize(3);
    }

    @Test
    void invalidBlankValuesBehaveAsNoRestrictionAndDateRangeIsInclusive() {
        FrontLogStore store = new FrontLogStore();
        long at = System.currentTimeMillis();
        store.addAll(List.of(entry(at, "ERROR", "client", "x", "u", "d", "v", "s", "e")));

        assertThat(filter(store, "ERROR", "", " ", "", "", "", "", "", "", "", at, at)).hasSize(1);
        assertThat(filter(store, "ERROR", null, " ", "", "", "", "", "", "", "", at, at)).hasSize(1);
        assertThat(filter(store, "ERROR", "ALL", "", "", "", "", "", "", "", "", at + 1, at + 1000)).isEmpty();
    }

    private static List<Map<String, Object>> filter(
        FrontLogStore store,
        String level,
        String app,
        String query,
        String userId,
        String device,
        String brand,
        String model,
        String version,
        String screen,
        String event,
        Long from,
        Long to
    ) {
        return store.recentExtended(level, app, query, userId, device, brand, model, version, screen, event, from, to, 500);
    }

    private static FrontLogEntry entry(
        long at, String level, String app, String message, String userId, String device, String version, String screen, String event
    ) {
        return new FrontLogEntry(
            at, level, app, "tag", message, "request-" + at, userId, "CLIENT", device, version, screen, event, Map.of()
        );
    }
}
