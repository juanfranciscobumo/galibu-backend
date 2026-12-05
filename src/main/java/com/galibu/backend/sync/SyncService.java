package com.galibu.backend.sync;

import com.galibu.backend.chat.ChatMessageRepository;
import com.galibu.backend.jobs.JobRepository;
import com.galibu.backend.users.User;
import com.galibu.backend.users.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Calcula las versiones de los datos relevantes para un usuario.
 *
 * Se apoya en los timestamps que ya mantienen las entidades (`updatedAt` de
 * trabajos y usuarios, `timestamp` de los mensajes), así que no hace falta
 * instrumentar cada servicio ni mantener contadores en memoria. El resultado
 * es una sola lectura ligera por sondeo y siempre refleja la base de datos.
 */
@Service
public class SyncService {

    private final JobRepository jobs;
    private final ChatMessageRepository chats;
    private final UserRepository users;

    public SyncService(JobRepository jobs, ChatMessageRepository chats, UserRepository users) {
        this.jobs = jobs;
        this.chats = chats;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public SyncStateDto state(String uid) {
        User user = users.findById(uid).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no existe"));

        long jobsVersion = valueOrZero(jobs.maxUpdatedForUser(uid));
        // El tablero público también cambia para los profesionales cuando otro
        // cliente publica o mueve una solicitud, aunque no sea suya.
        boolean professional = "PROFESSIONAL".equalsIgnoreCase(user.getRole())
            || "BOTH".equalsIgnoreCase(user.getRole());
        if (professional) {
            jobsVersion = Math.max(jobsVersion, valueOrZero(jobs.maxUpdatedPublic()));
        }

        return new SyncStateDto(
            jobsVersion,
            valueOrZero(chats.maxTimestampForUser(uid)),
            valueOrZero(users.maxUpdatedProfessionals()),
            valueOrZero(users.maxUpdatedForUser(uid))
        );
    }

    private static long valueOrZero(Long value) {
        return value == null ? 0L : value;
    }
}
