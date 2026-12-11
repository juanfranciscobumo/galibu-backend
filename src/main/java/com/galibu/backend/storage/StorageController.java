package com.galibu.backend.storage;

import com.galibu.backend.jobs.Job;
import com.galibu.backend.jobs.JobRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/storage")
public class StorageController {

    private static final long MAX_UPLOAD_BYTES = 10L * 1024 * 1024;
    private static final int MAX_FILES_PER_REQUEST = 30;
    private static final Set<String> KINDS = Set.of("profile", "work", "chat");

    private final FirebaseStorageService storage;
    private final JobRepository jobs;

    public StorageController(FirebaseStorageService storage, JobRepository jobs) {
        this.storage = storage;
        this.jobs = jobs;
    }

    public record UploadResponse(String url, String path, String contentType) {}

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UploadResponse upload(
        Authentication auth,
        @RequestParam("kind") String kindRaw,
        @RequestPart("file") MultipartFile file,
        @RequestParam(required = false) String photoId,
        @RequestParam(required = false) String imageId,
        @RequestParam(required = false) String jobId
    ) {
        return uploadOne(auth, kindRaw, file, photoId, imageId, jobId);
    }

    /**
     * Variante múltiple del mismo endpoint. Acepta varias partes `file`, aplica
     * los mismos límites por imagen (10 MB; JPEG/PNG/WebP; participación en el
     * job si aplica) y genera identificadores únicos por imagen para no
     * sobrescribir objetos.
     */
    @PostMapping(value = "/upload-multiple", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public List<UploadResponse> uploadMultiple(
        Authentication auth,
        @RequestParam("kind") String kindRaw,
        @RequestPart("file") List<MultipartFile> files,
        @RequestParam(required = false) String photoId,
        @RequestParam(required = false) String imageId,
        @RequestParam(required = false) String jobId
    ) {
        if (files == null || files.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Imagen vacía");
        }
        if (files.size() > MAX_FILES_PER_REQUEST) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Demasiadas imágenes. El máximo es " + MAX_FILES_PER_REQUEST);
        }
        List<UploadResponse> results = new ArrayList<>(files.size());
        for (int i = 0; i < files.size(); i++) {
            MultipartFile file = files.get(i);
            // Los ids base se sufijan con el índice; en kind=profile el backend
            // sigue usando el nombre `avatar`, pero si no es deseado se recomienda
            // usar /upload una vez. No se rechaza por compatibilidad.
            String photoIdForFile = appendIndex(photoId, i, "work");
            String imageIdForFile = appendIndex(imageId, i, "image");
            results.add(uploadOne(auth, kindRaw, file, photoIdForFile, imageIdForFile, jobId));
        }
        return results;
    }

    private UploadResponse uploadOne(
        Authentication auth,
        String kindRaw,
        MultipartFile file,
        String photoId,
        String imageId,
        String jobId
    ) {
        String uid = auth.getName();
        String kind = kindRaw == null ? "" : kindRaw.trim().toLowerCase(Locale.ROOT);
        if (!KINDS.contains(kind)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipo de imagen no permitido");
        }
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Imagen vacía");
        }
        if (file.getSize() > MAX_UPLOAD_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Imagen demasiado grande");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No se pudo leer la imagen");
        }
        if (bytes.length == 0 || bytes.length > MAX_UPLOAD_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Imagen demasiado grande");
        }

        String contentType = detectImageContentType(bytes);
        if (contentType == null || !FirebaseStorageService.isAllowedContentType(contentType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Contenido no es imagen JPEG/PNG/WebP");
        }
        String declaredContentType = file.getContentType();
        if (declaredContentType != null
            && !declaredContentType.isBlank()
            && !"application/octet-stream".equalsIgnoreCase(declaredContentType)
            && !contentType.equalsIgnoreCase(declaredContentType.trim())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Content-Type no coincide con la imagen");
        }

        String extension = switch (contentType) {
            case "image/png" -> "png";
            case "image/webp" -> "webp";
            default -> "jpg";
        };
        String safeUid = safeSegment(uid, "user");
        String objectPath;
        if ("profile".equals(kind)) {
            objectPath = "profiles/" + safeUid + "_avatar." + extension;
        } else if ("work".equals(kind)) {
            String safePhotoId = safeSegment(photoId == null || photoId.isBlank() ? imageId : photoId, "work");
            objectPath = "work_photos/" + safeUid + "_" + safePhotoId + "." + extension;
        } else {
            if (jobId == null || jobId.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "jobId requerido");
            }
            String safeJobId = safeSegment(jobId, "job");
            if (!safeJobId.equals(jobId)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "jobId inválido");
            }
            requireParticipant(uid, jobId);
            String safeImageId = safeSegment(imageId == null || imageId.isBlank() ? photoId : imageId, "image");
            objectPath = "chat_images/" + safeJobId + "_" + safeImageId + "." + extension;
        }

        FirebaseStorageService.UploadResult result = storage.uploadImage(objectPath, bytes, contentType);
        return new UploadResponse(result.url(), result.path(), result.contentType());
    }

    private static String appendIndex(String raw, int index, String fallback) {
        String base = raw == null || raw.isBlank() ? fallback : raw.trim();
        return base + "_" + index;
    }

    private void requireParticipant(String uid, String jobId) {
        Job job = jobs.findById(jobId).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Solicitud no existe"));
        boolean isClient = uid.equals(job.getClientId());
        boolean isPro = job.getProfessionalId() != null && uid.equals(job.getProfessionalId());
        if (!isClient && !isPro) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No participas en esta conversación");
        }
    }

    private static String detectImageContentType(byte[] bytes) {
        if (bytes.length >= 3
            && (bytes[0] & 0xFF) == 0xFF
            && (bytes[1] & 0xFF) == 0xD8
            && (bytes[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (bytes.length >= 8
            && (bytes[0] & 0xFF) == 0x89
            && bytes[1] == 'P'
            && bytes[2] == 'N'
            && bytes[3] == 'G'
            && (bytes[4] & 0xFF) == 0x0D
            && (bytes[5] & 0xFF) == 0x0A
            && (bytes[6] & 0xFF) == 0x1A
            && (bytes[7] & 0xFF) == 0x0A) {
            return "image/png";
        }
        if (bytes.length >= 12
            && bytes[0] == 'R'
            && bytes[1] == 'I'
            && bytes[2] == 'F'
            && bytes[3] == 'F'
            && bytes[8] == 'W'
            && bytes[9] == 'E'
            && bytes[10] == 'B'
            && bytes[11] == 'P') {
            return "image/webp";
        }
        return null;
    }

    private static String safeSegment(String raw, String fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        String cleaned = raw.replaceAll("[^A-Za-z0-9._-]", "_");
        if (cleaned.isBlank() || cleaned.contains("..")) return fallback;
        return cleaned.length() <= 80 ? cleaned : cleaned.substring(0, 80);
    }
}
