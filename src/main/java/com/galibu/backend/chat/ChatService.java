package com.galibu.backend.chat;

import com.galibu.backend.chat.dto.ChatMessageDto;
import com.galibu.backend.chat.dto.CreateChatMessageRequest;
import com.galibu.backend.jobs.Job;
import com.galibu.backend.jobs.JobRepository;
import com.galibu.backend.notifications.NotificationService;
import com.galibu.backend.users.User;
import com.galibu.backend.users.UserRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ChatService {

    private final ChatMessageRepository messages;
    // Caché corto de trabajos para evitar una consulta a la BD en cada
    // operación de chat (la BD remota tiene ~300 ms de latencia).
    // OJO (instancia única): la invalidación es local al proceso; con varias
    // instancias otra puede servir un job hasta 3 s después de cancelado.
    private final ConcurrentMap<String, Job> jobCache = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Long> jobCacheTime = new ConcurrentHashMap<>();
    private static final long JOB_CACHE_TTL_MS = 3_000L;
    private final JobRepository jobs;
    private final UserRepository users;
    private final NotificationService notifications;

    public ChatService(ChatMessageRepository messages, JobRepository jobs, UserRepository users,
            NotificationService notifications) {
        this.messages = messages;
        this.jobs = jobs;
        this.users = users;
        this.notifications = notifications;
    }

    private Job requireParticipant(String uid, String jobId) {
        Job job = cachedJob(jobId);
        if (job == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Solicitud no existe");
        }
        boolean isClient = uid.equals(job.getClientId());
        boolean isPro = job.getProfessionalId() != null && uid.equals(job.getProfessionalId());
        if (!isClient && !isPro) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No participas en esta conversación");
        }
        return job;
    }

    public void invalidateJobCache(String jobId) {
        if (jobId == null || jobId.isBlank()) return;
        jobCache.remove(jobId);
        jobCacheTime.remove(jobId);
    }

    private Job cachedJob(String jobId) {
        long now = System.currentTimeMillis();
        Long cachedAt = jobCacheTime.get(jobId);
        Job cached = jobCache.get(jobId);
        if (cached != null && cachedAt != null && (now - cachedAt) < JOB_CACHE_TTL_MS) {
            return cached;
        }
        Job fresh = jobs.findById(jobId).orElse(null);
        if (fresh != null) {
            jobCache.put(jobId, fresh);
            jobCacheTime.put(jobId, now);
        } else {
            jobCache.remove(jobId);
            jobCacheTime.remove(jobId);
        }
        return fresh;
    }

    @Transactional(readOnly = true)
    public List<ChatMessageDto> list(String uid, String jobId) {
        requireParticipant(uid, jobId);
        return messages.findByJobIdOrderByTimestampAsc(jobId).stream()
            .map(ChatMessageDto::from)
            .toList();
    }

    @Transactional
    public ChatMessageDto send(String uid, String jobId, CreateChatMessageRequest req) {
        Job job = requireParticipant(uid, jobId);
        if (isClosed(job)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "La conversación está cerrada. No se pueden enviar más mensajes.");
        }
        User user = users.findById(uid).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no existe"));
        ChatMessage m = new ChatMessage();
        m.setId(UUID.randomUUID().toString());
        m.setJobId(jobId);
        m.setSenderId(uid);
        m.setSenderName(user.getName());
        m.setText(req.getText());
        String type = req.getType() == null || req.getType().isBlank() ? "text" : req.getType().trim().toLowerCase();
        if (!"text".equals(type) && !"image".equals(type)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipo de mensaje no permitido");
        }
        if ("image".equals(type)) validateImageUrl(jobId, req.getText());
        m.setType(type);
        m.setTimestamp(System.currentTimeMillis());
        m.setRead(false);
        ChatMessage saved = messages.save(m);
        // Notificar al otro participante por push (el chat también usa polling de 5 s).
        String otherId = uid.equals(job.getClientId()) ? job.getProfessionalId() : job.getClientId();
        if (otherId != null && !otherId.isBlank()) {
            String preview = req.getText() == null ? "" : req.getText();
            if (preview.length() > 80) preview = preview.substring(0, 77) + "...";
            notifications.notifyChatUser(otherId, "Nuevo mensaje",
                user.getName() + ": " + preview, jobId);
        }
        return ChatMessageDto.from(saved);
    }

    /**
     * Una conversación cerrada (servicio finalizado o cancelado) conserva su
     * historial, pero no admite mensajes nuevos de los participantes.
     */
    private static boolean isClosed(Job job) {
        String status = job == null || job.getStatus() == null ? "" : job.getStatus().trim();
        return "COMPLETED".equalsIgnoreCase(status)
            || "COMPLETADO".equalsIgnoreCase(status)
            || "CANCELLED".equalsIgnoreCase(status)
            || "CANCELADO".equalsIgnoreCase(status)
            || "CLOSED".equalsIgnoreCase(status)
            || "CERRADO".equalsIgnoreCase(status);
    }

    /**
     * Las imágenes solo pueden referenciar objetos `chat_images` subidos por
     * POST /api/storage/upload para esta misma conversación. Rechazar base64,
     * content://, file://, HTTP externo y URLs Firebase ajenas o inexistentes
     * evita hotlinks y que un cliente componga mensajes con imágenes arbitrarias.
     */
    private static void validateImageUrl(String jobId, String raw) {
        String value = raw == null ? "" : raw.trim();
        String bucketPrefix = "https://firebasestorage.googleapis.com/v0/b/";
        if (!value.startsWith(bucketPrefix)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "URL de imagen no permitida");
        }
        int bucketEnd = value.indexOf('/', bucketPrefix.length());
        if (bucketEnd <= bucketPrefix.length()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "URL de imagen no permitida");
        }
        String objectAndQuery = value.substring(bucketEnd + 1);
        String expectedObjectPrefix = "o/chat_images%2F" + jobId + "_";
        if (!objectAndQuery.startsWith(expectedObjectPrefix)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Imagen no pertenece a esta conversación");
        }
    }

    /**
     * Mensaje automático del sistema. No lo envía ninguno de los participantes,
     * por eso se persiste directamente y ambos lo reciben por el polling del chat.
     */
    @Transactional
    public void postSystemMessage(String jobId, String senderName, String text) {
        ChatMessage m = new ChatMessage();
        m.setId(UUID.randomUUID().toString());
        m.setJobId(jobId);
        m.setSenderId("system");
        m.setSenderName(senderName == null || senderName.isBlank() ? "Sistema" : senderName);
        m.setText(text);
        m.setType("system");
        m.setTimestamp(System.currentTimeMillis());
        m.setRead(false);
        messages.save(m);
    }

    @Transactional
    public void markRead(String uid, String jobId) {
        requireParticipant(uid, jobId);
        messages.markRead(jobId, uid);
    }

    /** Conteo de mensajes sin leer por solicitud, para pintar los badges del cliente/profesional. */
    @Transactional(readOnly = true)
    public Map<String, Long> unreadCounts(String uid) {
        Map<String, Long> counts = new HashMap<>();
        for (ChatMessageRepository.UnreadCountView row : messages.countUnreadByJob(uid)) {
            counts.put(row.getJobId(), row.getTotal());
        }
        return counts;
    }

    @Transactional
    public void delete(String uid, String jobId, String messageId) {
        requireParticipant(uid, jobId);
        ChatMessage m = messages.findById(messageId).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Mensaje no existe"));
        if (!m.getJobId().equals(jobId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Mensaje no existe");
        }
        if ("system".equals(m.getSenderId()) || !uid.equals(m.getSenderId())) {
            // Cada usuario solo puede borrar lo que escribió; los mensajes
            // del sistema no se eliminan. La moderación monitor no usa este API.
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Solo puedes borrar mensajes que tú enviaste");
        }
        messages.delete(m);
    }
}
