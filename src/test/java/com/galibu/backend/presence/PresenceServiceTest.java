package com.galibu.backend.presence;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class PresenceServiceTest {

    @Test
    void usuarioConectadoSoloConSesionReciente() {
        PresenceService service = new PresenceService();
        assertFalse(service.isOnline("u1", System.currentTimeMillis()));
        service.heartbeat("u1", "s1");
        assertTrue(service.isOnline("u1"));
    }

    @Test
    void heartbeatVencidoMarcaDesconectado() {
        PresenceService service = new PresenceService();
        service.heartbeat("u1", "s1");
        long now = System.currentTimeMillis();
        assertFalse(service.isOnline("u1", now + PresenceService.ONLINE_TTL_MS + 1));
    }

    @Test
    void otraSesionPuedeMantenerConectado() {
        PresenceService service = new PresenceService();
        service.heartbeat("u1", "s1");
        service.heartbeat("u1", "s2");
        service.disconnect("u1", "s1");
        assertTrue(service.isOnline("u1"));
        service.disconnect("u1", "s2");
        assertFalse(service.isOnline("u1"));
    }
}
