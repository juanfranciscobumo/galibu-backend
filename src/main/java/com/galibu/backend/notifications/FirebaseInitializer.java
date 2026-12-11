package com.galibu.backend.notifications;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.ServiceAccountCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import jakarta.annotation.PostConstruct;
import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Inicializa Firebase Admin SDK si se dispone de credenciales de servicio.
 *
 * Configuración (OCI VM + Podman + .env):
 *  - FIREBASE_SERVICE_ACCOUNT_JSON: contenido completo del service-account.json
 *    (recomendado en OCI + Podman como secret).
 *  - FIREBASE_SERVICE_ACCOUNT_PATH: ruta a un archivo service-account.json
 *    (alternativa para desarrollo local).
 *
 * Si ninguna está presente, Firebase queda deshabilitado y las notificaciones
 * push se omiten (la app sigue funcionando con polling de respaldo).
 */
@Component
public class FirebaseInitializer {

    private static final Logger log = LoggerFactory.getLogger(FirebaseInitializer.class);

    @Value("${FIREBASE_SERVICE_ACCOUNT_JSON:}")
    private String serviceAccountJson;

    @Value("${FIREBASE_SERVICE_ACCOUNT_PATH:}")
    private String serviceAccountPath;

    @Value("${FIREBASE_PROJECT_ID:}")
    private String projectId;

    @Value("${FIREBASE_STORAGE_BUCKET:}")
    private String storageBucket;

    @PostConstruct
    public void init() {
        if (!FirebaseApp.getApps().isEmpty()) {
            return;
        }
        try {
            com.google.auth.oauth2.GoogleCredentials credentials = null;
            if (serviceAccountJson != null && !serviceAccountJson.isBlank()) {
                credentials = GoogleCredentials.fromStream(
                    new ByteArrayInputStream(serviceAccountJson.getBytes(StandardCharsets.UTF_8)));
            } else if (serviceAccountPath != null && !serviceAccountPath.isBlank()) {
                credentials = GoogleCredentials.fromStream(new FileInputStream(serviceAccountPath));
            }

            if (credentials == null) {
                log.warn("[FIREBASE] Sin credenciales de servicio: Firebase Storage + push deshabilitados.");
                return;
            }

            FirebaseOptions.Builder optionsBuilder = FirebaseOptions.builder()
                .setCredentials(credentials);
            if (projectId != null && !projectId.isBlank()) {
                optionsBuilder.setProjectId(projectId.trim());
            } else if (credentials instanceof ServiceAccountCredentials serviceAccountCredentials
                && serviceAccountCredentials.getProjectId() != null
                && !serviceAccountCredentials.getProjectId().isBlank()) {
                optionsBuilder.setProjectId(serviceAccountCredentials.getProjectId().trim());
            }
            if (storageBucket != null && !storageBucket.isBlank()) {
                optionsBuilder.setStorageBucket(storageBucket.trim());
            }
            FirebaseApp.initializeApp(optionsBuilder.build());
            if (storageBucket != null && !storageBucket.isBlank()) {
                log.info("[FIREBASE] Firebase Admin SDK inicializado correctamente. Storage + push habilitados.");
            } else {
                log.warn("[FIREBASE] Firebase Admin SDK inicializado, pero FIREBASE_STORAGE_BUCKET está vacío: "
                    + "las subidas de imágenes devolverán 503.");
            }
        } catch (Exception e) {
            log.error("[FIREBASE] Error inicializando Firebase Admin SDK: {}", e.getClass().getSimpleName());
        }
    }
}
