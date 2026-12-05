package com.galibu.backend.sync;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoint de sincronización ligera para las apps Android.
 *
 * La app lo consulta cada pocos segundos solo mientras está en primer plano y
 * usa las versiones devueltas para decidir si debe refrescar la pantalla que
 * el usuario está viendo. No sustituye a los endpoints de datos: evita
 * descargar listas completas cuando nada cambió.
 */
@RestController
@RequestMapping("/api/sync")
public class SyncController {

    private final SyncService service;

    public SyncController(SyncService service) {
        this.service = service;
    }

    @GetMapping("/state")
    public SyncStateDto state(Authentication auth) {
        return service.state(auth.getName());
    }
}
