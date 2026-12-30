package com.galibu.backend.config;

import com.galibu.backend.monitor.AppConfigService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Valores de configuración que la app móvil necesita conocer en tiempo de
 * ejecución (interruptores de funcionalidad). Solo se exponen claves
 * públicas de la lista blanca: nunca umbrales, precios ni datos internos.
 */
@RestController
@RequestMapping("/api/config")
public class PublicConfigController {

    /** Claves visibles para cualquier cliente; el resto de app_config es interno. */
    private static final List<String> PUBLIC_KEYS = List.of(
        "feature.allowScreenshots",
        "feature.coachmarks");

    private final AppConfigService config;

    public PublicConfigController(AppConfigService config) {
        this.config = config;
    }

    @GetMapping("/public")
    public Map<String, String> publicConfig() {
        Map<String, String> out = new LinkedHashMap<>();
        for (String key : PUBLIC_KEYS) {
            out.put(key, config.getString(key, "true"));
        }
        return out;
    }
}
