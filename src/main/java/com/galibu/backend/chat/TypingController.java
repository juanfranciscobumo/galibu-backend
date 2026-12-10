package com.galibu.backend.chat;

import java.util.Map;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/jobs/{jobId}/typing")
public class TypingController {

    public record TypingRequest(boolean typing) {}

    private final TypingService service;

    public TypingController(TypingService service) {
        this.service = service;
    }

    @PostMapping
    public void setTyping(
        Authentication auth,
        @PathVariable String jobId,
        @RequestBody TypingRequest request
    ) {
        service.setTyping(auth.getName(), jobId, request != null && request.typing());
    }

    @GetMapping
    public Map<String, Boolean> typing(Authentication auth, @PathVariable String jobId) {
        return service.typing(auth.getName(), jobId);
    }
}
