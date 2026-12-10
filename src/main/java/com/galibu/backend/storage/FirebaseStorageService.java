package com.galibu.backend.storage;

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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Subida de imágenes server-side con credenciales Firebase Admin. */
@Service
public class FirebaseStorageService {

    public record UploadResult(String url, String path, String contentType) {}

    private static final List<String> ALLOWED_CONTENT_TYPES = List.of("image/jpeg", "image/png", "image/webp");

    @Value("${FIREBASE_STORAGE_BUCKET:}")
    private String configuredBucket;

    public UploadResult uploadImage(String objectPath, byte[] bytes, String detectedContentType) {
        if (FirebaseApp.getApps().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Firebase Storage no disponible");
        }
        String bucketName = bucketName();
        if (bucketName == null || bucketName.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Firebase Storage bucket no configurado");
        }

        // Firebase Admin ya construyó GoogleCredentials; StorageClient reutiliza
        // esas credenciales. No exponer ni leer credenciales en frontend.
        Storage storage = StorageClient.getInstance(FirebaseApp.getInstance())
            .bucket(bucketName)
            .getStorage();

        String downloadToken = UUID.randomUUID().toString();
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
}
