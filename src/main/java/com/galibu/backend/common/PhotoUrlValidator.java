package com.galibu.backend.common;

import java.net.URI;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Validación de fotos recibidas como URL o data-URI en campos de texto libre
 * (perfil, portafolio y fotos de una solicitud). Sin esto, cualquier usuario
 * autenticado podía publicar URLs arbitrarias o data-URIs gigantes saltándose
 * la validación de los uploads reales de Storage.
 *
 * Se acepta: URLs {@code https://} (incluye Firebase Storage y avatares de
 * Google) y data-URIs {@code data:image/(jpeg|jpg|png|webp);base64,...}
 * acotadas en tamaño.
 */
public final class PhotoUrlValidator {

    private static final int MAX_PHOTOS = 30;
    private static final int MAX_DATA_URI_CHARS = 3_000_000;
    private static final int MAX_URL_CHARS = 4096;

    private static final Pattern DATA_IMAGE = Pattern.compile(
        "^data:image/(jpeg|jpg|png|webp);base64,[A-Za-z0-9+/=\\s]+$",
        Pattern.CASE_INSENSITIVE);

    private PhotoUrlValidator() {
    }

    public static void validateSingle(String value, String fieldLabel) {
        if (value == null || value.isBlank()) {
            return;
        }
        String v = value.trim();
        if (v.startsWith("data:")) {
            if (v.length() > MAX_DATA_URI_CHARS || !DATA_IMAGE.matcher(v).matches()) {
                throw badRequest(fieldLabel);
            }
            return;
        }
        if (v.length() > MAX_URL_CHARS) {
            throw badRequest(fieldLabel);
        }
        URI uri;
        try {
            uri = URI.create(v);
        } catch (Exception e) {
            throw badRequest(fieldLabel);
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())
            || uri.getHost() == null || uri.getHost().isBlank()) {
            throw badRequest(fieldLabel);
        }
    }

    /** Valida una lista de fotos separadas por {@code |} (máx. {@link #MAX_PHOTOS}). */
    public static void validatePipeSeparated(String value, String fieldLabel) {
        if (value == null || value.isBlank()) {
            return;
        }
        String[] parts = value.split("\\|");
        if (parts.length > MAX_PHOTOS) {
            throw badRequest(fieldLabel);
        }
        for (String part : parts) {
            validateSingle(part, fieldLabel);
        }
    }

    private static ResponseStatusException badRequest(String fieldLabel) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST,
            fieldLabel + ": usa un enlace https válido o una imagen válida.");
    }
}
