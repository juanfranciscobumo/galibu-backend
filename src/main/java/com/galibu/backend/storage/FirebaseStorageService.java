package com.galibu.backend.storage;

import com.google.cloud.storage.Blob;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Storage;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.cloud.StorageClient;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Subida de imágenes server-side con credenciales Firebase Admin. */
@Service
public class FirebaseStorageService {

    private static final Logger log = LoggerFactory.getLogger(FirebaseStorageService.class);

    public record UploadResult(String url, String path, String contentType) {}

    private static final List<String> ALLOWED_CONTENT_TYPES = List.of("image/jpeg", "image/png", "image/webp");

    @Value("${FIREBASE_STORAGE_BUCKET:}")
    private String configuredBucket;

    public UploadResult uploadImage(String objectPath, byte[] bytes, String detectedContentType) {
        if (FirebaseApp.getApps().isEmpty()) {
            log.warn("[STORAGE] Firebase Admin no inicializado: subida de imágenes deshabilitada.");
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Firebase Storage no disponible");
        }
        String bucketName = bucketName();
        if (bucketName == null || bucketName.isBlank()) {
            log.warn("[STORAGE] FIREBASE_STORAGE_BUCKET no configurado: subida de imágenes deshabilitada.");
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Firebase Storage bucket no configurado");
        }

        // Firebase Admin ya construyó GoogleCredentials; StorageClient reutiliza
        // esas credenciales. No exponer ni leer credenciales en frontend.
        Storage storage = StorageClient.getInstance(FirebaseApp.getInstance())
            .bucket(bucketName)
            .getStorage();

        // Si el objeto ya existe (reintento/re-subida al mismo path), reutilizar
        // su download token: rotarlo invalidaría las URLs ya guardadas en BD
        // que apuntan a este objeto (403 Permission denied en la app).
        String downloadToken = existingDownloadToken(storage, bucketName, objectPath);
        if (downloadToken == null) {
            downloadToken = UUID.randomUUID().toString();
        }
        BlobInfo info = BlobInfo.newBuilder(bucketName, objectPath)
            .setContentType(detectedContentType)
            .setCacheControl("private, max-age=31536000, immutable")
            .setMetadata(Map.of("firebaseStorageDownloadTokens", downloadToken))
            .build();

        storage.create(info, bytes);

        String encodedPath = URLEncoder.encode(objectPath, StandardCharsets.UTF_8).replace("+", "%20");
        String url = "https://firebasestorage.googleapis.com/v0/b/"
            + bucketName
            + "/o/"
            + encodedPath
            + "?alt=media&token="
            + downloadToken;
        return new UploadResult(url, objectPath, detectedContentType);
    }

    /**
     * Token de descarga vigente del objeto, si ya existe. Nunca se registra el
     * token en logs (solo el path). Ante cualquier error se devuelve null y la
     * subida genera un token nuevo, como antes.
     */
    private String existingDownloadToken(Storage storage, String bucketName, String objectPath) {
        try {
            Blob existing = storage.get(bucketName, objectPath);
            if (existing == null) {
                return null;
            }
            Map<String, String> metadata = existing.getMetadata();
            if (metadata == null) {
                return null;
            }
            String tokens = metadata.get("firebaseStorageDownloadTokens");
            if (tokens == null || tokens.isBlank()) {
                return null;
            }
            // Firebase admite varios tokens separados por coma: conservar el primero.
            String first = tokens.split(",")[0].trim();
            return first.isEmpty() ? null : first;
        } catch (Exception ex) {
            log.warn("[STORAGE] sin token reutilizable path={}: {}", objectPath, ex.getMessage());
            return null;
        }
    }

    private String bucketName() {
        if (configuredBucket != null && !configuredBucket.isBlank()) return configuredBucket.trim();
        FirebaseOptions options = FirebaseApp.getInstance().getOptions();
        if (options.getStorageBucket() != null && !options.getStorageBucket().isBlank()) {
            return options.getStorageBucket().trim();
        }
        // No hardcodear nombres de proyecto/bucket; fail-closed si falta env.
        return null;
    }

    public static boolean isAllowedContentType(String contentType) {
        return contentType != null && ALLOWED_CONTENT_TYPES.contains(contentType.toLowerCase(Locale.ROOT));
    }

    /**
     * Borra un objeto puntual (limpieza de lotes multi-upload que fallaron a
     * mitad). Best-effort: nunca lanza.
     */
    public void deleteByPath(String objectPath) {
        if (FirebaseApp.getApps().isEmpty() || objectPath == null || objectPath.isBlank()) {
            return;
        }
        String bucketName = bucketName();
        if (bucketName == null || bucketName.isBlank()) {
            return;
        }
        try {
            Storage storage = StorageClient.getInstance(FirebaseApp.getInstance())
                .bucket(bucketName)
                .getStorage();
            boolean deleted = storage.get(bucketName, objectPath).delete();
            log.info("[STORAGE] cleanup path={} deleted={}", objectPath, deleted);
        } catch (Exception ex) {
            log.warn("[STORAGE] cleanup falló path={}: {}", objectPath, ex.getMessage());
        }
    }

    /**
     * Borra las imágenes personales del usuario (foto de perfil y portafolio).
     * Es best-effort: si Firebase no está disponible, el borrado de la cuenta
     * no debe fallar por Storage; se registra la incidencia para reintento.
     * Las imágenes de chat quedan como parte del historial compartido del job.
     */
    public void deleteUserObjects(String uid) {
        if (FirebaseApp.getApps().isEmpty()) {
            log.warn("[STORAGE] Firebase Admin no inicializado: no se pudieron borrar objetos de user={}",
                shortId(uid));
            return;
        }
        String bucketName = bucketName();
        if (bucketName == null || bucketName.isBlank()) {
            log.warn("[STORAGE] bucket no configurado: no se pudieron borrar objetos de user={}",
                shortId(uid));
            return;
        }
        Storage storage = StorageClient.getInstance(FirebaseApp.getInstance())
            .bucket(bucketName)
            .getStorage();
        String safeUid = uid == null ? "user" : uid.replaceAll("[^A-Za-z0-9._-]", "_");
        List<String> prefixes = List.of(
            "profiles/" + safeUid + "_",
            "work_photos/" + safeUid + "_");
        for (String prefix : prefixes) {
            try {
                for (Blob blob : storage.list(bucketName,
                    Storage.BlobListOption.prefix(prefix)).iterateAll()) {
                    boolean deleted = blob.delete();
                    log.info("[STORAGE] delete user={} path={} deleted={}",
                        shortId(uid), blob.getName(), deleted);
                }
            } catch (Exception ex) {
                log.warn("[STORAGE] error borrando prefijo={} user={}: {}",
                    prefix, shortId(uid), ex.getMessage());
            }
        }
    }

    private static String shortId(String uid) {
        if (uid == null || uid.isBlank()) return "-";
        return uid.length() <= 8 ? uid : uid.substring(0, 8);
    }
}
