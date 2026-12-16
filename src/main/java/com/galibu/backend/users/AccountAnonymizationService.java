package com.galibu.backend.users;

import com.galibu.backend.auth.PasswordResetTokenRepository;
import com.galibu.backend.chat.ChatMessageRepository;
import com.galibu.backend.devices.DeviceService;
import com.galibu.backend.jobs.JobRepository;
import com.galibu.backend.ratings.RatingRepository;
import com.galibu.backend.storage.FirebaseStorageService;
import com.galibu.backend.support.SupportConversationRepository;
import com.galibu.backend.support.SupportMessageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Suprime los datos personales de una cuenta DEACTIVATED cuyo periodo de
 * gracia terminó. La fila de users se conserva como "shell" para no romper
 * jobs, calificaciones, billetera ni órdenes Bold de la contraparte.
 */
@Service
public class AccountAnonymizationService {

    private static final Logger log = LoggerFactory.getLogger(AccountAnonymizationService.class);
    static final String DELETED_NAME = "Usuario eliminado";

    private final UserRepository users;
    private final JobRepository jobs;
    private final RatingRepository ratings;
    private final ChatMessageRepository chatMessages;
    private final SupportConversationRepository supportConversations;
    private final SupportMessageRepository supportMessages;
    private final DeviceService devices;
    private final PasswordResetTokenRepository passwordResetTokens;
    private final FirebaseStorageService storage;

    public AccountAnonymizationService(
        UserRepository users,
        JobRepository jobs,
        RatingRepository ratings,
        ChatMessageRepository chatMessages,
        SupportConversationRepository supportConversations,
        SupportMessageRepository supportMessages,
        DeviceService devices,
        PasswordResetTokenRepository passwordResetTokens,
        FirebaseStorageService storage
    ) {
        this.users = users;
        this.jobs = jobs;
        this.ratings = ratings;
        this.chatMessages = chatMessages;
        this.supportConversations = supportConversations;
        this.supportMessages = supportMessages;
        this.devices = devices;
        this.passwordResetTokens = passwordResetTokens;
        this.storage = storage;
    }

    /**
     * Idempotente: si la cuenta ya fue anonimizada o aún está dentro del plazo,
     * no hace nada y devuelve false.
     */
    @Transactional
    public boolean anonymize(String uid) {
        User user = users.findById(uid).orElse(null);
        if (user == null || !user.isDeactivated()) {
            return false;
        }
        long now = System.currentTimeMillis();
        if (user.getPurgeAt() != null && user.getPurgeAt() > now) {
            return false;
        }

        // Historial compartido: se conserva el job, pero sin PII del usuario.
        jobs.anonymizeAsClient(uid, DELETED_NAME);
        jobs.anonymizeAsProfessional(uid, DELETED_NAME);
        jobs.clearPhotosAsClient(uid);
        jobs.clearPhotosAsProfessional(uid);
        ratings.anonymizeCommentsForUser(uid);
        chatMessages.anonymizeSenderName(uid, DELETED_NAME);

        // El soporte y las sugerencias son PII pura y no forman parte del
        // historial del servicio: se borran todas sus conversaciones.
        supportConversations.findAllByUserId(uid).forEach(conversation -> {
            supportMessages.deleteByConversationId(conversation.getId());
            supportConversations.delete(conversation);
        });

        devices.removeUserTokens(uid);
        passwordResetTokens.invalidateActiveForUser(uid);

        // Datos personales.
        user.setName(DELETED_NAME);
        user.setEmail(tombstoneEmail(user.getId()));
        user.setPhone(null);
        user.setDocumentType(null);
        user.setDocumentPhotoUrl(null);
        user.setWorkCategory(null);
        user.setPasswordHash(null);
        user.setProfilePhotoUrl(null);
        user.setDepartment(null);
        user.setMunicipality(null);
        user.setAddress(null);
        user.setWorkPhotos(null);
        user.setWorkDescription(null);
        user.setHourlyRate(null);
        user.setVerificationStatus("ANONYMIZED");
        // La suscripción deja de estar vigente; la fila histórica se conserva.
        user.setSubscriptionPlan("FREE");
        user.setSubscriptionStatus("EXPIRED");
        user.setSubscriptionExpiresAt(null);
        // El saldo y las transacciones se conservan por contabilidad; la fila
        // sigue existiendo, así que las FK de Bold y wallet no se rompen.
        user.setAccountStatus(User.STATUS_ANONYMIZED);
        user.setAnonymizedAt(now);
        user.setTokenVersion(user.getTokenVersion() + 1);
        users.save(user);

        // Best-effort: borra foto de perfil y portafolio del bucket.
        storage.deleteUserObjects(uid);
        log.info("account anonymized userId={}", shortId(uid));
        return true;
    }

    private static String tombstoneEmail(String uid) {
        String value = "deleted+" + uid + "@deleted.invalid";
        return value.length() <= 160 ? value : value.substring(0, 160);
    }

    private static String shortId(String uid) {
        if (uid == null || uid.isBlank()) return "-";
        return uid.length() <= 8 ? uid : uid.substring(0, 8);
    }
}
