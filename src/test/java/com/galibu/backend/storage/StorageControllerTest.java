package com.galibu.backend.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.galibu.backend.jobs.Job;
import com.galibu.backend.jobs.JobRepository;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;

class StorageControllerTest {

    private static final byte[] PNG = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==");

    private final FirebaseStorageService storage = mock(FirebaseStorageService.class);
    private final JobRepository jobs = mock(JobRepository.class);
    private final StorageController controller = new StorageController(storage, jobs);
    private final Authentication auth = UsernamePasswordAuthenticationToken.authenticated("user-1", "", List.of());

    @Test
    void profileUploadUsesJwtUserAndValidatedPngNotClientPath() {
        mockSuccessfulUpload();
        MockMultipartFile file = new MockMultipartFile("file", "../../evil.svg", "image/svg+xml", PNG);
        // Content-Type real = PNG, no confiar en filename ni Content-Type del cliente.
        file = new MockMultipartFile("file", "../../evil.png", "image/png", PNG);

        StorageController.UploadResponse response = controller.upload(auth, "profile", file, "../x", null, null);

        // Path único por subida (prefijo fijo + UUID): una ruta fija rotaría el
        // download token y dejaría 403 las URLs de perfil ya guardadas en BD.
        org.mockito.ArgumentCaptor<String> pathCaptor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(storage).uploadImage(
            pathCaptor.capture(),
            any(byte[].class),
            eq("image/png"));
        assertThat(pathCaptor.getValue()).startsWith("profiles/user-1_avatar_").endsWith(".png");
        assertThat(response.url()).startsWith("https://");
        assertThat(response.contentType()).isEqualTo("image/png");

        controller.upload(auth, "profile", png(), null, null, null);
        org.mockito.ArgumentCaptor<String> secondPathCaptor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(storage, org.mockito.Mockito.times(2)).uploadImage(
            secondPathCaptor.capture(),
            any(byte[].class),
            eq("image/png"));
        java.util.List<String> profilePaths = secondPathCaptor.getAllValues();
        assertThat(profilePaths).hasSize(2);
        assertThat(profilePaths.get(1)).isNotEqualTo(profilePaths.get(0));
    }

    @Test
    void workUploadSanitizesPhotoIdAndUsesWorkPrefix() {
        mockSuccessfulUpload();
        MockMultipartFile file = png();

        controller.upload(auth, "work", file, "photo 1", null, null);

        verify(storage).uploadImage(
            eq("work_photos/user-1_photo_1.png"),
            any(byte[].class),
            eq("image/png"));
    }

    @Test
    void workUploadMultipleAcceptsSeveralImagesAndBuildsUniqueSafePaths() {
        mockSuccessfulUpload();
        List<StorageController.UploadResponse> responses =
            controller.uploadMultiple(auth, "work", List.of(png(), png(), png()), "portfolio", null, null);

        assertThat(responses).hasSize(3);
        verify(storage).uploadImage(
            eq("work_photos/user-1_portfolio_0.png"), any(byte[].class), eq("image/png"));
        verify(storage).uploadImage(
            eq("work_photos/user-1_portfolio_1.png"), any(byte[].class), eq("image/png"));
        verify(storage).uploadImage(
            eq("work_photos/user-1_portfolio_2.png"), any(byte[].class), eq("image/png"));
    }

    @Test
    void uploadMultipleRejectsEmptySelection() {
        assertThatThrownBy(() -> controller.uploadMultiple(auth, "work", List.of(), null, null, null))
            .isInstanceOf(ResponseStatusException.class);
        verify(storage, never()).uploadImage(anyString(), any(byte[].class), anyString());
    }

    @Test
    void chatUploadRequiresRealJobAndParticipantAndBuildsSafeChatPath() {
        mockSuccessfulUpload();
        Job job = new Job();
        job.setId("job-1");
        job.setClientId("user-1");
        when(jobs.findById("job-1")).thenReturn(Optional.of(job));
        MockMultipartFile file = png();

        controller.upload(auth, "chat", file, null, "message-1", "job-1");

        verify(storage).uploadImage(
            eq("chat_images/job-1_message-1.png"),
            any(byte[].class),
            eq("image/png"));
    }

    @Test
    void chatUploadRejectsNonParticipant() {
        Job job = new Job();
        job.setId("job-1");
        job.setClientId("somebody-else");
        when(jobs.findById("job-1")).thenReturn(Optional.of(job));

        assertThatThrownBy(() -> controller.upload(auth, "chat", png(), null, "m", "job-1"))
            .isInstanceOfSatisfying(ResponseStatusException.class, ex ->
                assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
        verify(storage, never()).uploadImage(anyString(), any(byte[].class), anyString());
    }

    @Test
    void rejectsSvgExecutablesAndWrongContentTypeWithoutStorageWrite() {
        assertRejected(new MockMultipartFile("file", "x.svg", "image/svg+xml", "<svg/>".getBytes(StandardCharsets.UTF_8)));
        assertRejected(new MockMultipartFile("file", "x.exe", "application/octet-stream", new byte[] { 'M', 'Z', 1, 2 }));
        assertRejected(new MockMultipartFile("file", "x.png", "image/svg+xml", PNG));
        verify(storage, never()).uploadImage(anyString(), any(byte[].class), anyString());
    }

    @Test
    void rejectsUnknownKindEmptyAndOversizeWithoutStorageWrite() {
        assertThatThrownBy(() -> controller.upload(auth, "anything", png(), null, null, null))
            .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> controller.upload(auth, "profile", new MockMultipartFile("file", new byte[0]), null, null, null))
            .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> controller.upload(auth, "profile", new MockMultipartFile("file", new byte[10 * 1024 * 1024 + 1]), null, null, null))
            .isInstanceOf(ResponseStatusException.class);
        verify(storage, never()).uploadImage(anyString(), any(byte[].class), anyString());
    }

    private void assertRejected(MockMultipartFile file) {
        assertThatThrownBy(() -> controller.upload(auth, "profile", file, null, null, null))
            .isInstanceOfSatisfying(ResponseStatusException.class, ex ->
                assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    private static MockMultipartFile png() {
        return new MockMultipartFile("file", "image.png", MediaType.IMAGE_PNG_VALUE, PNG);
    }

    @Test
    void uploadMultipleInvalidFileUploadsNothing() {
        MockMultipartFile invalid = new MockMultipartFile(
            "file", "x.bin", "application/octet-stream", new byte[]{1, 2, 3});

        assertThatThrownBy(() -> controller.uploadMultiple(auth, "work", List.of(png(), invalid), null, null, null))
            .isInstanceOfSatisfying(ResponseStatusException.class, ex ->
                assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        verify(storage, never()).uploadImage(anyString(), any(byte[].class), anyString());
    }

    @Test
    void uploadMultipleCleansUpUploadedFilesWhenLaterUploadFails() {
        when(storage.uploadImage(anyString(), any(byte[].class), anyString()))
            .thenAnswer(invocation -> new FirebaseStorageService.UploadResult(
                "https://example.com/x", invocation.getArgument(0), invocation.getArgument(2)))
            .thenThrow(new RuntimeException("storage caído"));

        assertThatThrownBy(() -> controller.uploadMultiple(auth, "work", List.of(png(), png()), "pf", null, null))
            .isInstanceOf(RuntimeException.class);
        verify(storage).deleteByPath("work_photos/user-1_pf_0.png");
    }

    private void mockSuccessfulUpload() {
        when(storage.uploadImage(anyString(), any(byte[].class), anyString())).thenAnswer(invocation ->
            new FirebaseStorageService.UploadResult(
                "https://firebasestorage.googleapis.com/v0/b/test/o/x?alt=media&token=x",
                invocation.getArgument(0),
                invocation.getArgument(2)));
    }
}
