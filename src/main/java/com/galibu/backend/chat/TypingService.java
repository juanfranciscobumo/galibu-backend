package com.galibu.backend.chat;

import com.galibu.backend.jobs.Job;
import com.galibu.backend.jobs.JobRepository;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Indicador efímero de escritura con autorización por solicitud. No persiste
 * historial; cada evento expira rápidamente. Single backend instance puede usar
 * memoria; multi-instancia requiere Redis/shared store.
 */
@Service
public class TypingService {

    private static final long TYPING_TTL_MS = 5_000L;

    /** jobId -> userId -> última actualización. */
    private final ConcurrentMap<String, ConcurrentMap<String, Long>> typingByJob = new ConcurrentHashMap<>();

    private final JobRepository jobs;

    public TypingService(JobRepository jobs) {
        this.jobs = jobs;
    }

    public void setTyping(String uid, String jobId, boolean typing) {
        requireParticipant(uid, jobId);
        ConcurrentMap<String, Long> users = typingByJob.computeIfAbsent(jobId, k -> new ConcurrentHashMap<>());
        if (typing) {
            users.put(uid, System.currentTimeMillis());
        } else {
            users.remove(uid);
            if (users.isEmpty()) typingByJob.remove(jobId, users);
        }
    }

    public Map<String, Boolean> typing(String uid, String jobId) {
        requireParticipant(uid, jobId);
        long cutoff = System.currentTimeMillis() - TYPING_TTL_MS;
        ConcurrentMap<String, Long> users = typingByJob.get(jobId);
        if (users == null || users.isEmpty()) return Map.of();

        Map<String, Boolean> out = new HashMap<>();
        for (var entry : users.entrySet()) {
            if (entry.getValue() >= cutoff) {
                out.put(entry.getKey(), true);
            }
        }
        if (out.isEmpty()) return Map.of();
        // No exponer qué mensaje escribe; solo qué usuario está escribiendo.
        return out;
    }

    private void requireParticipant(String uid, String jobId) {
        Job job = jobs.findById(jobId).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Solicitud no existe"));
        boolean isClient = uid.equals(job.getClientId());
        boolean isPro = job.getProfessionalId() != null && uid.equals(job.getProfessionalId());
        if (!isClient && !isPro) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No participas en esta conversación");
        }
    }
}
