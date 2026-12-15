package com.galibu.backend.monitor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Explorador seguro de la base de datos para el monitor: lista tablas y
 * permite CRUD por fila usando su llave primaria.
 *
 * <p>Seguridad: los identificadores (tabla/columnas) solo salen de los
 * metadatos de INFORMATION_SCHEMA (nunca de texto libre del cliente), los
 * valores viajan parametrizados, no hay SQL libre ni DDL, las columnas
 * sensibles se enmascaran en lectura y no se pueden escribir desde la UI,
 * y cada mutación queda auditada en el log del backend (sin valores).</p>
 */
@Service
public class DbExplorerService {

    private static final Logger log = LoggerFactory.getLogger(DbExplorerService.class);

    private static final Set<String> SENSITIVE_COLUMNS = Set.of(
        "password_hash", "password", "token_hash", "current_refresh_jti", "secret_key", "api_key");

    private static final int MAX_PAGE_SIZE = 100;

    public record TableInfo(String name, long rowCount) {
    }

    public record ColumnInfo(
        String name, String type, boolean nullable, boolean pk, boolean autoIncrement, boolean sensitive) {
    }

    public record TableDetail(String name, List<ColumnInfo> columns, boolean hasPk) {
    }

    public record RowsPage(
        String table, List<ColumnInfo> columns, List<Map<String, Object>> rows,
        long total, int page, int size) {
    }

    private final JdbcTemplate jdbc;

    public DbExplorerService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<TableInfo> listTables() {
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT TABLE_NAME AS name FROM INFORMATION_SCHEMA.TABLES "
                + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_TYPE = 'BASE TABLE' "
                + "AND TABLE_NAME <> 'flyway_schema_history' ORDER BY TABLE_NAME");
        List<TableInfo> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String name = String.valueOf(row.get("name"));
            long count = -1;
            try {
                Long c = jdbc.queryForObject("SELECT COUNT(*) FROM " + quote(name), Long.class);
                count = c == null ? -1 : c;
            } catch (Exception ignored) {
                // Conteo best-effort (p. ej. vista sin permisos): se muestra -1.
            }
            out.add(new TableInfo(name, count));
        }
        return out;
    }

    public TableDetail tableDetail(String table) {
        TableMeta meta = requireTable(table);
        return new TableDetail(meta.name(), meta.columns(), !meta.pkColumns().isEmpty());
    }

    public RowsPage listRows(String table, String q, int page, int size) {
        TableMeta meta = requireTable(table);
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));

        StringBuilder where = new StringBuilder();
        List<Object> params = new ArrayList<>();
        if (q != null && !q.isBlank()) {
            List<String> searchable = meta.columns().stream()
                .filter(c -> isTextType(c.type()))
                .map(ColumnInfo::name)
                .toList();
            if (!searchable.isEmpty()) {
                where.append(" WHERE ");
                for (int i = 0; i < searchable.size(); i++) {
                    if (i > 0) {
                        where.append(" OR ");
                    }
                    where.append(quote(searchable.get(i))).append(" LIKE ?");
                    params.add("%" + q.trim() + "%");
                }
            }
        }

        Long total = jdbc.queryForObject(
            "SELECT COUNT(*) FROM " + quote(meta.name()) + where, Long.class, params.toArray());
        String orderBy = meta.pkColumns().isEmpty()
            ? quote(meta.columns().get(0).name())
            : String.join(", ", meta.pkColumns().stream().map(c -> quote(c.name())).toList());
        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(safeSize);
        pageParams.add(safePage * safeSize);
        List<Map<String, Object>> raw = jdbc.queryForList(
            "SELECT * FROM " + quote(meta.name()) + where
                + " ORDER BY " + orderBy + " LIMIT ? OFFSET ?",
            pageParams.toArray());

        List<Map<String, Object>> masked = new ArrayList<>(raw.size());
        for (Map<String, Object> row : raw) {
            Map<String, Object> copy = new LinkedHashMap<>();
            for (Map.Entry<String, Object> e : row.entrySet()) {
                copy.put(e.getKey(), isSensitive(e.getKey()) && e.getValue() != null ? "***" : e.getValue());
            }
            masked.add(copy);
        }
        return new RowsPage(meta.name(), meta.columns(), masked, total == null ? 0 : total, safePage, safeSize);
    }

    public Map<String, Object> insertRow(String table, Map<String, Object> values, String actor) {
        TableMeta meta = requireTable(table);
        Map<String, Object> writable = writableValues(meta, values, true);
        if (writable.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Sin valores válidos para insertar");
        }
        String columns = String.join(", ", writable.keySet().stream().map(DbExplorerService::quote).toList());
        String placeholders = String.join(", ", writable.keySet().stream().map(k -> "?").toList());
        String sql = "INSERT INTO " + quote(meta.name()) + " (" + columns + ") VALUES (" + placeholders + ")";
        List<Object> params = new ArrayList<>(writable.values());

        Map<String, Object> pkEcho = new LinkedHashMap<>();
        ColumnInfo autoPk = meta.pkColumns().stream().filter(ColumnInfo::autoIncrement).findFirst().orElse(null);
        if (autoPk != null && !writable.containsKey(autoPk.name())) {
            KeyHolder holder = new GeneratedKeyHolder();
            jdbc.update(con -> {
                var ps = con.prepareStatement(sql, new String[]{autoPk.name()});
                for (int i = 0; i < params.size(); i++) {
                    ps.setObject(i + 1, params.get(i));
                }
                return ps;
            }, holder);
            Number key = holder.getKey();
            pkEcho.put(autoPk.name(), key);
        } else {
            jdbc.update(sql, params.toArray());
        }
        for (ColumnInfo pk : meta.pkColumns()) {
            pkEcho.putIfAbsent(pk.name(), writable.get(pk.name()));
        }
        log.info("DB_EXPLORER accion=INSERT usuario={} tabla={} pk={}", actor, meta.name(), pkEcho);
        return pkEcho;
    }

    public void updateRow(String table, Map<String, Object> pk, Map<String, Object> values, String actor) {
        TableMeta meta = requireTableMutable(requireTable(table));
        Map<String, Object> writable = writableValues(meta, values, false);
        if (writable.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Sin cambios válidos para guardar");
        }
        String setClause = String.join(", ",
            writable.keySet().stream().map(c -> quote(c) + " = ?").toList());
        List<Object> params = new ArrayList<>(writable.values());
        params.addAll(pkValues(meta, pk));
        int affected = jdbc.update(
            "UPDATE " + quote(meta.name()) + " SET " + setClause + " WHERE " + pkWhere(meta), params.toArray());
        if (affected == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Fila no encontrada");
        }
        log.info("DB_EXPLORER accion=UPDATE usuario={} tabla={} pk={}", actor, meta.name(), pk);
    }

    public void deleteRow(String table, Map<String, Object> pk, String actor) {
        TableMeta meta = requireTableMutable(requireTable(table));
        List<Object> params = pkValues(meta, pk);
        int affected = jdbc.update(
            "DELETE FROM " + quote(meta.name()) + " WHERE " + pkWhere(meta), params.toArray());
        if (affected == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Fila no encontrada");
        }
        log.info("DB_EXPLORER accion=DELETE usuario={} tabla={} pk={}", actor, meta.name(), pk);
    }

    /** Borrado múltiple por lote (máx. 100): una fila = un DELETE por PK. */
    public int deleteRows(String table, List<Map<String, Object>> pks, String actor) {
        TableMeta meta = requireTableMutable(requireTable(table));
        if (pks == null || pks.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selecciona al menos una fila");
        }
        if (pks.size() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "El lote supera el máximo de 100 filas");
        }
        int deleted = 0;
        for (Map<String, Object> pk : pks) {
            List<Object> params = pkValues(meta, pk);
            deleted += jdbc.update(
                "DELETE FROM " + quote(meta.name()) + " WHERE " + pkWhere(meta), params.toArray());
        }
        log.info("DB_EXPLORER accion=DELETE_BATCH usuario={} tabla={} solicitadas={} borradas={}",
            actor, meta.name(), pks.size(), deleted);
        return deleted;
    }

    // --- internos ---

    private record TableMeta(String name, List<ColumnInfo> columns, List<ColumnInfo> pkColumns) {
    }

    private TableMeta requireTableMutable(TableMeta meta) {
        if (meta.pkColumns().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "La tabla no tiene llave primaria: no es editable por seguridad");
        }
        return meta;
    }

    private TableMeta requireTable(String table) {
        if (table == null || table.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tabla requerida");
        }
        String canonical = null;
        for (String known : listTableNames()) {
            if (known.equalsIgnoreCase(table.trim())) {
                canonical = known;
                break;
            }
        }
        if (canonical == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tabla no encontrada");
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT COLUMN_NAME AS name, DATA_TYPE AS type, IS_NULLABLE AS nullable, "
                + "COLUMN_KEY AS colkey, EXTRA AS extra FROM INFORMATION_SCHEMA.COLUMNS "
                + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? ORDER BY ORDINAL_POSITION",
            canonical);
        List<ColumnInfo> columns = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String name = String.valueOf(row.get("name"));
            columns.add(new ColumnInfo(
                name,
                String.valueOf(row.get("type")),
                "YES".equalsIgnoreCase(String.valueOf(row.get("nullable"))),
                "PRI".equalsIgnoreCase(String.valueOf(row.get("colkey"))),
                String.valueOf(row.getOrDefault("extra", "")).toLowerCase(Locale.ROOT).contains("auto_increment"),
                isSensitive(name)));
        }
        List<ColumnInfo> pks = columns.stream().filter(ColumnInfo::pk).toList();
        return new TableMeta(canonical, columns, pks);
    }

    private List<String> listTableNames() {
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT TABLE_NAME AS name FROM INFORMATION_SCHEMA.TABLES "
                + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_TYPE = 'BASE TABLE' "
                + "AND TABLE_NAME <> 'flyway_schema_history' ORDER BY TABLE_NAME");
        List<String> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            out.add(String.valueOf(row.get("name")));
        }
        return out;
    }

    private Map<String, Object> writableValues(TableMeta meta, Map<String, Object> values, boolean inserting) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (values == null) {
            return out;
        }
        Map<String, ColumnInfo> byName = new LinkedHashMap<>();
        for (ColumnInfo c : meta.columns()) {
            byName.put(c.name().toLowerCase(Locale.ROOT), c);
        }
        for (Map.Entry<String, Object> e : values.entrySet()) {
            ColumnInfo col = byName.get(e.getKey() == null ? "" : e.getKey().toLowerCase(Locale.ROOT));
            if (col == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Columna no existe en la tabla: " + e.getKey());
            }
            if (col.sensitive()) {
                continue; // enmascaradas: nunca se escriben desde la UI
            }
            if (!inserting && col.pk()) {
                continue; // la PK no se edita
            }
            out.put(col.name(), e.getValue());
        }
        return out;
    }

    private List<Object> pkValues(TableMeta meta, Map<String, Object> pk) {
        if (pk == null || pk.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Llave primaria requerida");
        }
        Map<String, Object> byLower = new LinkedHashMap<>();
        pk.forEach((k, v) -> byLower.put(k.toLowerCase(Locale.ROOT), v));
        List<Object> out = new ArrayList<>();
        for (ColumnInfo col : meta.pkColumns()) {
            String key = col.name().toLowerCase(Locale.ROOT);
            if (!byLower.containsKey(key)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Falta la llave primaria: " + col.name());
            }
            out.add(byLower.get(key));
        }
        return out;
    }

    private static String pkWhere(TableMeta meta) {
        return String.join(" AND ",
            meta.pkColumns().stream().map(c -> quote(c.name()) + " = ?").toList());
    }

    private static boolean isTextType(String type) {
        String t = type.toLowerCase(Locale.ROOT);
        return t.contains("char") || t.contains("text") || t.contains("enum") || t.contains("json");
    }

    private static boolean isSensitive(String columnName) {
        String n = columnName.toLowerCase(Locale.ROOT);
        return SENSITIVE_COLUMNS.contains(n) || n.contains("password") || n.contains("secret");
    }

    private static String quote(String identifier) {
        return "`" + identifier.replace("`", "``") + "`";
    }
}
