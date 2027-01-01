package com.galibu.backend.auth;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * El refresh token pertenece a una sesión que fue reemplazada por un inicio
 * de sesión más reciente (u otra revocación de acceso). Se responde 401 con
 * un código estable para que la app cierre la sesión local y avise al usuario.
 */
public class SessionReplacedException extends ResponseStatusException {

    public static final String CODE = "SESSION_REPLACED";

    public static final String MESSAGE =
        "Tu sesión se cerró porque alguien inició sesión con tu cuenta en otro dispositivo o cambió el acceso a tu cuenta. Vuelve a iniciar sesión.";

    public SessionReplacedException() {
        super(HttpStatus.UNAUTHORIZED, MESSAGE);
    }
}
