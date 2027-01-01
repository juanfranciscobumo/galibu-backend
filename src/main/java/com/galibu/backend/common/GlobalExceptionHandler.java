package com.galibu.backend.common;

import com.galibu.backend.auth.SessionReplacedException;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(
        MethodArgumentNotValidException ex, HttpServletRequest request
    ) {
        String details = ex.getBindingResult().getFieldErrors().stream()
            .map(err -> err.getField() + ": " + err.getDefaultMessage())
            .collect(Collectors.joining("; "));
        return body(HttpStatus.BAD_REQUEST, "Validación fallida: " + details, request);
    }

    @ExceptionHandler(SessionReplacedException.class)
    public ResponseEntity<Map<String, Object>> handleSessionReplaced(
        SessionReplacedException ex, HttpServletRequest request
    ) {
        Map<String, Object> body = bodyMap(HttpStatus.UNAUTHORIZED, ex.getReason(), request);
        body.put("code", SessionReplacedException.CODE);
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(body);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> handleResponseStatus(
        ResponseStatusException ex, HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == null) {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }
        String message = status != null && status.is5xxServerError()
            ? "No se pudo procesar la solicitud."
            : ex.getReason();
        return body(status, message == null ? "No se pudo procesar la solicitud." : message, request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleNotReadable(
        HttpMessageNotReadableException ex, HttpServletRequest request
    ) {
        return body(HttpStatus.BAD_REQUEST, "Cuerpo JSON inválido o malformado", request);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleIllegalArgument(
        IllegalArgumentException ex, HttpServletRequest request
    ) {
        return body(HttpStatus.BAD_REQUEST, "Datos no válidos.", request);
    }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, Object>> handleMaxUploadSize(
        org.springframework.web.multipart.MaxUploadSizeExceededException ex, HttpServletRequest request
    ) {
        return body(HttpStatus.PAYLOAD_TOO_LARGE,
            "La imagen supera el tamaño máximo permitido.", request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleGeneric(
        Exception ex, HttpServletRequest request
    ) {
        return body(HttpStatus.INTERNAL_SERVER_ERROR,
            "No se pudo procesar la solicitud.", request);
    }

    private ResponseEntity<Map<String, Object>> body(
        HttpStatus status, String message, HttpServletRequest request
    ) {
        return ResponseEntity.status(status).body(bodyMap(status, message, request));
    }

    private Map<String, Object> bodyMap(
        HttpStatus status, String message, HttpServletRequest request
    ) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", status.value());
        body.put("error", status.getReasonPhrase());
        body.put("message", message);
        body.put("path", request.getRequestURI());
        return body;
    }
}
