package com.galibu.backend.auth;

import com.galibu.backend.devices.DeviceService;

import com.galibu.backend.users.User;
import com.galibu.backend.users.UserRepository;
import java.security.SecureRandom;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Recuperación de contraseña de un solo uso vía correo.
 *
 * - El código de 6 dígitos solo existe mientras dura el envío.
 * - Se almacena hasheado (BCrypt) igual que una contraseña.
 * - Expira a los 15 minutos.
 * - Si el correo no existe o es de Google, devuelve un error claro al usuario
 *   para que no quede esperando un correo que nunca llegará.
 */
@Service
public class PasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);
    private static final long TOKEN_EXPIRY_MS = 15 * 60 * 1000L;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_RETRIES = 3;
    private static final int MAX_RESET_ATTEMPTS = 5;

    private final UserRepository users;
    private final PasswordResetTokenRepository tokens;
    private final DeviceService devices;
    private final PasswordEncoder passwordEncoder;
    private final MailService mail;
    private final TransactionTemplate txTemplate;
    private final TransactionTemplate txTemplateRequiresNew;

    public PasswordResetService(
        UserRepository users,
        PasswordResetTokenRepository tokens,
        PasswordEncoder passwordEncoder,
        MailService mail,
        PlatformTransactionManager txManager,
        DeviceService devices
    ) {
        this.users = users;
        this.tokens = tokens;
        this.devices = devices;
        this.passwordEncoder = passwordEncoder;
        this.mail = mail;
        this.txTemplate = new TransactionTemplate(txManager);
        // Transacción independiente para registrar intentos fallidos: debe
        // persistir aunque el llamador aborte después con BAD_REQUEST.
        this.txTemplateRequiresNew = new TransactionTemplate(txManager);
        this.txTemplateRequiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Solicita un código de recuperación.
     *
     * Responde igual si el correo no existe, es Google o no se puede enviar,
     * para no revelar qué cuentas están registradas. Cuando corresponde, envía
     * un código numérico de 6 dígitos. Código expira en 15 minutos y es de un
     * solo uso.
     */
    public void requestReset(String rawEmail) {
        String email = rawEmail.trim().toLowerCase();
        // Fail-closed honesto (como documenta MailService): sin proveedor de
        // correo configurado se responde 503 para cualquier correo —no revela
        // si la cuenta existe— en vez de fingir que el código fue enviado.
        if (!mail.isConfigured()) {
            log.error("Envio de correo no configurado en el servidor (faltan RESEND_API_KEY/SMTP)");
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "El envío de correos no está configurado en este servidor.");
        }
        Optional<User> maybe = users.findByEmail(email);
        if (maybe.isEmpty()) {
            return;
        }

        User user = maybe.get();
        if ("GOOGLE".equals(user.getAuthProvider())) {
            // Decisión UX: avisar de inmediato en vez de fingir un envío que
            // nunca ocurrirá. Sí revela el proveedor si el correo existe
            // (tradeoff aceptado); inexistentes y locales siguen igual.
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Esta cuenta fue creada con Google. Inicia sesión con Google en lugar de restablecer la contraseña.");
        }
        if (!user.isActive() || !"LOCAL".equals(user.getAuthProvider())) {
            log.info("Recuperacion omitida: cuenta no local o inactiva");
            return;
        }

        int attempts = 0;
        while (true) {
            try {
                // Persistir el código en tx y enviar el correo FUERA: el envío
                // (red) no debe retener la transacción ni la conexión de BD.
                IssuedReset issued = txTemplate.execute(status -> doRequestReset(email));
                if (issued != null) {
                    try {
                        mail.sendPasswordResetCode(email, issued.code());
                    } catch (RuntimeException ex) {
                        txTemplate.executeWithoutResult(status ->
                            tokens.invalidateActiveForUser(issued.userId()));
                        throw ex;
                    }
                }
                return;
            } catch (CannotAcquireLockException ex) {
                attempts++;
                if (attempts >= MAX_RETRIES) {
                    log.error("No se pudo procesar reset tras {} intentos", attempts);
                    throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "No se pudo procesar la solicitud. Inténtalo de nuevo más tarde.");
                }
                log.warn("Reintento {}/{} por bloqueo en reset", attempts, MAX_RETRIES);
                try {
                    Thread.sleep(50 * attempts); // backoff ligero
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "No se pudo procesar la solicitud. Inténtalo de nuevo más tarde.");
                }
            }
        }
    }

    private record IssuedReset(String code, String userId) {
    }

    private IssuedReset doRequestReset(String email) {
        Optional<User> userOpt = users.findByEmail(email);
        if (userOpt.isEmpty()) return null;
        User user = userOpt.get();
        if (!user.isActive()) return null;

        long now = System.currentTimeMillis();
        tokens.invalidateActiveForUser(user.getId());

        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        PasswordResetToken token = new PasswordResetToken();
        token.setId(java.util.UUID.randomUUID().toString());
        token.setUserId(user.getId());
        token.setTokenHash(passwordEncoder.encode(code));
        token.setExpiresAt(now + TOKEN_EXPIRY_MS);
        token.setUsed(false);
        token.setCreatedAt(now);
        token.setFailedAttempts(0);
        tokens.save(token);
        return new IssuedReset(code, user.getId());
    }

    /**
     * Restablece la contraseña previa validación del código de 6 dígitos
     * y de la expiración del token.
     *
     * Sin {@code @Transactional} a nivel método a propósito: el intento
     * fallido se registra en una transacción REQUIRES_NEW separada. Si todo
     * el método fuera transaccional, el BAD_REQUEST final revertiría el
     * incremento de {@code failedAttempts} y el bloqueo tras
     * {@link #MAX_RESET_ATTEMPTS} intentos nunca se alcanzaría.
     */
    public void resetPassword(String rawEmail, String code, String newPassword) {
        String email = rawEmail.trim().toLowerCase();
        Optional<User> maybe = users.findByEmail(email);
        if (maybe.isEmpty() || !maybe.get().isActive()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Código inválido o expirado");
        }
        User user = maybe.get();
        long now = System.currentTimeMillis();
        PasswordResetToken token = tokens
            .findTopByUserIdAndUsedFalseAndExpiresAtGreaterThanOrderByCreatedAtDesc(user.getId(), now)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Código inválido o expirado"));

        if (!passwordEncoder.matches(code, token.getTokenHash())) {
            registerFailedAttempt(token.getId(), user.getId());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Código inválido o expirado");
        }

        txTemplate.executeWithoutResult(status -> {
            User managedUser = users.findById(user.getId()).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.BAD_REQUEST, "Código inválido o expirado"));
            managedUser.setPasswordHash(passwordEncoder.encode(newPassword));
            managedUser.setTokenVersion(managedUser.getTokenVersion() + 1);
            users.save(managedUser);
            tokens.invalidateActiveForUser(managedUser.getId());
        });
        devices.removeUserTokens(user.getId());
    }

    /**
     * Incrementa el contador de intentos fallidos en una transacción
     * independiente que sí confirma aunque el llamador lance el error
     * después. Al llegar a {@link #MAX_RESET_ATTEMPTS} bloquea el código.
     */
    void registerFailedAttempt(String tokenId, String userId) {
        txTemplateRequiresNew.executeWithoutResult(status -> {
            PasswordResetToken token = tokens.findById(tokenId).orElse(null);
            if (token == null) {
                return;
            }
            int failedAttempts = token.getFailedAttempts() + 1;
            token.setFailedAttempts(failedAttempts);
            if (failedAttempts >= MAX_RESET_ATTEMPTS) {
                token.setUsed(true); // Bloquea el código tras demasiados intentos.
                tokens.save(token);
                tokens.invalidateActiveForUser(userId);
            } else {
                tokens.save(token);
            }
        });
    }
}
