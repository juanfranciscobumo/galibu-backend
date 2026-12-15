package com.galibu.backend.monitor;

import java.util.Map;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Acciones de administración de usuarios del monitor (bajo la cadena
 * MONITOR + CSRF): bloquear cuenta, suspender la capacidad profesional y
 * fijar precio especial de suscripción por usuario.
 */
@RestController
@RequestMapping("/api/monitor/users")
public class MonitorUserAdminController {

    public record BlockRequest(boolean blocked, String reason) {
    }

    public record BlockProfessionalRequest(boolean blocked) {
    }

    public record PricingRequest(Double monthlyPrice, Double yearlyPrice) {
    }

    private final MonitorUserAdminService admin;

    public MonitorUserAdminController(MonitorUserAdminService admin) {
        this.admin = admin;
    }

    @PostMapping("/{userId}/block")
    public Map<String, Object> block(
        Authentication auth, @PathVariable String userId, @RequestBody BlockRequest body
    ) {
        return admin.blockAccount(
            userId, body != null && body.blocked(), body == null ? null : body.reason(), auth.getName());
    }

    @PostMapping("/{userId}/block-professional")
    public Map<String, Object> blockProfessional(
        Authentication auth, @PathVariable String userId, @RequestBody BlockProfessionalRequest body
    ) {
        return admin.setProfessionalBlocked(
            userId, body != null && body.blocked(), auth.getName());
    }

    @PostMapping("/{userId}/pricing")
    public Map<String, Object> pricing(
        Authentication auth, @PathVariable String userId, @RequestBody PricingRequest body
    ) {
        return admin.setPricing(
            userId,
            body == null ? null : body.monthlyPrice(),
            body == null ? null : body.yearlyPrice(),
            auth.getName());
    }
}
