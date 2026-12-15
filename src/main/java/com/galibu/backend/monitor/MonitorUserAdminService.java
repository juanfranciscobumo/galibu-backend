package com.galibu.backend.monitor;

import com.galibu.backend.devices.DeviceService;
import com.galibu.backend.users.User;
import com.galibu.backend.users.UserRepository;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Acciones administrativas sobre usuarios desde el monitor (buscados por
 * correo en Perfil 360): bloqueo total de cuenta, suspensión profesional y
 * precio especial de suscripción. Toda acción queda en el log del backend.
 */
@Service
public class MonitorUserAdminService {

    private static final Logger log = LoggerFactory.getLogger(MonitorUserAdminService.class);
    private static final double MAX_PRICE = 10_000_000.0;

    private final UserRepository users;
    private final DeviceService devices;

    public MonitorUserAdminService(UserRepository users, DeviceService devices) {
        this.users = users;
        this.devices = devices;
    }

    @Transactional
    public Map<String, Object> blockAccount(String userId, boolean blocked, String reason, String actor) {
        User user = findOr404(userId);
        if (blocked) {
            if (!user.isBlocked()) {
                user.setAccountStatus(User.STATUS_BLOCKED);
                user.setBlockedAt(System.currentTimeMillis());
                user.setBlockedReason(reason == null ? "" : reason.trim());
                user.setTokenVersion(user.getTokenVersion() + 1);
                user.setCurrentRefreshJti(null);
                users.save(user);
            }
            devices.removeUserTokens(userId);
            log.info("ADMIN accion=BLOCK usuario={} actor={} motivo={}", userId, actor,
                reason == null ? "" : reason.trim());
        } else {
            if (user.isBlocked()) {
                user.setAccountStatus(User.STATUS_ACTIVE);
                user.setBlockedAt(null);
                user.setBlockedReason(null);
                users.save(user);
            }
            log.info("ADMIN accion=UNBLOCK usuario={} actor={}", userId, actor);
        }
        return summary(user);
    }

    @Transactional
    public Map<String, Object> setProfessionalBlocked(String userId, boolean blocked, String actor) {
        User user = findOr404(userId);
        user.setProfessionalBlocked(blocked);
        users.save(user);
        log.info("ADMIN accion={} usuario={} actor={}",
            blocked ? "BLOCK_PROFESSIONAL" : "UNBLOCK_PROFESSIONAL", userId, actor);
        return summary(user);
    }

    @Transactional
    public Map<String, Object> setPricing(String userId, Double monthlyPrice, Double yearlyPrice, String actor) {
        User user = findOr404(userId);
        validatePrice(monthlyPrice);
        validatePrice(yearlyPrice);
        user.setCustomMonthlyPrice(monthlyPrice);
        user.setCustomYearlyPrice(yearlyPrice);
        users.save(user);
        log.info("ADMIN accion=PRICING usuario={} actor={} mensual={} anual={}",
            userId, actor, monthlyPrice, yearlyPrice);
        return summary(user);
    }

    private void validatePrice(Double price) {
        if (price != null && (price <= 0 || price > MAX_PRICE || price.isNaN() || price.isInfinite())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Precio inválido: debe ser mayor que cero y razonable en COP");
        }
    }

    private User findOr404(String userId) {
        return users.findById(userId).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no existe"));
    }

    public Map<String, Object> summary(User user) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", user.getId());
        out.put("email", user.getEmail());
        out.put("name", user.getName());
        out.put("role", user.getRole());
        out.put("accountStatus", user.getAccountStatus());
        out.put("professionalBlocked", user.isProfessionalBlocked());
        out.put("blockedAt", user.getBlockedAt());
        out.put("blockedReason", user.getBlockedReason());
        out.put("customMonthlyPrice", user.getCustomMonthlyPrice());
        out.put("customYearlyPrice", user.getCustomYearlyPrice());
        out.put("subscriptionPlan", user.getSubscriptionPlan());
        out.put("subscriptionStatus", user.getSubscriptionStatus());
        return out;
    }
}
