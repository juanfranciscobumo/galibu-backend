package com.galibu.backend.presence;

import com.galibu.backend.jobs.JobRepository;
import com.galibu.backend.users.User;
import com.galibu.backend.users.UserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/presence")
public class PresenceController {

    public record PresenceDto(String userId, boolean online) {}

    private final PresenceService presence;
    private final UserRepository users;
    private final JobRepository jobs;

    public PresenceController(PresenceService presence, UserRepository users, JobRepository jobs) {
        this.presence = presence;
        this.users = users;
        this.jobs = jobs;
    }

    @PostMapping("/heartbeat")
    public void heartbeat(Authentication auth, @RequestParam(required = false) String sessionId) {
        presence.heartbeat(auth.getName(), sessionId);
    }

    @PostMapping("/disconnect")
    public void disconnect(Authentication auth, @RequestParam(required = false) String sessionId) {
        presence.disconnect(auth.getName(), sessionId);
    }

    @GetMapping("/users/{userId}")
    public PresenceDto userPresence(Authentication auth, @PathVariable String userId) {
        // Anti-sondeo: solo la propia presencia, la de profesionales públicos
        // (directorio) o la de alguien con quien compartes un trabajo.
        String requester = auth.getName();
        if (!requester.equals(userId) && !canSeePresence(requester, userId)) {
            return new PresenceDto(userId, false);
        }
        return new PresenceDto(userId, presence.isOnline(userId));
    }

    private boolean canSeePresence(String requesterId, String targetId) {
        User target = users.findById(targetId).orElse(null);
        if (target != null
            && ("PROFESSIONAL".equals(target.getRole()) || "BOTH".equals(target.getRole()))) {
            return true;
        }
        return jobs.existsByClientIdAndProfessionalId(requesterId, targetId)
            || jobs.existsByClientIdAndProfessionalId(targetId, requesterId);
    }
}
