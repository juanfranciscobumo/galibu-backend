package com.galibu.backend.presence;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.stereotype.Service;

/**
 * Presencia en memoria: un usuario está "Conectado" si al menos una sesión
 * (dispositivo/app) tiene un heartbeat reciente mientras la app está en
 * primer plano. Si no hay sesión activa o no llega heartbeat, queda
 * "Desconectado". TTL protege contra apps matadas sin llamar disconnect.
 *
 * OJO (instancia única): el estado vive en este proceso. Con varias
 * instancias detrás de un balanceador, un heartbeat a la instancia A no se
 * ve desde la B; al escalar hay que mover esto a un store compartido (Redis).
 */
@Service
public class PresenceService {

    /** Heartbeat periódico del cliente; TTL tolera algún ciclo perdido. */
    public static final long ONLINE_TTL_MS = 45_000L;

    /** userId -> sessionId -> último heartbeat (epoch ms). */
    private final ConcurrentMap<String, ConcurrentMap<String, Long>> sessionsByUser = new ConcurrentHashMap<>();

    public void heartbeat(String userId, String sessionId) {
        if (userId == null || userId.isBlank()) return;
        String session = sessionId == null || sessionId.isBlank() ? "default" : sessionId;
        sessionsByUser
            .computeIfAbsent(userId, ignored -> new ConcurrentHashMap<>())
            .put(session, System.currentTimeMillis());
    }

    public void disconnect(String userId, String sessionId) {
        if (userId == null || userId.isBlank()) return;
        String session = sessionId == null || sessionId.isBlank() ? "default" : sessionId;
        ConcurrentMap<String, Long> sessions = sessionsByUser.get(userId);
        if (sessions == null) return;
        sessions.remove(session);
        if (sessions.isEmpty()) {
            sessionsByUser.remove(userId, sessions);
        }
    }

    public boolean isOnline(String userId) {
        return isOnline(userId, System.currentTimeMillis());
    }

    boolean isOnline(String userId, long nowMs) {
        if (userId == null || userId.isBlank()) return false;
        ConcurrentMap<String, Long> sessions = sessionsByUser.get(userId);
        if (sessions == null || sessions.isEmpty()) return false;
        long cutoff = nowMs - ONLINE_TTL_MS;
        boolean online = sessions.values().stream().anyMatch(lastSeen -> lastSeen >= cutoff);
        if (!online) {
            // Limpieza ligera de sesiones vencidas; no afecta corrección.
            sessions.values().removeIf(lastSeen -> lastSeen < cutoff);
            if (sessions.isEmpty()) sessionsByUser.remove(userId, sessions);
        }
        return online;
    }
}
