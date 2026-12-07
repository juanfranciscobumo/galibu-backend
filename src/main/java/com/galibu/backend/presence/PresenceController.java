package com.galibu.backend.presence;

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

    public PresenceController(PresenceService presence) {
        this.presence = presence;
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
    public PresenceDto userPresence(@PathVariable String userId) {
        return new PresenceDto(userId, presence.isOnline(userId));
    }
}
