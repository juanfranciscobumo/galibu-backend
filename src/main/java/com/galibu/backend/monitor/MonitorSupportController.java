package com.galibu.backend.monitor;

import com.galibu.backend.support.SupportService;
import com.galibu.backend.support.dto.SendSupportMessageRequest;
import com.galibu.backend.support.dto.SupportConversationDto;
import com.galibu.backend.support.dto.SupportConversationSummaryDto;
import com.galibu.backend.support.dto.SupportMessageDto;
import jakarta.validation.Valid;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Chat de soporte desde el dashboard de monitoreo. */
@RestController
@RequestMapping("/api/monitor/support")
public class MonitorSupportController {

    private final SupportService service;

    public MonitorSupportController(SupportService service) {
        this.service = service;
    }

    @GetMapping("/conversations")
    public Map<String, Object> conversations() {
        List<SupportConversationSummaryDto> items = service.listForMonitor();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items);
        out.put("unread", service.unreadForMonitor());
        return out;
    }

    @GetMapping("/conversations/{id}")
    public SupportConversationDto conversation(@PathVariable String id) {
        return service.conversationForMonitor(id);
    }

    @PostMapping("/conversations/{id}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public SupportMessageDto reply(
        @PathVariable String id, @Valid @RequestBody SendSupportMessageRequest request
    ) {
        return service.replyFromMonitor(id, request);
    }
}
