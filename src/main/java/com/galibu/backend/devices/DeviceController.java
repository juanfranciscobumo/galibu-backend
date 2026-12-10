package com.galibu.backend.devices;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/devices")
public class DeviceController {

    private static final Logger log = LoggerFactory.getLogger(DeviceController.class);

    private final DeviceService service;

    public DeviceController(DeviceService service) {
        this.service = service;
    }

    @PostMapping("/token")
    public ResponseEntity<Void> registerToken(
        Authentication auth,
        @RequestBody DeviceTokenRequest request
    ) {
        if (request == null || request.fcmToken() == null || request.fcmToken().isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        String token = request.fcmToken().trim();
        if (token.length() > 255) {
            return ResponseEntity.badRequest().build();
        }
        String platform = request.platform() == null || request.platform().isBlank()
            ? "ANDROID"
            : request.platform().trim().toUpperCase();
        if (!"ANDROID".equals(platform) && !"IOS".equals(platform) && !"WEB".equals(platform)) {
            return ResponseEntity.badRequest().build();
        }
        log.info("devices registerToken userId={} platform={}", auth.getName(), platform);
        service.registerToken(auth.getName(), token, platform);
        return ResponseEntity.ok().build();
    }

    @DeleteMapping("/token")
    public ResponseEntity<Void> removeToken(
        Authentication auth,
        @RequestBody(required = false) DeviceTokenRequest request
    ) {
        log.info("devices removeToken userId={}", auth.getName());
        if (request != null && request.fcmToken() != null && !request.fcmToken().isBlank()) {
            service.removeTokenForUser(auth.getName(), request.fcmToken());
        }
        return ResponseEntity.noContent().build();
    }

    public record DeviceTokenRequest(String fcmToken, String platform) {}
}