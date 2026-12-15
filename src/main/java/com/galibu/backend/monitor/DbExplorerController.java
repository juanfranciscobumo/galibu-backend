package com.galibu.backend.monitor;

import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * API del explorador de base de datos del monitor (sesión MONITOR + CSRF de
 * la cadena del monitor). CRUD por fila con llave primaria; ver
 * {@link DbExplorerService} para las reglas de seguridad.
 */
@RestController
@RequestMapping("/api/monitor/db")
public class DbExplorerController {

    public record RowWrite(Map<String, Object> values) {
    }

    public record RowUpdate(Map<String, Object> pk, Map<String, Object> values) {
    }

    public record RowDelete(Map<String, Object> pk) {
    }

    public record RowDeleteBatch(java.util.List<Map<String, Object>> pks) {
    }

    private final DbExplorerService explorer;

    public DbExplorerController(DbExplorerService explorer) {
        this.explorer = explorer;
    }

    @GetMapping("/tables")
    public List<DbExplorerService.TableInfo> tables() {
        return explorer.listTables();
    }

    @GetMapping("/tables/{table}")
    public DbExplorerService.TableDetail tableDetail(@PathVariable String table) {
        return explorer.tableDetail(table);
    }

    @GetMapping("/tables/{table}/rows")
    public DbExplorerService.RowsPage rows(
        @PathVariable String table,
        @RequestParam(required = false) String q,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size
    ) {
        return explorer.listRows(table, q, page, size);
    }

    @PostMapping("/tables/{table}/rows")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> insert(
        Authentication auth, @PathVariable String table, @RequestBody RowWrite body
    ) {
        return explorer.insertRow(table, body == null ? null : body.values(), auth.getName());
    }

    @PutMapping("/tables/{table}/rows")
    public Map<String, Object> update(
        Authentication auth, @PathVariable String table, @RequestBody RowUpdate body
    ) {
        explorer.updateRow(
            table,
            body == null ? null : body.pk(),
            body == null ? null : body.values(),
            auth.getName());
        return Map.of("updated", 1);
    }

    @DeleteMapping("/tables/{table}/rows")
    public Map<String, Object> delete(
        Authentication auth, @PathVariable String table, @RequestBody RowDelete body
    ) {
        explorer.deleteRow(table, body == null ? null : body.pk(), auth.getName());
        return Map.of("deleted", 1);
    }

    @DeleteMapping("/tables/{table}/rows/batch")
    public Map<String, Object> deleteBatch(
        Authentication auth, @PathVariable String table, @RequestBody RowDeleteBatch body
    ) {
        int deleted = explorer.deleteRows(table, body == null ? null : body.pks(), auth.getName());
        return Map.of("deleted", deleted);
    }
}
