package com.galibu.backend.support;

import com.galibu.backend.support.dto.SendSupportMessageRequest;
import com.galibu.backend.support.dto.SupportConversationDto;
import com.galibu.backend.support.dto.SupportMessageDto;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Chat de ayuda del usuario con el equipo de soporte de Bues App. */
@RestController
@RequestMapping("/api/support")
public class SupportController {

    private static final Logger log = LoggerFactory.getLogger(SupportController.class);

    private final SupportService service;

    public SupportController(SupportService service) {
        this.service = service;
    }

    @GetMapping("/conversation")
    public SupportConversationDto conversation(Authentication auth) {
        log.debug("support conversation userId={}", auth.getName());
        return service.conversationForUser(auth.getName());
    }

    @PostMapping("/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public SupportMessageDto send(
        Authentication auth, @Valid @RequestBody SendSupportMessageRequest request
    ) {
        log.info("support send userId={}", auth.getName());
        return service.sendFromUser(auth.getName(), request);
    }

    /** Buzón de sugerencias: mismo hilo respondible, conversación separada. */
    @GetMapping("/suggestions/conversation")
    public SupportConversationDto suggestionConversation(Authentication auth) {
        log.debug("support suggestions conversation userId={}", auth.getName());
        return service.conversationForUser(auth.getName(), SupportConversation.KIND_SUGGESTION);
    }

    @PostMapping("/suggestions/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public SupportMessageDto sendSuggestion(
        Authentication auth, @Valid @RequestBody SendSupportMessageRequest request
    ) {
        log.info("support suggestion send userId={}", auth.getName());
        return service.sendFromUser(auth.getName(), SupportConversation.KIND_SUGGESTION, request);
    }
}
