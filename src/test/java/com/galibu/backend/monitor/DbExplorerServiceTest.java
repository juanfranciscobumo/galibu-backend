package com.galibu.backend.monitor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

class DbExplorerServiceTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final DbExplorerService service = new DbExplorerService(jdbc);

    @BeforeEach
    void setUp() {
        when(jdbc.queryForList(anyString())).thenAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("INFORMATION_SCHEMA.TABLES")) {
                return List.of(Map.of("name", "users"), Map.of("name", "jobs"));
            }
            return List.of();
        });
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("INFORMATION_SCHEMA.COLUMNS")) {
                return List.of(
                    Map.of("name", "id", "type", "varchar", "nullable", "NO", "colkey", "PRI", "extra", ""),
                    Map.of("name", "name", "type", "varchar", "nullable", "NO", "colkey", "", "extra", ""),
                    Map.of("name", "password_hash", "type", "varchar", "nullable", "YES", "colkey", "", "extra", ""),
                    Map.of("name", "token_version", "type", "int", "nullable", "NO", "colkey", "", "extra", ""));
            }
            if (sql.contains("SELECT * FROM")) {
                return List.of(Map.of(
                    "id", "u1", "name", "Ana", "password_hash", "$2a$10$secreto", "token_version", 3));
            }
            return List.of();
        });
        when(jdbc.queryForObject(anyString(), eq(Long.class))).thenReturn(5L);
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class))).thenReturn(1L);
    }

    @Test
    void listTablesReturnsMetadataTablesWithCounts() {
        var tables = service.listTables();

        assertEquals(2, tables.size());
        assertEquals("users", tables.get(0).name());
        assertEquals(5L, tables.get(0).rowCount());
    }

    @Test
    void rowsMaskSensitiveColumns() {
        var page = service.listRows("users", null, 0, 20);

        assertEquals(1L, page.total());
        assertEquals("***", page.rows().get(0).get("password_hash"));
        assertEquals("Ana", page.rows().get(0).get("name"));
        assertEquals(true, page.columns().stream()
            .filter(c -> c.name().equals("password_hash")).findFirst().orElseThrow().sensitive());
    }

    @Test
    void unknownTableIs404() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.tableDetail("nope"));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
    }

    @Test
    void deleteRowsDeletesEachPkAndRejectsEmptyBatch() {
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        int deleted = service.deleteRows("users",
            List.of(Map.of("id", "u1"), Map.of("id", "u2")), "monitor");

        assertEquals(2, deleted);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.deleteRows("users", List.of(), "monitor"));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    @Test
    void insertWithOnlySensitiveColumnsIsRejected() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.insertRow("users", Map.of("password_hash", "x"), "monitor"));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }
}
